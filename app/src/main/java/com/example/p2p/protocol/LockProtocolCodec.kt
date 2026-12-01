package com.example.p2p.protocol

import com.example.p2p.model.SystemLockMode

internal object LockProtocolCodec {

  fun toEnvelope(message: ProtocolMessage): WireEnvelope? =
    when (message) {
      is ProtocolMessage.SetDisplayLock ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload = WirePayload(locked = message.locked)
        )
      is ProtocolMessage.DisplayLockStatus ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload =
            WirePayload(
              locked = message.locked,
              systemLockMode = message.systemLockMode.wireValue
            )
        )
      else -> null
    }

  fun decode(type: String, env: WireEnvelope): DecodeResult? =
    when (type) {
      ProtocolMessage.TYPE_SET_DISPLAY_LOCK -> decodeSetDisplayLock(env)
      ProtocolMessage.TYPE_DISPLAY_LOCK_STATUS -> decodeDisplayLockStatus(env)
      else -> null
    }

  private fun decodeSetDisplayLock(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in SET_DISPLAY_LOCK")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in SET_DISPLAY_LOCK")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in SET_DISPLAY_LOCK")
    val locked = env.payload?.locked
      ?: return DecodeResult.Failure("MISSING_LOCKED_FLAG", "Missing locked flag in SET_DISPLAY_LOCK")
    return DecodeResult.Success(
      ProtocolMessage.SetDisplayLock(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        locked = locked
      )
    )
  }

  private fun decodeDisplayLockStatus(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in DISPLAY_LOCK_STATUS")
    val messageId = (env.messageId ?: env.ackFor)?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in DISPLAY_LOCK_STATUS")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in DISPLAY_LOCK_STATUS")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in DISPLAY_LOCK_STATUS")
    val locked = p.locked
      ?: return DecodeResult.Failure("MISSING_LOCKED_FLAG", "Missing locked flag in DISPLAY_LOCK_STATUS")
    val mode = SystemLockMode.fromWire(p.systemLockMode)
    return DecodeResult.Success(
      ProtocolMessage.DisplayLockStatus(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        locked = locked,
        systemLockMode = mode
      )
    )
  }
}
