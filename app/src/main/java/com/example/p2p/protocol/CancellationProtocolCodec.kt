package com.example.p2p.protocol

import com.example.p2p.model.CancellationLayoutMode
import com.example.p2p.model.CancellationQuestion
import com.example.p2p.model.CancellationSymbol
import com.example.p2p.model.CancellationTileItem
import com.example.p2p.model.DemoCancellationBank
import com.example.p2p.model.DrawingPoint
import kotlin.math.roundToInt

internal object CancellationProtocolCodec {

  private fun quantize(value: Float): Float =
    ((value.coerceIn(0f, 1f) * 10_000f).roundToInt() / 10_000f)

  fun toEnvelope(message: ProtocolMessage): WireEnvelope? =
    when (message) {
      is ProtocolMessage.ShowCancellation ->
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
              columns = message.question.columns,
              rows = message.question.rows,
              layoutMode = message.question.layoutMode.wireValue,
              boardAspectRatio = message.question.boardAspectRatio,
              targetSymbolIds = message.question.targetSymbolIds,
              tiles = message.question.tiles,
              items =
                message.question.effectiveItems.map { item ->
                  WireCancellationItem(
                    i = item.index,
                    s = item.symbolId,
                    x = quantize(item.cx),
                    y = quantize(item.cy),
                    w = quantize(item.wNorm),
                    h = quantize(item.hNorm),
                    r = (item.rotationDeg * 10f).roundToInt() / 10f
                  )
                },
              durationSeconds = message.question.durationSeconds,
              stylusOnly = message.question.stylusOnly,
              pointsPerCorrect = message.question.pointsPerCorrect,
              penaltyPerWrong = message.question.penaltyPerWrong
            )
        )
      is ProtocolMessage.CancellationDisplayed ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload = WirePayload(questionId = message.questionId, status = message.status)
        )
      is ProtocolMessage.CancellationStrokeDelta ->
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
                },
              markedTileIndices = message.markedTileIndices
            )
        )
      is ProtocolMessage.CancellationCanvasAction ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload =
            WirePayload(
              questionId = message.questionId,
              action = message.action,
              markedTileIndices = message.markedTileIndices
            )
        )
      is ProtocolMessage.CancellationFinish ->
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
              stylusPointCount = message.stylusPointCount,
              markedTileIndices = message.markedTileIndices
            )
        )
      is ProtocolMessage.CancellationFinishAck ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload =
            WirePayload(
              questionId = message.questionId,
              scoreAwarded = message.finalScore,
              correctCount = message.correctCount,
              wrongCount = message.wrongCount,
              status = message.status
            )
        )
      else -> null
    }

  fun decode(type: String, env: WireEnvelope): DecodeResult? =
    when (type) {
      ProtocolMessage.TYPE_SHOW_CANCELLATION -> decodeShowCancellation(env)
      ProtocolMessage.TYPE_CANCELLATION_DISPLAYED -> decodeCancellationDisplayed(env)
      ProtocolMessage.TYPE_CANCELLATION_STROKE_DELTA -> decodeStrokeDelta(env)
      ProtocolMessage.TYPE_CANCELLATION_CANVAS_ACTION -> decodeCanvasAction(env)
      ProtocolMessage.TYPE_CANCELLATION_FINISH -> decodeFinish(env)
      ProtocolMessage.TYPE_CANCELLATION_FINISH_ACK -> decodeFinishAck(env)
      else -> null
    }

  private fun decodeShowCancellation(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in SHOW_CANCELLATION")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in SHOW_CANCELLATION")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in SHOW_CANCELLATION")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in SHOW_CANCELLATION")
    val qId = p.questionId?.trim()?.takeIf { it.isNotBlank() }?.take(32)
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in SHOW_CANCELLATION")
    val title = p.title?.trim()?.takeIf { it.isNotBlank() }?.take(80)
      ?: return DecodeResult.Failure("MISSING_QUESTION_TITLE", "Missing title in SHOW_CANCELLATION")
    val prompt = p.prompt?.trim()?.takeIf { it.isNotBlank() }?.take(300)
      ?: return DecodeResult.Failure("MISSING_QUESTION_PROMPT", "Missing prompt in SHOW_CANCELLATION")
    val columns = (p.columns ?: 8).coerceIn(3, 12)
    val rows = (p.rows ?: 5).coerceIn(2, 8)
    val layoutMode = CancellationLayoutMode.fromWire(p.layoutMode)
    val aspectRatio = (p.boardAspectRatio ?: DemoCancellationBank.DEFAULT_ASPECT_RATIO).coerceIn(1.0f, 2.5f)
    val targetIds =
      p.targetSymbolIds.orEmpty().mapNotNull { CancellationSymbol.fromId(it)?.id }.distinct()
    if (targetIds.isEmpty()) {
      return DecodeResult.Failure("MISSING_TARGETS", "SHOW_CANCELLATION must include valid targetSymbolIds")
    }
    val rawWireItems = p.items.orEmpty()
    val decodedItems =
      rawWireItems.mapIndexedNotNull { idx, wi ->
        val symId = CancellationSymbol.fromId(wi.s)?.id ?: return@mapIndexedNotNull null
        val cx = wi.x ?: return@mapIndexedNotNull null
        val cy = wi.y ?: return@mapIndexedNotNull null
        val w = wi.w ?: return@mapIndexedNotNull null
        val h = wi.h ?: return@mapIndexedNotNull null
        CancellationTileItem(
          index = wi.i ?: idx,
          symbolId = symId,
          cx = cx.coerceIn(0f, 1f),
          cy = cy.coerceIn(0f, 1f),
          wNorm = w.coerceIn(0.02f, 0.5f),
          hNorm = h.coerceIn(0.02f, 0.5f),
          rotationDeg = (wi.r ?: 0f).coerceIn(-45f, 45f)
        )
      }
    val tiles =
      if (decodedItems.isNotEmpty()) {
        decodedItems.map { it.symbolId }
      } else {
        p.tiles.orEmpty().mapNotNull { CancellationSymbol.fromId(it)?.id }
      }
    if (decodedItems.isEmpty() && tiles.size != columns * rows) {
      return DecodeResult.Failure(
        "INVALID_BOARD_TILES",
        "SHOW_CANCELLATION tiles (${tiles.size}) must equal columns*rows (${columns * rows})"
      )
    }
    val resolvedItems =
      if (decodedItems.isNotEmpty()) {
        decodedItems
      } else {
        DemoCancellationBank.buildGridItems(tiles, columns, rows, aspectRatio)
      }
    return DecodeResult.Success(
      ProtocolMessage.ShowCancellation(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        question =
          CancellationQuestion(
            questionId = qId,
            title = title,
            prompt = prompt,
            columns = columns,
            rows = rows,
            layoutMode = layoutMode,
            boardAspectRatio = aspectRatio,
            targetSymbolIds = targetIds,
            tiles = tiles,
            items = resolvedItems,
            durationSeconds = (p.durationSeconds ?: 45).coerceIn(1, 300),
            stylusOnly = p.stylusOnly ?: true,
            pointsPerCorrect = (p.pointsPerCorrect ?: 2).coerceIn(1, 20),
            penaltyPerWrong = (p.penaltyPerWrong ?: 1).coerceIn(0, 10)
          )
      )
    )
  }

  private fun decodeCancellationDisplayed(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in CANCELLATION_DISPLAYED")
    val messageId = (env.messageId ?: env.ackFor)?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in CANCELLATION_DISPLAYED")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in CANCELLATION_DISPLAYED")
    val qId = env.payload?.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in CANCELLATION_DISPLAYED")
    val status = env.payload.status?.takeIf { it.isNotBlank() } ?: ProtocolMessage.STATUS_DISPLAYED
    return DecodeResult.Success(
      ProtocolMessage.CancellationDisplayed(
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
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in CANCELLATION_STROKE_DELTA")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in CANCELLATION_STROKE_DELTA")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in CANCELLATION_STROKE_DELTA")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in CANCELLATION_STROKE_DELTA")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in CANCELLATION_STROKE_DELTA")
    val strokeId = p.strokeId?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_STROKE_ID", "Invalid strokeId in CANCELLATION_STROKE_DELTA")
    val pts =
      p.points.orEmpty().mapNotNull { wp ->
        val x = wp.x ?: return@mapNotNull null
        val y = wp.y ?: return@mapNotNull null
        DrawingPoint(x = x.coerceIn(0f, 1f), y = y.coerceIn(0f, 1f), p = (wp.p ?: 0.5f).coerceIn(0f, 1f))
      }
    if (pts.size > 64) {
      return DecodeResult.Failure("TOO_MANY_POINTS", "Delta points exceed 64")
    }
    return DecodeResult.Success(
      ProtocolMessage.CancellationStrokeDelta(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        strokeId = strokeId,
        colorHex = p.colorHex?.takeIf { it.isNotBlank() } ?: "#DC2626",
        strokeWidthNorm = (p.strokeWidthNorm ?: 0.006f).coerceIn(0.001f, 0.03f),
        pointerType = p.pointerType?.takeIf { it.isNotBlank() } ?: "stylus",
        isStrokeEnd = p.isStrokeEnd ?: false,
        remainingMs = (p.remainingMs ?: 0L).coerceAtLeast(0L),
        points = pts,
        markedTileIndices = p.markedTileIndices.orEmpty().filter { it >= 0 }.distinct()
      )
    )
  }

  private fun decodeCanvasAction(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in CANCELLATION_CANVAS_ACTION")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in CANCELLATION_CANVAS_ACTION")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in CANCELLATION_CANVAS_ACTION")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in CANCELLATION_CANVAS_ACTION")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in CANCELLATION_CANVAS_ACTION")
    val action = p.action?.trim()?.uppercase()
    if (action != "UNDO" && action != "CLEAR") {
      return DecodeResult.Failure("INVALID_CANVAS_ACTION", "Unsupported cancellation action: $action")
    }
    return DecodeResult.Success(
      ProtocolMessage.CancellationCanvasAction(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        action = action,
        markedTileIndices = p.markedTileIndices.orEmpty().filter { it >= 0 }.distinct()
      )
    )
  }

  private fun decodeFinish(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in CANCELLATION_FINISH")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in CANCELLATION_FINISH")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in CANCELLATION_FINISH")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in CANCELLATION_FINISH")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in CANCELLATION_FINISH")
    val durationMs = p.durationMs?.takeIf { it >= 0L }
      ?: return DecodeResult.Failure("INVALID_DURATION", "Invalid durationMs in CANCELLATION_FINISH")
    return DecodeResult.Success(
      ProtocolMessage.CancellationFinish(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        durationMs = durationMs,
        strokeCount = (p.strokeCount ?: 0).coerceAtLeast(0),
        pointCount = (p.pointCount ?: 0).coerceAtLeast(0),
        stylusPointCount = (p.stylusPointCount ?: 0).coerceAtLeast(0),
        markedTileIndices = p.markedTileIndices.orEmpty().filter { it >= 0 }.distinct()
      )
    )
  }

  private fun decodeFinishAck(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in CANCELLATION_FINISH_ACK")
    val messageId = (env.messageId ?: env.ackFor)?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in CANCELLATION_FINISH_ACK")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in CANCELLATION_FINISH_ACK")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in CANCELLATION_FINISH_ACK")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in CANCELLATION_FINISH_ACK")
    val status = p.status?.takeIf { it.isNotBlank() } ?: ProtocolMessage.STATUS_SAVED
    return DecodeResult.Success(
      ProtocolMessage.CancellationFinishAck(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        finalScore = p.scoreAwarded,
        correctCount = p.correctCount,
        wrongCount = p.wrongCount,
        status = status
      )
    )
  }
}
