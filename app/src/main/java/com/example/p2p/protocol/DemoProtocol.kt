package com.example.p2p.protocol

import com.example.p2p.model.CancellationQuestion
import com.example.p2p.model.DemoQuestion
import com.example.p2p.model.DeviceRole
import com.example.p2p.model.DrawingPoint
import com.example.p2p.model.DrawingQuestion
import com.example.p2p.model.ImageId
import com.example.p2p.model.QuestionOption
import com.example.p2p.model.SystemLockMode
import com.example.p2p.model.VoiceQuestion
import com.example.p2p.model.VoiceSessionPhase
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
data class WireQuestionOption(
  val id: String? = null,
  val label: String? = null,
  val shapeKey: String? = null
)

@JsonClass(generateAdapter = true)
data class WirePayload(
  val imageId: String? = null,
  val status: String? = null,
  val code: String? = null,
  val message: String? = null,
  val questionId: String? = null,
  val title: String? = null,
  val prompt: String? = null,
  val options: List<WireQuestionOption>? = null,
  val correctOptionId: String? = null,
  val allowMultiple: Boolean? = null,
  val correctOptionIds: List<String>? = null,
  val promptShapeKey: String? = null,
  val requiresSubmitButton: Boolean? = null,
  val selectedOptionId: String? = null,
  val selectedOptionLabel: String? = null,
  val selectedOptionIds: List<String>? = null,
  val resetEpoch: Int? = null,
  val attemptNumber: Int? = null,
  val responseTimeMs: Long? = null,
  val answeredAtMs: Long? = null,
  val durationSeconds: Int? = null,
  val stylusOnly: Boolean? = null,
  val strokeId: Long? = null,
  val colorHex: String? = null,
  val strokeWidthNorm: Float? = null,
  val pointerType: String? = null,
  val isStrokeEnd: Boolean? = null,
  val remainingMs: Long? = null,
  val points: List<WireDrawingPoint>? = null,
  val action: String? = null,
  val durationMs: Long? = null,
  val strokeCount: Int? = null,
  val pointCount: Int? = null,
  val stylusPointCount: Int? = null,
  val savedFilePath: String? = null,
  val digits: List<String>? = null,
  val pointsValue: Int? = null,
  val digitIntervalMs: Long? = null,
  val speechRate: Float? = null,
  val recordingId: String? = null,
  val voicePhase: String? = null,
  val currentDigitIndex: Int? = null,
  val micLevel: Float? = null,
  val isCorrect: Boolean? = null,
  val scoreAwarded: Int? = null,
  val chunkIndex: Int? = null,
  val sampleRate: Int? = null,
  val audioDataBase64: String? = null,
  val isLast: Boolean? = null,
  val columns: Int? = null,
  val rows: Int? = null,
  val layoutMode: String? = null,
  val boardAspectRatio: Float? = null,
  val targetSymbolIds: List<String>? = null,
  val tiles: List<String>? = null,
  val items: List<WireCancellationItem>? = null,
  val markedTileIndices: List<Int>? = null,
  val pointsPerCorrect: Int? = null,
  val penaltyPerWrong: Int? = null,
  val correctCount: Int? = null,
  val wrongCount: Int? = null,
  val locked: Boolean? = null,
  val systemLockMode: String? = null
)

@JsonClass(generateAdapter = true)
data class WireCancellationItem(
  val i: Int? = null,
  val s: String? = null,
  val x: Float? = null,
  val y: Float? = null,
  val w: Float? = null,
  val h: Float? = null,
  val r: Float? = null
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

  data class ShowQuestion(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val question: DemoQuestion
  ) : ProtocolMessage {
    override val type: String = TYPE_SHOW_QUESTION
  }

  data class QuestionDisplayed(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val resetEpoch: Int = 0,
    val status: String = STATUS_DISPLAYED
  ) : ProtocolMessage {
    override val type: String = TYPE_QUESTION_DISPLAYED
  }

  data class SubmitAnswer(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val selectedOptionId: String,
    val selectedOptionLabel: String,
    val selectedOptionIds: List<String> = listOf(selectedOptionId),
    val attemptNumber: Int = 1,
    val responseTimeMs: Long,
    val answeredAtMs: Long
  ) : ProtocolMessage {
    override val type: String = TYPE_SUBMIT_ANSWER
  }

  data class AnswerAck(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val selectedOptionId: String,
    val attemptNumber: Int = 1,
    val status: String = STATUS_RECORDED
  ) : ProtocolMessage {
    override val type: String = TYPE_ANSWER_ACK
  }

  data class ResetQuestionAnswer(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val resetEpoch: Int
  ) : ProtocolMessage {
    override val type: String = TYPE_RESET_QUESTION_ANSWER
  }

  data class ShowDrawing(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val question: DrawingQuestion
  ) : ProtocolMessage {
    override val type: String = TYPE_SHOW_DRAWING
  }

  data class DrawingDisplayed(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val status: String = STATUS_DISPLAYED
  ) : ProtocolMessage {
    override val type: String = TYPE_DRAWING_DISPLAYED
  }

  data class DrawingStrokeDelta(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val strokeId: Long,
    val colorHex: String,
    val strokeWidthNorm: Float,
    val pointerType: String,
    val isStrokeEnd: Boolean,
    val remainingMs: Long,
    val points: List<DrawingPoint>
  ) : ProtocolMessage {
    override val type: String = TYPE_DRAWING_STROKE_DELTA
  }

  data class DrawingCanvasAction(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val action: String
  ) : ProtocolMessage {
    override val type: String = TYPE_DRAWING_CANVAS_ACTION
  }

  data class DrawingFinish(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val durationMs: Long,
    val strokeCount: Int,
    val pointCount: Int,
    val stylusPointCount: Int
  ) : ProtocolMessage {
    override val type: String = TYPE_DRAWING_FINISH
  }

  data class DrawingFinishAck(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val savedFilePath: String? = null,
    val status: String = STATUS_SAVED
  ) : ProtocolMessage {
    override val type: String = TYPE_DRAWING_FINISH_ACK
  }

  data class ShowVoicePrompt(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val question: VoiceQuestion
  ) : ProtocolMessage {
    override val type: String = TYPE_SHOW_VOICE_PROMPT
  }

  data class VoiceStatusUpdate(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val recordingId: String? = null,
    val voicePhase: VoiceSessionPhase,
    val currentDigitIndex: Int = -1,
    val durationMs: Long = 0L,
    val micLevel: Float = 0f,
    val message: String? = null
  ) : ProtocolMessage {
    override val type: String = TYPE_VOICE_STATUS_UPDATE
  }

  data class VoiceStopAndGrade(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val recordingId: String? = null,
    val isCorrect: Boolean,
    val scoreAwarded: Int
  ) : ProtocolMessage {
    override val type: String = TYPE_VOICE_STOP_AND_GRADE
  }

  data class VoiceAudioChunk(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val recordingId: String,
    val chunkIndex: Int,
    val sampleRate: Int,
    val audioDataBase64: String,
    val isLast: Boolean,
    val durationMs: Long,
    val micLevel: Float
  ) : ProtocolMessage {
    override val type: String = TYPE_VOICE_AUDIO_CHUNK
  }

  data class VoiceRecordingAck(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val recordingId: String,
    val savedFilePath: String? = null,
    val status: String = STATUS_SAVED
  ) : ProtocolMessage {
    override val type: String = TYPE_VOICE_RECORDING_ACK
  }

  data class ShowCancellation(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val question: CancellationQuestion
  ) : ProtocolMessage {
    override val type: String = TYPE_SHOW_CANCELLATION
  }

  data class CancellationDisplayed(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val status: String = STATUS_DISPLAYED
  ) : ProtocolMessage {
    override val type: String = TYPE_CANCELLATION_DISPLAYED
  }

  data class CancellationStrokeDelta(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val strokeId: Long,
    val colorHex: String,
    val strokeWidthNorm: Float,
    val pointerType: String,
    val isStrokeEnd: Boolean,
    val remainingMs: Long,
    val points: List<DrawingPoint>,
    val markedTileIndices: List<Int>
  ) : ProtocolMessage {
    override val type: String = TYPE_CANCELLATION_STROKE_DELTA
  }

  data class CancellationCanvasAction(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val action: String,
    val markedTileIndices: List<Int>
  ) : ProtocolMessage {
    override val type: String = TYPE_CANCELLATION_CANVAS_ACTION
  }

  data class CancellationFinish(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val durationMs: Long,
    val strokeCount: Int,
    val pointCount: Int,
    val stylusPointCount: Int,
    val markedTileIndices: List<Int>
  ) : ProtocolMessage {
    override val type: String = TYPE_CANCELLATION_FINISH
  }

  data class CancellationFinishAck(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val questionId: String,
    val finalScore: Int? = null,
    val correctCount: Int? = null,
    val wrongCount: Int? = null,
    val status: String = STATUS_SAVED
  ) : ProtocolMessage {
    override val type: String = TYPE_CANCELLATION_FINISH_ACK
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

  data class SetDisplayLock(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val locked: Boolean
  ) : ProtocolMessage {
    override val type: String = TYPE_SET_DISPLAY_LOCK
  }

  data class DisplayLockStatus(
    override val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    override val sessionId: String,
    val messageId: String,
    val seq: Long,
    val locked: Boolean,
    val systemLockMode: SystemLockMode
  ) : ProtocolMessage {
    override val type: String = TYPE_DISPLAY_LOCK_STATUS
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
    const val TYPE_SHOW_QUESTION = "SHOW_QUESTION"
    const val TYPE_QUESTION_DISPLAYED = "QUESTION_DISPLAYED"
    const val TYPE_SUBMIT_ANSWER = "SUBMIT_ANSWER"
    const val TYPE_ANSWER_ACK = "ANSWER_ACK"
    const val TYPE_RESET_QUESTION_ANSWER = "RESET_QUESTION_ANSWER"
    const val TYPE_SHOW_DRAWING = "SHOW_DRAWING"
    const val TYPE_DRAWING_DISPLAYED = "DRAWING_DISPLAYED"
    const val TYPE_DRAWING_STROKE_DELTA = "DRAWING_STROKE_DELTA"
    const val TYPE_DRAWING_CANVAS_ACTION = "DRAWING_CANVAS_ACTION"
    const val TYPE_DRAWING_FINISH = "DRAWING_FINISH"
    const val TYPE_DRAWING_FINISH_ACK = "DRAWING_FINISH_ACK"
    const val TYPE_SHOW_VOICE_PROMPT = "SHOW_VOICE_PROMPT"
    const val TYPE_VOICE_STATUS_UPDATE = "VOICE_STATUS_UPDATE"
    const val TYPE_VOICE_STOP_AND_GRADE = "VOICE_STOP_AND_GRADE"
    const val TYPE_VOICE_AUDIO_CHUNK = "VOICE_AUDIO_CHUNK"
    const val TYPE_VOICE_RECORDING_ACK = "VOICE_RECORDING_ACK"
    const val TYPE_SHOW_CANCELLATION = "SHOW_CANCELLATION"
    const val TYPE_CANCELLATION_DISPLAYED = "CANCELLATION_DISPLAYED"
    const val TYPE_CANCELLATION_STROKE_DELTA = "CANCELLATION_STROKE_DELTA"
    const val TYPE_CANCELLATION_CANVAS_ACTION = "CANCELLATION_CANVAS_ACTION"
    const val TYPE_CANCELLATION_FINISH = "CANCELLATION_FINISH"
    const val TYPE_CANCELLATION_FINISH_ACK = "CANCELLATION_FINISH_ACK"
    const val TYPE_SET_DISPLAY_LOCK = "SET_DISPLAY_LOCK"
    const val TYPE_DISPLAY_LOCK_STATUS = "DISPLAY_LOCK_STATUS"
    const val TYPE_PING = "PING"
    const val TYPE_PONG = "PONG"
    const val TYPE_ERROR = "ERROR"
    const val STATUS_DISPLAYED = "displayed"
    const val STATUS_RECORDED = "recorded"
    const val STATUS_SAVED = "saved"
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
        is ProtocolMessage.ShowQuestion ->
          WireEnvelope(
            v = message.v,
            type = message.type,
            sessionId = message.sessionId,
            messageId = message.messageId,
            seq = message.seq,
            payload =
              WirePayload(
                questionId = message.question.questionId,
                title = message.question.title,
                prompt = message.question.prompt,
                options =
                  message.question.options.map {
                    WireQuestionOption(it.id, it.label, it.shapeKey)
                  },
                correctOptionId = message.question.correctOptionId,
                allowMultiple = message.question.allowMultiple,
                correctOptionIds = message.question.correctOptionIds.takeIf { it.isNotEmpty() },
                promptShapeKey = message.question.promptShapeKey,
                requiresSubmitButton = message.question.requiresSubmitButton
              )
          )
        is ProtocolMessage.QuestionDisplayed ->
          WireEnvelope(
            v = message.v,
            type = message.type,
            sessionId = message.sessionId,
            messageId = message.messageId,
            seq = message.seq,
            payload =
              WirePayload(
                questionId = message.questionId,
                resetEpoch = message.resetEpoch,
                status = message.status
              )
          )
        is ProtocolMessage.SubmitAnswer ->
          WireEnvelope(
            v = message.v,
            type = message.type,
            sessionId = message.sessionId,
            messageId = message.messageId,
            seq = message.seq,
            payload =
              WirePayload(
                questionId = message.questionId,
                selectedOptionId = message.selectedOptionId,
                selectedOptionLabel = message.selectedOptionLabel,
                selectedOptionIds = message.selectedOptionIds,
                attemptNumber = message.attemptNumber,
                responseTimeMs = message.responseTimeMs,
                answeredAtMs = message.answeredAtMs
              )
          )
        is ProtocolMessage.AnswerAck ->
          WireEnvelope(
            v = message.v,
            type = message.type,
            sessionId = message.sessionId,
            messageId = message.messageId,
            seq = message.seq,
            payload =
              WirePayload(
                questionId = message.questionId,
                selectedOptionId = message.selectedOptionId,
                attemptNumber = message.attemptNumber,
                status = message.status
              )
          )
        is ProtocolMessage.ResetQuestionAnswer ->
          WireEnvelope(
            v = message.v,
            type = message.type,
            sessionId = message.sessionId,
            messageId = message.messageId,
            seq = message.seq,
            payload =
              WirePayload(
                questionId = message.questionId,
                resetEpoch = message.resetEpoch
              )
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
        else ->
          DrawingProtocolCodec.toEnvelope(message)
            ?: VoiceProtocolCodec.toEnvelope(message)
            ?: CancellationProtocolCodec.toEnvelope(message)
            ?: LockProtocolCodec.toEnvelope(message)
            ?: error("Unsupported protocol message: ${message::class.simpleName}")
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
      ProtocolMessage.TYPE_SHOW_QUESTION -> decodeShowQuestion(env)
      ProtocolMessage.TYPE_QUESTION_DISPLAYED -> decodeQuestionDisplayed(env)
      ProtocolMessage.TYPE_SUBMIT_ANSWER -> decodeSubmitAnswer(env)
      ProtocolMessage.TYPE_ANSWER_ACK -> decodeAnswerAck(env)
      ProtocolMessage.TYPE_RESET_QUESTION_ANSWER -> decodeResetQuestionAnswer(env)
      ProtocolMessage.TYPE_PING -> decodePing(env)
      ProtocolMessage.TYPE_PONG -> decodePong(env)
      ProtocolMessage.TYPE_ERROR -> decodeError(env)
      else ->
        DrawingProtocolCodec.decode(type, env)
          ?: VoiceProtocolCodec.decode(type, env)
          ?: CancellationProtocolCodec.decode(type, env)
          ?: LockProtocolCodec.decode(type, env)
          ?: DecodeResult.Failure("UNKNOWN_TYPE", "Unknown message type: $type")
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

  private fun decodeShowQuestion(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in SHOW_QUESTION")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in SHOW_QUESTION")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in SHOW_QUESTION: ${env.seq}")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in SHOW_QUESTION")
    val qId = p.questionId?.trim()?.takeIf { it.isNotBlank() }?.take(32)
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in SHOW_QUESTION")
    val title = p.title?.trim()?.takeIf { it.isNotBlank() }?.take(80)
      ?: return DecodeResult.Failure("MISSING_QUESTION_TITLE", "Missing title in SHOW_QUESTION")
    val prompt = p.prompt?.trim()?.takeIf { it.isNotBlank() }?.take(300)
      ?: return DecodeResult.Failure("MISSING_QUESTION_PROMPT", "Missing prompt in SHOW_QUESTION")
    val rawOpts = p.options.orEmpty()
    val validOpts =
      rawOpts.mapNotNull { opt ->
        val oid = opt.id?.trim()?.takeIf { it.isNotBlank() }?.take(12) ?: return@mapNotNull null
        val lbl = opt.label?.trim()?.takeIf { it.isNotBlank() }?.take(120) ?: return@mapNotNull null
        val shapeKey = opt.shapeKey?.trim()?.takeIf { it.isNotBlank() }?.take(40)
        QuestionOption(oid, lbl, shapeKey)
      }
    if (validOpts.size < 2 || validOpts.size > 6 || validOpts.map { it.id }.distinct().size != validOpts.size) {
      return DecodeResult.Failure("INVALID_OPTIONS", "Question must contain 2..6 unique options")
    }
    val correctIds =
      p.correctOptionIds.orEmpty().mapNotNull { it.trim().takeIf { id -> id.isNotBlank() }?.take(12) }
    val correctSingle = p.correctOptionId?.trim()?.takeIf { it.isNotBlank() }?.take(48)
    return DecodeResult.Success(
      ProtocolMessage.ShowQuestion(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        question =
          DemoQuestion(
            questionId = qId,
            title = title,
            prompt = prompt,
            options = validOpts,
            correctOptionId = correctSingle,
            allowMultiple = p.allowMultiple ?: false,
            correctOptionIds = correctIds,
            promptShapeKey = p.promptShapeKey?.trim()?.takeIf { it.isNotBlank() }?.take(40),
            requiresSubmitButton = p.requiresSubmitButton ?: false
          )
      )
    )
  }

  private fun decodeQuestionDisplayed(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in QUESTION_DISPLAYED")
    val messageId = (env.messageId ?: env.ackFor)?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in QUESTION_DISPLAYED")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in QUESTION_DISPLAYED")
    val qId = env.payload?.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in QUESTION_DISPLAYED")
    val status = env.payload.status?.takeIf { it.isNotBlank() } ?: ProtocolMessage.STATUS_DISPLAYED
    val resetEpoch = (env.payload.resetEpoch ?: 0).coerceAtLeast(0)
    return DecodeResult.Success(
      ProtocolMessage.QuestionDisplayed(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        resetEpoch = resetEpoch,
        status = status
      )
    )
  }

  private fun decodeSubmitAnswer(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in SUBMIT_ANSWER")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in SUBMIT_ANSWER")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in SUBMIT_ANSWER")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in SUBMIT_ANSWER")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in SUBMIT_ANSWER")
    val optId = p.selectedOptionId?.takeIf { it.isNotBlank() }?.take(48)
      ?: return DecodeResult.Failure("MISSING_OPTION_ID", "Missing selectedOptionId in SUBMIT_ANSWER")
    val optLabel = p.selectedOptionLabel?.takeIf { it.isNotBlank() }?.take(200) ?: optId
    val optIds =
      p.selectedOptionIds.orEmpty().mapNotNull { it.trim().takeIf { s -> s.isNotBlank() }?.take(12) }
        .ifEmpty { optId.split(',').map { it.trim() }.filter { it.isNotBlank() } }
    val attemptNumber = (p.attemptNumber ?: 1).coerceAtLeast(1)
    val rtMs = p.responseTimeMs?.takeIf { it >= 0L }
      ?: return DecodeResult.Failure("INVALID_RESPONSE_TIME", "Invalid responseTimeMs in SUBMIT_ANSWER")
    val answeredAtMs = p.answeredAtMs ?: System.currentTimeMillis()
    return DecodeResult.Success(
      ProtocolMessage.SubmitAnswer(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        selectedOptionId = optId,
        selectedOptionLabel = optLabel,
        selectedOptionIds = optIds,
        attemptNumber = attemptNumber,
        responseTimeMs = rtMs,
        answeredAtMs = answeredAtMs
      )
    )
  }

  private fun decodeAnswerAck(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in ANSWER_ACK")
    val messageId = (env.messageId ?: env.ackFor)?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in ANSWER_ACK")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in ANSWER_ACK")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in ANSWER_ACK")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in ANSWER_ACK")
    val optId = p.selectedOptionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_OPTION_ID", "Missing selectedOptionId in ANSWER_ACK")
    val attemptNumber = (p.attemptNumber ?: 1).coerceAtLeast(1)
    val status = p.status?.takeIf { it.isNotBlank() } ?: ProtocolMessage.STATUS_RECORDED
    return DecodeResult.Success(
      ProtocolMessage.AnswerAck(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        selectedOptionId = optId,
        attemptNumber = attemptNumber,
        status = status
      )
    )
  }

  private fun decodeResetQuestionAnswer(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in RESET_QUESTION_ANSWER")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in RESET_QUESTION_ANSWER")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in RESET_QUESTION_ANSWER")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in RESET_QUESTION_ANSWER")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in RESET_QUESTION_ANSWER")
    val resetEpoch = p.resetEpoch?.takeIf { it > 0 }
      ?: return DecodeResult.Failure("INVALID_RESET_EPOCH", "Invalid resetEpoch in RESET_QUESTION_ANSWER")
    return DecodeResult.Success(
      ProtocolMessage.ResetQuestionAnswer(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        resetEpoch = resetEpoch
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
