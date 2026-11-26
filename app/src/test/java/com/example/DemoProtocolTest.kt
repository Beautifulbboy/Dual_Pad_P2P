package com.example

import com.example.p2p.model.ControllerTelemetry
import com.example.p2p.model.DeviceRole
import com.example.p2p.model.ImageId
import com.example.p2p.protocol.DecodeResult
import com.example.p2p.protocol.HandshakeValidation
import com.example.p2p.protocol.HandshakeValidator
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolConstants
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.protocol.SequenceCheckResult
import com.example.p2p.protocol.SessionSequenceGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoProtocolTest {

  @Test
  fun `encode and decode HELLO message`() {
    val msg =
      ProtocolMessage.Hello(
        role = DeviceRole.CONTROLLER,
        deviceId = "pad-a-01",
        sessionId = "sess-123",
        deviceName = "Pad-A"
      )
    val json = ProtocolCodec.encode(msg)
    val decoded = ProtocolCodec.decode(json)
    assertTrue(decoded is DecodeResult.Success)
    val hello = (decoded as DecodeResult.Success).message as ProtocolMessage.Hello
    assertEquals(1, hello.v)
    assertEquals(ProtocolConstants.APP_ID, hello.app)
    assertEquals(DeviceRole.CONTROLLER, hello.role)
    assertEquals("pad-a-01", hello.deviceId)
    assertEquals("sess-123", hello.sessionId)
    assertEquals("Pad-A", hello.deviceName)
  }

  @Test
  fun `encode and decode SHOW_IMAGE and ACK messages`() {
    val show =
      ProtocolMessage.ShowImage(
        sessionId = "sess-1",
        messageId = "msg-1",
        seq = 7L,
        imageId = ImageId.B
      )
    val decodedShow = ProtocolCodec.decode(ProtocolCodec.encode(show))
    assertTrue(decodedShow is DecodeResult.Success)
    val parsedShow = (decodedShow as DecodeResult.Success).message as ProtocolMessage.ShowImage
    assertEquals(ImageId.B, parsedShow.imageId)
    assertEquals(7L, parsedShow.seq)

    val ack =
      ProtocolMessage.Ack(
        sessionId = "sess-1",
        messageId = "msg-1",
        seq = 7L,
        imageId = ImageId.B
      )
    val decodedAck = ProtocolCodec.decode(ProtocolCodec.encode(ack))
    assertTrue(decodedAck is DecodeResult.Success)
    val parsedAck = (decodedAck as DecodeResult.Success).message as ProtocolMessage.Ack
    assertEquals("displayed", parsedAck.status)
    assertEquals(ImageId.B, parsedAck.imageId)
  }

  @Test
  fun `encode and decode PING PONG and ERROR messages`() {
    val ping = ProtocolMessage.Ping(sessionId = "s1", messageId = "p1")
    val pong = ProtocolMessage.Pong(sessionId = "s1", messageId = "p1")
    val err = ProtocolMessage.ErrorMsg(sessionId = "s1", messageId = "e1", code = "BAD_IMG", message = "Invalid")

    assertTrue((ProtocolCodec.decode(ProtocolCodec.encode(ping)) as DecodeResult.Success).message is ProtocolMessage.Ping)
    assertTrue((ProtocolCodec.decode(ProtocolCodec.encode(pong)) as DecodeResult.Success).message is ProtocolMessage.Pong)
    val parsedErr = (ProtocolCodec.decode(ProtocolCodec.encode(err)) as DecodeResult.Success).message as ProtocolMessage.ErrorMsg
    assertEquals("BAD_IMG", parsedErr.code)
  }

  @Test
  fun `reject invalid JSON, wrong version, wrong app, and illegal imageId`() {
    val invalidJson = ProtocolCodec.decode("{not-json")
    assertTrue(invalidJson is DecodeResult.Failure)
    assertEquals("INVALID_JSON", (invalidJson as DecodeResult.Failure).code)

    val wrongVersion =
      ProtocolCodec.decode("""{"v":2,"type":"PING","sessionId":"s1","messageId":"m1"}""")
    assertEquals("UNSUPPORTED_VERSION", (wrongVersion as DecodeResult.Failure).code)

    val wrongApp =
      ProtocolCodec.decode(
        """{"v":1,"type":"HELLO","app":"other-app","role":"display","deviceId":"d1","sessionId":"s1"}"""
      )
    assertEquals("INVALID_APP", (wrongApp as DecodeResult.Failure).code)

    val illegalImage =
      ProtocolCodec.decode(
        """{"v":1,"type":"SHOW_IMAGE","sessionId":"s1","messageId":"m1","seq":1,"payload":{"imageId":"D"}}"""
      )
    assertEquals("INVALID_IMAGE_ID", (illegalImage as DecodeResult.Failure).code)
  }

  @Test
  fun `handshake enforces complementary roles and single active client`() {
    val displayHello =
      ProtocolMessage.Hello(
        role = DeviceRole.DISPLAY,
        deviceId = "d2",
        sessionId = "pending",
        deviceName = "Pad-B"
      )
    val accepted =
      HandshakeValidator.validate(
        localRole = DeviceRole.CONTROLLER,
        localSessionId = "ctrl-session-uuid",
        peerHello = displayHello,
        alreadyBoundToDifferentPeer = false
      )
    assertTrue(accepted is HandshakeValidation.Accepted)
    assertEquals("ctrl-session-uuid", (accepted as HandshakeValidation.Accepted).resolvedSessionId)

    val sameRoleHello =
      ProtocolMessage.Hello(
        role = DeviceRole.CONTROLLER,
        deviceId = "d3",
        sessionId = "other"
      )
    val conflict =
      HandshakeValidator.validate(
        localRole = DeviceRole.CONTROLLER,
        localSessionId = "ctrl-session-uuid",
        peerHello = sameRoleHello,
        alreadyBoundToDifferentPeer = false
      )
    assertTrue(conflict is HandshakeValidation.Rejected)
    assertEquals("ROLE_CONFLICT", (conflict as HandshakeValidation.Rejected).code)

    val secondClient =
      HandshakeValidator.validate(
        localRole = DeviceRole.CONTROLLER,
        localSessionId = "ctrl-session-uuid",
        peerHello = displayHello,
        alreadyBoundToDifferentPeer = true
      )
    assertEquals("SECOND_CLIENT_REJECTED", (secondClient as HandshakeValidation.Rejected).code)
  }

  @Test
  fun `sequence guard enforces session matching, monotonic seq, and duplicate idempotency`() {
    val guard = SessionSequenceGuard()
    guard.bindSession("sess-A")

    val cmd1 = ProtocolMessage.ShowImage(sessionId = "sess-A", messageId = "m1", seq = 1, imageId = ImageId.A)
    assertTrue(guard.evaluate(cmd1) is SequenceCheckResult.AcceptNew)

    // Exact duplicate resends ACK without changing image
    val dup1 = ProtocolMessage.ShowImage(sessionId = "sess-A", messageId = "m1", seq = 1, imageId = ImageId.A)
    assertTrue(guard.evaluate(dup1) is SequenceCheckResult.DuplicateAck)

    // Jump to seq 3
    val cmd3 = ProtocolMessage.ShowImage(sessionId = "sess-A", messageId = "m3", seq = 3, imageId = ImageId.C)
    assertTrue(guard.evaluate(cmd3) is SequenceCheckResult.AcceptNew)

    // Stale seq 2 must be rejected so image does not revert
    val stale2 = ProtocolMessage.ShowImage(sessionId = "sess-A", messageId = "m2", seq = 2, imageId = ImageId.B)
    val staleRes = guard.evaluate(stale2)
    assertTrue(staleRes is SequenceCheckResult.Reject)
    assertEquals("STALE_SEQUENCE", (staleRes as SequenceCheckResult.Reject).code)
    assertEquals(ImageId.C, guard.lastAppliedImageId)

    // Old session rejected
    val wrongSession = ProtocolMessage.ShowImage(sessionId = "sess-OLD", messageId = "m4", seq = 99, imageId = ImageId.A)
    val sessionRes = guard.evaluate(wrongSession)
    assertEquals("SESSION_MISMATCH", (sessionRes as SequenceCheckResult.Reject).code)
  }

  @Test
  fun `telemetry computes average and p95 RTT accurately`() {
    val samples = (1L..20L).map { it * 10L } // 10, 20, ..., 200
    val telemetry = ControllerTelemetry(rttSamplesMs = samples)
    assertEquals(105L, telemetry.averageRttMs)
    assertEquals(200L, telemetry.p95RttMs)
  }
}
