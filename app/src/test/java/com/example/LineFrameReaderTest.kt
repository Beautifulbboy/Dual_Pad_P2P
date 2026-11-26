package com.example

import com.example.p2p.transport.LineFrameReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LineFrameReaderTest {

  @Test
  fun `handles partial reads and split multi-byte UTF-8 characters`() {
    val reader = LineFrameReader(maxFrameBytes = 16 * 1024)
    val full = """{"v":1,"type":"HELLO","name":"平板测试"}""" + "\n"
    val bytes = full.toByteArray(Charsets.UTF_8)

    val part1 = bytes.copyOfRange(0, 10)
    val part2 = bytes.copyOfRange(10, bytes.size - 3)
    val part3 = bytes.copyOfRange(bytes.size - 3, bytes.size)

    assertTrue(reader.feed(part1).isEmpty())
    assertTrue(reader.feed(part2).isEmpty())
    val events = reader.feed(part3)
    assertEquals(1, events.size)
    val line = (events[0] as LineFrameReader.FrameEvent.Line).text
    assertEquals(full.trimEnd('\n'), line)
  }

  @Test
  fun `handles sticky packets with multiple JSON lines and CRLF`() {
    val reader = LineFrameReader(maxFrameBytes = 16 * 1024)
    val combined = "{\"a\":1}\r\n{\"b\":2}\n\n{\"c\":3}\n".toByteArray(Charsets.UTF_8)

    val events = reader.feed(combined)
    assertEquals(3, events.size)
    assertEquals("{\"a\":1}", (events[0] as LineFrameReader.FrameEvent.Line).text)
    assertEquals("{\"b\":2}", (events[1] as LineFrameReader.FrameEvent.Line).text)
    assertEquals("{\"c\":3}", (events[2] as LineFrameReader.FrameEvent.Line).text)
  }

  @Test
  fun `rejects oversized frame and recovers cleanly on next newline`() {
    val reader = LineFrameReader(maxFrameBytes = 32)
    val oversized = ("x".repeat(60) + "\n").toByteArray(Charsets.UTF_8)
    val valid = "{\"ok\":true}\n".toByteArray(Charsets.UTF_8)

    val ev1 = reader.feed(oversized)
    assertEquals(1, ev1.size)
    assertTrue(ev1[0] is LineFrameReader.FrameEvent.OversizedError)

    val ev2 = reader.feed(valid)
    assertEquals(1, ev2.size)
    assertEquals("{\"ok\":true}", (ev2[0] as LineFrameReader.FrameEvent.Line).text)
  }
}
