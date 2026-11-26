package com.example.p2p.transport

import com.example.p2p.protocol.ProtocolConstants
import java.io.ByteArrayOutputStream

/**
 * Byte-stream line framer for newline-delimited UTF-8 JSON messages.
 * Handles partial reads, sticky packets (multiple lines in a single read),
 * and rejects frames exceeding [maxFrameBytes] without unbounded allocation.
 */
class LineFrameReader(
  private val maxFrameBytes: Int = ProtocolConstants.MAX_FRAME_BYTES
) {
  private val buffer = ByteArrayOutputStream(512)
  private var discardingOversized = false

  sealed interface FrameEvent {
    data class Line(val text: String) : FrameEvent
    data class OversizedError(val discardedBytes: Int) : FrameEvent
  }

  fun feed(bytes: ByteArray, length: Int = bytes.size): List<FrameEvent> {
    if (length <= 0) return emptyList()
    val events = mutableListOf<FrameEvent>()
    for (i in 0 until length) {
      val b = bytes[i]
      if (b == '\n'.code.toByte()) {
        if (discardingOversized) {
          events += FrameEvent.OversizedError(buffer.size())
          buffer.reset()
          discardingOversized = false
        } else {
          val rawBytes = buffer.toByteArray()
          buffer.reset()
          val line = decodeUtf8TrimCr(rawBytes)
          if (line.isNotEmpty()) {
            events += FrameEvent.Line(line)
          }
        }
      } else {
        if (discardingOversized) {
          // Wait until next newline boundary to resynchronize
          continue
        }
        if (buffer.size() >= maxFrameBytes) {
          discardingOversized = true
        } else {
          buffer.write(b.toInt())
        }
      }
    }
    return events
  }

  fun reset() {
    buffer.reset()
    discardingOversized = false
  }

  private fun decodeUtf8TrimCr(raw: ByteArray): String {
    val end = if (raw.isNotEmpty() && raw[raw.lastIndex] == '\r'.code.toByte()) {
      raw.size - 1
    } else {
      raw.size
    }
    if (end <= 0) return ""
    return String(raw, 0, end, Charsets.UTF_8)
  }
}
