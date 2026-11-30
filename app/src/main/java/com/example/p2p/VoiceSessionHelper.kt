package com.example.p2p

import android.content.Context
import com.example.p2p.model.ControllerVoiceTelemetry
import com.example.p2p.model.DisplayVoiceState
import com.example.p2p.model.LogCategory
import com.example.p2p.model.VoiceQuestion
import com.example.p2p.model.VoiceRecordItem
import com.example.p2p.model.VoiceSessionPhase
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.protocol.SessionSequenceGuard
import com.example.p2p.protocol.VoiceSequenceCheckResult
import java.io.ByteArrayOutputStream
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Coordinates the Voice Digit Broadcast & Oral Recall Recording question flow:
 * - Controller sends SHOW_VOICE_PROMPT to trigger Display digit TTS broadcast.
 * - Display finishes speaking digits and immediately starts AudioRecord capture, streaming
 *   small PCM chunks to Controller.
 * - Controller manually grades Correct / Wrong while simultaneously stopping Display recording,
 *   saving the score + WAV recording locally, and supporting Controller-only audio playback.
 */
class VoiceSessionHelper(
  private val scope: CoroutineScope,
  private val appContext: Context? = null,
  private val audioEngine: VoiceAudioEngine = VoiceAudioEngine(appContext, scope)
) {
  private data class PendingGrade(
    val sessionId: String,
    val seq: Long,
    val question: VoiceQuestion,
    val isCorrect: Boolean,
    val scoreAwarded: Int
  )

  private class IncomingAudioAssembly(
    val seq: Long,
    val questionId: String,
    var sampleRate: Int = VoiceAudioEngine.PREFERRED_SAMPLE_RATE,
    var durationMs: Long = 0L,
    var isComplete: Boolean = false,
    val seenChunks: MutableSet<Int> = HashSet(),
    val buffer: ByteArrayOutputStream = ByteArrayOutputStream()
  )

  private val recordIdGen = AtomicLong(0L)
  private val displayChunkCounter = AtomicInteger(0)
  private val recordedVoiceKeys: MutableSet<String> = Collections.synchronizedSet(HashSet())
  private val audioAssemblies = ConcurrentHashMap<String, IncomingAudioAssembly>()
  private val assemblyLock = Any()

  private val _voiceTelemetry = MutableStateFlow(ControllerVoiceTelemetry())
  val voiceTelemetry: StateFlow<ControllerVoiceTelemetry> = _voiceTelemetry.asStateFlow()

  private val _displayVoiceState =
    MutableStateFlow(DisplayVoiceState(hasMicPermission = appContext == null || audioEngine.hasRecordPermission()))
  val displayVoiceState: StateFlow<DisplayVoiceState> = _displayVoiceState.asStateFlow()

  @Volatile private var pushMonoNanos: Long = 0L
  @Volatile private var ackTimeoutJob: Job? = null
  @Volatile private var finalizeFallbackJob: Job? = null
  @Volatile private var displayTimerJob: Job? = null
  @Volatile private var pendingGrade: PendingGrade? = null
  @Volatile private var activeDisplaySessionId: String = ""

  fun hasDisplayMicPermission(): Boolean = audioEngine.hasRecordPermission()

  fun refreshDisplayMicPermission() {
    val granted = appContext == null || audioEngine.hasRecordPermission()
    _displayVoiceState.update { it.copy(hasMicPermission = granted) }
  }

  fun clearRecords() {
    audioEngine.stopPlayback()
    recordedVoiceKeys.clear()
    _voiceTelemetry.update {
      it.copy(
        totalScore = 0,
        maxTotalScore = 0,
        records = emptyList(),
        playingRecordId = null,
        playbackPositionMs = 0L,
        playbackDurationMs = 0L
      )
    }
  }

  fun cancelTimers() {
    ackTimeoutJob?.cancel()
    ackTimeoutJob = null
    finalizeFallbackJob?.cancel()
    finalizeFallbackJob = null
    displayTimerJob?.cancel()
    displayTimerJob = null
  }

  fun resetAll(preserveDisplayContent: Boolean) {
    cancelTimers()
    audioEngine.stopSpeaking()
    audioEngine.stopPlayback()
    scope.launch { audioEngine.stopRecordingAndCollectRemainder() }
    if (!preserveDisplayContent) {
      recordedVoiceKeys.clear()
      synchronized(assemblyLock) { audioAssemblies.clear() }
      pendingGrade = null
      pushMonoNanos = 0L
      activeDisplaySessionId = ""
      displayChunkCounter.set(0)
      _voiceTelemetry.value = ControllerVoiceTelemetry()
      _displayVoiceState.value =
        DisplayVoiceState(hasMicPermission = appContext == null || audioEngine.hasRecordPermission())
    }
  }

  fun dispose() {
    cancelTimers()
    audioEngine.release()
  }

  // ---- Controller Side ----

  fun sendShowVoicePrompt(
    question: VoiceQuestion,
    nextSeq: () -> Long,
    sessionId: String,
    ackTimeoutMs: Long,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit,
    attempt: Int = 0
  ) {
    if (!isConnected()) {
      onLog(LogCategory.ERR, "Ignored sendShowVoicePrompt(${question.questionId}): channel not ready")
      return
    }
    audioEngine.stopPlayback()
    finalizeFallbackJob?.cancel()
    pendingGrade = null
    val seq = nextSeq()
    val messageId = UUID.randomUUID().toString()
    pushMonoNanos = System.nanoTime()

    val msg =
      ProtocolMessage.ShowVoicePrompt(
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        question = question
      )

    _voiceTelemetry.update { prev ->
      prev.copy(
        activeQuestion = question,
        activeSeq = seq,
        activeRecordingId = null,
        phase = VoiceSessionPhase.SENDING,
        displayRttMs = if (attempt == 0) null else prev.displayRttMs,
        currentDigitIndex = -1,
        receivedAudioBytes = 0,
        recordingDurationMs = 0L,
        latestAudioLevel = 0f,
        pendingGradeIsCorrect = null,
        playingRecordId = null,
        playbackPositionMs = 0L,
        playbackDurationMs = 0L,
        errorMessage = null
      )
    }

    ackTimeoutJob?.cancel()
    scope.launch(Dispatchers.IO) {
      val sent = sendLine(ProtocolCodec.encodeLine(msg))
      if (!sent) {
        onLog(LogCategory.ERR, "Failed to send SHOW_VOICE_PROMPT(${question.questionId}, seq=$seq)")
        _voiceTelemetry.update {
          it.copy(phase = VoiceSessionPhase.FAILED, errorMessage = "下发语音播报指令失败")
        }
        return@launch
      }
      onLog(
        LogCategory.PROTO,
        "Sent SHOW_VOICE_PROMPT id=${question.questionId} seq=$seq digits=${question.digits.joinToString("")} (attempt=${attempt + 1})"
      )
    }

    ackTimeoutJob =
      scope.launch {
        delay(ackTimeoutMs)
        val cur = _voiceTelemetry.value
        if (cur.activeSeq != seq || cur.phase != VoiceSessionPhase.SENDING) return@launch
        val activeQ = cur.activeQuestion
        if (attempt < 2 && activeQ != null && isConnected()) {
          onLog(LogCategory.ERR, "SHOW_VOICE_PROMPT ACK timeout; retrying...")
          sendShowVoicePrompt(
            question = activeQ,
            nextSeq = nextSeq,
            sessionId = sessionId,
            ackTimeoutMs = ackTimeoutMs,
            isConnected = isConnected,
            sendLine = sendLine,
            onLog = onLog,
            attempt = attempt + 1
          )
        } else {
          onLog(LogCategory.ERR, "SHOW_VOICE_PROMPT confirmation failed after retries")
          _voiceTelemetry.update {
            it.copy(phase = VoiceSessionPhase.FAILED, errorMessage = "展示端未响应语音播报指令")
          }
        }
      }
  }

  fun handleVoiceStatusUpdate(
    msg: ProtocolMessage.VoiceStatusUpdate,
    activeControllerSessionId: String,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (msg.sessionId != activeControllerSessionId) return
    val cur = _voiceTelemetry.value
    if (msg.seq != cur.activeSeq) return
    if (cur.phase == VoiceSessionPhase.GRADED || cur.phase == VoiceSessionPhase.STOPPING) return

    ackTimeoutJob?.cancel()
    ackTimeoutJob = null
    val rttMs =
      cur.displayRttMs ?: if (pushMonoNanos > 0L) {
        ((System.nanoTime() - pushMonoNanos) / 1_000_000L).coerceAtLeast(1L)
      } else {
        null
      }

    _voiceTelemetry.update { prev ->
      prev.copy(
        phase = msg.voicePhase,
        activeRecordingId = msg.recordingId ?: prev.activeRecordingId,
        displayRttMs = rttMs,
        currentDigitIndex = if (msg.currentDigitIndex >= 0) msg.currentDigitIndex else prev.currentDigitIndex,
        recordingDurationMs = maxOf(prev.recordingDurationMs, msg.durationMs),
        latestAudioLevel = msg.micLevel,
        errorMessage = if (msg.voicePhase == VoiceSessionPhase.PERMISSION_REQUIRED || msg.voicePhase == VoiceSessionPhase.FAILED) msg.message else null
      )
    }

    if (msg.voicePhase == VoiceSessionPhase.RECORDING ||
      msg.voicePhase == VoiceSessionPhase.PERMISSION_REQUIRED ||
      msg.voicePhase == VoiceSessionPhase.FAILED
    ) {
      onLog(
        LogCategory.PROTO,
        "Display voice status=${msg.voicePhase.name} q=${msg.questionId}#${msg.seq} rec=${msg.recordingId ?: "-"} msg=${msg.message ?: ""}"
      )
    }
  }

  fun gradeAndStopRecording(
    isCorrect: Boolean,
    sessionId: String,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    val cur = _voiceTelemetry.value
    val activeQ = cur.activeQuestion
    if (activeQ == null || cur.activeSeq <= 0L) {
      onLog(LogCategory.ERR, "Ignored gradeAndStopRecording: no active voice question")
      return
    }
    if (cur.phase == VoiceSessionPhase.GRADED || cur.pendingGradeIsCorrect != null) {
      onLog(LogCategory.PROTO, "Voice question seq=${cur.activeSeq} already graded")
      return
    }

    val scoreAwarded = if (isCorrect) activeQ.points else 0
    val grade =
      PendingGrade(
        sessionId = sessionId,
        seq = cur.activeSeq,
        question = activeQ,
        isCorrect = isCorrect,
        scoreAwarded = scoreAwarded
      )
    pendingGrade = grade
    ackTimeoutJob?.cancel()
    ackTimeoutJob = null

    _voiceTelemetry.update {
      it.copy(
        phase = VoiceSessionPhase.STOPPING,
        pendingGradeIsCorrect = isCorrect,
        errorMessage = null
      )
    }

    val existingCompleteAssembly =
      synchronized(assemblyLock) {
        audioAssemblies.values.firstOrNull {
          it.seq == cur.activeSeq && it.questionId == activeQ.questionId && it.isComplete
        }
      }

    if (isConnected()) {
      val msg =
        ProtocolMessage.VoiceStopAndGrade(
          sessionId = sessionId,
          messageId = UUID.randomUUID().toString(),
          seq = cur.activeSeq,
          questionId = activeQ.questionId,
          recordingId = cur.activeRecordingId,
          isCorrect = isCorrect,
          scoreAwarded = scoreAwarded
        )
      scope.launch(Dispatchers.IO) {
        val sent = sendLine(ProtocolCodec.encodeLine(msg))
        onLog(
          LogCategory.PROTO,
          "Sent VOICE_STOP_AND_GRADE q=${activeQ.questionId}#${cur.activeSeq} isCorrect=$isCorrect score=$scoreAwarded ok=$sent"
        )
      }
    }

    if (existingCompleteAssembly != null) {
      val recId = cur.activeRecordingId ?: "rec_${cur.activeSeq}"
      finalizeControllerRecord(grade, recId, existingCompleteAssembly, sendLine, onLog)
      return
    }

    finalizeFallbackJob?.cancel()
    finalizeFallbackJob =
      scope.launch {
        delay(2_500L)
        val pending = pendingGrade ?: return@launch
        if (pending.seq != cur.activeSeq) return@launch
        val recId = _voiceTelemetry.value.activeRecordingId ?: "partial_${pending.seq}"
        val partialAssembly =
          synchronized(assemblyLock) {
            audioAssemblies[recId]
              ?: audioAssemblies.values.firstOrNull {
                it.seq == pending.seq && it.questionId == pending.question.questionId
              }
          }
        finalizeControllerRecord(pending, recId, partialAssembly, sendLine, onLog)
      }
  }

  fun handleVoiceAudioChunk(
    msg: ProtocolMessage.VoiceAudioChunk,
    activeControllerSessionId: String,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (msg.sessionId != activeControllerSessionId) return
    val pcmChunk =
      if (msg.audioDataBase64.isNotEmpty()) VoiceWavUtils.decodeBase64(msg.audioDataBase64)
      else ByteArray(0)

    var totalBytes = 0
    val assembly: IncomingAudioAssembly
    synchronized(assemblyLock) {
      assembly =
        audioAssemblies.getOrPut(msg.recordingId) {
          IncomingAudioAssembly(
            seq = msg.seq,
            questionId = msg.questionId,
            sampleRate = msg.sampleRate
          )
        }
      assembly.sampleRate = msg.sampleRate
      if (msg.durationMs > assembly.durationMs) {
        assembly.durationMs = msg.durationMs
      }
      if (assembly.seenChunks.add(msg.chunkIndex) && pcmChunk.isNotEmpty()) {
        assembly.buffer.write(pcmChunk)
      }
      if (msg.isLast) {
        assembly.isComplete = true
      }
      totalBytes = assembly.buffer.size()
    }

    _voiceTelemetry.update { prev ->
      if (prev.activeSeq == msg.seq && prev.phase != VoiceSessionPhase.GRADED) {
        prev.copy(
          activeRecordingId = msg.recordingId,
          receivedAudioBytes = totalBytes,
          recordingDurationMs = maxOf(prev.recordingDurationMs, msg.durationMs),
          latestAudioLevel = if (msg.isLast) 0f else msg.micLevel
        )
      } else {
        prev
      }
    }

    if (msg.isLast) {
      val pending = pendingGrade
      if (pending != null && pending.seq == msg.seq && pending.question.questionId == msg.questionId) {
        finalizeFallbackJob?.cancel()
        finalizeFallbackJob = null
        finalizeControllerRecord(pending, msg.recordingId, assembly, sendLine, onLog)
      }
    }
  }

  private fun finalizeControllerRecord(
    grade: PendingGrade,
    recordingId: String,
    assembly: IncomingAudioAssembly?,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    val dedupKey = "${grade.seq}:${grade.question.questionId}"
    if (!recordedVoiceKeys.add(dedupKey)) return
    pendingGrade = null

    val pcmBytes: ByteArray
    val sampleRate: Int
    val durationMs: Long
    val complete: Boolean
    synchronized(assemblyLock) {
      pcmBytes = assembly?.buffer?.toByteArray() ?: ByteArray(0)
      sampleRate = assembly?.sampleRate ?: VoiceAudioEngine.PREFERRED_SAMPLE_RATE
      val computedMs = VoiceWavUtils.pcmDurationMs(pcmBytes.size, sampleRate)
      durationMs = maxOf(assembly?.durationMs ?: 0L, computedMs)
      complete = assembly?.isComplete ?: false
    }

    val nowMs = System.currentTimeMillis()
    val wavPath =
      if (pcmBytes.isNotEmpty()) {
        VoiceWavUtils.savePcmAsWav(
          context = appContext,
          seq = grade.seq,
          questionId = grade.question.questionId,
          recordingId = recordingId,
          pcmBytes = pcmBytes,
          sampleRate = sampleRate,
          savedAtMs = nowMs
        )
      } else {
        null
      }

    val item =
      VoiceRecordItem(
        id = recordIdGen.incrementAndGet(),
        seq = grade.seq,
        recordingId = recordingId,
        questionId = grade.question.questionId,
        title = grade.question.title,
        digitsText = grade.question.digitsDisplayText,
        isCorrect = grade.isCorrect,
        scoreAwarded = grade.scoreAwarded,
        maxScore = grade.question.points,
        audioDurationMs = durationMs,
        audioBytes = pcmBytes.size,
        sampleRate = sampleRate,
        wavFilePath = wavPath,
        recordedAtMs = nowMs,
        audioReceivedComplete = complete
      )

    _voiceTelemetry.update { prev ->
      prev.copy(
        phase = if (prev.activeSeq == grade.seq) VoiceSessionPhase.GRADED else prev.phase,
        receivedAudioBytes = pcmBytes.size,
        recordingDurationMs = durationMs,
        latestAudioLevel = 0f,
        totalScore = prev.totalScore + grade.scoreAwarded,
        maxTotalScore = prev.maxTotalScore + grade.question.points,
        records = (listOf(item) + prev.records).take(50)
      )
    }

    onLog(
      LogCategory.PROTO,
      "Saved voice grade & recording q=${grade.question.questionId}#${grade.seq} correct=${grade.isCorrect} score=${grade.scoreAwarded}/${grade.question.points} bytes=${pcmBytes.size} wav=${wavPath ?: "none"}"
    )

    val ack =
      ProtocolMessage.VoiceRecordingAck(
        sessionId = grade.sessionId,
        messageId = UUID.randomUUID().toString(),
        seq = grade.seq,
        questionId = grade.question.questionId,
        recordingId = recordingId,
        savedFilePath = wavPath
      )
    scope.launch(Dispatchers.IO) {
      sendLine(ProtocolCodec.encodeLine(ack))
    }
  }

  /** Controller-only audio playback control. */
  fun togglePlayRecording(
    recordingId: String,
    onLog: (LogCategory, String) -> Unit
  ) {
    val cur = _voiceTelemetry.value
    if (cur.playingRecordId == recordingId) {
      stopControllerPlayback()
      return
    }
    val item = cur.records.firstOrNull { it.recordingId == recordingId } ?: return
    val path = item.wavFilePath
    if (path.isNullOrBlank()) {
      _voiceTelemetry.update { it.copy(errorMessage = "该条记录无有效音频文件（可能是仅评分或未录到声音）") }
      onLog(LogCategory.ERR, "Cannot play recording $recordingId: no WAV file saved")
      return
    }
    _voiceTelemetry.update {
      it.copy(
        playingRecordId = recordingId,
        playbackPositionMs = 0L,
        playbackDurationMs = item.audioDurationMs,
        errorMessage = null
      )
    }
    audioEngine.playWavFile(
      filePath = path,
      onDurationReady = { dur ->
        _voiceTelemetry.update { it.copy(playbackDurationMs = dur) }
      },
      onProgress = { pos ->
        _voiceTelemetry.update {
          if (it.playingRecordId == recordingId) it.copy(playbackPositionMs = pos) else it
        }
      },
      onCompleted = {
        _voiceTelemetry.update {
          if (it.playingRecordId == recordingId) {
            it.copy(playingRecordId = null, playbackPositionMs = 0L)
          } else {
            it
          }
        }
      },
      onError = { err ->
        onLog(LogCategory.ERR, err)
        _voiceTelemetry.update {
          it.copy(playingRecordId = null, playbackPositionMs = 0L, errorMessage = err)
        }
      }
    )
  }

  fun stopControllerPlayback() {
    audioEngine.stopPlayback()
    _voiceTelemetry.update {
      it.copy(playingRecordId = null, playbackPositionMs = 0L)
    }
  }

  fun voiceToResyncOnReconnect(): VoiceQuestion? {
    val cur = _voiceTelemetry.value
    val activeQ = cur.activeQuestion ?: return null
    return if (cur.phase == VoiceSessionPhase.SENDING) activeQ else null
  }

  // ---- Display Side ----

  fun handleShowVoicePrompt(
    msg: ProtocolMessage.ShowVoicePrompt,
    sequenceGuard: SessionSequenceGuard,
    isConnected: () -> Boolean,
    sendProtocolError: (String, String) -> Unit,
    sendLine: suspend (String) -> Boolean,
    onAccepted: () -> Unit,
    onLog: (LogCategory, String) -> Unit
  ) {
    when (val check = sequenceGuard.evaluateVoice(msg)) {
      is VoiceSequenceCheckResult.AcceptNew -> {
        displayTimerJob?.cancel()
        audioEngine.stopSpeaking()
        scope.launch { audioEngine.stopRecordingAndCollectRemainder() }

        activeDisplaySessionId = msg.sessionId
        displayChunkCounter.set(0)
        val hasMic = appContext == null || audioEngine.hasRecordPermission()

        _displayVoiceState.value =
          DisplayVoiceState(
            sessionId = msg.sessionId,
            messageId = msg.messageId,
            seq = msg.seq,
            question = msg.question,
            phase = VoiceSessionPhase.SPEAKING,
            currentDigitIndex = 0,
            recordingId = null,
            recordingElapsedMs = 0L,
            micLevel = 0f,
            hasMicPermission = hasMic,
            statusMessage = "正在语音播报 ${msg.question.digits.size} 个数字，请认真聆听…",
            acknowledgedByController = false
          )
        onAccepted()
        onLog(
          LogCategory.PROTO,
          "Accepted SHOW_VOICE_PROMPT id=${msg.question.questionId} seq=${msg.seq} digits=${msg.question.digits.size}"
        )

        sendDisplayStatus(
          sessionId = msg.sessionId,
          seq = msg.seq,
          questionId = msg.question.questionId,
          recordingId = null,
          phase = VoiceSessionPhase.SPEAKING,
          currentDigitIndex = 0,
          durationMs = 0L,
          micLevel = 0f,
          message = "开始语音播报数字",
          sendLine = sendLine
        )

        audioEngine.speakDigits(
          digits = msg.question.digits,
          intervalMs = msg.question.digitIntervalMs,
          speechRate = msg.question.speechRate,
          onDigitStart = { idx ->
            val cur = _displayVoiceState.value
            if (cur.seq == msg.seq && cur.phase == VoiceSessionPhase.SPEAKING) {
              _displayVoiceState.update { it.copy(currentDigitIndex = idx) }
              sendDisplayStatus(
                sessionId = msg.sessionId,
                seq = msg.seq,
                questionId = msg.question.questionId,
                recordingId = null,
                phase = VoiceSessionPhase.SPEAKING,
                currentDigitIndex = idx,
                durationMs = 0L,
                micLevel = 0f,
                message = null,
                sendLine = sendLine
              )
            }
          },
          onComplete = {
            val cur = _displayVoiceState.value
            if (cur.seq == msg.seq && cur.phase == VoiceSessionPhase.SPEAKING) {
              beginDisplayRecording(
                sessionId = msg.sessionId,
                seq = msg.seq,
                question = msg.question,
                isConnected = isConnected,
                sendLine = sendLine,
                onLog = onLog
              )
            }
          },
          onLogError = { err -> onLog(LogCategory.ERR, err) }
        )
      }
      is VoiceSequenceCheckResult.DuplicateAck -> {
        val cur = _displayVoiceState.value
        if (cur.question?.questionId == check.questionId) {
          sendDisplayStatus(
            sessionId = msg.sessionId,
            seq = msg.seq,
            questionId = check.questionId,
            recordingId = cur.recordingId,
            phase = cur.phase,
            currentDigitIndex = cur.currentDigitIndex,
            durationMs = cur.recordingElapsedMs,
            micLevel = cur.micLevel,
            message = cur.statusMessage,
            sendLine = sendLine
          )
        }
      }
      is VoiceSequenceCheckResult.Reject -> {
        onLog(LogCategory.ERR, "Rejected SHOW_VOICE_PROMPT [${check.code}]: ${check.reason}")
        if (check.code == "SESSION_MISMATCH" || check.code == "NO_ACTIVE_SESSION") {
          sendProtocolError(check.code, check.reason)
        }
      }
    }
  }

  fun retryRecordingAfterPermissionGrant(
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    val cur = _displayVoiceState.value
    val q = cur.question ?: return
    val granted = appContext == null || audioEngine.hasRecordPermission()
    _displayVoiceState.update { it.copy(hasMicPermission = granted) }
    if (granted && cur.phase == VoiceSessionPhase.PERMISSION_REQUIRED) {
      beginDisplayRecording(
        sessionId = cur.sessionId,
        seq = cur.seq,
        question = q,
        isConnected = isConnected,
        sendLine = sendLine,
        onLog = onLog
      )
    }
  }

  private fun beginDisplayRecording(
    sessionId: String,
    seq: Long,
    question: VoiceQuestion,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (appContext != null && !audioEngine.hasRecordPermission()) {
      _displayVoiceState.update {
        it.copy(
          phase = VoiceSessionPhase.PERMISSION_REQUIRED,
          hasMicPermission = false,
          statusMessage = "播报已完成，但展示端缺少麦克风录音权限，请点击授权"
        )
      }
      sendDisplayStatus(
        sessionId = sessionId,
        seq = seq,
        questionId = question.questionId,
        recordingId = null,
        phase = VoiceSessionPhase.PERMISSION_REQUIRED,
        currentDigitIndex = question.digits.size,
        durationMs = 0L,
        micLevel = 0f,
        message = "展示端缺少麦克风权限 (RECORD_AUDIO)",
        sendLine = sendLine
      )
      onLog(LogCategory.ERR, "Cannot start recording for q=${question.questionId}#$seq: RECORD_AUDIO not granted")
      return
    }

    val recId = UUID.randomUUID().toString().take(12)
    displayChunkCounter.set(0)

    val started =
      if (appContext == null) {
        true
      } else {
        audioEngine.startRecording(
          onChunk = { pcmBytes, sampleRate, elapsedMs, rms ->
            val cur = _displayVoiceState.value
            if (cur.seq == seq && cur.phase == VoiceSessionPhase.RECORDING) {
              _displayVoiceState.update {
                it.copy(recordingElapsedMs = elapsedMs, micLevel = rms)
              }
              if (isConnected()) {
                val chunkMsg =
                  ProtocolMessage.VoiceAudioChunk(
                    sessionId = sessionId,
                    messageId = UUID.randomUUID().toString(),
                    seq = seq,
                    questionId = question.questionId,
                    recordingId = recId,
                    chunkIndex = displayChunkCounter.getAndIncrement(),
                    sampleRate = sampleRate,
                    audioDataBase64 = VoiceWavUtils.encodeBase64(pcmBytes),
                    isLast = false,
                    durationMs = elapsedMs,
                    micLevel = rms
                  )
                scope.launch(Dispatchers.IO) {
                  sendLine(ProtocolCodec.encodeLine(chunkMsg))
                }
              }
            }
          },
          onError = { err ->
            onLog(LogCategory.ERR, err)
            _displayVoiceState.update {
              it.copy(phase = VoiceSessionPhase.FAILED, statusMessage = err)
            }
            sendDisplayStatus(
              sessionId = sessionId,
              seq = seq,
              questionId = question.questionId,
              recordingId = recId,
              phase = VoiceSessionPhase.FAILED,
              currentDigitIndex = question.digits.size,
              durationMs = 0L,
              micLevel = 0f,
              message = err,
              sendLine = sendLine
            )
          }
        )
      }

    if (!started) return

    _displayVoiceState.update {
      it.copy(
        phase = VoiceSessionPhase.RECORDING,
        currentDigitIndex = question.digits.size,
        recordingId = recId,
        recordingElapsedMs = 0L,
        micLevel = 0f,
        hasMicPermission = true,
        statusMessage = "播报完毕，正在录音，请大声复述数字…"
      )
    }

    sendDisplayStatus(
      sessionId = sessionId,
      seq = seq,
      questionId = question.questionId,
      recordingId = recId,
      phase = VoiceSessionPhase.RECORDING,
      currentDigitIndex = question.digits.size,
      durationMs = 0L,
      micLevel = 0f,
      message = "展示端已开始录音",
      sendLine = sendLine
    )
    onLog(LogCategory.PROTO, "Display started recording recId=$recId for q=${question.questionId}#$seq")

    displayTimerJob?.cancel()
    displayTimerJob =
      scope.launch {
        val startNanos = System.nanoTime()
        while (true) {
          val cur = _displayVoiceState.value
          if (cur.seq != seq || cur.phase != VoiceSessionPhase.RECORDING) break
          val elapsed = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
          _displayVoiceState.update {
            if (it.seq == seq && it.phase == VoiceSessionPhase.RECORDING) {
              it.copy(recordingElapsedMs = maxOf(it.recordingElapsedMs, elapsed))
            } else {
              it
            }
          }
          delay(250L)
        }
      }
  }

  fun handleStopAndGrade(
    msg: ProtocolMessage.VoiceStopAndGrade,
    sequenceGuard: SessionSequenceGuard,
    sendProtocolError: (String, String) -> Unit,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    val activeSession = sequenceGuard.activeSessionId
    if (activeSession == null) {
      sendProtocolError("NO_ACTIVE_SESSION", "Handshake not completed")
      return
    }
    if (msg.sessionId != activeSession) {
      sendProtocolError("SESSION_MISMATCH", "Expected session $activeSession but got ${msg.sessionId}")
      return
    }
    val cur = _displayVoiceState.value
    if (cur.seq != msg.seq || cur.question?.questionId != msg.questionId) {
      onLog(LogCategory.ERR, "Ignored VOICE_STOP_AND_GRADE for q=${msg.questionId}#${msg.seq}")
      return
    }

    displayTimerJob?.cancel()
    displayTimerJob = null
    audioEngine.stopSpeaking()

    val recId = cur.recordingId ?: msg.recordingId ?: "noaudio_${msg.seq}"
    _displayVoiceState.update {
      it.copy(
        phase = VoiceSessionPhase.GRADED,
        recordingId = recId,
        micLevel = 0f,
        lastGradeIsCorrect = msg.isCorrect,
        lastScoreAwarded = msg.scoreAwarded,
        statusMessage = "已暂停录音 · 主控端已评分（录音仅在主控端保存与播放）"
      )
    }

    scope.launch {
      val (remainder, sampleRate, elapsed) = audioEngine.stopRecordingAndCollectRemainder()
      val totalElapsed = maxOf(cur.recordingElapsedMs, elapsed)
      val slices =
        if (remainder.isEmpty()) {
          listOf(ByteArray(0))
        } else {
          remainder.toList().chunked(VoiceAudioEngine.CHUNK_PCM_BYTES).map { it.toByteArray() }
        }
      slices.forEachIndexed { idx, slice ->
        val isFinal = idx == slices.lastIndex
        val chunkMsg =
          ProtocolMessage.VoiceAudioChunk(
            sessionId = msg.sessionId,
            messageId = UUID.randomUUID().toString(),
            seq = msg.seq,
            questionId = msg.questionId,
            recordingId = recId,
            chunkIndex = displayChunkCounter.getAndIncrement(),
            sampleRate = sampleRate,
            audioDataBase64 = VoiceWavUtils.encodeBase64(slice),
            isLast = isFinal,
            durationMs = totalElapsed,
            micLevel = 0f
          )
        withContext(Dispatchers.IO) {
          sendLine(ProtocolCodec.encodeLine(chunkMsg))
        }
      }
      onLog(
        LogCategory.PROTO,
        "Display stopped recording & sent final audio chunk recId=$recId bytes=${remainder.size} graded=${msg.isCorrect}"
      )
    }
  }

  fun handleVoiceRecordingAck(
    msg: ProtocolMessage.VoiceRecordingAck,
    onLog: (LogCategory, String) -> Unit
  ) {
    val cur = _displayVoiceState.value
    if (cur.seq == msg.seq && cur.question?.questionId == msg.questionId) {
      _displayVoiceState.update { it.copy(acknowledgedByController = true) }
      onLog(
        LogCategory.PROTO,
        "Controller confirmed VOICE_RECORDING_ACK q=${msg.questionId}#${msg.seq} rec=${msg.recordingId}"
      )
    }
  }

  private fun sendDisplayStatus(
    sessionId: String,
    seq: Long,
    questionId: String,
    recordingId: String?,
    phase: VoiceSessionPhase,
    currentDigitIndex: Int,
    durationMs: Long,
    micLevel: Float,
    message: String?,
    sendLine: suspend (String) -> Boolean
  ) {
    val statusMsg =
      ProtocolMessage.VoiceStatusUpdate(
        sessionId = sessionId,
        messageId = UUID.randomUUID().toString(),
        seq = seq,
        questionId = questionId,
        recordingId = recordingId,
        voicePhase = phase,
        currentDigitIndex = currentDigitIndex,
        durationMs = durationMs,
        micLevel = micLevel,
        message = message
      )
    scope.launch(Dispatchers.IO) {
      sendLine(ProtocolCodec.encodeLine(statusMsg))
    }
  }
}
