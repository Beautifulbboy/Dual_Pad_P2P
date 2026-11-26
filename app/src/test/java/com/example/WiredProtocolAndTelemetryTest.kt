package com.example

import com.example.p2p.model.ControllerTelemetry
import com.example.p2p.model.ImageId
import com.example.p2p.model.TransportMode
import com.example.p2p.protocol.DecodeResult
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolConstants
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.transport.LineFrameReader
import com.example.p2p.wired.UnifiedTransportState
import com.example.p2p.wired.aoa.AoaConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WiredProtocolAndTelemetryTest {

  @Test
  fun `decode supports ackFor fallback alias in ACK`() {
    val raw =
      """{"v":1,"type":"ACK","sessionId":"demo-01","ackFor":"demo-01-12","seq":12,"payload":{"imageId":"B","status":"displayed"}}"""
    val res = ProtocolCodec.decode(raw)
    assertTrue(res is DecodeResult.Success)
    val ack = (res as DecodeResult.Success).message as ProtocolMessage.Ack
    assertEquals("demo-01-12", ack.messageId)
    assertEquals(12L, ack.seq)
    assertEquals(ImageId.B, ack.imageId)
    assertEquals("displayed", ack.status)
  }

  @Test
  fun `telemetry computes p50 median, p95, and max RTT`() {
    val telemetry = ControllerTelemetry(rttSamplesMs = listOf(100L, 12L, 45L, 20L, 180L, 30L, 18L, 25L, 60L, 15L))
    // Sorted: [12, 15, 18, 20, 25, 30, 45, 60, 100, 180]
    assertEquals(30L, telemetry.medianRttMs)
    assertEquals(180L, telemetry.p95RttMs)
    assertEquals(180L, telemetry.maxRttMs)
  }

  @Test
  fun `aoa identity strings match usb accessory filter`() {
    val map = AoaConstants.identityStrings().toMap()
    assertEquals("KingMayDemo", map[0])
    assertEquals("DualPadWired", map[1])
    assertEquals("Dual Pad local test", map[2])
    assertEquals("1.0", map[3])
    assertEquals(6, map.size)
  }

  @Test
  fun `line frame reader handles split UTF-8 Chinese bytes and 16 KiB frame limit`() {
    val reader = LineFrameReader(ProtocolConstants.MAX_FRAME_BYTES)
    val line = """{"v":1,"type":"HELLO","app":"dualpad-poc","role":"display","deviceId":"d1","sessionId":"s1","deviceName":"展示端平板"}""" + "\n"
    val bytes = line.toByteArray(Charsets.UTF_8)

    // Split in the middle of a multi-byte UTF-8 character and across multiple USB/TCP packets
    val first = bytes.copyOfRange(0, bytes.size - 10)
    val second = bytes.copyOfRange(bytes.size - 10, bytes.size)

    assertTrue(reader.feed(first, first.size).isEmpty())
    val events = reader.feed(second, second.size)
    assertEquals(1, events.size)
    val parsed = (events[0] as LineFrameReader.FrameEvent.Line).text
    val decoded = ProtocolCodec.decode(parsed) as DecodeResult.Success
    assertEquals("展示端平板", (decoded.message as ProtocolMessage.Hello).deviceName)

    // Oversized frame (> 16 KiB) must trigger OversizedError
    val huge = ByteArray(ProtocolConstants.MAX_FRAME_BYTES + 128) { 'x'.code.toByte() }
    huge[huge.lastIndex] = '\n'.code.toByte()
    val overflowEvents = reader.feed(huge, huge.size)
    assertTrue(overflowEvents.any { it is LineFrameReader.FrameEvent.OversizedError })
  }

  @Test
  fun `unified states and transport modes expose expected wire values`() {
    val expectedStates =
      listOf(
        "idle",
        "detecting",
        "permission_required",
        "connecting",
        "handshaking",
        "connected",
        "reconnecting",
        "disconnected",
        "unsupported",
        "error"
      )
    assertEquals(expectedStates, UnifiedTransportState.entries.map { it.wireValue })
    assertEquals(
      listOf("wifi_direct", "ethernet", "usb_aoa"),
      TransportMode.entries.map { it.wireValue }
    )
  }
}
