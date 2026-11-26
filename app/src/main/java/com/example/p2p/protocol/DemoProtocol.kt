package com.example.p2p.protocol

import com.example.p2p.model.DeviceRole
import com.example.p2p.model.ImageId
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

object ProtocolConstants {
  const val PROTOCOL_VERSION = 1
  const val APP_ID = "dualpad-poc"
  const val SERVICE_TYPE = "_dualpad._tcp"
  const val WIRED_NSD_SERVICE_TYPE = "_dualpadwired._tcp"
  const val SERVICE_PORT = 8988
  const val MAX_FRAME_BYTES = 16 * 1024 // 16 KiB
  const val HEARTBEAT_INTERVAL_MS = 2_000L
  const val HEARTBEAT_TIMEOUT_MS = 6_000L
  const val ACK_TIMEOUT_MS = 3_000L
  const val WIRED_ACK_TIMEOUT_MS = 2_000L
  const val WIRED_CONNECT_TIMEOUT_MS = 8_000L
}

@JsonClass(generateAdapter = true)
data class WirePayload(
  val imageId: String? = null,
  val status: String? = null,
  val code: String? = null,
  val message: String? = null
)

@JsonClass(generateAdapter = true)
data class WireEnvelope(
  val v: Int? = null,
  val type: String? = null,
  val app: String? = null,
  val role: String? = null,
  val deviceId: String? = null,
  val deviceName: String? = null,
  val sessionId: String? = null,
  val messageId: String? = null,
  val ackFor: String? = null,
  val seq: Long? = null,
  val payload: WirePayload? = null
)

sealed interface ProtocolMessage {
  val v: Int
  val type: String
  val sessionId: String

  data class Hello(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    val app: String = ProtocolConstants.APP_ID,
    val role: DeviceRole,
    val deviceId: String,
    override val sessionId: String,
    val deviceName: String? = null
  ) : ProtocolMessage {
    override val type: String = TYPE_HELLO
  }

  data class ShowImage(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val imageId: ImageId
  ) : ProtocolMessage {
    override val type: String = TYPE_SHOW_IMAGE
  }

  data class Ack(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val imageId: ImageId,
    val status: String = STATUS_DISPLAYED
  ) : ProtocolMessage {
    override val type: String = TYPE_ACK
  }

  data class Ping(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String
  ) : ProtocolMessage {
    override val type: String = TYPE_PING
  }

  data class Pong(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String
  ) : ProtocolMessage {
    override val type: String = TYPE_PONG
  }

  data class ErrorMsg(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val code: String,
    val message: String
  ) : ProtocolMessage {
    override val type: String = TYPE_ERROR
  }

  companion object {
    const val TYPE_HELLO = "HELLO"
    const val TYPE_SHOW_IMAGE = "SHOW_IMAGE"
    const val TYPE_ACK = "ACK"
    const val TYPE_PING = "PING"
    const val TYPE_PONG = "PONG"
    const val TYPE_ERROR = "ERROR"
    const val STATUS_DISPLAYED = "displayed"
  }
}

sealed interface DecodeResult {
  data class Success(val message: ProtocolMessage) : DecodeResult
  data class Failure(val code: String, val reason: String) : DecodeResult
}

object ProtocolCodec {
  private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
  private val adapter = moshi.adapter(WireEnvelope::class.java)

  fun encode(message: ProtocolMessage): String {
    val envelope =
      when (message) {
        is ProtocolMessage.Hello ->
          WireEnvelope(
            v = message.v,
            type = message.type,
            app = message.app,
            role = message.role.wireValue,
            deviceId = message.deviceId,
            deviceName = message.deviceName,
            sessionId = message.sessionId
          )
        is ProtocolMessage.ShowImage ->
          WireEnvelope(
            v = message.v,
            type = message.type,
            sessionId = message.sessionId,
            messageId = message.messageId,
            seq = message.seq,
            payload = WirePayload(imageId = message.imageId.code)
          )
        is ProtocolMessage.Ack ->
          WireEnvelope(
            v = message.v,
            type = message.type,
            sessionId = message.sessionId,
            messageId = message.messageId,
            seq = message.seq,
            payload = WirePayload(imageId = message.imageId.code, status = message.status)
          )
        is ProtocolMessage.Ping ->
          WireEnvelope(
            v = message.v,
            type = message.type,
            sessionId = message.sessionId,
            messageId = message.messageId
          )
        is ProtocolMessage.Pong ->
          WireEnvelope(
            v = message.v,
            type = message.type,
            sessionId = message.sessionId,
            messageId = message.messageId
          )
        is ProtocolMessage.ErrorMsg ->
          WireEnvelope(
            v = message.v,
            type = message.type,
            sessionId = message.sessionId,
            messageId = message.messageId,
            payload = WirePayload(code = message.code, message = message.message)
          )
      }
    return adapter.toJson(envelope)
  }

  fun encodeLine(message: ProtocolMessage): String = encode(message) + "\n"

  fun decode(rawJson: String): DecodeResult {
    val trimmed = rawJson.trim()
    if (trimmed.isEmpty()) {
      return DecodeResult.Failure("EMPTY_MESSAGE", "Empty JSON line")
    }
    if (trimmed.toByteArray(Charsets.UTF_8).size > ProtocolConstants.MAX_FRAME_BYTES) {
      return DecodeResult.Failure("FRAME_TOO_LARGE", "Frame exceeds ${ProtocolConstants.MAX_FRAME_BYTES} bytes")
    }
    val env =
      try {
        adapter.fromJson(trimmed)
      } catch (e: Exception) {
        return DecodeResult.Failure("INVALID_JSON", "Malformed JSON: ${e.message ?: "parse error"}")
      } ?: return DecodeResult.Failure("INVALID_JSON", "Null JSON envelope")

    val version = env.v
    if (version != ProtocolConstants.PROTOCOL_VERSION) {
      return DecodeResult.Failure("UNSUPPORTED_VERSION", "Unsupported protocol version: $version")
    }
    val type = env.type?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_TYPE", "Missing message type")

    return when (type) {
      ProtocolMessage.TYPE_HELLO -> decodeHello(env)
      ProtocolMessage.TYPE_SHOW_IMAGE -> decodeShowImage(env)
      ProtocolMessage.TYPE_ACK -> decodeAck(env)
      ProtocolMessage.TYPE_PING -> decodePing(env)
      ProtocolMessage.TYPE_PONG -> decodePong(env)
      ProtocolMessage.TYPE_ERROR -> decodeError(env)
      else -> DecodeResult.Failure("UNKNOWN_TYPE", "Unknown message type: $type")
    }
  }

  private fun decodeHello(env: WireEnvelope): DecodeResult {
    if (env.app != ProtocolConstants.APP_ID) {
      return DecodeResult.Failure("INVALID_APP", "Unexpected app identifier: ${env.app}")
    }
    val role = DeviceRole.fromWire(env.role)
      ?: return DecodeResult.Failure("INVALID_ROLE", "Invalid role: ${env.role}")
    val deviceId = env.deviceId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_DEVICE_ID", "Missing deviceId in HELLO")
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in HELLO")
    return DecodeResult.Success(
      ProtocolMessage.Hello(
        v = env.v!!,
        app = env.app,
        role = role,
        deviceId = deviceId,
        sessionId = sessionId,
        deviceName = env.deviceName
      )
    )
  }

  private fun decodeShowImage(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in SHOW_IMAGE")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in SHOW_IMAGE")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in SHOW_IMAGE: ${env.seq}")
    val imageId = ImageId.fromCode(env.payload?.imageId)
      ?: return DecodeResult.Failure("INVALID_IMAGE_ID", "Unsupported imageId: ${env.payload?.imageId}")
    return DecodeResult.Success(
      ProtocolMessage.ShowImage(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        imageId = imageId
      )
    )
  }

  private fun decodeAck(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in ACK")
    val messageId = (env.messageId ?: env.ackFor)?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in ACK")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in ACK: ${env.seq}")
    val imageId = ImageId.fromCode(env.payload?.imageId)
      ?: return DecodeResult.Failure("INVALID_IMAGE_ID", "Invalid imageId in ACK: ${env.payload?.imageId}")
    val status = env.payload?.status?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_STATUS", "Missing status in ACK")
    return DecodeResult.Success(
      ProtocolMessage.Ack(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        imageId = imageId,
        status = status
      )
    )
  }

  private fun decodePing(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in PING")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in PING")
    return DecodeResult.Success(
      ProtocolMessage.Ping(v = env.v!!, sessionId = sessionId, messageId = messageId)
    )
  }

  private fun decodePong(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in PONG")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in PONG")
    return DecodeResult.Success(
      ProtocolMessage.Pong(v = env.v!!, sessionId = sessionId, messageId = messageId)
    )
  }

  private fun decodeError(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId ?: ""
    val messageId = env.messageId ?: ""
    val code = env.payload?.code?.takeIf { it.isNotBlank() } ?: "REMOTE_ERROR"
    val message = env.payload?.message ?: "Unknown remote error"
    return DecodeResult.Success(
      ProtocolMessage.ErrorMsg(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        code = code,
        message = message
      )
    )
  }
}

sealed interface HandshakeValidation {
  data class Accepted(val resolvedSessionId: String, val peerRole: DeviceRole) : HandshakeValidation
  data class Rejected(val code: String, val reason: String) : HandshakeValidation
}

object HandshakeValidator {
  fun validate(
    localRole: DeviceRole,
    localSessionId: String,
    peerHello: ProtocolMessage.Hello,
    alreadyBoundToDifferentPeer: Boolean
  ): HandshakeValidation {
    if (alreadyBoundToDifferentPeer) {
      return HandshakeValidation.Rejected(
        "SECOND_CLIENT_REJECTED",
        "Session already active; second client rejected"
      )
    }
    if (peerHello.v != ProtocolConstants.PROTOCOL_VERSION) {
      return HandshakeValidation.Rejected(
        "UNSUPPORTED_VERSION",
        "Incompatible protocol version ${peerHello.v}"
      )
    }
    if (peerHello.app != ProtocolConstants.APP_ID) {
      return HandshakeValidation.Rejected(
        "INVALID_APP",
        "Unexpected app id ${peerHello.app}"
      )
    }
    if (peerHello.role == localRole) {
      return HandshakeValidation.Rejected(
        "ROLE_CONFLICT",
        "Both devices selected ${localRole.labelZh} (${localRole.wireValue})"
      )
    }
    // Controller generates authoritative sessionId
    val resolvedSessionId =
      if (localRole == DeviceRole.CONTROLLER) localSessionId else peerHello.sessionId
    return HandshakeValidation.Accepted(
      resolvedSessionId = resolvedSessionId,
      peerRole = peerHello.role
    )
  }
}

sealed interface SequenceCheckResult {
  data class AcceptNew(val seq: Long, val imageId: ImageId) : SequenceCheckResult
  data class DuplicateAck(val seq: Long, val imageId: ImageId) : SequenceCheckResult
  data class Reject(val code: String, val reason: String) : SequenceCheckResult
}

/**
 * Enforces per-session monotonic sequence numbers on the Display side so stale
 * or out-of-order messages never cause the displayed image to revert.
 */
class SessionSequenceGuard {
  var activeSessionId: String? = null
    private set
  var lastAppliedSeq: Long = 0L
    private set
  var lastAppliedImageId: ImageId? = null
    private set

  fun bindSession(sessionId: String) {
    if (activeSessionId != sessionId) {
      activeSessionId = sessionId
      lastAppliedSeq = 0L
      lastAppliedImageId = null
    }
  }

  fun reset() {
    activeSessionId = null
    lastAppliedSeq = 0L
    lastAppliedImageId = null
  }

  fun evaluate(command: ProtocolMessage.ShowImage): SequenceCheckResult {
    val currentSession = activeSessionId
      ?: return SequenceCheckResult.Reject("NO_ACTIVE_SESSION", "Handshake not completed")
    if (command.sessionId != currentSession) {
      return SequenceCheckResult.Reject(
        "SESSION_MISMATCH",
        "Expected session $currentSession but got ${command.sessionId}"
      )
    }
    return when {
      command.seq > lastAppliedSeq -> {
        lastAppliedSeq = command.seq
        lastAppliedImageId = command.imageId
        SequenceCheckResult.AcceptNew(command.seq, command.imageId)
      }
      command.seq == lastAppliedSeq && command.imageId == lastAppliedImageId -> {
        SequenceCheckResult.DuplicateAck(command.seq, command.imageId)
      }
      else -> {
        SequenceCheckResult.Reject(
          "STALE_SEQUENCE",
          "Ignored stale/conflicting seq=${command.seq} (lastAppliedSeq=$lastAppliedSeq)"
        )
      }
    }
  }
}
