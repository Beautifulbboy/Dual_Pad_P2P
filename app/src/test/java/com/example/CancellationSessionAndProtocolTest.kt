package com.example

import com.example.p2p.CancellationSessionHelper
import com.example.p2p.model.CancellationGeometry
import com.example.p2p.model.CancellationLayoutMode
import com.example.p2p.model.CancellationQuestion
import com.example.p2p.model.CancellationSymbol
import com.example.p2p.model.CancellationSyncStatus
import com.example.p2p.model.DemoCancellationBank
import com.example.p2p.model.DrawingPoint
import com.example.p2p.model.DrawingStroke
import com.example.p2p.protocol.CancellationSequenceCheckResult
import com.example.p2p.protocol.DecodeResult
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolConstants
import com.example.p2p.protocol.ProtocolMessage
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
import org.junit.Assert.assertTrue
import org.junit.Test

class CancellationSessionAndProtocolTest {

  @Test
  fun `encode and decode all six cancellation protocol messages`() {
    val q = DemoCancellationBank.presets.first()
    val show =
      ProtocolMessage.ShowCancellation(
        sessionId = "sess-c1",
        messageId = "msg-c1",
        seq = 12L,
        question = q
      )
    val encodedShow = ProtocolCodec.encode(show)
    assertTrue(
      "Encoded 40-item scattered SHOW_CANCELLATION (${encodedShow.toByteArray().size}B) must fit inside frame limit",
      encodedShow.toByteArray().size < ProtocolConstants.MAX_FRAME_BYTES
    )
    val parsedShow =
      (ProtocolCodec.decode(encodedShow) as DecodeResult.Success).message
        as ProtocolMessage.ShowCancellation
    assertEquals(q.questionId, parsedShow.question.questionId)
    assertEquals(q.columns, parsedShow.question.columns)
    assertEquals(q.rows, parsedShow.question.rows)
    assertEquals(q.layoutMode, parsedShow.question.layoutMode)
    assertEquals(q.boardAspectRatio, parsedShow.question.boardAspectRatio, 0.01f)
    assertEquals(q.targetSymbolIds, parsedShow.question.targetSymbolIds)
    assertEquals(q.tiles, parsedShow.question.tiles)
    assertEquals(q.effectiveItems.size, parsedShow.question.effectiveItems.size)
    assertEquals(q.effectiveItems.first().cx, parsedShow.question.effectiveItems.first().cx, 0.001f)
    assertEquals(q.durationSeconds, parsedShow.question.durationSeconds)
    assertEquals(q.stylusOnly, parsedShow.question.stylusOnly)
    assertEquals(q.pointsPerCorrect, parsedShow.question.pointsPerCorrect)
    assertEquals(q.penaltyPerWrong, parsedShow.question.penaltyPerWrong)

    val displayed =
      ProtocolMessage.CancellationDisplayed(
        sessionId = "sess-c1",
        messageId = "msg-c1",
        seq = 12L,
        questionId = q.questionId
      )
    val parsedDisplayed =
      (ProtocolCodec.decode(ProtocolCodec.encode(displayed)) as DecodeResult.Success).message
        as ProtocolMessage.CancellationDisplayed
    assertEquals(q.questionId, parsedDisplayed.questionId)
    assertEquals(ProtocolMessage.STATUS_DISPLAYED, parsedDisplayed.status)

    val delta =
      ProtocolMessage.CancellationStrokeDelta(
        sessionId = "sess-c1",
        messageId = "msg-c2",
        seq = 12L,
        questionId = q.questionId,
        strokeId = 5L,
        colorHex = "#DC2626",
        strokeWidthNorm = 0.0065f,
        pointerType = "stylus",
        isStrokeEnd = true,
        remainingMs = 31400L,
        points = listOf(DrawingPoint(0.12f, 0.25f, 0.6f), DrawingPoint(0.28f, 0.31f, 0.7f)),
        markedTileIndices = listOf(1, 7)
      )
    val parsedDelta =
      (ProtocolCodec.decode(ProtocolCodec.encode(delta)) as DecodeResult.Success).message
        as ProtocolMessage.CancellationStrokeDelta
    assertEquals(5L, parsedDelta.strokeId)
    assertEquals("stylus", parsedDelta.pointerType)
    assertTrue(parsedDelta.isStrokeEnd)
    assertEquals(31400L, parsedDelta.remainingMs)
    assertEquals(2, parsedDelta.points.size)
    assertEquals(listOf(1, 7), parsedDelta.markedTileIndices)

    val action =
      ProtocolMessage.CancellationCanvasAction(
        sessionId = "sess-c1",
        messageId = "msg-c3",
        seq = 12L,
        questionId = q.questionId,
        action = "UNDO",
        markedTileIndices = listOf(1)
      )
    val parsedAction =
      (ProtocolCodec.decode(ProtocolCodec.encode(action)) as DecodeResult.Success).message
        as ProtocolMessage.CancellationCanvasAction
    assertEquals("UNDO", parsedAction.action)
    assertEquals(listOf(1), parsedAction.markedTileIndices)

    val finish =
      ProtocolMessage.CancellationFinish(
        sessionId = "sess-c1",
        messageId = "msg-c4",
        seq = 12L,
        questionId = q.questionId,
        durationMs = 45000L,
        strokeCount = 6,
        pointCount = 120,
        stylusPointCount = 120,
        markedTileIndices = listOf(1, 4, 9)
      )
    val parsedFinish =
      (ProtocolCodec.decode(ProtocolCodec.encode(finish)) as DecodeResult.Success).message
        as ProtocolMessage.CancellationFinish
    assertEquals(45000L, parsedFinish.durationMs)
    assertEquals(6, parsedFinish.strokeCount)
    assertEquals(120, parsedFinish.stylusPointCount)
    assertEquals(listOf(1, 4, 9), parsedFinish.markedTileIndices)

    val ack =
      ProtocolMessage.CancellationFinishAck(
        sessionId = "sess-c1",
        messageId = "msg-c5",
        seq = 12L,
        questionId = q.questionId,
        finalScore = 14,
        correctCount = 8,
        wrongCount = 2,
        status = "graded"
      )
    val parsedAck =
      (ProtocolCodec.decode(ProtocolCodec.encode(ack)) as DecodeResult.Success).message
        as ProtocolMessage.CancellationFinishAck
    assertEquals("graded", parsedAck.status)
    assertEquals(14, parsedAck.finalScore)
    assertEquals(8, parsedAck.correctCount)
    assertEquals(2, parsedAck.wrongCount)
  }

  @Test
  fun `reject malformed cancellation protocol payloads`() {
    val missingTargetsJson =
      """{"v":1,"type":"SHOW_CANCELLATION","sessionId":"s1","messageId":"m1","seq":1,"payload":{"questionId":"C1","title":"T","prompt":"P","columns":6,"rows":4,"targetSymbolIds":[],"tiles":[]}}"""
    val res1 = ProtocolCodec.decode(missingTargetsJson) as DecodeResult.Failure
    assertEquals("MISSING_TARGETS", res1.code)

    val badTilesJson =
      """{"v":1,"type":"SHOW_CANCELLATION","sessionId":"s1","messageId":"m1","seq":1,"payload":{"questionId":"C1","title":"T","prompt":"P","columns":6,"rows":4,"targetSymbolIds":["APPLE"],"tiles":["APPLE","STAR"]}}"""
    val res2 = ProtocolCodec.decode(badTilesJson) as DecodeResult.Failure
    assertEquals("INVALID_BOARD_TILES", res2.code)

    val tooManyPts =
      (0 until 65).joinToString(",") { """{"x":0.5,"y":0.5,"p":0.5}""" }
    val tooManyJson =
      """{"v":1,"type":"CANCELLATION_STROKE_DELTA","sessionId":"s1","messageId":"m2","seq":1,"payload":{"questionId":"C1","strokeId":1,"points":[$tooManyPts]}}"""
    val res3 = ProtocolCodec.decode(tooManyJson) as DecodeResult.Failure
    assertEquals("TOO_MANY_POINTS", res3.code)

    val badActionJson =
      """{"v":1,"type":"CANCELLATION_CANVAS_ACTION","sessionId":"s1","messageId":"m3","seq":1,"payload":{"questionId":"C1","action":"ROTATE"}}"""
    val res4 = ProtocolCodec.decode(badActionJson) as DecodeResult.Failure
    assertEquals("INVALID_CANVAS_ACTION", res4.code)
  }

  @Test
  fun `geometry hit test and board evaluation compute correct wrong missed and manual override`() {
    // 4x2 grid (8 tiles): targets = APPLE, STAR
    val tiles =
      listOf(
        CancellationSymbol.APPLE.id,     // 0: target
        CancellationSymbol.SUN.id,       // 1: distractor
        CancellationSymbol.STAR.id,      // 2: target
        CancellationSymbol.MOON.id,      // 3: distractor
        CancellationSymbol.LEAF.id,      // 4: distractor
        CancellationSymbol.APPLE.id,     // 5: target
        CancellationSymbol.CLOCK.id,     // 6: distractor
        CancellationSymbol.STAR.id       // 7: target
      )
    val q =
      CancellationQuestion(
        questionId = "C_TEST",
        title = "Test",
        prompt = "Test",
        columns = 4,
        rows = 2,
        targetSymbolIds = listOf(CancellationSymbol.APPLE.id, CancellationSymbol.STAR.id),
        tiles = tiles,
        durationSeconds = 45,
        pointsPerCorrect = 2,
        penaltyPerWrong = 1
      )

    // Stroke 1 crosses center of col=0, row=0 (index 0: APPLE) -> col=0 in [0..0.25], row=0 in [0..0.5]
    // Stroke 2 crosses center of col=1, row=0 (index 1: SUN distractor) -> col=1 in [0.25..0.5], row=0 in [0..0.5]
    // Stroke 3 crosses center of col=1, row=1 (index 5: APPLE) -> col=1 in [0.25..0.5], row=1 in [0.5..1.0]
    val strokes =
      listOf(
        DrawingStroke(
          strokeId = 1L,
          colorHex = "#DC2626",
          strokeWidthNorm = 0.006f,
          pointerType = "stylus",
          points = listOf(DrawingPoint(0.06f, 0.15f, 0.6f), DrawingPoint(0.18f, 0.35f, 0.6f))
        ),
        DrawingStroke(
          strokeId = 2L,
          colorHex = "#DC2626",
          strokeWidthNorm = 0.006f,
          pointerType = "stylus",
          points = listOf(DrawingPoint(0.32f, 0.20f, 0.6f), DrawingPoint(0.42f, 0.30f, 0.6f))
        ),
        DrawingStroke(
          strokeId = 3L,
          colorHex = "#DC2626",
          strokeWidthNorm = 0.006f,
          pointerType = "stylus",
          points = listOf(DrawingPoint(0.31f, 0.70f, 0.6f), DrawingPoint(0.44f, 0.80f, 0.6f))
        )
      )

    val hits = CancellationGeometry.hitTestTileIndices(strokes, columns = 4, rows = 2)
    assertEquals(setOf(0, 1, 5), hits)

    val autoEval = CancellationGeometry.evaluateBoard(q, hits, hits)
    assertEquals(setOf(0, 5), autoEval.correctIndices)
    assertEquals(setOf(1), autoEval.wrongIndices)
    assertEquals(setOf(2, 7), autoEval.missedIndices)
    assertEquals(2, autoEval.autoCorrectCount)
    assertEquals(1, autoEval.autoWrongCount)
    assertEquals(2, autoEval.autoMissedCount)
    assertEquals(4, autoEval.totalTargets)
    assertEquals(3, autoEval.suggestedScore) // 2*2 - 1*1 = 3
    assertEquals(8, autoEval.maxScore)
    assertFalse(autoEval.wasManuallyAdjusted)

    // Manual override: unmark wrong tile 1 and mark missed target 2
    val adjustedEval = CancellationGeometry.evaluateBoard(q, hits, setOf(0, 2, 5))
    assertTrue(adjustedEval.wasManuallyAdjusted)
    assertEquals(3, adjustedEval.finalCorrectCount)
    assertEquals(0, adjustedEval.finalWrongCount)
    assertEquals(1, adjustedEval.finalMissedCount)
    assertEquals(6, adjustedEval.suggestedScore) // 3*2 - 0*1 = 6
  }

  @Test
  fun `scattered dense layout generates varied non-overlapping items and accurate hit tests`() {
    val scattered48 =
      DemoCancellationBank.createRandomQuestion(
        targetTypeCount = 3,
        layoutMode = CancellationLayoutMode.SCATTERED,
        totalCount = 48,
        seed = 777L
      )
    assertEquals(CancellationLayoutMode.SCATTERED, scattered48.layoutMode)
    assertEquals(48, scattered48.effectiveItems.size)
    // Verify varied sizes and varied rotations (non-rigid placement)
    val distinctHeights = scattered48.effectiveItems.map { (it.hNorm * 100f).toInt() }.distinct()
    val distinctRotations = scattered48.effectiveItems.map { it.rotationDeg }.distinct()
    assertTrue("Expected varied item sizes in scattered mode", distinctHeights.size >= 3)
    assertTrue("Expected varied rotations in scattered mode", distinctRotations.size >= 5)

    // Verify JSON payload stays comfortably below frame cap even at 48 items
    val wire =
      ProtocolCodec.encode(
        ProtocolMessage.ShowCancellation(
          sessionId = "s48",
          messageId = "m48",
          seq = 1L,
          question = scattered48
        )
      )
    assertTrue(wire.toByteArray().size < ProtocolConstants.MAX_FRAME_BYTES)

    // Draw a stroke straight through scattered item #5 and verify hitTestTileIndices picks it up
    val item5 = scattered48.effectiveItems[5]
    val stroke =
      DrawingStroke(
        strokeId = 99L,
        colorHex = "#DC2626",
        strokeWidthNorm = 0.006f,
        pointerType = "stylus",
        points =
          listOf(
            DrawingPoint(item5.cx - item5.wNorm * 0.25f, item5.cy - item5.hNorm * 0.25f, 0.7f),
            DrawingPoint(item5.cx + item5.wNorm * 0.25f, item5.cy + item5.hNorm * 0.25f, 0.7f)
          )
      )
    val hits = CancellationGeometry.hitTestTileIndices(listOf(stroke), scattered48)
    assertTrue("Stroke crossing scattered item 5 must register hit", 5 in hits)
  }

  @Test
  fun `sequence guard enforces monotonic cancellation seq and handles duplicate ack`() {
    val guard = SessionSequenceGuard()
    guard.bindSession("sess-cg")
    val q = DemoCancellationBank.presets.first()

    val msg1 = ProtocolMessage.ShowCancellation(sessionId = "sess-cg", messageId = "m-1", seq = 5L, question = q)
    assertTrue(guard.evaluateCancellation(msg1) is CancellationSequenceCheckResult.AcceptNew)

    val dup1 = ProtocolMessage.ShowCancellation(sessionId = "sess-cg", messageId = "m-1", seq = 5L, question = q)
    assertTrue(guard.evaluateCancellation(dup1) is CancellationSequenceCheckResult.DuplicateAck)

    val stale = ProtocolMessage.ShowCancellation(sessionId = "sess-cg", messageId = "m-2", seq = 4L, question = q)
    val staleRes = guard.evaluateCancellation(stale) as CancellationSequenceCheckResult.Reject
    assertEquals("STALE_SEQUENCE", staleRes.code)

    val msg2 = ProtocolMessage.ShowCancellation(sessionId = "sess-cg", messageId = "m-3", seq = 6L, question = q)
    assertTrue(guard.evaluateCancellation(msg2) is CancellationSequenceCheckResult.AcceptNew)
  }

  @Test
  fun `end-to-end cancellation flow auto-pauses on timeout and supports manual review grading`() =
    runBlocking {
      val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
      val displayScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
      try {
        val controller = CancellationSessionHelper(controllerScope)
        val display = CancellationSessionHelper(displayScope)
        val displayGuard = SessionSequenceGuard().apply { bindSession("sess-e2e") }
        val seqGen = AtomicLong(0L)

        // 4x2 grid: indices 0, 2, 5, 7 are APPLE/STAR targets; 1, 3, 4, 6 are distractors
        val tiles =
          listOf(
            CancellationSymbol.APPLE.id,
            CancellationSymbol.SUN.id,
            CancellationSymbol.STAR.id,
            CancellationSymbol.MOON.id,
            CancellationSymbol.LEAF.id,
            CancellationSymbol.APPLE.id,
            CancellationSymbol.CLOCK.id,
            CancellationSymbol.STAR.id
          )
        val fastQuestion =
          CancellationQuestion(
            questionId = "C_FAST",
            title = "快速测试划消",
            prompt = "Test 1s timeout",
            columns = 4,
            rows = 2,
            targetSymbolIds = listOf(CancellationSymbol.APPLE.id, CancellationSymbol.STAR.id),
            tiles = tiles,
            durationSeconds = 1,
            stylusOnly = true,
            pointsPerCorrect = 2,
            penaltyPerWrong = 1
          )

        lateinit var sendToDisplay: (String) -> Boolean
        lateinit var sendToController: (String) -> Boolean

        sendToDisplay = { line ->
          val res = ProtocolCodec.decode(line)
          if (res is DecodeResult.Success) {
            when (val m = res.message) {
              is ProtocolMessage.ShowCancellation -> {
                display.handleShowCancellation(
                  msg = m,
                  sequenceGuard = displayGuard,
                  sendProtocolError = { _, _ -> },
                  sendLine = { l -> sendToController(l) },
                  onAccepted = {},
                  onLog = { _, _ -> }
                )
              }
              is ProtocolMessage.CancellationFinishAck -> {
                display.handleFinishAck(m) { _, _ -> }
              }
              else -> Unit
            }
          }
          true
        }

        sendToController = { line ->
          val res = ProtocolCodec.decode(line)
          if (res is DecodeResult.Success) {
            when (val m = res.message) {
              is ProtocolMessage.CancellationDisplayed ->
                controller.handleCancellationDisplayed(m, "sess-e2e") { _, _ -> }
              is ProtocolMessage.CancellationStrokeDelta ->
                controller.handleStrokeDelta(m, "sess-e2e")
              is ProtocolMessage.CancellationCanvasAction ->
                controller.handleCanvasAction(m, "sess-e2e") { _, _ -> }
              is ProtocolMessage.CancellationFinish ->
                controller.handleFinish(
                  msg = m,
                  activeControllerSessionId = "sess-e2e",
                  sendLine = { l -> sendToDisplay(l) },
                  onLog = { _, _ -> }
                )
              else -> Unit
            }
          }
          true
        }

        controller.sendShowCancellation(
          question = fastQuestion,
          nextSeq = { seqGen.incrementAndGet() },
          sessionId = "sess-e2e",
          ackTimeoutMs = 2000L,
          isConnected = { true },
          sendLine = { l -> sendToDisplay(l) },
          onLog = { _, _ -> }
        )

        delay(80L)
        val cmd = display.displayState.value.command
        assertNotNull(cmd)

        display.confirmDisplayed(
          command = cmd!!,
          isConnected = { true },
          sendLine = { l -> sendToController(l) },
          onLog = { _, _ -> }
        )
        delay(80L)
        assertEquals(CancellationSyncStatus.ACTIVE, controller.telemetry.value.status)

        // Stylus strikes tile 0 (APPLE = correct) and tile 1 (SUN = wrong)
        val s1 = display.startStroke(DrawingPoint(0.08f, 0.20f, 0.7f), "#DC2626", 0.006f, "stylus")!!
        display.appendPoints(s1, listOf(DrawingPoint(0.16f, 0.30f, 0.7f)))
        display.endStroke(s1)

        val s2 = display.startStroke(DrawingPoint(0.32f, 0.20f, 0.7f), "#DC2626", 0.006f, "stylus")!!
        display.appendPoints(s2, listOf(DrawingPoint(0.42f, 0.30f, 0.7f)))
        display.endStroke(s2)

        // Wait for 1s countdown to auto-pause and finish
        var waited = 0
        while (controller.telemetry.value.status != CancellationSyncStatus.PAUSED && waited < 3000) {
          delay(100L)
          waited += 100
        }

        assertTrue(display.displayState.value.isPaused)
        assertTrue(display.displayState.value.acknowledgedByController)
        assertEquals(CancellationSyncStatus.PAUSED, controller.telemetry.value.status)
        assertEquals(1, controller.telemetry.value.evaluation.autoCorrectCount)
        assertEquals(1, controller.telemetry.value.evaluation.autoWrongCount)
        assertEquals(3, controller.telemetry.value.evaluation.autoMissedCount)
        assertEquals(1, controller.telemetry.value.manualFinalScore) // 1*2 - 1*1 = 1

        // Further strokes after pause must be ignored
        assertEquals(null, display.startStroke(DrawingPoint(0.6f, 0.2f, 0.5f), "#DC2626", 0.006f, "stylus"))

        // Examiner manually removes wrong tile 1 and adds missed target tile 2
        controller.toggleTileAdjustment(1)
        controller.toggleTileAdjustment(2)
        val adjusted = controller.telemetry.value.evaluation
        assertTrue(adjusted.wasManuallyAdjusted)
        assertEquals(2, adjusted.finalCorrectCount)
        assertEquals(0, adjusted.finalWrongCount)
        assertEquals(2, adjusted.finalMissedCount)
        assertEquals(4, controller.telemetry.value.manualFinalScore)

        // Examiner tweaks score +1 and confirms final grade
        controller.adjustFinalScore(1)
        assertEquals(5, controller.telemetry.value.manualFinalScore)

        controller.confirmFinalGrade(
          sessionId = "sess-e2e",
          isConnected = { true },
          sendLine = { l -> sendToDisplay(l) },
          onLog = { _, _ -> }
        )
        delay(80L)

        assertEquals(CancellationSyncStatus.GRADED, controller.telemetry.value.status)
        val rec = controller.telemetry.value.latestRecord
        assertNotNull(rec)
        assertEquals(5, rec!!.finalScore)
        assertEquals(2, rec.finalCorrectCount)
        assertEquals(0, rec.finalWrongCount)
        assertTrue(rec.wasManuallyAdjusted)

        assertTrue(display.displayState.value.isGraded)
        assertEquals(5, display.displayState.value.finalScore)
        assertEquals(2, display.displayState.value.finalCorrectCount)
        assertEquals(0, display.displayState.value.finalWrongCount)
      } finally {
        controllerScope.cancel()
        displayScope.cancel()
      }
    }
}
