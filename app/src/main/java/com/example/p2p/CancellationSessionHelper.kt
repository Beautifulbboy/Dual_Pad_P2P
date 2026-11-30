package com.example.p2p

import com.example.p2p.model.CancellationEvaluation
import com.example.p2p.model.CancellationGeometry
import com.example.p2p.model.CancellationQuestion
import com.example.p2p.model.CancellationRecordItem
import com.example.p2p.model.CancellationSyncStatus
import com.example.p2p.model.ControllerCancellationTelemetry
import com.example.p2p.model.DisplayCancellationState
import com.example.p2p.model.DisplayedCancellationCommand
import com.example.p2p.model.DrawingPoint
import com.example.p2p.model.DrawingStroke
import com.example.p2p.model.LogCategory
import com.example.p2p.protocol.CancellationSequenceCheckResult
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

/**
 * Shared coordinator for the 45-second Shuffled Picture Cancellation task:
 * - Controller pushes SHOW_CANCELLATION with the shuffled board & target symbols.
 * - Display renders the grid, accepts active stylus strokes, computes crossed tiles,
 *   streams live stroke deltas, and auto-pauses when the 45s timer hits 0.
 * - Controller auto-computes correct/wrong/missed counts (displayed as green check / red cross overlays),
 *   supports manual tile override and final score adjustment, and confirms/saves final grade.
 */
class CancellationSessionHelper(
  private val scope: CoroutineScope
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
  private val pendingLock = Any()
  private val pendingDeltas = ArrayList<PendingDelta>()

  private val _telemetry = MutableStateFlow(ControllerCancellationTelemetry())
  val telemetry: StateFlow<ControllerCancellationTelemetry> = _telemetry.asStateFlow()

  private val _displayState = MutableStateFlow(DisplayCancellationState())
  val displayState: StateFlow<DisplayCancellationState> = _displayState.asStateFlow()

  @Volatile private var pushMonoNanos: Long = 0L
  @Volatile private var startMonoNanos: Long = 0L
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
  @Volatile private var lastFinishDurationMs: Long = 0L
  @Volatile private var lastFinishStylusPointCount: Int = 0

  fun clearRecords() {
    _telemetry.update { it.copy(latestRecord = null, records = emptyList()) }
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
      synchronized(pendingLock) { pendingDeltas.clear() }
      pushMonoNanos = 0L
      startMonoNanos = 0L
      startedMessageId = null
      activeDisplaySessionId = ""
      activeDisplaySeq = 0L
      activeDisplayQuestionId = ""
      currentStrokeId = 0L
      finishMessageId = null
      lastFinishDurationMs = 0L
      lastFinishStylusPointCount = 0
      _telemetry.value = ControllerCancellationTelemetry()
      _displayState.value = DisplayCancellationState()
    }
  }

  // ---- Controller Side ----

  fun sendShowCancellation(
    question: CancellationQuestion,
    nextSeq: () -> Long,
    sessionId: String,
    ackTimeoutMs: Long,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit,
    attempt: Int = 0
  ) {
    if (!isConnected()) {
      onLog(LogCategory.ERR, "Ignored sendShowCancellation(${question.questionId}): channel not ready")
      return
    }
    val seq = nextSeq()
    val messageId = UUID.randomUUID().toString()
    pushMonoNanos = System.nanoTime()
    lastFinishDurationMs = question.durationSeconds * 1000L
    lastFinishStylusPointCount = 0

    val msg =
      ProtocolMessage.ShowCancellation(
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        question = question
      )

    _telemetry.update { prev ->
      prev.copy(
        activeQuestion = question,
        activeSeq = seq,
        status = if (attempt == 0) CancellationSyncStatus.PENDING else CancellationSyncStatus.RETRYING,
        remainingMs = question.durationSeconds * 1000L,
        liveStrokes = emptyList(),
        evaluation = CancellationGeometry.evaluateBoard(question, emptySet(), emptySet()),
        manualFinalScore = 0,
        displayRttMs = null
      )
    }

    ackTimeoutJob?.cancel()
    controllerCountdownJob?.cancel()
    scope.launch(Dispatchers.IO) {
      val sent = sendLine(ProtocolCodec.encodeLine(msg))
      if (!sent) {
        onLog(LogCategory.ERR, "Failed to send SHOW_CANCELLATION(${question.questionId}, seq=$seq)")
        _telemetry.update { it.copy(status = CancellationSyncStatus.FAILED) }
        return@launch
      }
      onLog(
        LogCategory.PROTO,
        "Sent SHOW_CANCELLATION id=${question.questionId} seq=$seq targets=${question.targetSymbolIds} (attempt=${attempt + 1})"
      )
    }

    ackTimeoutJob =
      scope.launch {
        delay(ackTimeoutMs)
        val cur = _telemetry.value
        if (cur.activeSeq != seq ||
          (cur.status != CancellationSyncStatus.PENDING && cur.status != CancellationSyncStatus.RETRYING)
        ) {
          return@launch
        }
        val activeQ = cur.activeQuestion
        if (attempt < 2 && activeQ != null && isConnected()) {
          onLog(LogCategory.ERR, "CANCELLATION_DISPLAYED ACK timeout; retrying...")
          sendShowCancellation(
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
          onLog(LogCategory.ERR, "SHOW_CANCELLATION confirmation failed after retries")
          _telemetry.update { it.copy(status = CancellationSyncStatus.FAILED) }
        }
      }
  }

  fun handleCancellationDisplayed(
    msg: ProtocolMessage.CancellationDisplayed,
    activeControllerSessionId: String,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (msg.sessionId != activeControllerSessionId) return
    val cur = _telemetry.value
    if (msg.seq != cur.activeSeq) return
    ackTimeoutJob?.cancel()
    ackTimeoutJob = null
    val rttMs =
      if (pushMonoNanos > 0L) ((System.nanoTime() - pushMonoNanos) / 1_000_000L).coerceAtLeast(1L)
      else null
    val activeQ = cur.activeQuestion ?: return
    val totalMs = activeQ.durationSeconds * 1000L
    _telemetry.update {
      if (it.status == CancellationSyncStatus.PENDING || it.status == CancellationSyncStatus.RETRYING) {
        it.copy(
          status = CancellationSyncStatus.ACTIVE,
          remainingMs = totalMs,
          displayRttMs = rttMs
        )
      } else {
        it
      }
    }
    startControllerCountdown(msg.seq, totalMs)
    onLog(
      LogCategory.PROTO,
      "Display confirmed CANCELLATION_DISPLAYED q=${msg.questionId}#${msg.seq} rtt=${rttMs ?: "-"}ms"
    )
  }

  private fun startControllerCountdown(seq: Long, totalMs: Long) {
    controllerCountdownJob?.cancel()
    controllerCountdownJob =
      scope.launch {
        val startNanos = System.nanoTime()
        while (true) {
          val cur = _telemetry.value
          if (cur.activeSeq != seq || cur.status != CancellationSyncStatus.ACTIVE) break
          val elapsed = (System.nanoTime() - startNanos) / 1_000_000L
          val rem = (totalMs - elapsed).coerceAtLeast(0L)
          _telemetry.update {
            if (it.activeSeq == seq && it.status == CancellationSyncStatus.ACTIVE) {
              it.copy(remainingMs = minOf(it.remainingMs, rem))
            } else {
              it
            }
          }
          if (rem <= 0L) break
          delay(200L)
        }
      }
  }

  fun handleStrokeDelta(
    msg: ProtocolMessage.CancellationStrokeDelta,
    activeControllerSessionId: String
  ) {
    if (msg.sessionId != activeControllerSessionId) return
    val cur = _telemetry.value
    if (msg.seq != cur.activeSeq || cur.status == CancellationSyncStatus.PAUSED || cur.status == CancellationSyncStatus.GRADED) {
      return
    }
    val activeQ = cur.activeQuestion ?: return
    _telemetry.update { prev ->
      val updatedStrokes = mergeStrokeDelta(prev.liveStrokes, msg)
      val autoMarked =
        (msg.markedTileIndices.toSet() +
          CancellationGeometry.hitTestTileIndices(updatedStrokes, activeQ))
      val eval = CancellationGeometry.evaluateBoard(activeQ, autoMarked, autoMarked)
      prev.copy(
        status = CancellationSyncStatus.ACTIVE,
        remainingMs = msg.remainingMs.coerceAtMost(prev.remainingMs.takeIf { it > 0L } ?: msg.remainingMs),
        liveStrokes = updatedStrokes,
        evaluation = eval
      )
    }
  }

  private fun mergeStrokeDelta(
    existing: List<DrawingStroke>,
    msg: ProtocolMessage.CancellationStrokeDelta
  ): List<DrawingStroke> {
    val list = existing.toMutableList()
    val idx = list.indexOfFirst { it.strokeId == msg.strokeId }
    if (idx >= 0) {
      val old = list[idx]
      list[idx] = old.copy(points = old.points + msg.points)
    } else {
      list.add(
        DrawingStroke(
          strokeId = msg.strokeId,
          colorHex = msg.colorHex,
          strokeWidthNorm = msg.strokeWidthNorm,
          pointerType = msg.pointerType,
          points = msg.points
        )
      )
    }
    return list
  }

  fun handleCanvasAction(
    msg: ProtocolMessage.CancellationCanvasAction,
    activeControllerSessionId: String,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (msg.sessionId != activeControllerSessionId) return
    val cur = _telemetry.value
    if (msg.seq != cur.activeSeq || cur.status == CancellationSyncStatus.PAUSED || cur.status == CancellationSyncStatus.GRADED) {
      return
    }
    val activeQ = cur.activeQuestion ?: return
    _telemetry.update { prev ->
      val updatedStrokes =
        when (msg.action) {
          "UNDO" -> if (prev.liveStrokes.isNotEmpty()) prev.liveStrokes.dropLast(1) else prev.liveStrokes
          "CLEAR" -> emptyList()
          else -> prev.liveStrokes
        }
      val autoMarked =
        if (msg.markedTileIndices.isNotEmpty() || updatedStrokes.isEmpty()) {
          msg.markedTileIndices.toSet()
        } else {
          CancellationGeometry.hitTestTileIndices(updatedStrokes, activeQ)
        }
      prev.copy(
        liveStrokes = updatedStrokes,
        evaluation = CancellationGeometry.evaluateBoard(activeQ, autoMarked, autoMarked)
      )
    }
    onLog(LogCategory.PROTO, "Display cancellation action=${msg.action} q=${msg.questionId}#${msg.seq}")
  }

  fun handleFinish(
    msg: ProtocolMessage.CancellationFinish,
    activeControllerSessionId: String,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (msg.sessionId != activeControllerSessionId) return
    val cur = _telemetry.value
    if (msg.seq != cur.activeSeq) return
    val activeQ = cur.activeQuestion ?: return

    controllerCountdownJob?.cancel()
    controllerCountdownJob = null
    ackTimeoutJob?.cancel()
    ackTimeoutJob = null

    if (cur.status != CancellationSyncStatus.PAUSED && cur.status != CancellationSyncStatus.GRADED) {
      lastFinishDurationMs = msg.durationMs
      lastFinishStylusPointCount = msg.stylusPointCount
      val autoMarked =
        msg.markedTileIndices.toSet() +
          CancellationGeometry.hitTestTileIndices(cur.liveStrokes, activeQ)
      val eval = CancellationGeometry.evaluateBoard(activeQ, autoMarked, autoMarked)
      _telemetry.update { prev ->
        prev.copy(
          status = CancellationSyncStatus.PAUSED,
          remainingMs = 0L,
          evaluation = eval,
          manualFinalScore = eval.suggestedScore
        )
      }
      onLog(
        LogCategory.PROTO,
        "Cancellation paused q=${msg.questionId}#${msg.seq}: autoCorrect=${eval.autoCorrectCount}/${eval.totalTargets}, autoWrong=${eval.autoWrongCount}"
      )
    }

    val ack =
      ProtocolMessage.CancellationFinishAck(
        sessionId = msg.sessionId,
        messageId = msg.messageId,
        seq = msg.seq,
        questionId = msg.questionId,
        status = "paused"
      )
    scope.launch(Dispatchers.IO) {
      sendLine(ProtocolCodec.encodeLine(ack))
    }
  }

  /** Controller examiner manually toggles a tile's marked state during post-pause review. */
  fun toggleTileAdjustment(tileIndex: Int) {
    val cur = _telemetry.value
    val activeQ = cur.activeQuestion ?: return
    if (cur.status != CancellationSyncStatus.PAUSED && cur.status != CancellationSyncStatus.GRADED) {
      return
    }
    if (tileIndex !in 0 until activeQ.effectiveItems.size) return
    val prevEff = cur.evaluation.effectiveMarkedIndices.toMutableSet()
    if (!prevEff.add(tileIndex)) {
      prevEff.remove(tileIndex)
    }
    val nextEval =
      CancellationGeometry.evaluateBoard(
        question = activeQ,
        autoMarkedIndices = cur.evaluation.autoMarkedIndices,
        effectiveMarkedIndices = prevEff
      )
    _telemetry.update {
      it.copy(
        evaluation = nextEval,
        manualFinalScore = nextEval.suggestedScore
      )
    }
  }

  fun resetManualAdjustments() {
    val cur = _telemetry.value
    val activeQ = cur.activeQuestion ?: return
    if (cur.status != CancellationSyncStatus.PAUSED && cur.status != CancellationSyncStatus.GRADED) {
      return
    }
    val auto = cur.evaluation.autoMarkedIndices
    val nextEval = CancellationGeometry.evaluateBoard(activeQ, auto, auto)
    _telemetry.update {
      it.copy(
        evaluation = nextEval,
        manualFinalScore = nextEval.suggestedScore
      )
    }
  }

  fun adjustFinalScore(delta: Int) {
    val cur = _telemetry.value
    if (cur.status != CancellationSyncStatus.PAUSED && cur.status != CancellationSyncStatus.GRADED) {
      return
    }
    val upper = maxOf(cur.evaluation.maxScore, 100)
    _telemetry.update {
      it.copy(manualFinalScore = (it.manualFinalScore + delta).coerceIn(0, upper))
    }
  }

  fun confirmFinalGrade(
    sessionId: String,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    val cur = _telemetry.value
    val activeQ = cur.activeQuestion ?: return
    if (cur.status != CancellationSyncStatus.PAUSED && cur.status != CancellationSyncStatus.GRADED) {
      return
    }
    val eval = cur.evaluation
    val finalScore = cur.manualFinalScore.coerceAtLeast(0)
    val nowMs = System.currentTimeMillis()
    val existingIdx = cur.records.indexOfFirst { it.seq == cur.activeSeq && it.questionId == activeQ.questionId }
    val item =
      CancellationRecordItem(
        id = if (existingIdx >= 0) cur.records[existingIdx].id else recordIdGen.incrementAndGet(),
        seq = cur.activeSeq,
        questionId = activeQ.questionId,
        title = activeQ.title,
        layoutMode = activeQ.layoutMode,
        boardAspectRatio = activeQ.boardAspectRatio,
        targetSymbolIds = activeQ.targetSymbolIds,
        tiles = activeQ.tiles,
        items = activeQ.effectiveItems,
        columns = activeQ.columns,
        rows = activeQ.rows,
        strokes = cur.liveStrokes,
        autoMarkedIndices = eval.autoMarkedIndices,
        finalMarkedIndices = eval.effectiveMarkedIndices,
        autoCorrectCount = eval.autoCorrectCount,
        autoWrongCount = eval.autoWrongCount,
        finalCorrectCount = eval.finalCorrectCount,
        finalWrongCount = eval.finalWrongCount,
        missedCount = eval.finalMissedCount,
        totalTargets = eval.totalTargets,
        finalScore = finalScore,
        maxScore = eval.maxScore,
        wasManuallyAdjusted = eval.wasManuallyAdjusted || finalScore != eval.suggestedScore,
        durationMs = lastFinishDurationMs,
        stylusPointCount = lastFinishStylusPointCount,
        savedAtMs = nowMs
      )

    val updatedRecords =
      if (existingIdx >= 0) {
        cur.records.toMutableList().apply { set(existingIdx, item) }
      } else {
        (listOf(item) + cur.records).take(30)
      }

    _telemetry.update {
      it.copy(
        status = CancellationSyncStatus.GRADED,
        latestRecord = item,
        records = updatedRecords
      )
    }

    onLog(
      LogCategory.PROTO,
      "Confirmed final cancellation grade q=${activeQ.questionId}#${cur.activeSeq} correct=${eval.finalCorrectCount} wrong=${eval.finalWrongCount} score=$finalScore/${eval.maxScore}"
    )

    if (isConnected()) {
      val ack =
        ProtocolMessage.CancellationFinishAck(
          sessionId = sessionId,
          messageId = UUID.randomUUID().toString(),
          seq = cur.activeSeq,
          questionId = activeQ.questionId,
          finalScore = finalScore,
          correctCount = eval.finalCorrectCount,
          wrongCount = eval.finalWrongCount,
          status = "graded"
        )
      scope.launch(Dispatchers.IO) {
        sendLine(ProtocolCodec.encodeLine(ack))
      }
    }
  }

  fun cancellationToResyncOnReconnect(): CancellationQuestion? {
    val cur = _telemetry.value
    val activeQ = cur.activeQuestion ?: return null
    return if (cur.status == CancellationSyncStatus.PENDING || cur.status == CancellationSyncStatus.RETRYING) {
      activeQ
    } else {
      null
    }
  }

  // ---- Display Side ----

  fun handleShowCancellation(
    msg: ProtocolMessage.ShowCancellation,
    sequenceGuard: SessionSequenceGuard,
    sendProtocolError: (String, String) -> Unit,
    sendLine: suspend (String) -> Boolean,
    onAccepted: () -> Unit,
    onLog: (LogCategory, String) -> Unit
  ) {
    when (val check = sequenceGuard.evaluateCancellation(msg)) {
      is CancellationSequenceCheckResult.AcceptNew -> {
        countdownAndFlushJob?.cancel()
        finishRetryJob?.cancel()
        synchronized(pendingLock) { pendingDeltas.clear() }
        displayedAckedIds.clear()
        startedMessageId = null
        startMonoNanos = 0L
        activeDisplaySessionId = msg.sessionId
        activeDisplaySeq = msg.seq
        activeDisplayQuestionId = msg.question.questionId
        currentStrokeId = 0L
        finishMessageId = null

        _displayState.value =
          DisplayCancellationState(
            command =
              DisplayedCancellationCommand(
                sessionId = msg.sessionId,
                messageId = msg.messageId,
                seq = msg.seq,
                question = msg.question,
                receivedAtMs = System.currentTimeMillis()
              ),
            strokes = emptyList(),
            markedTileIndices = emptySet(),
            remainingMs = msg.question.durationSeconds * 1000L,
            isPaused = false,
            isGraded = false,
            acknowledgedByController = false,
            stylusOnly = msg.question.stylusOnly,
            rejectedTouchCount = 0
          )
        onAccepted()
        onLog(
          LogCategory.PROTO,
          "Accepted SHOW_CANCELLATION id=${msg.question.questionId} seq=${msg.seq} duration=${msg.question.durationSeconds}s"
        )
      }
      is CancellationSequenceCheckResult.DuplicateAck -> {
        val displayed =
          ProtocolMessage.CancellationDisplayed(
            sessionId = msg.sessionId,
            messageId = msg.messageId,
            seq = msg.seq,
            questionId = check.questionId
          )
        scope.launch(Dispatchers.IO) {
          sendLine(ProtocolCodec.encodeLine(displayed))
        }
      }
      is CancellationSequenceCheckResult.Reject -> {
        onLog(LogCategory.ERR, "Rejected SHOW_CANCELLATION [${check.code}]: ${check.reason}")
        if (check.code == "SESSION_MISMATCH" || check.code == "NO_ACTIVE_SESSION") {
          sendProtocolError(check.code, check.reason)
        }
      }
    }
  }

  fun confirmDisplayed(
    command: DisplayedCancellationCommand,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (displayedAckedIds.add(command.messageId) && isConnected()) {
      val ack =
        ProtocolMessage.CancellationDisplayed(
          sessionId = command.sessionId,
          messageId = command.messageId,
          seq = command.seq,
          questionId = command.question.questionId
        )
      scope.launch(Dispatchers.IO) {
        val sent = sendLine(ProtocolCodec.encodeLine(ack))
        onLog(
          LogCategory.PROTO,
          "Sent CANCELLATION_DISPLAYED q=${command.question.questionId}#${command.seq} ok=$sent"
        )
      }
    }

    if (startedMessageId == command.messageId) return
    startedMessageId = command.messageId
    startMonoNanos = System.nanoTime()
    val totalMs = command.question.durationSeconds * 1000L

    countdownAndFlushJob?.cancel()
    countdownAndFlushJob =
      scope.launch {
        while (true) {
          val cur = _displayState.value
          if (cur.command?.messageId != command.messageId) break
          val elapsed = (System.nanoTime() - startMonoNanos) / 1_000_000L
          val rem = (totalMs - elapsed).coerceAtLeast(0L)
          _displayState.update {
            if (it.command?.messageId == command.messageId && !it.isPaused) {
              it.copy(remainingMs = rem)
            } else {
              it
            }
          }
          flushPendingDeltas(command.sessionId, command.seq, command.question.questionId, rem, sendLine)
          if (rem <= 0L) {
            finalizeDisplayAndPause(command, totalMs, isConnected, sendLine, onLog)
            break
          }
          delay(50L)
        }
      }
  }

  fun startStroke(
    point: DrawingPoint,
    colorHex: String,
    strokeWidthNorm: Float,
    pointerType: String
  ): Long? {
    val cur = _displayState.value
    val q = cur.command?.question ?: return null
    if (cur.isPaused) return null
    val sid = strokeIdGen.incrementAndGet()
    currentStrokeId = sid
    val cleanPt = DrawingPoint(point.x.coerceIn(0f, 1f), point.y.coerceIn(0f, 1f), point.p.coerceIn(0f, 1f))
    val newStroke =
      DrawingStroke(
        strokeId = sid,
        colorHex = colorHex,
        strokeWidthNorm = strokeWidthNorm,
        pointerType = pointerType,
        points = listOf(cleanPt)
      )
    _displayState.update {
      if (it.isPaused) it
      else {
        val nextStrokes = it.strokes + newStroke
        it.copy(
          strokes = nextStrokes,
          markedTileIndices = CancellationGeometry.hitTestTileIndices(nextStrokes, q)
        )
      }
    }
    synchronized(pendingLock) {
      pendingDeltas.add(
        PendingDelta(
          strokeId = sid,
          colorHex = colorHex,
          strokeWidthNorm = strokeWidthNorm,
          pointerType = pointerType,
          points = mutableListOf(cleanPt),
          isStrokeEnd = false
        )
      )
    }
    return sid
  }

  fun appendPoints(strokeId: Long, points: List<DrawingPoint>) {
    val cur = _displayState.value
    val q = cur.command?.question ?: return
    if (cur.isPaused || points.isEmpty()) return
    val cleanPts =
      points.map { DrawingPoint(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f), it.p.coerceIn(0f, 1f)) }
    _displayState.update { state ->
      if (state.isPaused) return@update state
      val idx = state.strokes.indexOfFirst { it.strokeId == strokeId }
      if (idx < 0) return@update state
      val updated = state.strokes.toMutableList()
      val old = updated[idx]
      updated[idx] = old.copy(points = old.points + cleanPts)
      state.copy(
        strokes = updated,
        markedTileIndices = CancellationGeometry.hitTestTileIndices(updated, q)
      )
    }
    synchronized(pendingLock) {
      val pending = pendingDeltas.lastOrNull { it.strokeId == strokeId && !it.isStrokeEnd }
      if (pending != null) {
        pending.points.addAll(cleanPts)
      } else {
        val stroke = _displayState.value.strokes.firstOrNull { it.strokeId == strokeId }
        pendingDeltas.add(
          PendingDelta(
            strokeId = strokeId,
            colorHex = stroke?.colorHex ?: "#DC2626",
            strokeWidthNorm = stroke?.strokeWidthNorm ?: 0.006f,
            pointerType = stroke?.pointerType ?: "stylus",
            points = cleanPts.toMutableList(),
            isStrokeEnd = false
          )
        )
      }
    }
  }

  fun endStroke(strokeId: Long) {
    if (_displayState.value.isPaused) return
    synchronized(pendingLock) {
      val pending = pendingDeltas.lastOrNull { it.strokeId == strokeId }
      if (pending != null) {
        pending.isStrokeEnd = true
      } else {
        val stroke = _displayState.value.strokes.firstOrNull { it.strokeId == strokeId }
        if (stroke != null) {
          pendingDeltas.add(
            PendingDelta(
              strokeId = strokeId,
              colorHex = stroke.colorHex,
              strokeWidthNorm = stroke.strokeWidthNorm,
              pointerType = stroke.pointerType,
              points = mutableListOf(),
              isStrokeEnd = true
            )
          )
        }
      }
    }
    if (currentStrokeId == strokeId) {
      currentStrokeId = 0L
    }
  }

  fun undoLastStroke(sendLine: suspend (String) -> Boolean) {
    val cur = _displayState.value
    val cmd = cur.command ?: return
    if (cur.isPaused || cur.strokes.isEmpty()) return
    val removedId = cur.strokes.last().strokeId
    val nextStrokes = cur.strokes.dropLast(1)
    val nextMarked = CancellationGeometry.hitTestTileIndices(nextStrokes, cmd.question)
    synchronized(pendingLock) { pendingDeltas.removeAll { it.strokeId == removedId } }
    _displayState.update {
      it.copy(strokes = nextStrokes, markedTileIndices = nextMarked)
    }
    val actionMsg =
      ProtocolMessage.CancellationCanvasAction(
        sessionId = cmd.sessionId,
        messageId = UUID.randomUUID().toString(),
        seq = cmd.seq,
        questionId = cmd.question.questionId,
        action = "UNDO",
        markedTileIndices = nextMarked.sorted()
      )
    scope.launch(Dispatchers.IO) {
      sendLine(ProtocolCodec.encodeLine(actionMsg))
    }
  }

  fun clearCanvas(sendLine: suspend (String) -> Boolean) {
    val cur = _displayState.value
    val cmd = cur.command ?: return
    if (cur.isPaused) return
    synchronized(pendingLock) { pendingDeltas.clear() }
    _displayState.update { it.copy(strokes = emptyList(), markedTileIndices = emptySet()) }
    val actionMsg =
      ProtocolMessage.CancellationCanvasAction(
        sessionId = cmd.sessionId,
        messageId = UUID.randomUUID().toString(),
        seq = cmd.seq,
        questionId = cmd.question.questionId,
        action = "CLEAR",
        markedTileIndices = emptyList()
      )
    scope.launch(Dispatchers.IO) {
      sendLine(ProtocolCodec.encodeLine(actionMsg))
    }
  }

  fun setStylusOnly(stylusOnly: Boolean) {
    _displayState.update { it.copy(stylusOnly = stylusOnly) }
  }

  fun recordRejectedTouch() {
    _displayState.update { it.copy(rejectedTouchCount = it.rejectedTouchCount + 1) }
  }

  private suspend fun flushPendingDeltas(
    sessionId: String,
    seq: Long,
    questionId: String,
    remainingMs: Long,
    sendLine: suspend (String) -> Boolean
  ) {
    val batch: List<PendingDelta>
    synchronized(pendingLock) {
      if (pendingDeltas.isEmpty()) return
      batch = pendingDeltas.toList()
      pendingDeltas.clear()
    }
    val markedNow = _displayState.value.markedTileIndices.sorted()
    for (item in batch) {
      val chunks =
        if (item.points.isEmpty()) listOf(emptyList())
        else item.points.chunked(40)
      chunks.forEachIndexed { idx, chunk ->
        val isLastChunk = idx == chunks.lastIndex
        val deltaMsg =
          ProtocolMessage.CancellationStrokeDelta(
            sessionId = sessionId,
            messageId = UUID.randomUUID().toString(),
            seq = seq,
            questionId = questionId,
            strokeId = item.strokeId,
            colorHex = item.colorHex,
            strokeWidthNorm = item.strokeWidthNorm,
            pointerType = item.pointerType,
            isStrokeEnd = item.isStrokeEnd && isLastChunk,
            remainingMs = remainingMs,
            points = chunk,
            markedTileIndices = markedNow
          )
        sendLine(ProtocolCodec.encodeLine(deltaMsg))
      }
    }
  }

  private suspend fun finalizeDisplayAndPause(
    command: DisplayedCancellationCommand,
    durationMs: Long,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    _displayState.update {
      if (it.command?.messageId == command.messageId) {
        it.copy(isPaused = true, remainingMs = 0L)
      } else {
        it
      }
    }
    flushPendingDeltas(command.sessionId, command.seq, command.question.questionId, 0L, sendLine)

    val state = _displayState.value
    val strokes = state.strokes
    val marked =
      CancellationGeometry.hitTestTileIndices(strokes, command.question)
    _displayState.update { it.copy(markedTileIndices = marked) }
    val pointCount = strokes.sumOf { it.points.size }
    val stylusCount = strokes.filter { it.pointerType == "stylus" }.sumOf { it.points.size }
    val msgId = finishMessageId ?: UUID.randomUUID().toString().also { finishMessageId = it }

    val finishMsg =
      ProtocolMessage.CancellationFinish(
        sessionId = command.sessionId,
        messageId = msgId,
        seq = command.seq,
        questionId = command.question.questionId,
        durationMs = durationMs,
        strokeCount = strokes.size,
        pointCount = pointCount,
        stylusPointCount = stylusCount,
        markedTileIndices = marked.sorted()
      )
    sendFinishWithRetries(finishMsg, isConnected, sendLine, onLog)
  }

  fun retrySubmitFinish(
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    val state = _displayState.value
    val cmd = state.command ?: return
    if (!state.isPaused || state.acknowledgedByController) return
    val msgId = finishMessageId ?: UUID.randomUUID().toString().also { finishMessageId = it }
    val finishMsg =
      ProtocolMessage.CancellationFinish(
        sessionId = cmd.sessionId,
        messageId = msgId,
        seq = cmd.seq,
        questionId = cmd.question.questionId,
        durationMs = cmd.question.durationSeconds * 1000L,
        strokeCount = state.strokes.size,
        pointCount = state.strokes.sumOf { it.points.size },
        stylusPointCount = state.strokes.filter { it.pointerType == "stylus" }.sumOf { it.points.size },
        markedTileIndices = state.markedTileIndices.sorted()
      )
    scope.launch {
      sendFinishWithRetries(finishMsg, isConnected, sendLine, onLog)
    }
  }

  private fun sendFinishWithRetries(
    finishMsg: ProtocolMessage.CancellationFinish,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    finishRetryJob?.cancel()
    finishRetryJob =
      scope.launch(Dispatchers.IO) {
        val line = ProtocolCodec.encodeLine(finishMsg)
        repeat(3) { attempt ->
          if (_displayState.value.acknowledgedByController) return@launch
          if (!isConnected()) return@launch
          val ok = sendLine(line)
          onLog(
            LogCategory.PROTO,
            "Sent CANCELLATION_FINISH q=${finishMsg.questionId}#${finishMsg.seq} marked=${finishMsg.markedTileIndices.size} ok=$ok (attempt=${attempt + 1})"
          )
          delay(2_500L)
        }
      }
  }

  fun handleFinishAck(
    msg: ProtocolMessage.CancellationFinishAck,
    onLog: (LogCategory, String) -> Unit
  ) {
    val cur = _displayState.value
    if (cur.command?.seq == msg.seq && cur.command.question.questionId == msg.questionId) {
      finishRetryJob?.cancel()
      finishRetryJob = null
      _displayState.update {
        val gradedNow = msg.status == "graded" || it.isGraded
        it.copy(
          acknowledgedByController = true,
          isGraded = gradedNow,
          finalScore = msg.finalScore ?: it.finalScore,
          finalCorrectCount = msg.correctCount ?: it.finalCorrectCount,
          finalWrongCount = msg.wrongCount ?: it.finalWrongCount
        )
      }
      onLog(
        LogCategory.PROTO,
        "Controller confirmed CANCELLATION_FINISH_ACK q=${msg.questionId}#${msg.seq} status=${msg.status}"
      )
    }
  }
}
