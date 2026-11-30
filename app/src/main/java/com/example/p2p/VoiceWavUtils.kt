package com.example.p2p

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.sqrt

object VoiceWavUtils {
  private const val BASE64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

  fun encodeBase64(data: ByteArray): String {
    if (data.isEmpty()) return ""
    val out = StringBuilder(((data.size + 2) / 3) * 4)
    var i = 0
    while (i < data.size) {
      val b0 = data[i].toInt() and 0xFF
      val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else -1
      val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else -1

      out.append(BASE64_CHARS[b0 ushr 2])
      if (b1 >= 0) {
        out.append(BASE64_CHARS[((b0 and 0x03) shl 4) or (b1 ushr 4)])
        if (b2 >= 0) {
          out.append(BASE64_CHARS[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
          out.append(BASE64_CHARS[b2 and 0x3F])
        } else {
          out.append(BASE64_CHARS[(b1 and 0x0F) shl 2])
          out.append('=')
        }
      } else {
        out.append(BASE64_CHARS[(b0 and 0x03) shl 4])
        out.append("==")
      }
      i += 3
    }
    return out.toString()
  }

  fun decodeBase64(text: String): ByteArray {
    if (text.isEmpty()) return ByteArray(0)
    val out = ByteArrayOutputStream((text.length * 3) / 4)
    var buffer = 0
    var bitsLeft = 0
    for (ch in text) {
      if (ch == '=' || ch.isWhitespace()) continue
      val idx = BASE64_CHARS.indexOf(ch)
      if (idx < 0) continue
      buffer = (buffer shl 6) or idx
      bitsLeft += 6
      if (bitsLeft >= 8) {
        bitsLeft -= 8
        out.write((buffer ushr bitsLeft) and 0xFF)
      }
    }
    return out.toByteArray()
  }

  fun computePcm16RmsNormalized(pcmBytes: ByteArray, length: Int = pcmBytes.size): Float {
    val usable = length.coerceAtMost(pcmBytes.size) - (length.coerceAtMost(pcmBytes.size) % 2)
    if (usable <= 0) return 0f
    var sumSquares = 0.0
    var sampleCount = 0
    var i = 0
    while (i + 1 < usable) {
      val lo = pcmBytes[i].toInt() and 0xFF
      val hi = pcmBytes[i + 1].toInt()
      val sample = ((hi shl 8) or lo).toShort().toDouble()
      val norm = sample / 32768.0
      sumSquares += norm * norm
      sampleCount++
      i += 2
    }
    if (sampleCount == 0) return 0f
    val rms = sqrt(sumSquares / sampleCount).toFloat()
    return (rms * 3.8f).coerceIn(0f, 1f)
  }

  fun pcmDurationMs(byteCount: Int, sampleRate: Int, channels: Int = 1, bitsPerSample: Int = 16): Long {
    val bytesPerSec = sampleRate.coerceAtLeast(8000) * channels * (bitsPerSample / 8)
    if (bytesPerSec <= 0) return 0L
    return (byteCount.toLong() * 1000L) / bytesPerSec
  }

  fun buildWavBytes(
    pcmBytes: ByteArray,
    sampleRate: Int = 16000,
    channels: Int = 1,
    bitsPerSample: Int = 16
  ): ByteArray {
    val byteRate = sampleRate * channels * bitsPerSample / 8
    val blockAlign = channels * bitsPerSample / 8
    val dataSize = pcmBytes.size
    val totalDataLen = 36 + dataSize

    val out = ByteArrayOutputStream(44 + dataSize)
    fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
    fun writeIntLE(v: Int) {
      out.write(v and 0xFF)
      out.write((v ushr 8) and 0xFF)
      out.write((v ushr 16) and 0xFF)
      out.write((v ushr 24) and 0xFF)
    }
    fun writeShortLE(v: Int) {
      out.write(v and 0xFF)
      out.write((v ushr 8) and 0xFF)
    }

    writeAscii("RIFF")
    writeIntLE(totalDataLen)
    writeAscii("WAVE")
    writeAscii("fmt ")
    writeIntLE(16) // PCM subchunk size
    writeShortLE(1) // AudioFormat = 1 (PCM)
    writeShortLE(channels)
    writeIntLE(sampleRate)
    writeIntLE(byteRate)
    writeShortLE(blockAlign)
    writeShortLE(bitsPerSample)
    writeAscii("data")
    writeIntLE(dataSize)
    out.write(pcmBytes)
    return out.toByteArray()
  }

  fun savePcmAsWav(
    context: Context?,
    seq: Long,
    questionId: String,
    recordingId: String,
    pcmBytes: ByteArray,
    sampleRate: Int,
    savedAtMs: Long
  ): String? {
    if (context == null) return null
    return runCatching {
      val dir = File(context.filesDir, "dualpad_recordings").apply { mkdirs() }
      val safeQId = questionId.replace(Regex("[^A-Za-z0-9_-]"), "_")
      val safeRec = recordingId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(16)
      val file = File(dir, "voice_${safeQId}_seq${seq}_${safeRec}_$savedAtMs.wav")
      val wavBytes = buildWavBytes(pcmBytes = pcmBytes, sampleRate = sampleRate)
      FileOutputStream(file).use { fos ->
        fos.write(wavBytes)
        fos.flush()
      }
      file.absolutePath
    }.getOrNull()
  }
}
