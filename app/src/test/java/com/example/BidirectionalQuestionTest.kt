package com.example

import com.example.p2p.QuestionSessionHelper
import com.example.p2p.model.DemoQuestion
import com.example.p2p.model.DemoQuestionBank
import com.example.p2p.model.DisplayContentMode
import com.example.p2p.model.ImageId
import com.example.p2p.model.QuestionDisplayAckStatus
import com.example.p2p.model.QuestionOption
import com.example.p2p.protocol.DecodeResult
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.protocol.QuestionSequenceCheckResult
import com.example.p2p.protocol.SequenceCheckResult
import com.example.p2p.protocol.SessionSequenceGuard
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BidirectionalQuestionTest {

  @Test
  fun `encode and decode bidirectional question and answer messages`() {
    val q = DemoQuestionBank.presets.first { it.questionId == "Q1" }
    val showQ =
      ProtocolMessage.ShowQuestion(
        sessionId = "sess-q1",
        messageId = "msg-q1",
        seq = 12L,
        question = q
      )
    val decodedShow = ProtocolCodec.decode(ProtocolCodec.encode(showQ))
    assertTrue(decodedShow is DecodeResult.Success)
    val parsedShow = (decodedShow as DecodeResult.Success).message as ProtocolMessage.ShowQuestion
    assertEquals(q.questionId, parsedShow.question.questionId)
    assertEquals(q.title, parsedShow.question.title)
    assertEquals(q.prompt, parsedShow.question.prompt)
    assertEquals(4, parsedShow.question.options.size)
    assertEquals("B", parsedShow.question.correctOptionId)

    val displayed =
      ProtocolMessage.QuestionDisplayed(
        sessionId = "sess-q1",
        messageId = "msg-q1",
        seq = 12L,
        questionId = q.questionId
      )
    val parsedDisp =
      (ProtocolCodec.decode(ProtocolCodec.encode(displayed)) as DecodeResult.Success).message
        as ProtocolMessage.QuestionDisplayed
    assertEquals("Q1", parsedDisp.questionId)
    assertEquals(12L, parsedDisp.seq)

    val submit =
      ProtocolMessage.SubmitAnswer(
        sessionId = "sess-q1",
        messageId = "ans-1",
        seq = 12L,
        questionId = q.questionId,
        selectedOptionId = "B",
        selectedOptionLabel = "蓝色圆形",
        responseTimeMs = 1542L,
        answeredAtMs = 1_700_000_000_000L
      )
    val parsedSubmit =
      (ProtocolCodec.decode(ProtocolCodec.encode(submit)) as DecodeResult.Success).message
        as ProtocolMessage.SubmitAnswer
    assertEquals("B", parsedSubmit.selectedOptionId)
    assertEquals("蓝色圆形", parsedSubmit.selectedOptionLabel)
    assertEquals(1542L, parsedSubmit.responseTimeMs)

    val ack =
      ProtocolMessage.AnswerAck(
        sessionId = "sess-q1",
        messageId = "ans-1",
        seq = 12L,
        questionId = q.questionId,
        selectedOptionId = "B"
      )
    val parsedAck =
      (ProtocolCodec.decode(ProtocolCodec.encode(ack)) as DecodeResult.Success).message
        as ProtocolMessage.AnswerAck
    assertEquals("ans-1", parsedAck.messageId)
    assertEquals("B", parsedAck.selectedOptionId)
  }

  @Test
  fun `encode and decode visual single-choice multi-choice and reset messages`() {
    val vq1 = DemoQuestionBank.presets.first { it.questionId == "VQ1" }
    val vq2 = DemoQuestionBank.presets.first { it.questionId == "VQ2" }

    assertFalse(vq1.allowMultiple)
    assertTrue(vq1.requiresSubmitButton)
    assertTrue(vq1.isVisualQuestion)
    assertNotNull(vq1.promptShapeKey)

    assertTrue(vq2.allowMultiple)
    assertTrue(vq2.requiresSubmitButton)
    assertEquals(listOf("A", "C"), vq2.resolvedCorrectIds)

    val decodedVq2 =
      (ProtocolCodec.decode(
        ProtocolCodec.encode(
          ProtocolMessage.ShowQuestion(
            sessionId = "sess-vq",
            messageId = "msg-vq2",
            seq = 21L,
            question = vq2
          )
        )
      ) as DecodeResult.Success).message as ProtocolMessage.ShowQuestion
    assertTrue(decodedVq2.question.allowMultiple)
    assertTrue(decodedVq2.question.requiresSubmitButton)
    assertEquals(listOf("A", "C"), decodedVq2.question.correctOptionIds)
    assertEquals("blue_circle", decodedVq2.question.options.first { it.id == "A" }.shapeKey)

    val resetMsg =
      ProtocolMessage.ResetQuestionAnswer(
        sessionId = "sess-vq",
        messageId = "rst-1",
        seq = 21L,
        questionId = "VQ2",
        resetEpoch = 2
      )
    val decodedReset =
      (ProtocolCodec.decode(ProtocolCodec.encode(resetMsg)) as DecodeResult.Success).message
        as ProtocolMessage.ResetQuestionAnswer
    assertEquals("VQ2", decodedReset.questionId)
    assertEquals(21L, decodedReset.seq)
    assertEquals(2, decodedReset.resetEpoch)

    val multiSubmit =
      ProtocolMessage.SubmitAnswer(
        sessionId = "sess-vq",
        messageId = "ans-vq2",
        seq = 21L,
        questionId = "VQ2",
        selectedOptionId = "A,C",
        selectedOptionLabel = "蓝色圆形、蓝色五角星",
        selectedOptionIds = listOf("A", "C"),
        attemptNumber = 3,
        responseTimeMs = 2150L,
        answeredAtMs = 1_700_000_000_500L
      )
    val parsedMulti =
      (ProtocolCodec.decode(ProtocolCodec.encode(multiSubmit)) as DecodeResult.Success).message
        as ProtocolMessage.SubmitAnswer
    assertEquals(listOf("A", "C"), parsedMulti.selectedOptionIds)
    assertEquals(3, parsedMulti.attemptNumber)
    assertEquals("A,C", parsedMulti.selectedOptionId)
  }

  @Test
  fun `reject malformed SHOW_QUESTION options negative responseTimeMs and invalid resetEpoch`() {
    val oneOptionJson =
      """{"v":1,"type":"SHOW_QUESTION","sessionId":"s1","messageId":"m1","seq":1,"payload":{"questionId":"Q1","title":"Title","prompt":"Hi","options":[{"id":"A","label":"Only one"}]}}"""
    val res1 = ProtocolCodec.decode(oneOptionJson)
    assertTrue(res1 is DecodeResult.Failure)
    assertEquals("INVALID_OPTIONS", (res1 as DecodeResult.Failure).code)

    val negativeRtJson =
      """{"v":1,"type":"SUBMIT_ANSWER","sessionId":"s1","messageId":"m2","seq":1,"payload":{"questionId":"Q1","selectedOptionId":"A","selectedOptionLabel":"Red","responseTimeMs":-5}}"""
    val res2 = ProtocolCodec.decode(negativeRtJson)
    assertTrue(res2 is DecodeResult.Failure)
    assertEquals("INVALID_RESPONSE_TIME", (res2 as DecodeResult.Failure).code)

    val badResetJson =
      """{"v":1,"type":"RESET_QUESTION_ANSWER","sessionId":"s1","messageId":"r1","seq":1,"payload":{"questionId":"VQ2","resetEpoch":0}}"""
    val res3 = ProtocolCodec.decode(badResetJson)
    assertTrue(res3 is DecodeResult.Failure)
    assertEquals("INVALID_RESET_EPOCH", (res3 as DecodeResult.Failure).code)
  }

  @Test
  fun `sequence guard shares monotonic ordering between images and questions`() {
    val guard = SessionSequenceGuard()
    guard.bindSession("sess-mix")

    val img1 =
      guard.evaluate(ProtocolMessage.ShowImage(sessionId = "sess-mix", messageId = "m1", seq = 1L, imageId = ImageId.A))
    assertTrue(img1 is SequenceCheckResult.AcceptNew)

    val q2 =
      guard.evaluateQuestion(
        ProtocolMessage.ShowQuestion(
          sessionId = "sess-mix",
          messageId = "m2",
          seq = 2L,
          question = DemoQuestionBank.presets.first { it.questionId == "Q1" }
        )
      )
    assertTrue(q2 is QuestionSequenceCheckResult.AcceptNew)

    val dupQ2 =
      guard.evaluateQuestion(
        ProtocolMessage.ShowQuestion(
          sessionId = "sess-mix",
          messageId = "m2",
          seq = 2L,
          question = DemoQuestionBank.presets.first { it.questionId == "Q1" }
        )
      )
    assertTrue(dupQ2 is QuestionSequenceCheckResult.DuplicateAck)

    val staleImg1 =
      guard.evaluate(ProtocolMessage.ShowImage(sessionId = "sess-mix", messageId = "m1", seq = 1L, imageId = ImageId.A))
    assertTrue(staleImg1 is SequenceCheckResult.Reject)
    assertEquals("STALE_SEQUENCE", (staleImg1 as SequenceCheckResult.Reject).code)
  }

  @Test
  fun `end to end bidirectional helper measures response time and deduplicates records`() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    try {
      val controllerHelper = QuestionSessionHelper(scope)
      val displayHelper = QuestionSessionHelper(scope)
      val displayGuard = SessionSequenceGuard().apply { bindSession("sess-e2e") }
      val seqGen = AtomicLong(0L)
      val sentByController = mutableListOf<String>()
      val sentByDisplay = mutableListOf<String>()

      val q1: DemoQuestion = DemoQuestionBank.presets.first { it.questionId == "Q1" }

      // 1. Controller pushes question
      controllerHelper.sendShowQuestion(
        question = q1,
        nextSeq = { seqGen.incrementAndGet() },
        sessionId = "sess-e2e",
        ackTimeoutMs = 5_000L,
        isConnected = { true },
        sendLine = { line ->
          synchronized(sentByController) { sentByController.add(line) }
          val decoded = ProtocolCodec.decode(line.trim()) as DecodeResult.Success
          val msg = decoded.message as ProtocolMessage.ShowQuestion
          displayHelper.handleShowQuestion(
            msg = msg,
            sequenceGuard = displayGuard,
            sendProtocolError = { _, _ -> },
            sendLine = { false },
            onLog = { _, _ -> }
          )
          true
        },
        onLog = { _, _ -> }
      )

      // Wait briefly for IO dispatch
      var attempts = 0
      while (displayHelper.displayedQuestion.value == null && attempts < 40) {
        delay(15L)
        attempts++
      }
      val dispCmd = displayHelper.displayedQuestion.value
      assertNotNull(dispCmd)
      assertEquals(DisplayContentMode.QUESTION, displayHelper.displayContentMode.value)

      // 2. Display confirms frame rendered -> sends QUESTION_DISPLAYED back to Controller
      displayHelper.confirmQuestionRendered(
        command = dispCmd!!,
        sendLine = { line ->
          val msg = (ProtocolCodec.decode(line.trim()) as DecodeResult.Success).message as ProtocolMessage.QuestionDisplayed
          controllerHelper.handleQuestionDisplayed(
            msg = msg,
            activeControllerSessionId = "sess-e2e",
            onLog = { _, _ -> }
          )
          true
        },
        onLog = { _, _ -> }
      )

      var waitDisplayed = 0
      while (controllerHelper.questionTelemetry.value.status != QuestionDisplayAckStatus.DISPLAYED && waitDisplayed < 40) {
        delay(20L)
        waitDisplayed++
      }
      assertEquals(QuestionDisplayAckStatus.DISPLAYED, controllerHelper.questionTelemetry.value.status)

      // 3. Participant selects option B after >= 25ms
      delay(30L)
      val optionB: QuestionOption = q1.options.first { it.id == "B" }
      displayHelper.submitAnswer(
        option = optionB,
        isConnected = { true },
        sendLine = { line ->
          synchronized(sentByDisplay) { sentByDisplay.add(line) }
          val submitMsg = (ProtocolCodec.decode(line.trim()) as DecodeResult.Success).message as ProtocolMessage.SubmitAnswer
          controllerHelper.handleSubmitAnswer(
            msg = submitMsg,
            activeControllerSessionId = "sess-e2e",
            sendLine = { ackLine ->
              val ackMsg = (ProtocolCodec.decode(ackLine.trim()) as DecodeResult.Success).message as ProtocolMessage.AnswerAck
              displayHelper.handleAnswerAck(ackMsg) { _, _ -> }
              true
            },
            onLog = { _, _ -> }
          )
          true
        },
        onLog = { _, _ -> }
      )

      var waitAck = 0
      while (displayHelper.submittedAnswer.value?.acknowledgedByController != true && waitAck < 40) {
        delay(20L)
        waitAck++
      }

      val submitted = displayHelper.submittedAnswer.value
      assertNotNull(submitted)
      assertTrue(submitted!!.acknowledgedByController)
      assertEquals("B", submitted.selectedOptionId)
      assertTrue("responseTimeMs should be >= 20ms but was ${submitted.responseTimeMs}", submitted.responseTimeMs >= 20L)

      val ctrlState = controllerHelper.questionTelemetry.value
      assertEquals(QuestionDisplayAckStatus.ANSWERED, ctrlState.status)
      assertEquals(1, ctrlState.answerRecords.size)
      val rec = ctrlState.latestAnswer!!
      assertEquals("B", rec.selectedOptionId)
      assertEquals(true, rec.isCorrect)
      assertEquals(submitted.responseTimeMs, rec.responseTimeMs)

      // 4. Duplicate SUBMIT_ANSWER should not create a second record
      val dupMsg =
        ProtocolMessage.SubmitAnswer(
          sessionId = "sess-e2e",
          messageId = submitted.messageId,
          seq = submitted.seq,
          questionId = submitted.questionId,
          selectedOptionId = submitted.selectedOptionId,
          selectedOptionLabel = submitted.selectedOptionLabel,
          responseTimeMs = submitted.responseTimeMs,
          answeredAtMs = submitted.submittedAtMs
        )
      var ackResent = false
      controllerHelper.handleSubmitAnswer(
        msg = dupMsg,
        activeControllerSessionId = "sess-e2e",
        sendLine = {
          ackResent = true
          true
        },
        onLog = { _, _ -> }
      )
      var waitDupAck = 0
      while (!ackResent && waitDupAck < 40) {
        delay(20L)
        waitDupAck++
      }
      assertTrue(ackResent)
      assertEquals(1, controllerHelper.questionTelemetry.value.answerRecords.size)

      // 5. Clear records works
      controllerHelper.clearRecords()
      assertNull(controllerHelper.questionTelemetry.value.latestAnswer)
      assertFalse(controllerHelper.questionTelemetry.value.answerRecords.isNotEmpty())
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun `visual multi-choice reset unlocks display and records final response time`() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    try {
      val controllerHelper = QuestionSessionHelper(scope)
      val displayHelper = QuestionSessionHelper(scope)
      val displayGuard = SessionSequenceGuard().apply { bindSession("sess-vq2") }
      val seqGen = AtomicLong(10L)

      val vq2: DemoQuestion = DemoQuestionBank.presets.first { it.questionId == "VQ2" }

      // 1. Controller sends VQ2
      controllerHelper.sendShowQuestion(
        question = vq2,
        nextSeq = { seqGen.incrementAndGet() },
        sessionId = "sess-vq2",
        ackTimeoutMs = 5_000L,
        isConnected = { true },
        sendLine = { line ->
          val msg = (ProtocolCodec.decode(line.trim()) as DecodeResult.Success).message as ProtocolMessage.ShowQuestion
          displayHelper.handleShowQuestion(
            msg = msg,
            sequenceGuard = displayGuard,
            sendProtocolError = { _, _ -> },
            sendLine = { false },
            onLog = { _, _ -> }
          )
          true
        },
        onLog = { _, _ -> }
      )

      var waitQ = 0
      while (displayHelper.displayedQuestion.value == null && waitQ < 40) {
        delay(15L)
        waitQ++
      }
      val cmd0 = displayHelper.displayedQuestion.value!!
      assertEquals(0, cmd0.resetEpoch)

      displayHelper.confirmQuestionRendered(
        command = cmd0,
        sendLine = { line ->
          val msg = (ProtocolCodec.decode(line.trim()) as DecodeResult.Success).message as ProtocolMessage.QuestionDisplayed
          controllerHelper.handleQuestionDisplayed(msg, "sess-vq2") { _, _ -> }
          true
        },
        onLog = { _, _ -> }
      )

      var waitD0 = 0
      while (controllerHelper.questionTelemetry.value.status != QuestionDisplayAckStatus.DISPLAYED && waitD0 < 40) {
        delay(15L)
        waitD0++
      }

      // 2. Display submits wrong multi-choice answer [A, D]
      delay(20L)
      val optA = vq2.options.first { it.id == "A" }
      val optC = vq2.options.first { it.id == "C" }
      val optD = vq2.options.first { it.id == "D" }
      displayHelper.submitSelectedOptions(
        options = listOf(optD, optA),
        isConnected = { true },
        sendLine = { line ->
          val submitMsg = (ProtocolCodec.decode(line.trim()) as DecodeResult.Success).message as ProtocolMessage.SubmitAnswer
          controllerHelper.handleSubmitAnswer(
            msg = submitMsg,
            activeControllerSessionId = "sess-vq2",
            sendLine = { ackLine ->
              val ack = (ProtocolCodec.decode(ackLine.trim()) as DecodeResult.Success).message as ProtocolMessage.AnswerAck
              displayHelper.handleAnswerAck(ack) { _, _ -> }
              true
            },
            onLog = { _, _ -> }
          )
          true
        },
        onLog = { _, _ -> }
      )

      var waitFirstAck = 0
      while (displayHelper.submittedAnswer.value?.acknowledgedByController != true && waitFirstAck < 40) {
        delay(15L)
        waitFirstAck++
      }
      val firstRec = controllerHelper.questionTelemetry.value.latestAnswer!!
      assertEquals(1, firstRec.attemptNumber)
      assertEquals(listOf("A", "D"), firstRec.selectedOptionIds)
      assertEquals(false, firstRec.isCorrect)
      assertFalse(firstRec.wasReset)

      // 3. Controller triggers resetCurrentQuestionAnswer
      controllerHelper.resetCurrentQuestionAnswer(
        sessionId = "sess-vq2",
        ackTimeoutMs = 5_000L,
        isConnected = { true },
        sendLine = { line ->
          val resetMsg = (ProtocolCodec.decode(line.trim()) as DecodeResult.Success).message as ProtocolMessage.ResetQuestionAnswer
          displayHelper.handleResetQuestionAnswer(
            msg = resetMsg,
            sequenceGuard = displayGuard,
            sendProtocolError = { _, _ -> },
            sendLine = { false },
            onLog = { _, _ -> }
          )
          true
        },
        onLog = { _, _ -> }
      )

      var waitUnlock = 0
      while ((displayHelper.displayedQuestion.value?.resetEpoch ?: 0) < 1 && waitUnlock < 40) {
        delay(15L)
        waitUnlock++
      }
      assertNull(displayHelper.submittedAnswer.value)
      val cmd1 = displayHelper.displayedQuestion.value!!
      assertEquals(1, cmd1.resetEpoch)
      assertEquals(1, controllerHelper.questionTelemetry.value.resetEpoch)
      assertTrue(controllerHelper.questionTelemetry.value.answerRecords.first().wasReset)

      // 4. Display confirms re-rendered question after reset
      displayHelper.confirmQuestionRendered(
        command = cmd1,
        sendLine = { line ->
          val msg = (ProtocolCodec.decode(line.trim()) as DecodeResult.Success).message as ProtocolMessage.QuestionDisplayed
          controllerHelper.handleQuestionDisplayed(msg, "sess-vq2") { _, _ -> }
          true
        },
        onLog = { _, _ -> }
      )

      var waitD1 = 0
      while ((controllerHelper.questionTelemetry.value.status != QuestionDisplayAckStatus.DISPLAYED ||
          controllerHelper.questionTelemetry.value.resetPendingAck) && waitD1 < 40) {
        delay(15L)
        waitD1++
      }
      assertEquals(QuestionDisplayAckStatus.DISPLAYED, controllerHelper.questionTelemetry.value.status)
      assertFalse(controllerHelper.questionTelemetry.value.resetPendingAck)

      // 5. Display waits >= 25ms and submits final correct answer [A, C]
      delay(30L)
      displayHelper.submitSelectedOptions(
        options = listOf(optC, optA),
        isConnected = { true },
        sendLine = { line ->
          val submitMsg = (ProtocolCodec.decode(line.trim()) as DecodeResult.Success).message as ProtocolMessage.SubmitAnswer
          controllerHelper.handleSubmitAnswer(
            msg = submitMsg,
            activeControllerSessionId = "sess-vq2",
            sendLine = { ackLine ->
              val ack = (ProtocolCodec.decode(ackLine.trim()) as DecodeResult.Success).message as ProtocolMessage.AnswerAck
              displayHelper.handleAnswerAck(ack) { _, _ -> }
              true
            },
            onLog = { _, _ -> }
          )
          true
        },
        onLog = { _, _ -> }
      )

      var waitSecondAck = 0
      while (displayHelper.submittedAnswer.value?.acknowledgedByController != true && waitSecondAck < 40) {
        delay(15L)
        waitSecondAck++
      }

      val finalSub = displayHelper.submittedAnswer.value!!
      assertEquals(2, finalSub.attemptNumber)
      assertEquals(listOf("A", "C"), finalSub.selectedOptionIds)
      assertTrue(finalSub.responseTimeMs >= 20L)

      val telemetry = controllerHelper.questionTelemetry.value
      assertEquals(QuestionDisplayAckStatus.ANSWERED, telemetry.status)
      assertEquals(2, telemetry.answerRecords.size)
      val finalRec = telemetry.latestAnswer!!
      assertEquals(2, finalRec.attemptNumber)
      assertEquals(listOf("A", "C"), finalRec.selectedOptionIds)
      assertEquals(true, finalRec.isCorrect)
      assertFalse(finalRec.wasReset)
      assertEquals(finalSub.responseTimeMs, finalRec.responseTimeMs)
      assertTrue(telemetry.answerRecords[1].wasReset)
    } finally {
      scope.cancel()
    }
  }
}
