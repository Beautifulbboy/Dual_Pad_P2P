package com.example

import com.example.p2p.DrawingSessionHelper
import com.example.p2p.model.DemoDrawingBank
import com.example.p2p.model.DemoQuestionBank
import com.example.p2p.model.DrawingPoint
import com.example.p2p.model.DrawingQuestion
import com.example.p2p.model.DrawingSyncStatus
import com.example.p2p.model.ImageId
import com.example.p2p.protocol.DecodeResult
import com.example.p2p.protocol.DrawingSequenceCheckResult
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawingSessionAndProtocolTest {

  @Test
  fun `encode and decode all six drawing protocol messages with coordinate clamping`() {
    val q = DemoDrawingBank.presets.first()
    val show =
      ProtocolMessage.ShowDrawing(
        sessionId = "sess-d1",
        messageId = "msg-d1",
        seq = 5L,
        question = q
      )
    val parsedShow =
      (ProtocolCodec.decode(ProtocolCodec.encode(show)) as DecodeResult.Success).message
        as ProtocolMessage.ShowDrawing
    assertEquals(q.questionId, parsedShow.question.questionId)
    assertEquals(15, parsedShow.question.durationSeconds)
    assertTrue(parsedShow.question.stylusOnly)

    val displayed =
      ProtocolMessage.DrawingDisplayed(
        sessionId = "sess-d1",
        messageId = "msg-d1",
        seq = 5L,
        questionId = q.questionId
      )
    val parsedDisp =
      (ProtocolCodec.decode(ProtocolCodec.encode(displayed)) as DecodeResult.Success).message
        as ProtocolMessage.DrawingDisplayed
    assertEquals("D1", parsedDisp.questionId)
    assertEquals(5L, parsedDisp.seq)

    val delta =
      ProtocolMessage.DrawingStrokeDelta(
        sessionId = "sess-d1",
        messageId = "delta-1",
        seq = 5L,
        questionId = q.questionId,
        strokeId = 3L,
        colorHex = "#2563EB",
        strokeWidthNorm = 0.0055f,
        pointerType = "stylus",
        isStrokeEnd = true,
        remainingMs = 12340L,
        points = listOf(DrawingPoint(0.123456f, 0.987654f, 0.8f), DrawingPoint(0.5f, 0.5f, 0.6f))
      )
    val parsedDelta =
      (ProtocolCodec.decode(ProtocolCodec.encode(delta)) as DecodeResult.Success).message
        as ProtocolMessage.DrawingStrokeDelta
    assertEquals(3L, parsedDelta.strokeId)
    assertEquals("#2563EB", parsedDelta.colorHex)
    assertEquals("stylus", parsedDelta.pointerType)
    assertTrue(parsedDelta.isStrokeEnd)
    assertEquals(12340L, parsedDelta.remainingMs)
    assertEquals(2, parsedDelta.points.size)
    assertEquals(0.1235f, parsedDelta.points[0].x, 0.0002f)

    val action =
      ProtocolMessage.DrawingCanvasAction(
        sessionId = "sess-d1",
        messageId = "act-1",
        seq = 5L,
        questionId = q.questionId,
        action = "UNDO"
      )
    val parsedAction =
      (ProtocolCodec.decode(ProtocolCodec.encode(action)) as DecodeResult.Success).message
        as ProtocolMessage.DrawingCanvasAction
    assertEquals("UNDO", parsedAction.action)

    val finish =
      ProtocolMessage.DrawingFinish(
        sessionId = "sess-d1",
        messageId = "fin-1",
        seq = 5L,
        questionId = q.questionId,
        durationMs = 15000L,
        strokeCount = 4,
        pointCount = 120,
        stylusPointCount = 120
      )
    val parsedFinish =
      (ProtocolCodec.decode(ProtocolCodec.encode(finish)) as DecodeResult.Success).message
        as ProtocolMessage.DrawingFinish
    assertEquals(15000L, parsedFinish.durationMs)
    assertEquals(4, parsedFinish.strokeCount)
    assertEquals(120, parsedFinish.stylusPointCount)

    val finishAck =
      ProtocolMessage.DrawingFinishAck(
        sessionId = "sess-d1",
        messageId = "fin-1",
        seq = 5L,
        questionId = q.questionId,
        savedFilePath = "/tmp/drawing_5_D1.png"
      )
    val parsedAck =
      (ProtocolCodec.decode(ProtocolCodec.encode(finishAck)) as DecodeResult.Success).message
        as ProtocolMessage.DrawingFinishAck
    assertEquals("/tmp/drawing_5_D1.png", parsedAck.savedFilePath)
  }

  @Test
  fun `reject invalid drawing frames`() {
    val badStrokeId =
      """{"v":1,"type":"DRAWING_STROKE_DELTA","sessionId":"s1","messageId":"m1","seq":1,"payload":{"questionId":"D1","strokeId":0,"points":[]}}"""
    val res1 = ProtocolCodec.decode(badStrokeId)
    assertTrue(res1 is DecodeResult.Failure)
    assertEquals("INVALID_STROKE_ID", (res1 as DecodeResult.Failure).code)

    val badAction =
      """{"v":1,"type":"DRAWING_CANVAS_ACTION","sessionId":"s1","messageId":"m2","seq":1,"payload":{"questionId":"D1","action":"ROTATE"}}"""
    val res2 = ProtocolCodec.decode(badAction)
    assertTrue(res2 is DecodeResult.Failure)
    assertEquals("INVALID_CANVAS_ACTION", (res2 as DecodeResult.Failure).code)

    val badDuration =
      """{"v":1,"type":"DRAWING_FINISH","sessionId":"s1","messageId":"m3","seq":1,"payload":{"questionId":"D1","durationMs":-10}}"""
    val res3 = ProtocolCodec.decode(badDuration)
    assertTrue(res3 is DecodeResult.Failure)
    assertEquals("INVALID_DURATION", (res3 as DecodeResult.Failure).code)
  }

  @Test
  fun `sequence guard enforces monotonic ordering across images questions and drawings`() {
    val guard = SessionSequenceGuard()
    guard.bindSession("sess-mix")

    assertTrue(
      guard.evaluate(ProtocolMessage.ShowImage(sessionId = "sess-mix", messageId = "m1", seq = 1L, imageId = ImageId.A))
        is SequenceCheckResult.AcceptNew
    )
    assertTrue(
      guard.evaluateQuestion(
        ProtocolMessage.ShowQuestion(
          sessionId = "sess-mix",
          messageId = "m2",
          seq = 2L,
          question = DemoQuestionBank.presets.first()
        )
      ) is QuestionSequenceCheckResult.AcceptNew
    )
    val draw3 =
      ProtocolMessage.ShowDrawing(
        sessionId = "sess-mix",
        messageId = "m3",
        seq = 3L,
        question = DemoDrawingBank.presets.first()
      )
    assertTrue(guard.evaluateDrawing(draw3) is DrawingSequenceCheckResult.AcceptNew)
    assertTrue(guard.evaluateDrawing(draw3) is DrawingSequenceCheckResult.DuplicateAck)

    val staleDraw =
      ProtocolMessage.ShowDrawing(
        sessionId = "sess-mix",
        messageId = "m0",
        seq = 2L,
        question = DemoDrawingBank.presets.first()
      )
    val rejected = guard.evaluateDrawing(staleDraw)
    assertTrue(rejected is DrawingSequenceCheckResult.Reject)
    assertEquals("STALE_SEQUENCE", (rejected as DrawingSequenceCheckResult.Reject).code)
  }

  @Test
  fun `end to end timed drawing streams deltas handles undo and saves final result on timeout`() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    try {
      val controllerHelper = DrawingSessionHelper(scope, appContext = null)
      val displayHelper = DrawingSessionHelper(scope, appContext = null)
      val displayGuard = SessionSequenceGuard().apply { bindSession("sess-draw") }
      val seqGen = AtomicLong(0L)

      val testQuestion =
        DrawingQuestion(
          questionId = "D-TEST",
          title = "测试画图题",
          prompt = "1秒内完成主动笔测试笔画",
          durationSeconds = 1,
          stylusOnly = true
        )

      val routeDisplayToController: suspend (String) -> Boolean = { line ->
        when (val msg = (ProtocolCodec.decode(line.trim()) as DecodeResult.Success).message) {
          is ProtocolMessage.DrawingDisplayed -> {
            controllerHelper.handleDrawingDisplayed(msg, "sess-draw") { _, _ -> }
          }
          is ProtocolMessage.DrawingStrokeDelta -> {
            controllerHelper.handleStrokeDelta(msg, "sess-draw")
          }
          is ProtocolMessage.DrawingCanvasAction -> {
            controllerHelper.handleCanvasAction(msg, "sess-draw") { _, _ -> }
          }
          is ProtocolMessage.DrawingFinish -> {
            controllerHelper.handleDrawingFinish(
              msg = msg,
              activeControllerSessionId = "sess-draw",
              sendLine = { ackLine ->
                val ack = (ProtocolCodec.decode(ackLine.trim()) as DecodeResult.Success).message
                  as ProtocolMessage.DrawingFinishAck
                displayHelper.handleDrawingFinishAck(ack) { _, _ -> }
                true
              },
              onLog = { _, _ -> }
            )
          }
          else -> Unit
        }
        true
      }

      // 1. Controller sends SHOW_DRAWING
      controllerHelper.sendShowDrawing(
        question = testQuestion,
        nextSeq = { seqGen.incrementAndGet() },
        sessionId = "sess-draw",
        ackTimeoutMs = 5_000L,
        isConnected = { true },
        sendLine = { line ->
          val msg = (ProtocolCodec.decode(line.trim()) as DecodeResult.Success).message
            as ProtocolMessage.ShowDrawing
          displayHelper.handleShowDrawing(
            msg = msg,
            sequenceGuard = displayGuard,
            sendProtocolError = { _, _ -> },
            sendLine = routeDisplayToController,
            onAccepted = {},
            onLog = { _, _ -> }
          )
          true
        },
        onLog = { _, _ -> }
      )

      var waitCmd = 0
      while (displayHelper.displayState.value.command == null && waitCmd < 40) {
        delay(15L)
        waitCmd++
      }
      val dispCmd = displayHelper.displayState.value.command
      assertNotNull(dispCmd)

      // 2. Display renders frame -> sends DRAWING_DISPLAYED and starts countdown + delta flush loop
      displayHelper.confirmDrawingRendered(
        command = dispCmd!!,
        isConnected = { true },
        sendLine = routeDisplayToController,
        onLog = { _, _ -> }
      )

      var waitDrawingStatus = 0
      while (controllerHelper.drawingTelemetry.value.status != DrawingSyncStatus.DRAWING && waitDrawingStatus < 40) {
        delay(15L)
        waitDrawingStatus++
      }
      assertEquals(DrawingSyncStatus.DRAWING, controllerHelper.drawingTelemetry.value.status)

      // 3. Draw stroke 1 (stylus), wait for live sync, draw stroke 2 and undo it
      val s1 = displayHelper.startNewStroke(DrawingPoint(0.2f, 0.3f, 0.7f), "#0F172A", 0.0055f, "stylus")
      assertNotNull(s1)
      displayHelper.appendStrokePoints(
        s1!!,
        listOf(DrawingPoint(0.3f, 0.4f, 0.8f), DrawingPoint(0.4f, 0.5f, 0.75f))
      )
      displayHelper.endStroke(s1)

      val s2 = displayHelper.startNewStroke(DrawingPoint(0.6f, 0.6f, 0.5f), "#2563EB", 0.0055f, "stylus")
      assertNotNull(s2)
      displayHelper.endStroke(s2!!)
      delay(120L)
      displayHelper.undoLastStroke(
        isConnected = { true },
        sendLine = routeDisplayToController,
        onLog = { _, _ -> }
      )

      // 4. Wait for 1s timer to expire, auto-lock canvas, send DRAWING_FINISH, and receive ACK
      var waitSaved = 0
      while (
        (controllerHelper.drawingTelemetry.value.status != DrawingSyncStatus.COMPLETED_SAVED ||
          !displayHelper.displayState.value.acknowledgedByController) &&
          waitSaved < 80
      ) {
        delay(35L)
        waitSaved++
      }

      assertTrue(displayHelper.displayState.value.isFinished)
      assertTrue(displayHelper.displayState.value.acknowledgedByController)
      assertEquals(DrawingSyncStatus.COMPLETED_SAVED, controllerHelper.drawingTelemetry.value.status)

      val saved = controllerHelper.drawingTelemetry.value.latestSaved
      assertNotNull(saved)
      assertEquals("D-TEST", saved!!.questionId)
      assertEquals(1, saved.strokeCount)
      assertEquals(3, saved.pointCount)
      assertEquals(3, saved.stylusPointCount)

      // Subsequent strokes after lock are ignored
      assertNull(displayHelper.startNewStroke(DrawingPoint(0.5f, 0.5f, 0.5f), "#0F172A", 0.0055f, "stylus"))

      // Clear history works
      controllerHelper.clearSavedDrawings()
      assertNull(controllerHelper.drawingTelemetry.value.latestSaved)
      assertTrue(controllerHelper.drawingTelemetry.value.savedDrawings.isEmpty())
    } finally {
      scope.cancel()
    }
  }
}
