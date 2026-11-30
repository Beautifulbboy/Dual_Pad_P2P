package com.example.p2p

import android.content.Context
import com.example.p2p.model.ControllerDrawingTelemetry
import com.example.p2p.model.DisplayDrawingState
import com.example.p2p.model.DisplayedDrawingCommand
import com.example.p2p.model.DrawingPoint
import com.example.p2p.model.DrawingQuestion
import com.example.p2p.model.DrawingStroke
import com.example.p2p.model.DrawingSyncStatus
import com.example.p2p.model.LogCategory
import com.example.p2p.model.SavedDrawingRecord
import com.example.p2p.protocol.DrawingSequenceCheckResult
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.protocol.SessionSequenceGuard
import java.util.Collections
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shared coordinator for 15-second active-stylus drawing questions:
 * - Controller pushes SHOW_DRAWING and renders live incoming strokes.
 * - Display enforces the monotonic 15s countdown, filters palm touch when stylusOnly=true,
 *   streams stroke deltas every ~50ms, and locks/submits DRAWING_FINISH when time expires.
 * - Controller saves final result (PNG + SavedDrawingRecord) and acknowledges with DRAWING_FINISH_ACK.
 */
class DrawingSessionHelper(
  private val scope: CoroutineScope,
  private val appContext: Context? = null
) {
  private data class PendingDelta(
    val strokeId: Long,
    val colorHex: String,
    val strokeWidthNorm: Float,
    val pointerType: String,
    val points: MutableList<DrawingPoint>,
    var isStrokeEnd: Boolean
  )

  private val recordIdGen = AtomicLong(0L)
  private val strokeIdGen = AtomicLong(0L)
  private val displayedAckedIds: MutableSet<String> = Collections.synchronizedSet(HashSet())
  private val recordedDrawingKeys: MutableSet<String> = Collections.synchronizedSet(HashSet())
  private val pendingLock = Any()
  private val pendingDeltas = ArrayList<PendingDelta>()

  private val _drawingTelemetry = MutableStateFlow(ControllerDrawingTelemetry())
  val drawingTelemetry: StateFlow<ControllerDrawingTelemetry> = _drawingTelemetry.asStateFlow()

  private val _displayState = MutableStateFlow(DisplayDrawingState())
  val displayState: StateFlow<DisplayDrawingState> = _displayState.asStateFlow()

  @Volatile private var pushMonoNanos: Long = 0L
  @Volatile private var drawingStartMonoNanos: Long = 0L
  @Volatile private var startedMessageId: String? = null
  @Volatile private var ackTimeoutJob: Job? = null
  @Volatile private var countdownAndFlushJob: Job? = null
  @Volatile private var finishRetryJob: Job? = null
  @Volatile private var controllerCountdownJob: Job? = null

  @Volatile private var activeDisplaySessionId: String = ""
  @Volatile private var activeDisplaySeq: Long = 0L
  @Volatile private var activeDisplayQuestionId: String = ""
  @Volatile private var currentStrokeId: Long = 0L
  @Volatile private var finishMessageId: String? = null

  fun clearSavedDrawings() {
    recordedDrawingKeys.clear()
    _drawingTelemetry.update { it.copy(latestSaved = null, savedDrawings = emptyList()) }
  }

  fun cancelTimers() {
    ackTimeoutJob?.cancel()
    ackTimeoutJob = null
    countdownAndFlushJob?.cancel()
    countdownAndFlushJob = null
    finishRetryJob?.cancel()
    finishRetryJob = null
    controllerCountdownJob?.cancel()
    controllerCountdownJob = null
  }

  fun resetAll(preserveDisplayContent: Boolean) {
    cancelTimers()
    if (!preserveDisplayContent) {
      displayedAckedIds.clear()
      recordedDrawingKeys.clear()
      synchronized(pendingLock) { pendingDeltas.clear() }
      pushMonoNanos = 0L
      drawingStartMonoNanos = 0L
      startedMessageId = null
      activeDisplaySessionId = ""
      activeDisplaySeq = 0L
      activeDisplayQuestionId = ""
      currentStrokeId = 0L
      finishMessageId = null
      _drawingTelemetry.value = ControllerDrawingTelemetry()
      _displayState.value = DisplayDrawingState()
    }
  }

  // ---- Controller Side ----

  fun sendShowDrawing(
    question: DrawingQuestion,
    nextSeq: () -> Long,
    sessionId: String,
    ackTimeoutMs: Long,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit,
    attempt: Int = 0
  ) {
    if (!isConnected()) {
      onLog(LogCategory.ERR, "Ignored sendShowDrawing(${question.questionId}): channel not ready")
      return
    }
    val seq = nextSeq()
    val messageId = UUID.randomUUID().toString()
    pushMonoNanos = System.nanoTime()

    val msg =
      ProtocolMessage.ShowDrawing(
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        question = question
      )

    _drawingTelemetry.update { prev ->
      prev.copy(
        activeQuestion = question,
        activeSeq = seq,
        status = if (attempt == 0) DrawingSyncStatus.PENDING else DrawingSyncStatus.RETRYING,
        remainingMs = question.durationSeconds * 1000L,
        liveStrokes = emptyList(),
        displayRttMs = null
      )
    }

    ackTimeoutJob?.cancel()
    controllerCountdownJob?.cancel()
    scope.launch(Dispatchers.IO) {
      val sent = sendLine(ProtocolCodec.encodeLine(msg))
      if (!sent) {
        onLog(LogCategory.ERR, "Failed to send SHOW_DRAWING(${question.questionId}, seq=$seq)")
        _drawingTelemetry.update { it.copy(status = DrawingSyncStatus.FAILED) }
        return@launch
      }
      onLog(
        LogCategory.PROTO,
        "Sent SHOW_DRAWING id=${question.questionId} seq=$seq duration=${question.durationSeconds}s stylusOnly=${question.stylusOnly}"
      )
    }

    ackTimeoutJob =
      scope.launch {
        delay(ackTimeoutMs)
        val cur = _drawingTelemetry.value
        val waiting =
          cur.activeSeq == seq &&
            (cur.status == DrawingSyncStatus.PENDING || cur.status == DrawingSyncStatus.RETRYING)
        if (!waiting) return@launch
        val activeQ = cur.activeQuestion
        if (attempt < 2 && activeQ != null && isConnected()) {
          onLog(LogCategory.ERR, "SHOW_DRAWING ACK timeout; retrying...")
          sendShowDrawing(
            question = activeQ,
            nextSeq = nextSeq,
            sessionId = sessionId,
            ackTimeoutMs = ackTimeoutMs,
            isConnected = isConnected,
            sendLine = sendLine,
            onLog = onLog,
            attempt = attempt + 1
          )
        } else {
          onLog(LogCategory.ERR, "SHOW_DRAWING confirmation failed after retries")
          _drawingTelemetry.update { it.copy(status = DrawingSyncStatus.FAILED) }
        }
      }
  }

  fun handleDrawingDisplayed(
    msg: ProtocolMessage.DrawingDisplayed,
    activeControllerSessionId: String,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (msg.sessionId != activeControllerSessionId) return
    val cur = _drawingTelemetry.value
    if (msg.seq != cur.activeSeq) return

    ackTimeoutJob?.cancel()
    ackTimeoutJob = null
    val rttMs =
      if (pushMonoNanos > 0L) ((System.nanoTime() - pushMonoNanos) / 1_000_000L).coerceAtLeast(1L) else null
    onLog(LogCategory.PROTO, "Display opened drawing canvas id=${msg.questionId} seq=${msg.seq} RTT=${rttMs ?: 0}ms")

    val totalMs = (cur.activeQuestion?.durationSeconds ?: 15) * 1000L
    _drawingTelemetry.update { prev ->
      val nextStatus =
        if (prev.status == DrawingSyncStatus.COMPLETED_SAVED) DrawingSyncStatus.COMPLETED_SAVED
        else DrawingSyncStatus.DRAWING
      prev.copy(displayRttMs = rttMs, status = nextStatus, remainingMs = totalMs)
    }

    controllerCountdownJob?.cancel()
    controllerCountdownJob =
      scope.launch {
        val startNanos = System.nanoTime()
        while (true) {
          val state = _drawingTelemetry.value
          if (state.activeSeq != msg.seq || state.status != DrawingSyncStatus.DRAWING) break
          val elapsed = (System.nanoTime() - startNanos) / 1_000_000L
          val rem = (totalMs - elapsed).coerceAtLeast(0L)
          _drawingTelemetry.update {
            if (it.activeSeq == msg.seq && it.status == DrawingSyncStatus.DRAWING) {
              it.copy(remainingMs = minOf(it.remainingMs, rem))
            } else {
              it
            }
          }
          if (rem == 0L) break
          delay(100L)
        }
      }
  }

  fun handleStrokeDelta(
    msg: ProtocolMessage.DrawingStrokeDelta,
    activeControllerSessionId: String
  ) {
    if (msg.sessionId != activeControllerSessionId) return
    _drawingTelemetry.update { prev ->
      if (prev.activeSeq != msg.seq || prev.status == DrawingSyncStatus.COMPLETED_SAVED) return@update prev
      val mutable = prev.liveStrokes.toMutableList()
      val existingIdx = mutable.indexOfFirst { it.strokeId == msg.strokeId }
      if (existingIdx >= 0) {
        val existing = mutable[existingIdx]
        mutable[existingIdx] = existing.copy(points = existing.points + msg.points)
      } else if (msg.points.isNotEmpty()) {
        mutable.add(
          DrawingStroke(
            strokeId = msg.strokeId,
            colorHex = msg.colorHex,
            strokeWidthNorm = msg.strokeWidthNorm,
            pointerType = msg.pointerType,
            points = msg.points
          )
        )
      }
      prev.copy(
        status = DrawingSyncStatus.DRAWING,
        remainingMs = msg.remainingMs.coerceAtMost(prev.remainingMs.takeIf { it > 0L } ?: msg.remainingMs),
        liveStrokes = mutable
      )
    }
  }

  fun handleCanvasAction(
    msg: ProtocolMessage.DrawingCanvasAction,
    activeControllerSessionId: String,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (msg.sessionId != activeControllerSessionId) return
    _drawingTelemetry.update { prev ->
      if (prev.activeSeq != msg.seq || prev.status == DrawingSyncStatus.COMPLETED_SAVED) return@update prev
      val updated =
        when (msg.action) {
          "CLEAR" -> emptyList()
          "UNDO" -> if (prev.liveStrokes.isNotEmpty()) prev.liveStrokes.dropLast(1) else prev.liveStrokes
          else -> prev.liveStrokes
        }
      prev.copy(liveStrokes = updated)
    }
    onLog(LogCategory.PROTO, "Synced canvas action=${msg.action} for seq=${msg.seq}")
  }

  fun handleDrawingFinish(
    msg: ProtocolMessage.DrawingFinish,
    activeControllerSessionId: String,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (msg.sessionId != activeControllerSessionId) return
    val dedupKey = "${msg.seq}:${msg.questionId}"
    val isNew = recordedDrawingKeys.add(dedupKey)
    var savedPath: String? = _drawingTelemetry.value.savedDrawings.firstOrNull {
      it.seq == msg.seq && it.questionId == msg.questionId
    }?.savedFilePath

    if (isNew) {
      ackTimeoutJob?.cancel()
      controllerCountdownJob?.cancel()
      val cur = _drawingTelemetry.value
      val finalStrokes = cur.liveStrokes
      val nowMs = System.currentTimeMillis()
      val actualPoints = finalStrokes.sumOf { it.points.size }
      val actualStylusPoints =
        finalStrokes.filter { it.pointerType == "stylus" }.sumOf { it.points.size }
      savedPath =
        DrawingBitmapExporter.saveDrawingPng(
          context = appContext,
          seq = msg.seq,
          questionId = msg.questionId,
          strokes = finalStrokes,
          savedAtMs = nowMs
        )
      val title = cur.activeQuestion?.takeIf { it.questionId == msg.questionId }?.title ?: msg.questionId
      val prompt = cur.activeQuestion?.takeIf { it.questionId == msg.questionId }?.prompt ?: ""
      val record =
        SavedDrawingRecord(
          id = recordIdGen.incrementAndGet(),
          seq = msg.seq,
          questionId = msg.questionId,
          title = title,
          prompt = prompt,
          strokes = finalStrokes,
          durationMs = msg.durationMs,
          strokeCount = finalStrokes.size.coerceAtLeast(msg.strokeCount),
          pointCount = actualPoints.coerceAtLeast(msg.pointCount),
          stylusPointCount = actualStylusPoints.coerceAtLeast(msg.stylusPointCount),
          savedFilePath = savedPath,
          savedAtMs = nowMs
        )
      _drawingTelemetry.update { prev ->
        prev.copy(
          status =
            if (prev.activeSeq == msg.seq) DrawingSyncStatus.COMPLETED_SAVED else prev.status,
          remainingMs = 0L,
          latestSaved = record,
          savedDrawings = (listOf(record) + prev.savedDrawings).take(50)
        )
      }
      onLog(
        LogCategory.PROTO,
        "Saved final drawing q=${msg.questionId}#${msg.seq} strokes=${record.strokeCount} pts=${record.pointCount} stylusPts=${record.stylusPointCount} file=${savedPath ?: "memory-only"}"
      )
    }

    val ack =
      ProtocolMessage.DrawingFinishAck(
        sessionId = msg.sessionId,
        messageId = msg.messageId,
        seq = msg.seq,
        questionId = msg.questionId,
        savedFilePath = savedPath
      )
    scope.launch(Dispatchers.IO) {
      val ok = sendLine(ProtocolCodec.encodeLine(ack))
      onLog(LogCategory.PROTO, "Sent DRAWING_FINISH_ACK q=${msg.questionId}#${msg.seq} ok=$ok")
    }
  }

  fun drawingToResyncOnReconnect(): DrawingQuestion? {
    val cur = _drawingTelemetry.value
    val activeQ = cur.activeQuestion ?: return null
    val finished = cur.status == DrawingSyncStatus.COMPLETED_SAVED
    return if (finished) null else activeQ
  }

  // ---- Display Side ----

  fun handleShowDrawing(
    msg: ProtocolMessage.ShowDrawing,
    sequenceGuard: SessionSequenceGuard,
    sendProtocolError: (String, String) -> Unit,
    sendLine: suspend (String) -> Boolean,
    onAccepted: () -> Unit,
    onLog: (LogCategory, String) -> Unit
  ) {
    when (val check = sequenceGuard.evaluateDrawing(msg)) {
      is DrawingSequenceCheckResult.AcceptNew -> {
        cancelTimers()
        synchronized(pendingLock) { pendingDeltas.clear() }
        drawingStartMonoNanos = 0L
        startedMessageId = null
        currentStrokeId = 0L
        finishMessageId = null
        activeDisplaySessionId = msg.sessionId
        activeDisplaySeq = msg.seq
        activeDisplayQuestionId = msg.question.questionId

        val cmd =
          DisplayedDrawingCommand(
            sessionId = msg.sessionId,
            messageId = msg.messageId,
            seq = msg.seq,
            question = msg.question,
            receivedAtMs = System.currentTimeMillis()
          )
        _displayState.value =
          DisplayDrawingState(
            command = cmd,
            strokes = emptyList(),
            remainingMs = msg.question.durationSeconds * 1000L,
            isFinished = false,
            acknowledgedByController = false,
            stylusOnly = msg.question.stylusOnly,
            rejectedTouchCount = 0
          )
        onAccepted()
        onLog(
          LogCategory.PROTO,
          "Accepted SHOW_DRAWING id=${check.questionId} seq=${check.seq} duration=${msg.question.durationSeconds}s"
        )
      }
      is DrawingSequenceCheckResult.DuplicateAck -> {
        val cur = _displayState.value.command
        if (cur != null && cur.question.questionId == check.questionId) {
          scope.launch(Dispatchers.IO) {
            sendLine(
              ProtocolCodec.encodeLine(
                ProtocolMessage.DrawingDisplayed(
                  sessionId = msg.sessionId,
                  messageId = msg.messageId,
                  seq = msg.seq,
                  questionId = check.questionId
                )
              )
            )
          }
        }
      }
      is DrawingSequenceCheckResult.Reject -> {
        onLog(LogCategory.ERR, "Rejected SHOW_DRAWING [${check.code}]: ${check.reason}")
        if (check.code == "SESSION_MISMATCH" || check.code == "NO_ACTIVE_SESSION") {
          sendProtocolError(check.code, check.reason)
        }
      }
    }
  }

  fun confirmDrawingRendered(
    command: DisplayedDrawingCommand,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (startedMessageId != command.messageId) {
      startedMessageId = command.messageId
      drawingStartMonoNanos = System.nanoTime()
      startDisplayTimerAndFlushLoop(command, isConnected, sendLine, onLog)
    }
    if (!displayedAckedIds.add(command.messageId)) return
    val ack =
      ProtocolMessage.DrawingDisplayed(
        sessionId = command.sessionId,
        messageId = command.messageId,
        seq = command.seq,
        questionId = command.question.questionId
      )
    scope.launch(Dispatchers.IO) {
      val sent = sendLine(ProtocolCodec.encodeLine(ack))
      onLog(LogCategory.PROTO, "Sent DRAWING_DISPLAYED q=${command.question.questionId}#${command.seq} ok=$sent")
    }
  }

  private fun startDisplayTimerAndFlushLoop(
    command: DisplayedDrawingCommand,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    countdownAndFlushJob?.cancel()
    val durationMs = command.question.durationSeconds * 1000L
    countdownAndFlushJob =
      scope.launch {
        while (true) {
          val state = _displayState.value
          if (state.command?.messageId != command.messageId || state.isFinished) break

          val elapsedMs = ((System.nanoTime() - drawingStartMonoNanos) / 1_000_000L).coerceAtLeast(0L)
          val remainingMs = (durationMs - elapsedMs).coerceAtLeast(0L)
          _displayState.update {
            if (it.command?.messageId == command.messageId && !it.isFinished) {
              it.copy(remainingMs = remainingMs)
            } else {
              it
            }
          }

          flushPendingDeltas(remainingMs, isConnected, sendLine)

          if (remainingMs <= 0L) {
            finalizeAndSendFinish(command, elapsedMs.coerceAtMost(durationMs), isConnected, sendLine, onLog)
            break
          }
          delay(45L)
        }
      }
  }

  fun setDisplayStylusOnly(stylusOnly: Boolean) {
    _displayState.update { it.copy(stylusOnly = stylusOnly) }
  }

  fun recordRejectedTouch() {
    _displayState.update { it.copy(rejectedTouchCount = it.rejectedTouchCount + 1) }
  }

  fun startNewStroke(
    firstPoint: DrawingPoint,
    colorHex: String,
    strokeWidthNorm: Float,
    pointerType: String
  ): Long? {
    val state = _displayState.value
    if (state.command == null || state.isFinished) return null
    val newId = strokeIdGen.incrementAndGet()
    currentStrokeId = newId
    val stroke =
      DrawingStroke(
        strokeId = newId,
        colorHex = colorHex,
        strokeWidthNorm = strokeWidthNorm,
        pointerType = pointerType,
        points = listOf(firstPoint)
      )
    _displayState.update { cur ->
      if (cur.isFinished) cur else cur.copy(strokes = cur.strokes + stroke)
    }
    synchronized(pendingLock) {
      pendingDeltas.add(
        PendingDelta(
          strokeId = newId,
          colorHex = colorHex,
          strokeWidthNorm = strokeWidthNorm,
          pointerType = pointerType,
          points = mutableListOf(firstPoint),
          isStrokeEnd = false
        )
      )
    }
    return newId
  }

  fun appendStrokePoints(strokeId: Long, points: List<DrawingPoint>) {
    if (points.isEmpty()) return
    val state = _displayState.value
    if (state.command == null || state.isFinished) return
    _displayState.update { cur ->
      if (cur.isFinished) return@update cur
      val mutable = cur.strokes.toMutableList()
      val idx = mutable.indexOfLast { it.strokeId == strokeId }
      if (idx >= 0) {
        val existing = mutable[idx]
        mutable[idx] = existing.copy(points = existing.points + points)
      }
      cur.copy(strokes = mutable)
    }
    synchronized(pendingLock) {
      val existing = pendingDeltas.lastOrNull { it.strokeId == strokeId && !it.isStrokeEnd }
      if (existing != null) {
        existing.points.addAll(points)
      } else {
        val strokeMeta = _displayState.value.strokes.lastOrNull { it.strokeId == strokeId }
        pendingDeltas.add(
          PendingDelta(
            strokeId = strokeId,
            colorHex = strokeMeta?.colorHex ?: "#0F172A",
            strokeWidthNorm = strokeMeta?.strokeWidthNorm ?: 0.006f,
            pointerType = strokeMeta?.pointerType ?: "stylus",
            points = points.toMutableList(),
            isStrokeEnd = false
          )
        )
      }
    }
  }

  fun endStroke(strokeId: Long) {
    synchronized(pendingLock) {
      val existing = pendingDeltas.lastOrNull { it.strokeId == strokeId }
      if (existing != null) {
        existing.isStrokeEnd = true
      }
    }
  }

  fun undoLastStroke(
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    val state = _displayState.value
    val cmd = state.command ?: return
    if (state.isFinished || state.strokes.isEmpty()) return
    val removedId = state.strokes.last().strokeId
    synchronized(pendingLock) {
      pendingDeltas.removeAll { it.strokeId == removedId }
    }
    _displayState.update { cur ->
      if (cur.isFinished || cur.strokes.isEmpty()) cur else cur.copy(strokes = cur.strokes.dropLast(1))
    }
    if (isConnected()) {
      scope.launch(Dispatchers.IO) {
        val ok =
          sendLine(
            ProtocolCodec.encodeLine(
              ProtocolMessage.DrawingCanvasAction(
                sessionId = cmd.sessionId,
                messageId = UUID.randomUUID().toString(),
                seq = cmd.seq,
                questionId = cmd.question.questionId,
                action = "UNDO"
              )
            )
          )
        onLog(LogCategory.PROTO, "Sent DRAWING_CANVAS_ACTION(UNDO) ok=$ok")
      }
    }
  }

  fun clearDisplayCanvas(
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    val state = _displayState.value
    val cmd = state.command ?: return
    if (state.isFinished) return
    synchronized(pendingLock) { pendingDeltas.clear() }
    _displayState.update { cur -> if (cur.isFinished) cur else cur.copy(strokes = emptyList()) }
    if (isConnected()) {
      scope.launch(Dispatchers.IO) {
        val ok =
          sendLine(
            ProtocolCodec.encodeLine(
              ProtocolMessage.DrawingCanvasAction(
                sessionId = cmd.sessionId,
                messageId = UUID.randomUUID().toString(),
                seq = cmd.seq,
                questionId = cmd.question.questionId,
                action = "CLEAR"
              )
            )
          )
        onLog(LogCategory.PROTO, "Sent DRAWING_CANVAS_ACTION(CLEAR) ok=$ok")
      }
    }
  }

  private suspend fun flushPendingDeltas(
    remainingMs: Long,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean
  ) {
    if (!isConnected() || activeDisplaySessionId.isBlank()) return
    val snapshot: List<PendingDelta> =
      synchronized(pendingLock) {
        if (pendingDeltas.isEmpty()) return
        val copy = pendingDeltas.toList()
        pendingDeltas.clear()
        copy
      }

    for (delta in snapshot) {
      if (delta.points.isEmpty() && !delta.isStrokeEnd) continue
      val chunks = if (delta.points.isEmpty()) listOf(emptyList()) else delta.points.chunked(32)
      chunks.forEachIndexed { idx, chunk ->
        val isLastChunk = idx == chunks.lastIndex
        val msg =
          ProtocolMessage.DrawingStrokeDelta(
            sessionId = activeDisplaySessionId,
            messageId = UUID.randomUUID().toString(),
            seq = activeDisplaySeq,
            questionId = activeDisplayQuestionId,
            strokeId = delta.strokeId,
            colorHex = delta.colorHex,
            strokeWidthNorm = delta.strokeWidthNorm,
            pointerType = delta.pointerType,
            isStrokeEnd = delta.isStrokeEnd && isLastChunk,
            remainingMs = remainingMs,
            points = chunk
          )
        withContext(Dispatchers.IO) { sendLine(ProtocolCodec.encodeLine(msg)) }
      }
    }
  }

  private suspend fun finalizeAndSendFinish(
    command: DisplayedDrawingCommand,
    elapsedMs: Long,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    _displayState.update { it.copy(isFinished = true, remainingMs = 0L) }
    flushPendingDeltas(0L, isConnected, sendLine)

    val state = _displayState.value
    val msgId = UUID.randomUUID().toString()
    finishMessageId = msgId
    val totalPts = state.strokes.sumOf { it.points.size }
    val stylusPts = state.strokes.filter { it.pointerType == "stylus" }.sumOf { it.points.size }
    val finishMsg =
      ProtocolMessage.DrawingFinish(
        sessionId = command.sessionId,
        messageId = msgId,
        seq = command.seq,
        questionId = command.question.questionId,
        durationMs = elapsedMs,
        strokeCount = state.strokes.size,
        pointCount = totalPts,
        stylusPointCount = stylusPts
      )
    dispatchFinishWithRetries(finishMsg, isConnected, sendLine, onLog)
  }

  fun retrySubmitFinishIfPending(
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    val state = _displayState.value
    val cmd = state.command ?: return
    if (!state.isFinished || state.acknowledgedByController) return
    val msgId = finishMessageId ?: UUID.randomUUID().toString().also { finishMessageId = it }
    val totalPts = state.strokes.sumOf { it.points.size }
    val stylusPts = state.strokes.filter { it.pointerType == "stylus" }.sumOf { it.points.size }
    val finishMsg =
      ProtocolMessage.DrawingFinish(
        sessionId = cmd.sessionId,
        messageId = msgId,
        seq = cmd.seq,
        questionId = cmd.question.questionId,
        durationMs = cmd.question.durationSeconds * 1000L,
        strokeCount = state.strokes.size,
        pointCount = totalPts,
        stylusPointCount = stylusPts
      )
    dispatchFinishWithRetries(finishMsg, isConnected, sendLine, onLog)
  }

  private fun dispatchFinishWithRetries(
    msg: ProtocolMessage.DrawingFinish,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    finishRetryJob?.cancel()
    finishRetryJob =
      scope.launch {
        val encoded = ProtocolCodec.encodeLine(msg)
        for (attempt in 1..3) {
          val cur = _displayState.value
          if (cur.command?.seq != msg.seq || cur.acknowledgedByController) return@launch
          if (isConnected()) {
            val ok = withContext(Dispatchers.IO) { sendLine(encoded) }
            onLog(
              LogCategory.PROTO,
              "Sent DRAWING_FINISH q=${msg.questionId}#${msg.seq} strokes=${msg.strokeCount} pts=${msg.pointCount} attempt=$attempt ok=$ok"
            )
          }
          delay(2_000L)
        }
      }
  }

  fun handleDrawingFinishAck(
    msg: ProtocolMessage.DrawingFinishAck,
    onLog: (LogCategory, String) -> Unit
  ) {
    val cur = _displayState.value
    if (cur.command?.seq == msg.seq && cur.command.question.questionId == msg.questionId) {
      finishRetryJob?.cancel()
      finishRetryJob = null
      _displayState.update { it.copy(acknowledgedByController = true) }
      onLog(
        LogCategory.PROTO,
        "Controller confirmed DRAWING_FINISH_ACK q=${msg.questionId}#${msg.seq} path=${msg.savedFilePath ?: "saved"}"
      )
    }
  }
}
