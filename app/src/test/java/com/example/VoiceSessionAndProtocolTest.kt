package com.example

import com.example.p2p.VoiceSessionHelper
import com.example.p2p.VoiceWavUtils
import com.example.p2p.model.DemoVoiceBank
import com.example.p2p.model.VoiceQuestion
import com.example.p2p.model.VoiceSessionPhase
import com.example.p2p.protocol.DecodeResult
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.protocol.SessionSequenceGuard
import com.example.p2p.protocol.VoiceSequenceCheckResult
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSessionAndProtocolTest {

  @Test
  fun `encode and decode all five voice protocol messages`() {
    val q = DemoVoiceBank.presets.first()
    val show =
      ProtocolMessage.ShowVoicePrompt(
        sessionId = "sess-v1",
        messageId = "msg-v1",
        seq = 10L,
        question = q
      )
    val parsedShow =
      (ProtocolCodec.decode(ProtocolCodec.encode(show)) as DecodeResult.Success).message
        as ProtocolMessage.ShowVoicePrompt
    assertEquals(q.questionId, parsedShow.question.questionId)
    assertEquals(q.digits, parsedShow.question.digits)
    assertEquals(q.points, parsedShow.question.points)
    assertEquals(q.digitIntervalMs, parsedShow.question.digitIntervalMs)

    val status =
      ProtocolMessage.VoiceStatusUpdate(
        sessionId = "sess-v1",
        messageId = "msg-v2",
        seq = 10L,
        questionId = q.questionId,
        recordingId = "rec-abc",
        voicePhase = VoiceSessionPhase.RECORDING,
        currentDigitIndex = 3,
        durationMs = 1850L,
        micLevel = 0.65f,
        message = "展示端正在录音"
      )
    val parsedStatus =
      (ProtocolCodec.decode(ProtocolCodec.encode(status)) as DecodeResult.Success).message
        as ProtocolMessage.VoiceStatusUpdate
    assertEquals(VoiceSessionPhase.RECORDING, parsedStatus.voicePhase)
    assertEquals("rec-abc", parsedStatus.recordingId)
    assertEquals(1850L, parsedStatus.durationMs)
    assertEquals(0.65f, parsedStatus.micLevel, 0.001f)

    val grade =
      ProtocolMessage.VoiceStopAndGrade(
        sessionId = "sess-v1",
        messageId = "msg-v3",
        seq = 10L,
        questionId = q.questionId,
        recordingId = "rec-abc",
        isCorrect = true,
        scoreAwarded = 2
      )
    val parsedGrade =
      (ProtocolCodec.decode(ProtocolCodec.encode(grade)) as DecodeResult.Success).message
        as ProtocolMessage.VoiceStopAndGrade
    assertTrue(parsedGrade.isCorrect)
    assertEquals(2, parsedGrade.scoreAwarded)

    val pcmSample = ByteArray(128) { idx -> (idx * 3).toByte() }
    val b64 = VoiceWavUtils.encodeBase64(pcmSample)
    val chunk =
      ProtocolMessage.VoiceAudioChunk(
        sessionId = "sess-v1",
        messageId = "msg-v4",
        seq = 10L,
        questionId = q.questionId,
        recordingId = "rec-abc",
        chunkIndex = 0,
        sampleRate = 16000,
        audioDataBase64 = b64,
        isLast = true,
        durationMs = 2400L,
        micLevel = 0.25f
      )
    val parsedChunk =
      (ProtocolCodec.decode(ProtocolCodec.encode(chunk)) as DecodeResult.Success).message
        as ProtocolMessage.VoiceAudioChunk
    assertEquals(0, parsedChunk.chunkIndex)
    assertEquals(16000, parsedChunk.sampleRate)
    assertTrue(parsedChunk.isLast)
    assertArrayEquals(pcmSample, VoiceWavUtils.decodeBase64(parsedChunk.audioDataBase64))

    val ack =
      ProtocolMessage.VoiceRecordingAck(
        sessionId = "sess-v1",
        messageId = "msg-v5",
        seq = 10L,
        questionId = q.questionId,
        recordingId = "rec-abc",
        savedFilePath = "/data/user/0/com.example/files/dualpad_recordings/voice.wav"
      )
    val parsedAck =
      (ProtocolCodec.decode(ProtocolCodec.encode(ack)) as DecodeResult.Success).message
        as ProtocolMessage.VoiceRecordingAck
    assertEquals("rec-abc", parsedAck.recordingId)
    assertEquals("/data/user/0/com.example/files/dualpad_recordings/voice.wav", parsedAck.savedFilePath)
    assertEquals(ProtocolMessage.STATUS_SAVED, parsedAck.status)
  }

  @Test
  fun `reject malformed voice protocol frames`() {
    val badDigits =
      """{"v":1,"type":"SHOW_VOICE_PROMPT","sessionId":"s1","messageId":"m1","seq":1,"payload":{"questionId":"V1","title":"T","prompt":"P","digits":["5"]}}"""
    val res1 = ProtocolCodec.decode(badDigits)
    assertTrue(res1 is DecodeResult.Failure)
    assertEquals("INVALID_VOICE_DIGITS", (res1 as DecodeResult.Failure).code)

    val badPhase =
      """{"v":1,"type":"VOICE_STATUS_UPDATE","sessionId":"s1","messageId":"m2","seq":1,"payload":{"questionId":"V1","voicePhase":"UNKNOWN_PHASE"}}"""
    val res2 = ProtocolCodec.decode(badPhase)
    assertTrue(res2 is DecodeResult.Failure)
    assertEquals("INVALID_VOICE_PHASE", (res2 as DecodeResult.Failure).code)

    val missingGrade =
      """{"v":1,"type":"VOICE_STOP_AND_GRADE","sessionId":"s1","messageId":"m3","seq":1,"payload":{"questionId":"V1"}}"""
    val res3 = ProtocolCodec.decode(missingGrade)
    assertTrue(res3 is DecodeResult.Failure)
    assertEquals("MISSING_GRADE", (res3 as DecodeResult.Failure).code)

    val badChunkIndex =
      """{"v":1,"type":"VOICE_AUDIO_CHUNK","sessionId":"s1","messageId":"m4","seq":1,"payload":{"questionId":"V1","recordingId":"r1","chunkIndex":-1}}"""
    val res4 = ProtocolCodec.decode(badChunkIndex)
    assertTrue(res4 is DecodeResult.Failure)
    assertEquals("INVALID_CHUNK_INDEX", (res4 as DecodeResult.Failure).code)
  }

  @Test
  fun `wav utils base64 rms and riff header`() {
    val samples = ByteArray(257) { ((it * 17) - 90).toByte() }
    val encoded = VoiceWavUtils.encodeBase64(samples)
    val decoded = VoiceWavUtils.decodeBase64(encoded)
    assertArrayEquals(samples, decoded)

    // 16-bit PCM silence vs loud square wave
    val silence = ByteArray(64)
    assertEquals(0f, VoiceWavUtils.computePcm16RmsNormalized(silence), 0.0001f)
    val loud = ByteArray(64) { idx -> if (idx % 2 == 0) 0x00 else 0x40 }
    assertTrue(VoiceWavUtils.computePcm16RmsNormalized(loud) > 0.5f)

    // 16000Hz * 2 bytes/sample = 32000 bytes/sec => 16000 bytes = 500ms
    assertEquals(500L, VoiceWavUtils.pcmDurationMs(16_000, 16_000))

    val wav = VoiceWavUtils.buildWavBytes(pcmBytes = samples, sampleRate = 16000)
    assertEquals(44 + samples.size, wav.size)
    assertEquals("RIFF", String(wav.copyOfRange(0, 4), Charsets.US_ASCII))
    assertEquals("WAVE", String(wav.copyOfRange(8, 12), Charsets.US_ASCII))
    assertEquals("fmt ", String(wav.copyOfRange(12, 16), Charsets.US_ASCII))
    assertEquals("data", String(wav.copyOfRange(36, 40), Charsets.US_ASCII))
  }

  @Test
  fun `sequence guard enforces monotonic voice ordering and deduplicates messageId`() {
    val guard = SessionSequenceGuard()
    guard.bindSession("sess-vg")
    val q = DemoVoiceBank.presets.first()

    val m1 = ProtocolMessage.ShowVoicePrompt(sessionId = "sess-vg", messageId = "v-m1", seq = 1L, question = q)
    assertTrue(guard.evaluateVoice(m1) is VoiceSequenceCheckResult.AcceptNew)
    assertTrue(guard.evaluateVoice(m1) is VoiceSequenceCheckResult.DuplicateAck)

    val stale = ProtocolMessage.ShowVoicePrompt(sessionId = "sess-vg", messageId = "v-m0", seq = 0L, question = q)
    val staleRes = guard.evaluateVoice(stale)
    assertTrue(staleRes is VoiceSequenceCheckResult.Reject)
    assertEquals("STALE_SEQUENCE", (staleRes as VoiceSequenceCheckResult.Reject).code)

    val conflicting =
      ProtocolMessage.ShowVoicePrompt(
        sessionId = "sess-vg",
        messageId = "v-mc",
        seq = 1L,
        question = q.copy(questionId = "V_OTHER")
      )
    val conflictRes = guard.evaluateVoice(conflicting)
    assertTrue(conflictRes is VoiceSequenceCheckResult.Reject)
    assertEquals("STALE_SEQUENCE", (conflictRes as VoiceSequenceCheckResult.Reject).code)

    val m2 = ProtocolMessage.ShowVoicePrompt(sessionId = "sess-vg", messageId = "v-m2", seq = 2L, question = q)
    assertTrue(guard.evaluateVoice(m2) is VoiceSequenceCheckResult.AcceptNew)
  }

  @Test
  fun `end to end voice broadcast auto record and controller manual grading`() = runBlocking {
    val ctrlScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val dispScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    try {
      val ctrlHelper = VoiceSessionHelper(ctrlScope, appContext = null)
      val dispHelper = VoiceSessionHelper(dispScope, appContext = null)
      val dispGuard = SessionSequenceGuard().apply { bindSession("sess-e2e") }
      val seqGen = AtomicLong(0L)

      lateinit var ctrlToDisp: suspend (String) -> Boolean
      lateinit var dispToCtrl: suspend (String) -> Boolean

      ctrlToDisp = { line ->
        when (val dec = ProtocolCodec.decode(line)) {
          is DecodeResult.Success -> {
            when (val msg = dec.message) {
              is ProtocolMessage.ShowVoicePrompt ->
                dispHelper.handleShowVoicePrompt(
                  msg = msg,
                  sequenceGuard = dispGuard,
                  isConnected = { true },
                  sendProtocolError = { _, _ -> },
                  sendLine = dispToCtrl,
                  onAccepted = {},
                  onLog = { _, _ -> }
                )
              is ProtocolMessage.VoiceStopAndGrade ->
                dispHelper.handleStopAndGrade(
                  msg = msg,
                  sequenceGuard = dispGuard,
                  sendProtocolError = { _, _ -> },
                  sendLine = dispToCtrl,
                  onLog = { _, _ -> }
                )
              is ProtocolMessage.VoiceRecordingAck ->
                dispHelper.handleVoiceRecordingAck(msg = msg, onLog = { _, _ -> })
              else -> Unit
            }
            true
          }
          is DecodeResult.Failure -> false
        }
      }

      dispToCtrl = { line ->
        when (val dec = ProtocolCodec.decode(line)) {
          is DecodeResult.Success -> {
            when (val msg = dec.message) {
              is ProtocolMessage.VoiceStatusUpdate ->
                ctrlHelper.handleVoiceStatusUpdate(
                  msg = msg,
                  activeControllerSessionId = "sess-e2e",
                  onLog = { _, _ -> }
                )
              is ProtocolMessage.VoiceAudioChunk ->
                ctrlHelper.handleVoiceAudioChunk(
                  msg = msg,
                  activeControllerSessionId = "sess-e2e",
                  sendLine = ctrlToDisp,
                  onLog = { _, _ -> }
                )
              else -> Unit
            }
            true
          }
          is DecodeResult.Failure -> false
        }
      }

      val question =
        VoiceQuestion(
          questionId = "VT",
          title = "测试语音数字题",
          prompt = "听数字复述",
          digits = listOf("4", "9", "2"),
          points = 3,
          digitIntervalMs = 200L,
          speechRate = 1.0f
        )

      ctrlHelper.sendShowVoicePrompt(
        question = question,
        nextSeq = { seqGen.incrementAndGet() },
        sessionId = "sess-e2e",
        ackTimeoutMs = 3_000L,
        isConnected = { true },
        sendLine = ctrlToDisp,
        onLog = { _, _ -> }
      )

      // Wait until Display finishes speaking 3 digits and automatically enters RECORDING
      var deadline = System.currentTimeMillis() + 5_000L
      while (System.currentTimeMillis() < deadline &&
        (ctrlHelper.voiceTelemetry.value.phase != VoiceSessionPhase.RECORDING ||
          dispHelper.displayVoiceState.value.phase != VoiceSessionPhase.RECORDING)
      ) {
        delay(25L)
      }

      assertEquals(VoiceSessionPhase.RECORDING, dispHelper.displayVoiceState.value.phase)
      assertEquals(VoiceSessionPhase.RECORDING, ctrlHelper.voiceTelemetry.value.phase)
      val recId = dispHelper.displayVoiceState.value.recordingId!!

      // Simulate Display streaming a PCM chunk while recording
      val pcmChunk = ByteArray(1024) { idx -> (idx % 64).toByte() }
      val chunkLine =
        ProtocolCodec.encodeLine(
          ProtocolMessage.VoiceAudioChunk(
            sessionId = "sess-e2e",
            messageId = "chunk-0",
            seq = 1L,
            questionId = question.questionId,
            recordingId = recId,
            chunkIndex = 0,
            sampleRate = 16000,
            audioDataBase64 = VoiceWavUtils.encodeBase64(pcmChunk),
            isLast = false,
            durationMs = 320L,
            micLevel = 0.42f
          )
        )
      dispToCtrl(chunkLine)
      delay(40L)
      assertEquals(1024, ctrlHelper.voiceTelemetry.value.receivedAudioBytes)

      // Controller manually grades Correct & simultaneously stops Display recording
      ctrlHelper.gradeAndStopRecording(
        isCorrect = true,
        sessionId = "sess-e2e",
        isConnected = { true },
        sendLine = ctrlToDisp,
        onLog = { _, _ -> }
      )

      deadline = System.currentTimeMillis() + 3_000L
      while (System.currentTimeMillis() < deadline &&
        (ctrlHelper.voiceTelemetry.value.phase != VoiceSessionPhase.GRADED ||
          !dispHelper.displayVoiceState.value.acknowledgedByController)
      ) {
        delay(25L)
      }

      val cTel = ctrlHelper.voiceTelemetry.value
      val dState = dispHelper.displayVoiceState.value
      assertEquals(VoiceSessionPhase.GRADED, cTel.phase)
      assertEquals(VoiceSessionPhase.GRADED, dState.phase)
      assertTrue(dState.acknowledgedByController)
      assertEquals(3, cTel.totalScore)
      assertEquals(3, cTel.maxTotalScore)
      assertEquals(1, cTel.records.size)
      assertEquals(1024, cTel.records.first().audioBytes)
      assertTrue(cTel.records.first().audioReceivedComplete)
      assertTrue(cTel.records.first().isCorrect)

      // Second question graded Wrong -> totalScore stays 3, maxTotalScore becomes 6
      ctrlHelper.sendShowVoicePrompt(
        question = question.copy(questionId = "VT2"),
        nextSeq = { seqGen.incrementAndGet() },
        sessionId = "sess-e2e",
        ackTimeoutMs = 3_000L,
        isConnected = { true },
        sendLine = ctrlToDisp,
        onLog = { _, _ -> }
      )
      deadline = System.currentTimeMillis() + 5_000L
      while (System.currentTimeMillis() < deadline &&
        ctrlHelper.voiceTelemetry.value.phase != VoiceSessionPhase.RECORDING
      ) {
        delay(25L)
      }
      assertEquals(VoiceSessionPhase.RECORDING, ctrlHelper.voiceTelemetry.value.phase)

      ctrlHelper.gradeAndStopRecording(
        isCorrect = false,
        sessionId = "sess-e2e",
        isConnected = { true },
        sendLine = ctrlToDisp,
        onLog = { _, _ -> }
      )
      deadline = System.currentTimeMillis() + 3_000L
      while (System.currentTimeMillis() < deadline &&
        ctrlHelper.voiceTelemetry.value.phase != VoiceSessionPhase.GRADED
      ) {
        delay(25L)
      }
      assertEquals(VoiceSessionPhase.GRADED, ctrlHelper.voiceTelemetry.value.phase)
      assertEquals(3, ctrlHelper.voiceTelemetry.value.totalScore)
      assertEquals(6, ctrlHelper.voiceTelemetry.value.maxTotalScore)
      assertEquals(2, ctrlHelper.voiceTelemetry.value.records.size)
      assertFalse(ctrlHelper.voiceTelemetry.value.records.first().isCorrect)
      assertEquals(0, ctrlHelper.voiceTelemetry.value.records.first().scoreAwarded)

      ctrlHelper.dispose()
      dispHelper.dispose()
    } finally {
      ctrlScope.cancel()
      dispScope.cancel()
    }
  }
}
