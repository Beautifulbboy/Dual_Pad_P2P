package com.example.p2p.protocol

import com.example.p2p.model.DrawingPoint
import com.example.p2p.model.DrawingQuestion
import com.squareup.moshi.JsonClass
import kotlin.math.roundToInt

@JsonClass(generateAdapter = true)
data class WireDrawingPoint(
  val x: Float? = null,
  val y: Float? = null,
  val p: Float? = null
)

internal object DrawingProtocolCodec {

  private fun quantize(value: Float): Float =
    ((value.coerceIn(0f, 1f) * 10_000f).roundToInt() / 10_000f)

  fun toEnvelope(message: ProtocolMessage): WireEnvelope? =
    when (message) {
      is ProtocolMessage.ShowDrawing ->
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
              durationSeconds = message.question.durationSeconds,
              stylusOnly = message.question.stylusOnly
            )
        )
      is ProtocolMessage.DrawingDisplayed ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload = WirePayload(questionId = message.questionId, status = message.status)
        )
      is ProtocolMessage.DrawingStrokeDelta ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload =
            WirePayload(
              questionId = message.questionId,
              strokeId = message.strokeId,
              colorHex = message.colorHex,
              strokeWidthNorm = quantize(message.strokeWidthNorm),
              pointerType = message.pointerType,
              isStrokeEnd = message.isStrokeEnd,
              remainingMs = message.remainingMs,
              points =
                message.points.map {
                  WireDrawingPoint(x = quantize(it.x), y = quantize(it.y), p = quantize(it.p))
                }
            )
        )
      is ProtocolMessage.DrawingCanvasAction ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload = WirePayload(questionId = message.questionId, action = message.action)
        )
      is ProtocolMessage.DrawingFinish ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload =
            WirePayload(
              questionId = message.questionId,
              durationMs = message.durationMs,
              strokeCount = message.strokeCount,
              pointCount = message.pointCount,
              stylusPointCount = message.stylusPointCount
            )
        )
      is ProtocolMessage.DrawingFinishAck ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload =
            WirePayload(
              questionId = message.questionId,
              savedFilePath = message.savedFilePath,
              status = message.status
            )
        )
      else -> null
    }

  fun decode(type: String, env: WireEnvelope): DecodeResult? =
    when (type) {
      ProtocolMessage.TYPE_SHOW_DRAWING -> decodeShowDrawing(env)
      ProtocolMessage.TYPE_DRAWING_DISPLAYED -> decodeDrawingDisplayed(env)
      ProtocolMessage.TYPE_DRAWING_STROKE_DELTA -> decodeStrokeDelta(env)
      ProtocolMessage.TYPE_DRAWING_CANVAS_ACTION -> decodeCanvasAction(env)
      ProtocolMessage.TYPE_DRAWING_FINISH -> decodeDrawingFinish(env)
      ProtocolMessage.TYPE_DRAWING_FINISH_ACK -> decodeDrawingFinishAck(env)
      else -> null
    }

  private fun decodeShowDrawing(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in SHOW_DRAWING")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in SHOW_DRAWING")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in SHOW_DRAWING")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in SHOW_DRAWING")
    val qId = p.questionId?.trim()?.takeIf { it.isNotBlank() }?.take(32)
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in SHOW_DRAWING")
    val title = p.title?.trim()?.takeIf { it.isNotBlank() }?.take(80)
      ?: return DecodeResult.Failure("MISSING_QUESTION_TITLE", "Missing title in SHOW_DRAWING")
    val prompt = p.prompt?.trim()?.takeIf { it.isNotBlank() }?.take(300)
      ?: return DecodeResult.Failure("MISSING_QUESTION_PROMPT", "Missing prompt in SHOW_DRAWING")
    val durationSec = (p.durationSeconds ?: 15).coerceIn(1, 120)
    val stylusOnly = p.stylusOnly ?: true
    return DecodeResult.Success(
      ProtocolMessage.ShowDrawing(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        question =
          DrawingQuestion(
            questionId = qId,
            title = title,
            prompt = prompt,
            durationSeconds = durationSec,
            stylusOnly = stylusOnly
          )
      )
    )
  }

  private fun decodeDrawingDisplayed(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in DRAWING_DISPLAYED")
    val messageId = (env.messageId ?: env.ackFor)?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in DRAWING_DISPLAYED")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in DRAWING_DISPLAYED")
    val qId = env.payload?.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in DRAWING_DISPLAYED")
    val status = env.payload.status?.takeIf { it.isNotBlank() } ?: ProtocolMessage.STATUS_DISPLAYED
    return DecodeResult.Success(
      ProtocolMessage.DrawingDisplayed(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        status = status
      )
    )
  }

  private fun decodeStrokeDelta(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in DRAWING_STROKE_DELTA")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in DRAWING_STROKE_DELTA")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in DRAWING_STROKE_DELTA")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in DRAWING_STROKE_DELTA")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in DRAWING_STROKE_DELTA")
    val strokeId = p.strokeId?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_STROKE_ID", "Invalid strokeId in DRAWING_STROKE_DELTA")
    val pts =
      p.points.orEmpty().mapNotNull { pt ->
        val x = pt.x ?: return@mapNotNull null
        val y = pt.y ?: return@mapNotNull null
        if (!x.isFinite() || !y.isFinite()) return@mapNotNull null
        DrawingPoint(
          x = x.coerceIn(0f, 1f),
          y = y.coerceIn(0f, 1f),
          p = (pt.p ?: 0.5f).coerceIn(0f, 1f)
        )
      }
    return DecodeResult.Success(
      ProtocolMessage.DrawingStrokeDelta(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        strokeId = strokeId,
        colorHex = p.colorHex?.takeIf { it.isNotBlank() } ?: "#0F172A",
        strokeWidthNorm = (p.strokeWidthNorm ?: 0.006f).coerceIn(0.001f, 0.05f),
        pointerType = p.pointerType?.takeIf { it.isNotBlank() } ?: "stylus",
        isStrokeEnd = p.isStrokeEnd ?: false,
        remainingMs = (p.remainingMs ?: 0L).coerceAtLeast(0L),
        points = pts
      )
    )
  }

  private fun decodeCanvasAction(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in DRAWING_CANVAS_ACTION")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in DRAWING_CANVAS_ACTION")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in DRAWING_CANVAS_ACTION")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in DRAWING_CANVAS_ACTION")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in DRAWING_CANVAS_ACTION")
    val action = p.action?.takeIf { it == "CLEAR" || it == "UNDO" }
      ?: return DecodeResult.Failure("INVALID_CANVAS_ACTION", "Unsupported canvas action: ${p.action}")
    return DecodeResult.Success(
      ProtocolMessage.DrawingCanvasAction(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        action = action
      )
    )
  }

  private fun decodeDrawingFinish(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in DRAWING_FINISH")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in DRAWING_FINISH")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in DRAWING_FINISH")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in DRAWING_FINISH")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in DRAWING_FINISH")
    val durationMs = p.durationMs?.takeIf { it >= 0L }
      ?: return DecodeResult.Failure("INVALID_DURATION", "Invalid durationMs in DRAWING_FINISH")
    return DecodeResult.Success(
      ProtocolMessage.DrawingFinish(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        durationMs = durationMs,
        strokeCount = (p.strokeCount ?: 0).coerceAtLeast(0),
        pointCount = (p.pointCount ?: 0).coerceAtLeast(0),
        stylusPointCount = (p.stylusPointCount ?: 0).coerceAtLeast(0)
      )
    )
  }

  private fun decodeDrawingFinishAck(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in DRAWING_FINISH_ACK")
    val messageId = (env.messageId ?: env.ackFor)?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in DRAWING_FINISH_ACK")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in DRAWING_FINISH_ACK")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in DRAWING_FINISH_ACK")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in DRAWING_FINISH_ACK")
    val status = p.status?.takeIf { it.isNotBlank() } ?: ProtocolMessage.STATUS_SAVED
    return DecodeResult.Success(
      ProtocolMessage.DrawingFinishAck(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        savedFilePath = p.savedFilePath,
        status = status
      )
    )
  }
}
