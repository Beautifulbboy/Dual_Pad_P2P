package com.example.p2p

import com.example.p2p.model.ControllerQuestionTelemetry
import com.example.p2p.model.DemoQuestion
import com.example.p2p.model.DisplayContentMode
import com.example.p2p.model.DisplayedQuestionCommand
import com.example.p2p.model.LogCategory
import com.example.p2p.model.QuestionAnswerRecord
import com.example.p2p.model.QuestionDisplayAckStatus
import com.example.p2p.model.QuestionOption
import com.example.p2p.model.SubmittedAnswerState
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.protocol.QuestionSequenceCheckResult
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
 * Shared bidirectional Question -> Display Selection -> Answer & Response-Time Recording
 * state coordinator used by both Wi-Fi Direct (DemoSession) and Wired (WiredSession).
 */
class QuestionSessionHelper(
  private val scope: CoroutineScope
) {
  private val recordIdGen = AtomicLong(0L)
  private val displayedAckedIds: MutableSet<String> = Collections.synchronizedSet(HashSet())
  private val recordedAnswerKeys: MutableSet<String> = Collections.synchronizedSet(HashSet())

  private val _questionTelemetry = MutableStateFlow(ControllerQuestionTelemetry())
  val questionTelemetry: StateFlow<ControllerQuestionTelemetry> = _questionTelemetry.asStateFlow()

  private val _displayedQuestion = MutableStateFlow<DisplayedQuestionCommand?>(null)
  val displayedQuestion: StateFlow<DisplayedQuestionCommand?> = _displayedQuestion.asStateFlow()

  private val _submittedAnswer = MutableStateFlow<SubmittedAnswerState?>(null)
  val submittedAnswer: StateFlow<SubmittedAnswerState?> = _submittedAnswer.asStateFlow()

  private val _displayContentMode = MutableStateFlow(DisplayContentMode.NONE)
  val displayContentMode: StateFlow<DisplayContentMode> = _displayContentMode.asStateFlow()

  @Volatile var lastPushedMode: DisplayContentMode = DisplayContentMode.NONE
    private set

  @Volatile private var questionPushMonoNanos: Long = 0L
  @Volatile private var questionRenderedMonoNanos: Long = 0L
  @Volatile private var renderedQuestionMessageId: String? = null
  @Volatile private var questionAckTimeoutJob: Job? = null
  @Volatile private var answerAckRetryJob: Job? = null

  fun markImagePushed() {
    lastPushedMode = DisplayContentMode.IMAGE
  }

  fun markImageAccepted() {
    _displayContentMode.value = DisplayContentMode.IMAGE
  }

  fun clearRecords() {
    recordedAnswerKeys.clear()
    _questionTelemetry.update { it.copy(latestAnswer = null, answerRecords = emptyList()) }
  }

  fun cancelTimers() {
    questionAckTimeoutJob?.cancel()
    questionAckTimeoutJob = null
    answerAckRetryJob?.cancel()
    answerAckRetryJob = null
  }

  fun resetAll(preserveDisplayContent: Boolean) {
    cancelTimers()
    if (!preserveDisplayContent) {
      lastPushedMode = DisplayContentMode.NONE
      displayedAckedIds.clear()
      recordedAnswerKeys.clear()
      questionPushMonoNanos = 0L
      questionRenderedMonoNanos = 0L
      renderedQuestionMessageId = null
      _questionTelemetry.value = ControllerQuestionTelemetry()
      _displayedQuestion.value = null
      _submittedAnswer.value = null
      _displayContentMode.value = DisplayContentMode.NONE
    }
  }

  // ---- Controller Side ----

  fun sendShowQuestion(
    question: DemoQuestion,
    nextSeq: () -> Long,
    sessionId: String,
    ackTimeoutMs: Long,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit,
    attempt: Int = 0
  ) {
    if (!isConnected()) {
      onLog(LogCategory.ERR, "Ignored sendShowQuestion(${question.questionId}): channel not ready")
      return
    }
    lastPushedMode = DisplayContentMode.QUESTION
    val seq = nextSeq()
    val messageId = UUID.randomUUID().toString()
    val nowMs = System.currentTimeMillis()
    questionPushMonoNanos = System.nanoTime()

    val msg =
      ProtocolMessage.ShowQuestion(
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        question = question
      )

    _questionTelemetry.update { prev ->
      prev.copy(
        activeQuestion = question,
        activeSeq = seq,
        resetEpoch = 0,
        resetPendingAck = false,
        pushedAtMs = nowMs,
        displayRttMs = if (attempt == 0) null else prev.displayRttMs,
        latestAnswer = if (attempt == 0) null else prev.latestAnswer,
        status =
          if (attempt == 0) QuestionDisplayAckStatus.PENDING
          else QuestionDisplayAckStatus.RETRYING
      )
    }

    questionAckTimeoutJob?.cancel()
    scope.launch(Dispatchers.IO) {
      val sent = sendLine(ProtocolCodec.encodeLine(msg))
      if (!sent) {
        onLog(LogCategory.ERR, "Failed to send SHOW_QUESTION(${question.questionId}, seq=$seq)")
        _questionTelemetry.update { it.copy(status = QuestionDisplayAckStatus.FAILED) }
        return@launch
      }
      onLog(
        LogCategory.PROTO,
        "Sent SHOW_QUESTION id=${question.questionId} seq=$seq multi=${question.allowMultiple} (attempt=${attempt + 1})"
      )
    }

    questionAckTimeoutJob =
      scope.launch {
        delay(ackTimeoutMs)
        val cur = _questionTelemetry.value
        val waitingDisplay =
          cur.activeSeq == seq &&
            !cur.resetPendingAck &&
            (cur.status == QuestionDisplayAckStatus.PENDING ||
              cur.status == QuestionDisplayAckStatus.RETRYING)
        if (!waitingDisplay) return@launch

        val targetQ = cur.activeQuestion
        if (attempt < 2 && targetQ != null && isConnected()) {
          onLog(
            LogCategory.ERR,
            "SHOW_QUESTION ACK timeout (>${ackTimeoutMs}ms) for seq=$seq; retrying..."
          )
          sendShowQuestion(
            question = targetQ,
            nextSeq = nextSeq,
            sessionId = sessionId,
            ackTimeoutMs = ackTimeoutMs,
            isConnected = isConnected,
            sendLine = sendLine,
            onLog = onLog,
            attempt = attempt + 1
          )
        } else {
          onLog(LogCategory.ERR, "SHOW_QUESTION confirmation failed after retries")
          _questionTelemetry.update { it.copy(status = QuestionDisplayAckStatus.FAILED) }
        }
      }
  }

  fun resetCurrentQuestionAnswer(
    sessionId: String,
    ackTimeoutMs: Long,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit,
    retryEpoch: Int? = null,
    attempt: Int = 0
  ) {
    val cur = _questionTelemetry.value
    val activeQ = cur.activeQuestion
    if (!isConnected() || activeQ == null || cur.activeSeq <= 0L) {
      onLog(LogCategory.ERR, "Ignored resetCurrentQuestionAnswer: no active question or channel not ready")
      return
    }
    val seq = cur.activeSeq
    val targetEpoch = retryEpoch ?: (cur.resetEpoch + 1)
    val messageId = UUID.randomUUID().toString()
    questionPushMonoNanos = System.nanoTime()

    val msg =
      ProtocolMessage.ResetQuestionAnswer(
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = activeQ.questionId,
        resetEpoch = targetEpoch
      )

    _questionTelemetry.update { prev ->
      val updatedRecords =
        prev.answerRecords.map { rec ->
          if (rec.seq == seq && rec.questionId == activeQ.questionId && !rec.wasReset) {
            rec.copy(wasReset = true)
          } else {
            rec
          }
        }
      prev.copy(
        resetEpoch = targetEpoch,
        resetPendingAck = true,
        latestAnswer = null,
        answerRecords = updatedRecords,
        status =
          if (attempt == 0) QuestionDisplayAckStatus.PENDING
          else QuestionDisplayAckStatus.RETRYING
      )
    }

    questionAckTimeoutJob?.cancel()
    scope.launch(Dispatchers.IO) {
      val sent = sendLine(ProtocolCodec.encodeLine(msg))
      if (!sent) {
        onLog(LogCategory.ERR, "Failed to send RESET_QUESTION_ANSWER(${activeQ.questionId}, seq=$seq, epoch=$targetEpoch)")
        _questionTelemetry.update { it.copy(status = QuestionDisplayAckStatus.FAILED, resetPendingAck = false) }
        return@launch
      }
      onLog(
        LogCategory.PROTO,
        "Sent RESET_QUESTION_ANSWER id=${activeQ.questionId} seq=$seq resetEpoch=$targetEpoch (attempt=${attempt + 1})"
      )
    }

    questionAckTimeoutJob =
      scope.launch {
        delay(ackTimeoutMs)
        val latest = _questionTelemetry.value
        val stillWaiting =
          latest.activeSeq == seq &&
            latest.resetEpoch == targetEpoch &&
            latest.resetPendingAck
        if (!stillWaiting) return@launch

        if (attempt < 2 && isConnected()) {
          onLog(LogCategory.ERR, "RESET_QUESTION_ANSWER ACK timeout for seq=$seq epoch=$targetEpoch; retrying...")
          resetCurrentQuestionAnswer(
            sessionId = sessionId,
            ackTimeoutMs = ackTimeoutMs,
            isConnected = isConnected,
            sendLine = sendLine,
            onLog = onLog,
            retryEpoch = targetEpoch,
            attempt = attempt + 1
          )
        } else {
          onLog(LogCategory.ERR, "RESET_QUESTION_ANSWER confirmation failed after retries")
          _questionTelemetry.update { it.copy(status = QuestionDisplayAckStatus.FAILED, resetPendingAck = false) }
        }
      }
  }

  fun handleQuestionDisplayed(
    msg: ProtocolMessage.QuestionDisplayed,
    activeControllerSessionId: String,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (msg.sessionId != activeControllerSessionId) return
    val cur = _questionTelemetry.value
    if (msg.seq < cur.activeSeq) return
    if (msg.seq == cur.activeSeq && msg.resetEpoch >= cur.resetEpoch) {
      questionAckTimeoutJob?.cancel()
      questionAckTimeoutJob = null
      val rttMs =
        if (questionPushMonoNanos > 0L) {
          ((System.nanoTime() - questionPushMonoNanos) / 1_000_000L).coerceAtLeast(1L)
        } else {
          null
        }
      onLog(
        LogCategory.PROTO,
        "Display confirmed QUESTION_DISPLAYED id=${msg.questionId} seq=${msg.seq} resetEpoch=${msg.resetEpoch} RTT=${rttMs ?: 0}ms"
      )
      _questionTelemetry.update { prev ->
        val alreadyAnsweredThisEpoch =
          prev.status == QuestionDisplayAckStatus.ANSWERED &&
            !prev.resetPendingAck &&
            msg.resetEpoch == prev.resetEpoch
        val nextStatus =
          if (alreadyAnsweredThisEpoch) {
            QuestionDisplayAckStatus.ANSWERED
          } else {
            QuestionDisplayAckStatus.DISPLAYED
          }
        prev.copy(
          resetEpoch = msg.resetEpoch,
          resetPendingAck = false,
          displayRttMs = rttMs,
          status = nextStatus
        )
      }
    }
  }

  fun handleSubmitAnswer(
    msg: ProtocolMessage.SubmitAnswer,
    activeControllerSessionId: String,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (msg.sessionId != activeControllerSessionId) {
      onLog(LogCategory.ERR, "Ignored SUBMIT_ANSWER from wrong session ${msg.sessionId}")
      return
    }

    val cur = _questionTelemetry.value
    val isStaleAttemptForActive =
      cur.activeSeq == msg.seq && msg.attemptNumber < cur.resetEpoch + 1

    val dedupKey = "${msg.seq}:${msg.questionId}:${msg.attemptNumber}"
    val isNewRecord = !isStaleAttemptForActive && recordedAnswerKeys.add(dedupKey)
    if (isNewRecord) {
      val matchingActive = cur.activeQuestion?.takeIf { it.questionId == msg.questionId }
      val title = matchingActive?.title ?: msg.questionId
      val expectedIds = matchingActive?.resolvedCorrectIds.orEmpty().map { it.uppercase() }.toSet()
      val chosenIds = msg.selectedOptionIds.map { it.uppercase() }.toSet()
      val isCorrect = if (expectedIds.isEmpty()) null else expectedIds == chosenIds
      val totalRoundTripMs =
        if (cur.activeSeq == msg.seq && questionPushMonoNanos > 0L) {
          ((System.nanoTime() - questionPushMonoNanos) / 1_000_000L).coerceAtLeast(msg.responseTimeMs)
        } else {
          null
        }
      val record =
        QuestionAnswerRecord(
          id = recordIdGen.incrementAndGet(),
          seq = msg.seq,
          questionId = msg.questionId,
          questionTitle = title,
          selectedOptionId = msg.selectedOptionId,
          selectedOptionLabel = msg.selectedOptionLabel,
          selectedOptionIds = msg.selectedOptionIds,
          attemptNumber = msg.attemptNumber,
          wasReset = false,
          isCorrect = isCorrect,
          responseTimeMs = msg.responseTimeMs,
          roundTripFromPushMs = totalRoundTripMs,
          answeredAtMs = System.currentTimeMillis()
        )
      val isForActiveAttempt = cur.activeSeq == msg.seq && msg.attemptNumber == cur.resetEpoch + 1
      if (isForActiveAttempt) {
        questionAckTimeoutJob?.cancel()
        questionAckTimeoutJob = null
      }
      _questionTelemetry.update { prev ->
        val updatedHistory =
          prev.answerRecords.map { old ->
            if (old.seq == msg.seq && old.questionId == msg.questionId && !old.wasReset) {
              old.copy(wasReset = true)
            } else {
              old
            }
          }
        val nextStatus =
          if (prev.activeSeq == msg.seq && msg.attemptNumber == prev.resetEpoch + 1) {
            QuestionDisplayAckStatus.ANSWERED
          } else {
            prev.status
          }
        prev.copy(
          resetPendingAck = if (isForActiveAttempt) false else prev.resetPendingAck,
          status = nextStatus,
          latestAnswer = record,
          answerRecords = (listOf(record) + updatedHistory).take(100)
        )
      }
      onLog(
        LogCategory.PROTO,
        "Recorded SUBMIT_ANSWER q=${msg.questionId}#${msg.seq} attempt=${msg.attemptNumber} choice=${msg.selectedOptionId} (${msg.selectedOptionLabel}) responseTime=${msg.responseTimeMs}ms"
      )
    } else {
      onLog(
        LogCategory.PROTO,
        "Duplicate/superseded SUBMIT_ANSWER q=${msg.questionId}#${msg.seq} attempt=${msg.attemptNumber}; resending ANSWER_ACK"
      )
    }

    // Always send idempotent ANSWER_ACK back to Display
    val ack =
      ProtocolMessage.AnswerAck(
        sessionId = msg.sessionId,
        messageId = msg.messageId,
        seq = msg.seq,
        questionId = msg.questionId,
        selectedOptionId = msg.selectedOptionId,
        attemptNumber = msg.attemptNumber
      )
    scope.launch(Dispatchers.IO) {
      val ok = sendLine(ProtocolCodec.encodeLine(ack))
      onLog(LogCategory.PROTO, "Sent ANSWER_ACK q=${msg.questionId}#${msg.seq} attempt=${msg.attemptNumber} ok=$ok")
    }
  }

  fun questionToResyncOnReconnect(): DemoQuestion? {
    if (lastPushedMode != DisplayContentMode.QUESTION) return null
    val cur = _questionTelemetry.value
    val activeQ = cur.activeQuestion ?: return null
    val alreadyAnsweredCurrentAttempt =
      cur.answerRecords.any {
        it.seq == cur.activeSeq &&
          it.questionId == activeQ.questionId &&
          !it.wasReset &&
          it.attemptNumber == cur.resetEpoch + 1
      }
    return if (alreadyAnsweredCurrentAttempt) null else activeQ
  }

  // ---- Display Side ----

  fun handleShowQuestion(
    msg: ProtocolMessage.ShowQuestion,
    sequenceGuard: SessionSequenceGuard,
    sendProtocolError: (String, String) -> Unit,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    when (val check = sequenceGuard.evaluateQuestion(msg)) {
      is QuestionSequenceCheckResult.AcceptNew -> {
        val cmd =
          DisplayedQuestionCommand(
            sessionId = msg.sessionId,
            messageId = msg.messageId,
            seq = msg.seq,
            question = msg.question,
            receivedAtMs = System.currentTimeMillis(),
            resetEpoch = 0
          )
        onLog(
          LogCategory.PROTO,
          "Accepted SHOW_QUESTION id=${check.questionId} seq=${check.seq} multi=${msg.question.allowMultiple} -> rendering Display UI"
        )
        answerAckRetryJob?.cancel()
        answerAckRetryJob = null
        questionRenderedMonoNanos = 0L
        renderedQuestionMessageId = null
        _submittedAnswer.value = null
        _displayedQuestion.value = cmd
        _displayContentMode.value = DisplayContentMode.QUESTION
      }
      is QuestionSequenceCheckResult.DuplicateAck -> {
        val cur = _displayedQuestion.value
        onLog(
          LogCategory.PROTO,
          "Duplicate SHOW_QUESTION seq=${check.seq}; resending QUESTION_DISPLAYED"
        )
        if (cur != null && cur.question.questionId == check.questionId) {
          scope.launch(Dispatchers.IO) {
            sendLine(
              ProtocolCodec.encodeLine(
                ProtocolMessage.QuestionDisplayed(
                  sessionId = msg.sessionId,
                  messageId = msg.messageId,
                  seq = msg.seq,
                  questionId = check.questionId,
                  resetEpoch = cur.resetEpoch
                )
              )
            )
          }
        }
      }
      is QuestionSequenceCheckResult.Reject -> {
        onLog(LogCategory.ERR, "Rejected SHOW_QUESTION [${check.code}]: ${check.reason}")
        if (check.code == "SESSION_MISMATCH" || check.code == "NO_ACTIVE_SESSION") {
          sendProtocolError(check.code, check.reason)
        }
      }
    }
  }

  fun handleResetQuestionAnswer(
    msg: ProtocolMessage.ResetQuestionAnswer,
    sequenceGuard: SessionSequenceGuard,
    sendProtocolError: (String, String) -> Unit,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    val activeSession = sequenceGuard.activeSessionId
    if (activeSession == null) {
      sendProtocolError("NO_ACTIVE_SESSION", "Handshake not completed")
      return
    }
    if (msg.sessionId != activeSession) {
      sendProtocolError("SESSION_MISMATCH", "Expected session $activeSession but got ${msg.sessionId}")
      return
    }
    val cur = _displayedQuestion.value ?: return
    if (cur.seq != msg.seq || cur.question.questionId != msg.questionId) {
      onLog(
        LogCategory.ERR,
        "Ignored RESET_QUESTION_ANSWER for q=${msg.questionId}#${msg.seq} (current=${cur.question.questionId}#${cur.seq})"
      )
      return
    }
    when {
      msg.resetEpoch > cur.resetEpoch -> {
        answerAckRetryJob?.cancel()
        answerAckRetryJob = null
        questionRenderedMonoNanos = 0L
        renderedQuestionMessageId = null
        _submittedAnswer.value = null
        _displayedQuestion.value =
          cur.copy(
            receivedAtMs = System.currentTimeMillis(),
            resetEpoch = msg.resetEpoch
          )
        _displayContentMode.value = DisplayContentMode.QUESTION
        onLog(
          LogCategory.PROTO,
          "Accepted RESET_QUESTION_ANSWER id=${msg.questionId} seq=${msg.seq} resetEpoch=${msg.resetEpoch}; unlocked Display for re-answer"
        )
      }
      msg.resetEpoch == cur.resetEpoch && _submittedAnswer.value == null -> {
        scope.launch(Dispatchers.IO) {
          sendLine(
            ProtocolCodec.encodeLine(
              ProtocolMessage.QuestionDisplayed(
                sessionId = cur.sessionId,
                messageId = cur.messageId,
                seq = cur.seq,
                questionId = cur.question.questionId,
                resetEpoch = cur.resetEpoch
              )
            )
          )
        }
      }
    }
  }

  fun confirmQuestionRendered(
    command: DisplayedQuestionCommand,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    val renderKey = "${command.messageId}#${command.resetEpoch}"
    if (renderedQuestionMessageId != renderKey) {
      renderedQuestionMessageId = renderKey
      questionRenderedMonoNanos = System.nanoTime()
    }
    if (!displayedAckedIds.add(renderKey)) return
    val ack =
      ProtocolMessage.QuestionDisplayed(
        sessionId = command.sessionId,
        messageId = command.messageId,
        seq = command.seq,
        questionId = command.question.questionId,
        resetEpoch = command.resetEpoch
      )
    scope.launch(Dispatchers.IO) {
      val sent = sendLine(ProtocolCodec.encodeLine(ack))
      onLog(
        LogCategory.PROTO,
        "Sent QUESTION_DISPLAYED(q=${command.question.questionId}, seq=${command.seq}, resetEpoch=${command.resetEpoch}, ok=$sent)"
      )
    }
  }

  fun submitAnswer(
    option: QuestionOption,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    submitSelectedOptions(
      options = listOf(option),
      isConnected = isConnected,
      sendLine = sendLine,
      onLog = onLog
    )
  }

  fun submitSelectedOptions(
    options: List<QuestionOption>,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    if (options.isEmpty()) return
    val cmd = _displayedQuestion.value ?: return
    val attemptNumber = cmd.resetEpoch + 1
    val existing = _submittedAnswer.value
    if (existing != null &&
      existing.seq == cmd.seq &&
      existing.questionId == cmd.question.questionId &&
      existing.attemptNumber == attemptNumber
    ) {
      return
    }
    val ordered =
      if (cmd.question.allowMultiple) {
        val selectedSet = options.map { it.id }.toSet()
        cmd.question.options.filter { it.id in selectedSet }.ifEmpty { options.distinctBy { it.id } }
      } else {
        listOf(options.first())
      }
    val selectedIds = ordered.map { it.id }
    val combinedId = selectedIds.joinToString(",")
    val combinedLabel = ordered.joinToString("、") { it.label }

    val renderKey = "${cmd.messageId}#${cmd.resetEpoch}"
    val responseTimeMs =
      if (questionRenderedMonoNanos > 0L && renderedQuestionMessageId == renderKey) {
        ((System.nanoTime() - questionRenderedMonoNanos) / 1_000_000L).coerceAtLeast(1L)
      } else {
        (System.currentTimeMillis() - cmd.receivedAtMs).coerceAtLeast(1L)
      }
    val nowMs = System.currentTimeMillis()
    val answerMsgId = UUID.randomUUID().toString()
    val submitted =
      SubmittedAnswerState(
        sessionId = cmd.sessionId,
        messageId = answerMsgId,
        seq = cmd.seq,
        questionId = cmd.question.questionId,
        selectedOptionId = combinedId,
        selectedOptionLabel = combinedLabel,
        selectedOptionIds = selectedIds,
        attemptNumber = attemptNumber,
        responseTimeMs = responseTimeMs,
        submittedAtMs = nowMs,
        acknowledgedByController = false
      )
    _submittedAnswer.value = submitted
    onLog(
      LogCategory.PROTO,
      "Display user submitted [$combinedId] ($combinedLabel) attempt=$attemptNumber responseTime=${responseTimeMs}ms"
    )

    dispatchSubmitAnswerWithRetries(submitted, isConnected, sendLine, onLog)
  }

  fun retrySubmitAnswer(
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    val pending = _submittedAnswer.value ?: return
    if (pending.acknowledgedByController) return
    dispatchSubmitAnswerWithRetries(pending, isConnected, sendLine, onLog)
  }

  private fun dispatchSubmitAnswerWithRetries(
    submitted: SubmittedAnswerState,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    answerAckRetryJob?.cancel()
    answerAckRetryJob =
      scope.launch {
        val msg =
          ProtocolMessage.SubmitAnswer(
            sessionId = submitted.sessionId,
            messageId = submitted.messageId,
            seq = submitted.seq,
            questionId = submitted.questionId,
            selectedOptionId = submitted.selectedOptionId,
            selectedOptionLabel = submitted.selectedOptionLabel,
            selectedOptionIds = submitted.selectedOptionIds,
            attemptNumber = submitted.attemptNumber,
            responseTimeMs = submitted.responseTimeMs,
            answeredAtMs = submitted.submittedAtMs
          )
        val encoded = ProtocolCodec.encodeLine(msg)
        for (attempt in 1..3) {
          val cur = _submittedAnswer.value
          if (cur == null || cur.messageId != submitted.messageId || cur.acknowledgedByController) {
            return@launch
          }
          if (isConnected()) {
            val sent =
              kotlinx.coroutines.withContext(Dispatchers.IO) {
                sendLine(encoded)
              }
            onLog(
              LogCategory.PROTO,
              "Sent SUBMIT_ANSWER(${submitted.questionId}#${submitted.seq}, attempt=${submitted.attemptNumber}, choice=${submitted.selectedOptionId}, rt=${submitted.responseTimeMs}ms, try=$attempt, ok=$sent)"
            )
          }
          delay(2_000L)
        }
      }
  }

  fun handleAnswerAck(
    msg: ProtocolMessage.AnswerAck,
    onLog: (LogCategory, String) -> Unit
  ) {
    val cur = _submittedAnswer.value ?: return
    if (cur.messageId == msg.messageId ||
      (cur.seq == msg.seq && cur.questionId == msg.questionId && cur.attemptNumber == msg.attemptNumber)
    ) {
      answerAckRetryJob?.cancel()
      answerAckRetryJob = null
      _submittedAnswer.value = cur.copy(acknowledgedByController = true)
      onLog(
        LogCategory.PROTO,
        "Controller confirmed ANSWER_ACK for ${msg.questionId}#${msg.seq} attempt=${msg.attemptNumber} (${msg.selectedOptionId})"
      )
    }
  }
}
