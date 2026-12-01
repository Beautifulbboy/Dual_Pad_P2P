package com.example

import com.example.p2p.DisplayLockSessionHelper
import com.example.p2p.model.DemoQuestionBank
import com.example.p2p.model.LockSyncStatus
import com.example.p2p.model.SystemLockMode
import com.example.p2p.protocol.DecodeResult
import com.example.p2p.protocol.LockSequenceCheckResult
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.protocol.QuestionSequenceCheckResult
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayLockAndProtocolTest {

  @Test
  fun `encode and decode SetDisplayLock and DisplayLockStatus round-trip and reject malformed`() {
    val lockCmd =
      ProtocolMessage.SetDisplayLock(
        sessionId = "sess-lock-1",
        messageId = "msg-lock-1",
        seq = 7L,
        locked = true
      )
    val encodedLock = ProtocolCodec.encode(lockCmd)
    val parsedLock =
      (ProtocolCodec.decode(encodedLock) as DecodeResult.Success).message
        as ProtocolMessage.SetDisplayLock
    assertEquals("sess-lock-1", parsedLock.sessionId)
    assertEquals("msg-lock-1", parsedLock.messageId)
    assertEquals(7L, parsedLock.seq)
    assertTrue(parsedLock.locked)

    val statusMsg =
      ProtocolMessage.DisplayLockStatus(
        sessionId = "sess-lock-1",
        messageId = "msg-lock-1",
        seq = 7L,
        locked = true,
        systemLockMode = SystemLockMode.PINNED
      )
    val encodedStatus = ProtocolCodec.encode(statusMsg)
    val parsedStatus =
      (ProtocolCodec.decode(encodedStatus) as DecodeResult.Success).message
        as ProtocolMessage.DisplayLockStatus
    assertEquals(7L, parsedStatus.seq)
    assertTrue(parsedStatus.locked)
    assertEquals(SystemLockMode.PINNED, parsedStatus.systemLockMode)

    // Missing locked flag must fail cleanly
    val malformedMissingFlag =
      """{"v":1,"type":"SET_DISPLAY_LOCK","sessionId":"sess-lock-1","messageId":"m1","seq":1,"payload":{}}"""
    val missingRes = ProtocolCodec.decode(malformedMissingFlag) as DecodeResult.Failure
    assertEquals("MISSING_LOCKED_FLAG", missingRes.code)

    // Invalid seq must fail cleanly
    val malformedSeq =
      """{"v":1,"type":"DISPLAY_LOCK_STATUS","sessionId":"sess-lock-1","messageId":"m1","seq":0,"payload":{"locked":true,"systemLockMode":"PINNED"}}"""
    val seqRes = ProtocolCodec.decode(malformedSeq) as DecodeResult.Failure
    assertEquals("INVALID_SEQ", seqRes.code)
  }

  @Test
  fun `SessionSequenceGuard tracks lock seq independently of content seq`() {
    val guard = SessionSequenceGuard()
    val noSession =
      guard.evaluateLock(
        ProtocolMessage.SetDisplayLock(sessionId = "s1", messageId = "m1", seq = 1L, locked = true)
      )
    assertTrue(noSession is LockSequenceCheckResult.Reject)
    assertEquals("NO_ACTIVE_SESSION", (noSession as LockSequenceCheckResult.Reject).code)

    guard.bindSession("s1")

    // Lock command at seq=10 must NOT block a content command arriving at seq=5
    val lockAccept =
      guard.evaluateLock(
        ProtocolMessage.SetDisplayLock(sessionId = "s1", messageId = "m1", seq = 10L, locked = true)
      )
    assertTrue(lockAccept is LockSequenceCheckResult.AcceptNew)
    assertEquals(10L, guard.lastLockSeq)
    assertEquals(0L, guard.lastAppliedSeq)

    val q = DemoQuestionBank.presets.first()
    val questionAccept =
      guard.evaluateQuestion(
        ProtocolMessage.ShowQuestion(sessionId = "s1", messageId = "q1", seq = 5L, question = q)
      )
    assertTrue(questionAccept is QuestionSequenceCheckResult.AcceptNew)
    assertEquals(5L, guard.lastAppliedSeq)

    // Duplicate lock at seq=10 returns DuplicateAck
    val dupLock =
      guard.evaluateLock(
        ProtocolMessage.SetDisplayLock(sessionId = "s1", messageId = "m1b", seq = 10L, locked = true)
      )
    assertTrue(dupLock is LockSequenceCheckResult.DuplicateAck)

    // Stale lock seq=9 returns Reject
    val staleLock =
      guard.evaluateLock(
        ProtocolMessage.SetDisplayLock(sessionId = "s1", messageId = "m2", seq = 9L, locked = false)
      )
    assertTrue(staleLock is LockSequenceCheckResult.Reject)
    assertEquals("STALE_LOCK_SEQUENCE", (staleLock as LockSequenceCheckResult.Reject).code)
  }

  @Test
  fun `DisplayLockSessionHelper end-to-end lock mode transition unlock and reconnect preservation`() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    try {
      val controller = DisplayLockSessionHelper(scope)
      val display = DisplayLockSessionHelper(scope)
      val displayGuard = SessionSequenceGuard().apply { bindSession("sess-e2e") }
      val seqGen = AtomicLong(0L)
      var connected = true

      lateinit var sendToDisplay: suspend (String) -> Boolean
      lateinit var sendToController: suspend (String) -> Boolean

      sendToController = { line ->
        if (!connected) {
          false
        } else {
          when (val dec = ProtocolCodec.decode(line)) {
            is DecodeResult.Success -> {
              when (val msg = dec.message) {
                is ProtocolMessage.DisplayLockStatus ->
                  controller.handleDisplayLockStatus(
                    msg = msg,
                    activeControllerSessionId = "sess-e2e",
                    onLog = { _, _ -> }
                  )
                else -> Unit
              }
            }
            is DecodeResult.Failure -> Unit
          }
          true
        }
      }

      sendToDisplay = { line ->
        if (!connected) {
          false
        } else {
          when (val dec = ProtocolCodec.decode(line)) {
            is DecodeResult.Success -> {
              when (val msg = dec.message) {
                is ProtocolMessage.SetDisplayLock ->
                  display.handleSetDisplayLock(
                    msg = msg,
                    sequenceGuard = displayGuard,
                    sendProtocolError = { _, _ -> },
                    sendLine = sendToController,
                    onLog = { _, _ -> }
                  )
                else -> Unit
              }
            }
            is DecodeResult.Failure -> Unit
          }
          true
        }
      }

      // 1. Controller clicks "锁定展示端"
      controller.sendSetDisplayLock(
        locked = true,
        nextSeq = { seqGen.incrementAndGet() },
        sessionId = "sess-e2e",
        ackTimeoutMs = 1_000L,
        isConnected = { connected },
        sendLine = sendToDisplay,
        onLog = { _, _ -> }
      )
      delay(120L)

      assertTrue(display.displayState.value.isLocked)
      assertEquals(SystemLockMode.APP_ONLY, display.displayState.value.systemLockMode)
      assertTrue(controller.controllerState.value.desiredLocked)
      assertTrue(controller.controllerState.value.displayConfirmedLocked)
      assertEquals(LockSyncStatus.LOCKED_APP_ONLY, controller.controllerState.value.status)

      // 2. Display Activity enters Android Screen Pinning (PINNED) and reports it
      display.reportSystemLockMode(
        mode = SystemLockMode.PINNED,
        sessionId = "sess-e2e",
        isConnected = { connected },
        sendLine = sendToController
      )
      delay(120L)

      assertEquals(SystemLockMode.PINNED, display.displayState.value.systemLockMode)
      assertEquals(SystemLockMode.PINNED, controller.controllerState.value.systemLockMode)
      assertEquals(LockSyncStatus.LOCKED_SYSTEM, controller.controllerState.value.status)
      assertEquals(true, controller.lockToResyncOnReconnect())

      // 3. Unexpected socket drop preserves lock state on Display (cannot bypass by unplugging)
      display.resetAll(preserveLockState = true)
      assertTrue(display.displayState.value.isLocked)

      // 4. Controller clicks "解除锁定"
      controller.sendSetDisplayLock(
        locked = false,
        nextSeq = { seqGen.incrementAndGet() },
        sessionId = "sess-e2e",
        ackTimeoutMs = 1_000L,
        isConnected = { connected },
        sendLine = sendToDisplay,
        onLog = { _, _ -> }
      )
      delay(120L)

      assertFalse(display.displayState.value.isLocked)
      assertEquals(SystemLockMode.NONE, display.displayState.value.systemLockMode)
      assertFalse(controller.controllerState.value.desiredLocked)
      assertFalse(controller.controllerState.value.displayConfirmedLocked)
      assertEquals(LockSyncStatus.UNLOCKED, controller.controllerState.value.status)
      assertNull(controller.lockToResyncOnReconnect())
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun `unlockBeforeControllerDisconnect unlocks Display before teardown and auto-unlocks stale Display on reconnect`() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    try {
      val controller = DisplayLockSessionHelper(scope)
      val display = DisplayLockSessionHelper(scope)
      val displayGuard = SessionSequenceGuard().apply { bindSession("sess-disc") }
      val seqGen = AtomicLong(0L)
      var connected = true

      lateinit var sendToDisplay: suspend (String) -> Boolean
      lateinit var sendToController: suspend (String) -> Boolean

      sendToController = { line ->
        if (!connected) {
          false
        } else {
          when (val dec = ProtocolCodec.decode(line)) {
            is DecodeResult.Success -> {
              when (val msg = dec.message) {
                is ProtocolMessage.DisplayLockStatus ->
                  controller.handleDisplayLockStatus(
                    msg = msg,
                    activeControllerSessionId = "sess-disc",
                    onLog = { _, _ -> },
                    onUnexpectedDisplayLocked = {
                      controller.sendSetDisplayLock(
                        locked = false,
                        nextSeq = { seqGen.incrementAndGet() },
                        sessionId = "sess-disc",
                        ackTimeoutMs = 1_000L,
                        isConnected = { connected },
                        sendLine = sendToDisplay,
                        onLog = { _, _ -> }
                      )
                    }
                  )
                else -> Unit
              }
            }
            is DecodeResult.Failure -> Unit
          }
          true
        }
      }

      sendToDisplay = { line ->
        if (!connected) {
          false
        } else {
          when (val dec = ProtocolCodec.decode(line)) {
            is DecodeResult.Success -> {
              when (val msg = dec.message) {
                is ProtocolMessage.SetDisplayLock ->
                  display.handleSetDisplayLock(
                    msg = msg,
                    sequenceGuard = displayGuard,
                    sendProtocolError = { _, _ -> },
                    sendLine = sendToController,
                    onLog = { _, _ -> }
                  )
                else -> Unit
              }
            }
            is DecodeResult.Failure -> Unit
          }
          true
        }
      }

      // Lock Display first
      controller.sendSetDisplayLock(
        locked = true,
        nextSeq = { seqGen.incrementAndGet() },
        sessionId = "sess-disc",
        ackTimeoutMs = 1_000L,
        isConnected = { connected },
        sendLine = sendToDisplay,
        onLog = { _, _ -> }
      )
      delay(100L)
      assertTrue(display.displayState.value.isLocked)

      // Controller manually clicks Disconnect -> unlocks Display before tearing down socket
      controller.unlockBeforeControllerDisconnect(
        nextSeq = { seqGen.incrementAndGet() },
        sessionId = "sess-disc",
        isConnected = { connected },
        sendLine = sendToDisplay,
        onLog = { _, _ -> }
      )
      assertFalse(display.displayState.value.isLocked)
      assertFalse(controller.controllerState.value.desiredLocked)
      assertEquals(LockSyncStatus.UNLOCKED, controller.controllerState.value.status)

      // Now test offline disconnect fallback: lock again, drop link, Controller resets offline, then reconnects
      controller.sendSetDisplayLock(
        locked = true,
        nextSeq = { seqGen.incrementAndGet() },
        sessionId = "sess-disc",
        ackTimeoutMs = 1_000L,
        isConnected = { connected },
        sendLine = sendToDisplay,
        onLog = { _, _ -> }
      )
      delay(100L)
      assertTrue(display.displayState.value.isLocked)

      connected = false
      controller.unlockBeforeControllerDisconnect(
        nextSeq = { seqGen.incrementAndGet() },
        sessionId = "sess-disc",
        isConnected = { connected },
        sendLine = sendToDisplay,
        onLog = { _, _ -> }
      )
      assertFalse(controller.controllerState.value.desiredLocked)
      // Display remained locked while offline
      assertTrue(display.displayState.value.isLocked)

      // Reconnect: Display resyncs its locked status on HELLO -> Controller auto-unlocks it
      connected = true
      display.resyncStatusOnHello(
        sessionId = "sess-disc",
        isConnected = { connected },
        sendLine = sendToController
      )
      delay(150L)
      assertFalse(display.displayState.value.isLocked)
      assertFalse(controller.controllerState.value.desiredLocked)
      assertEquals(LockSyncStatus.UNLOCKED, controller.controllerState.value.status)
    } finally {
      scope.cancel()
    }
  }
}
