package com.example.p2p

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hardware/SDK audio engine for the Voice Digit Recall question type:
 * - Display side: TextToSpeech digit-by-digit broadcaster (with ToneGenerator fallback)
 *   and AudioRecord 16kHz 16-bit PCM mono live capturer.
 * - Controller side: MediaPlayer playback of received WAV recordings (Controller only).
 */
class VoiceAudioEngine(
  private val context: Context?,
  private val scope: CoroutineScope
) {
  companion object {
    const val PREFERRED_SAMPLE_RATE = 16_000
    const val FALLBACK_SAMPLE_RATE = 8_000
    const val CHUNK_PCM_BYTES = 6_144 // 6 KiB raw PCM (~8 KiB Base64), comfortably within 16 KiB frame cap
    const val MAX_RECORDING_BYTES = 1_920_000 // ~60s at 16kHz 16-bit mono
  }

  private val speakToken = AtomicInteger(0)
  private val isRecordingFlag = AtomicBoolean(false)

  @Volatile private var tts: TextToSpeech? = null
  @Volatile private var ttsReady = false
  @Volatile private var ttsInitFailed = false
  @Volatile private var speakFallbackJob: Job? = null

  @Volatile private var recordJob: Job? = null
  @Volatile private var activeAudioRecord: AudioRecord? = null
  private val pendingRecordBuffer = ByteArrayOutputStream()
  @Volatile private var activeSampleRate = PREFERRED_SAMPLE_RATE
  @Volatile private var recordStartMonoNanos = 0L

  @Volatile private var mediaPlayer: MediaPlayer? = null
  @Volatile private var playbackProgressJob: Job? = null

  fun hasRecordPermission(): Boolean {
    val ctx = context ?: return false
    return ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED
  }

  // ---- Display Side: TTS Digit Broadcast ----

  fun speakDigits(
    digits: List<String>,
    intervalMs: Long,
    speechRate: Float,
    onDigitStart: (Int) -> Unit,
    onComplete: () -> Unit,
    onLogError: (String) -> Unit
  ) {
    if (digits.isEmpty()) {
      onComplete()
      return
    }
    val gen = speakToken.incrementAndGet()
    speakFallbackJob?.cancel()

    val ctx = context
    if (ctx == null) {
      runFallbackToneSchedule(gen, digits, intervalMs, onDigitStart, onComplete)
      return
    }

    scope.launch(Dispatchers.Main) {
      if (speakToken.get() != gen) return@launch
      if (ttsInitFailed) {
        onLogError("TTS engine unavailable; using audio cue fallback for digit timing")
        runFallbackToneSchedule(gen, digits, intervalMs, onDigitStart, onComplete)
        return@launch
      }

      if (tts == null) {
        var initCallbackInvoked = false
        tts =
          TextToSpeech(ctx.applicationContext) { status ->
            initCallbackInvoked = true
            if (status == TextToSpeech.SUCCESS) {
              ttsReady = true
              tts?.let { engine ->
                val zhRes = engine.setLanguage(Locale.SIMPLIFIED_CHINESE)
                if (zhRes == TextToSpeech.LANG_MISSING_DATA || zhRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                  engine.setLanguage(Locale.getDefault())
                }
              }
              if (speakToken.get() == gen) {
                enqueueDigitsOnTts(gen, digits, intervalMs, speechRate, onDigitStart, onComplete, onLogError)
              }
            } else {
              ttsInitFailed = true
              onLogError("TextToSpeech init failed (status=$status); falling back to tone cues")
              if (speakToken.get() == gen) {
                runFallbackToneSchedule(gen, digits, intervalMs, onDigitStart, onComplete)
              }
            }
          }
        // Watchdog if OEM TTS service never triggers onInit within 2.5s
        speakFallbackJob =
          scope.launch {
            delay(2_500L)
            if (!initCallbackInvoked && !ttsReady && speakToken.get() == gen) {
              onLogError("TextToSpeech init timeout; falling back to tone cues")
              runFallbackToneSchedule(gen, digits, intervalMs, onDigitStart, onComplete)
            }
          }
      } else if (ttsReady) {
        enqueueDigitsOnTts(gen, digits, intervalMs, speechRate, onDigitStart, onComplete, onLogError)
      } else {
        // TTS still initializing: wait up to 2.5s then fallback
        speakFallbackJob =
          scope.launch {
            var waited = 0L
            while (!ttsReady && !ttsInitFailed && waited < 2_500L && speakToken.get() == gen) {
              delay(100L)
              waited += 100L
            }
            if (speakToken.get() != gen) return@launch
            if (ttsReady) {
              withContext(Dispatchers.Main) {
                if (speakToken.get() == gen) {
                  enqueueDigitsOnTts(gen, digits, intervalMs, speechRate, onDigitStart, onComplete, onLogError)
                }
              }
            } else {
              runFallbackToneSchedule(gen, digits, intervalMs, onDigitStart, onComplete)
            }
          }
      }
    }
  }

  private fun enqueueDigitsOnTts(
    gen: Int,
    digits: List<String>,
    intervalMs: Long,
    speechRate: Float,
    onDigitStart: (Int) -> Unit,
    onComplete: () -> Unit,
    onLogError: (String) -> Unit
  ) {
    val engine = tts
    if (engine == null || speakToken.get() != gen) return

    val completedOnce = AtomicBoolean(false)
    fun finish() {
      if (speakToken.get() == gen && completedOnce.compareAndSet(false, true)) {
        speakFallbackJob?.cancel()
        onComplete()
      }
    }

    engine.setSpeechRate(speechRate)
    engine.setOnUtteranceProgressListener(
      object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
          if (speakToken.get() != gen || utteranceId == null) return
          val prefix = "d_${gen}_"
          if (utteranceId.startsWith(prefix)) {
            val idx = utteranceId.removePrefix(prefix).toIntOrNull()
            if (idx != null) onDigitStart(idx)
          }
        }

        override fun onDone(utteranceId: String?) {
          if (speakToken.get() != gen) return
          if (utteranceId == "d_${gen}_${digits.lastIndex}") {
            finish()
          }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
          if (speakToken.get() != gen) return
          onLogError("TTS utterance error on $utteranceId")
          if (utteranceId == "d_${gen}_${digits.lastIndex}") {
            finish()
          }
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
          if (speakToken.get() != gen) return
          onLogError("TTS utterance error code=$errorCode on $utteranceId")
          if (utteranceId == "d_${gen}_${digits.lastIndex}") {
            finish()
          }
        }
      }
    )

    var allQueued = true
    digits.forEachIndexed { idx, digit ->
      val queueMode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
      if (idx > 0) {
        engine.playSilentUtterance(intervalMs, TextToSpeech.QUEUE_ADD, "s_${gen}_$idx")
      }
      val res = engine.speak(digit, queueMode, null, "d_${gen}_$idx")
      if (res != TextToSpeech.SUCCESS) {
        allQueued = false
      }
    }

    if (!allQueued) {
      onLogError("TTS speak() returned error; using fallback timer")
      runFallbackToneSchedule(gen, digits, intervalMs, onDigitStart, onComplete)
      return
    }

    // Safety watchdog in case an OEM TTS engine silently drops final onDone
    val maxWaitMs = (digits.size * (950L + intervalMs) + 3_000L).coerceAtLeast(5_000L)
    speakFallbackJob?.cancel()
    speakFallbackJob =
      scope.launch {
        delay(maxWaitMs)
        finish()
      }
  }

  private fun runFallbackToneSchedule(
    gen: Int,
    digits: List<String>,
    intervalMs: Long,
    onDigitStart: (Int) -> Unit,
    onComplete: () -> Unit
  ) {
    speakFallbackJob?.cancel()
    speakFallbackJob =
      scope.launch(Dispatchers.Default) {
        val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 80) }.getOrNull()
        try {
          digits.forEachIndexed { idx, _ ->
            if (speakToken.get() != gen) return@launch
            onDigitStart(idx)
            runCatching { tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 180) }
            delay(320L + intervalMs)
          }
          if (speakToken.get() == gen) {
            onComplete()
          }
        } finally {
          runCatching { tone?.release() }
        }
      }
  }

  fun stopSpeaking() {
    speakToken.incrementAndGet()
    speakFallbackJob?.cancel()
    speakFallbackJob = null
    runCatching { tts?.stop() }
  }

  // ---- Display Side: AudioRecord PCM Capture ----

  @SuppressLint("MissingPermission")
  fun startRecording(
    onChunk: (pcmBytes: ByteArray, sampleRate: Int, elapsedMs: Long, micLevel: Float) -> Unit,
    onError: (String) -> Unit
  ): Boolean {
    if (!hasRecordPermission()) {
      onError("缺少麦克风录音权限 (RECORD_AUDIO)")
      return false
    }
    stopRecordingInternal(flushRemainder = null)

    var selectedRate = PREFERRED_SAMPLE_RATE
    var minBuf =
      AudioRecord.getMinBufferSize(
        PREFERRED_SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT
      )
    if (minBuf <= 0) {
      selectedRate = FALLBACK_SAMPLE_RATE
      minBuf =
        AudioRecord.getMinBufferSize(
          FALLBACK_SAMPLE_RATE,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT
        )
    }
    if (minBuf <= 0) {
      onError("当前设备不支持 PCM 16-bit 录音采样")
      return false
    }

    val recorder =
      runCatching {
        AudioRecord(
          MediaRecorder.AudioSource.MIC,
          selectedRate,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
          maxOf(minBuf * 2, CHUNK_PCM_BYTES * 2)
        )
      }.getOrNull()

    if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
      runCatching { recorder?.release() }
      onError("AudioRecord 初始化失败，请检查麦克风是否被占用")
      return false
    }

    activeAudioRecord = recorder
    activeSampleRate = selectedRate
    recordStartMonoNanos = System.nanoTime()
    synchronized(pendingRecordBuffer) { pendingRecordBuffer.reset() }
    isRecordingFlag.set(true)

    val started =
      runCatching {
        recorder.startRecording()
        true
      }.getOrDefault(false)

    if (!started) {
      isRecordingFlag.set(false)
      runCatching { recorder.release() }
      activeAudioRecord = null
      onError("启动麦克风录音失败")
      return false
    }

    recordJob =
      scope.launch(Dispatchers.IO) {
        val readBuf = ByteArray(2048)
        var totalCaptured = 0
        try {
          while (isRecordingFlag.get()) {
            val readCount = recorder.read(readBuf, 0, readBuf.size)
            if (readCount > 0) {
              totalCaptured += readCount
              val elapsedMs = ((System.nanoTime() - recordStartMonoNanos) / 1_000_000L).coerceAtLeast(0L)
              val chunkToEmit: ByteArray? =
                synchronized(pendingRecordBuffer) {
                  pendingRecordBuffer.write(readBuf, 0, readCount)
                  if (pendingRecordBuffer.size() >= CHUNK_PCM_BYTES) {
                    val bytes = pendingRecordBuffer.toByteArray()
                    pendingRecordBuffer.reset()
                    bytes
                  } else {
                    null
                  }
                }
              if (chunkToEmit != null) {
                val rms = VoiceWavUtils.computePcm16RmsNormalized(chunkToEmit)
                onChunk(chunkToEmit, selectedRate, elapsedMs, rms)
              }
              if (totalCaptured >= MAX_RECORDING_BYTES) {
                isRecordingFlag.set(false)
                break
              }
            } else if (readCount < 0) {
              break
            }
          }
        } catch (_: Throwable) {
          // Recorder stopped concurrently
        }
      }
    return true
  }

  suspend fun stopRecordingAndCollectRemainder(): Triple<ByteArray, Int, Long> {
    return withContext(Dispatchers.IO) {
      var remainder = ByteArray(0)
      val rate = activeSampleRate
      val elapsed =
        if (recordStartMonoNanos > 0L) {
          ((System.nanoTime() - recordStartMonoNanos) / 1_000_000L).coerceAtLeast(0L)
        } else {
          0L
        }
      stopRecordingInternal { bytes -> remainder = bytes }
      Triple(remainder, rate, elapsed)
    }
  }

  private fun stopRecordingInternal(flushRemainder: ((ByteArray) -> Unit)?) {
    isRecordingFlag.set(false)
    val recorder = activeAudioRecord
    activeAudioRecord = null
    runCatching {
      if (recorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
        recorder.stop()
      }
    }
    runCatching { recorder?.release() }
    recordJob?.cancel()
    recordJob = null
    if (flushRemainder != null) {
      val rem =
        synchronized(pendingRecordBuffer) {
          val bytes = pendingRecordBuffer.toByteArray()
          pendingRecordBuffer.reset()
          bytes
        }
      flushRemainder(rem)
    } else {
      synchronized(pendingRecordBuffer) { pendingRecordBuffer.reset() }
    }
  }

  // ---- Controller Side ONLY: WAV Playback ----

  fun playWavFile(
    filePath: String,
    onDurationReady: (Long) -> Unit,
    onProgress: (Long) -> Unit,
    onCompleted: () -> Unit,
    onError: (String) -> Unit
  ) {
    stopPlayback()
    scope.launch(Dispatchers.Main) {
      val player = MediaPlayer()
      mediaPlayer = player
      try {
        player.setDataSource(filePath)
        player.setOnCompletionListener {
          playbackProgressJob?.cancel()
          playbackProgressJob = null
          runCatching { player.release() }
          if (mediaPlayer === player) mediaPlayer = null
          onCompleted()
        }
        player.setOnErrorListener { _, what, extra ->
          playbackProgressJob?.cancel()
          playbackProgressJob = null
          runCatching { player.release() }
          if (mediaPlayer === player) mediaPlayer = null
          onError("播放音频失败 (what=$what extra=$extra)")
          true
        }
        player.prepare()
        val durationMs = player.duration.toLong().coerceAtLeast(0L)
        onDurationReady(durationMs)
        player.start()

        playbackProgressJob =
          scope.launch {
            while (mediaPlayer === player) {
              val pos = runCatching { if (player.isPlaying) player.currentPosition.toLong() else -1L }.getOrDefault(-1L)
              if (pos >= 0L) {
                onProgress(pos)
              }
              delay(120L)
            }
          }
      } catch (e: Exception) {
        runCatching { player.release() }
        if (mediaPlayer === player) mediaPlayer = null
        onError("无法播放录音文件：${e.message ?: "unknown"}")
      }
    }
  }

  fun stopPlayback() {
    playbackProgressJob?.cancel()
    playbackProgressJob = null
    val p = mediaPlayer
    mediaPlayer = null
    if (p != null) {
      runCatching {
        if (p.isPlaying) p.stop()
      }
      runCatching { p.release() }
    }
  }

  fun release() {
    stopSpeaking()
    stopRecordingInternal(flushRemainder = null)
    stopPlayback()
    runCatching { tts?.shutdown() }
    tts = null
    ttsReady = false
  }
}
