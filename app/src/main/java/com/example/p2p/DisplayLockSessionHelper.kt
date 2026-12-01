package com.example.p2p

import com.example.p2p.model.ControllerDisplayLockState
import com.example.p2p.model.DisplayLockState
import com.example.p2p.model.LockSyncStatus
import com.example.p2p.model.LogCategory
import com.example.p2p.model.SystemLockMode
import com.example.p2p.protocol.LockSequenceCheckResult
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.protocol.SessionSequenceGuard
import java.util.UUID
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
 * Coordinates Controller-triggered Display Lock state across Wi-Fi Direct and Wired sessions.
 * - Controller sends SET_DISPLAY_LOCK(locked = true / false) with ACK + retry.
 * - Before Controller manually disconnects or exits role while locked, it sends SET_DISPLAY_LOCK(false)
 *   and waits briefly for confirmation so Display does not stay trapped in lock mode.
 * - On unexpected Display disconnect while locked, lock state is preserved so unplugging cannot bypass lock.
 */
class DisplayLockSessionHelper(
  private val scope: CoroutineScope
) {
  private val _controllerState = MutableStateFlow(ControllerDisplayLockState())
  val controllerState: StateFlow<ControllerDisplayLockState> = _controllerState.asStateFlow()

  private val _displayState = MutableStateFlow(DisplayLockState())
  val displayState: StateFlow<DisplayLockState> = _displayState.asStateFlow()

  @Volatile private var ackTimeoutJob: Job? = null

  fun cancelTimers() {
    ackTimeoutJob?.cancel()
    ackTimeoutJob = null
  }

  fun resetAll(preserveLockState: Boolean) {
    cancelTimers()
    if (!preserveLockState) {
      _controllerState.value = ControllerDisplayLockState()
      _displayState.value = DisplayLockState()
    }
  }

  fun hasActiveOrDesiredLock(): Boolean {
    val cur = _controllerState.value
    return cur.desiredLocked || cur.displayConfirmedLocked
  }

  // ---- Controller Side ----

  suspend fun unlockBeforeControllerDisconnect(
    nextSeq: () -> Long,
    sessionId: String,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit,
    timeoutMs: Long = 400L
  ) {
    ackTimeoutJob?.cancel()
    ackTimeoutJob = null
    val cur = _controllerState.value
    if ((cur.desiredLocked || cur.displayConfirmedLocked) && isConnected() && sessionId.isNotBlank()) {
      val seq = nextSeq()
      val msg =
        ProtocolMessage.SetDisplayLock(
          sessionId = sessionId,
          messageId = UUID.randomUUID().toString(),
          seq = seq,
          locked = false
        )
      _controllerState.value =
        cur.copy(
          desiredLocked = false,
          status = LockSyncStatus.UNLOCKING,
          activeSeq = seq
        )
      val sent = withContext(Dispatchers.IO) { sendLine(ProtocolCodec.encodeLine(msg)) }
      onLog(
        LogCategory.PROTO,
        "Sending SET_DISPLAY_LOCK locked=false before disconnect seq=$seq ok=$sent"
      )
      if (sent) {
        val stepMs = 25L
        var waited = 0L
        while (waited < timeoutMs && _controllerState.value.displayConfirmedLocked) {
          delay(stepMs)
          waited += stepMs
        }
      }
    }
    _controllerState.value = ControllerDisplayLockState()
  }

  fun sendSetDisplayLock(
    locked: Boolean,
    nextSeq: () -> Long,
    sessionId: String,
    ackTimeoutMs: Long,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit,
    attempt: Int = 0
  ) {
    val previous = _controllerState.value
    if (!isConnected()) {
      _controllerState.update {
        it.copy(
          desiredLocked = locked,
          status = LockSyncStatus.FAILED
        )
      }
      onLog(LogCategory.ERR, "Ignored SET_DISPLAY_LOCK(locked=$locked): channel not ready")
      return
    }
    val seq = nextSeq()
    val messageId = UUID.randomUUID().toString()
    val msg =
      ProtocolMessage.SetDisplayLock(
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        locked = locked
      )

    _controllerState.value =
      previous.copy(
        desiredLocked = locked,
        status = if (locked) LockSyncStatus.LOCKING else LockSyncStatus.UNLOCKING,
        activeSeq = seq
      )

    ackTimeoutJob?.cancel()
    scope.launch(Dispatchers.IO) {
      val sent = sendLine(ProtocolCodec.encodeLine(msg))
      if (!sent) {
        onLog(LogCategory.ERR, "Failed to send SET_DISPLAY_LOCK(locked=$locked, seq=$seq)")
        _controllerState.update {
          if (it.activeSeq == seq) it.copy(status = LockSyncStatus.FAILED) else it
        }
        return@launch
      }
      onLog(
        LogCategory.PROTO,
        "Sent SET_DISPLAY_LOCK locked=$locked seq=$seq (attempt=${attempt + 1})"
      )
    }

    ackTimeoutJob =
      scope.launch {
        delay(ackTimeoutMs)
        val cur = _controllerState.value
        val stillPending =
          cur.activeSeq == seq &&
            (cur.status == LockSyncStatus.LOCKING || cur.status == LockSyncStatus.UNLOCKING)
        if (!stillPending) return@launch

        if (attempt < 2 && isConnected()) {
          onLog(LogCategory.ERR, "DISPLAY_LOCK_STATUS ACK timeout; retrying SET_DISPLAY_LOCK($locked)...")
          sendSetDisplayLock(
            locked = locked,
            nextSeq = nextSeq,
            sessionId = sessionId,
            ackTimeoutMs = ackTimeoutMs,
            isConnected = isConnected,
            sendLine = sendLine,
            onLog = onLog,
            attempt = attempt + 1
          )
        } else {
          onLog(LogCategory.ERR, "SET_DISPLAY_LOCK($locked) failed after retries")
          _controllerState.update {
            if (it.activeSeq == seq) it.copy(status = LockSyncStatus.FAILED) else it
          }
        }
      }
  }

  fun handleDisplayLockStatus(
    msg: ProtocolMessage.DisplayLockStatus,
    activeControllerSessionId: String,
    onLog: (LogCategory, String) -> Unit,
    onUnexpectedDisplayLocked: (() -> Unit)? = null
  ) {
    if (msg.sessionId != activeControllerSessionId) return
    val cur = _controllerState.value
    if (cur.activeSeq > 0L && msg.seq < cur.activeSeq) return

    // If Controller no longer wants Display locked (e.g. after manual disconnect while offline),
    // automatically push unlock upon Display reconnect instead of re-adopting stale locked state.
    if (!cur.desiredLocked && msg.locked) {
      _controllerState.value =
        cur.copy(
          displayConfirmedLocked = true,
          systemLockMode = msg.systemLockMode
        )
      if (cur.status != LockSyncStatus.UNLOCKING) {
        onLog(
          LogCategory.SESSION,
          "Display still locked on reconnect while Controller desiredLocked=false; auto-unlocking"
        )
        onUnexpectedDisplayLocked?.invoke()
      }
      return
    }

    if (cur.activeSeq > 0L && msg.locked != cur.desiredLocked && msg.seq == cur.activeSeq) return

    ackTimeoutJob?.cancel()
    ackTimeoutJob = null

    val syncStatus =
      when {
        !msg.locked -> LockSyncStatus.UNLOCKED
        msg.systemLockMode == SystemLockMode.PINNED || msg.systemLockMode == SystemLockMode.LOCKED ->
          LockSyncStatus.LOCKED_SYSTEM
        else -> LockSyncStatus.LOCKED_APP_ONLY
      }

    _controllerState.value =
      cur.copy(
        desiredLocked = cur.desiredLocked,
        displayConfirmedLocked = msg.locked,
        systemLockMode = msg.systemLockMode,
        status = syncStatus,
        activeSeq = maxOf(cur.activeSeq, msg.seq)
      )

    onLog(
      LogCategory.PROTO,
      "Display confirmed lock=${msg.locked} mode=${msg.systemLockMode.wireValue} seq=${msg.seq}"
    )
  }

  fun lockToResyncOnReconnect(): Boolean? {
    val cur = _controllerState.value
    return when {
      cur.desiredLocked -> true
      cur.displayConfirmedLocked -> false
      else -> null
    }
  }

  // ---- Display Side ----

  fun handleSetDisplayLock(
    msg: ProtocolMessage.SetDisplayLock,
    sequenceGuard: SessionSequenceGuard,
    sendProtocolError: (String, String) -> Unit,
    sendLine: suspend (String) -> Boolean,
    onLog: (LogCategory, String) -> Unit
  ) {
    when (val check = sequenceGuard.evaluateLock(msg)) {
      is LockSequenceCheckResult.AcceptNew -> {
        val currentMode = _displayState.value.systemLockMode
        val reportedMode =
          if (check.locked) {
            if (currentMode == SystemLockMode.NONE) SystemLockMode.APP_ONLY else currentMode
          } else {
            SystemLockMode.NONE
          }
        _displayState.value =
          DisplayLockState(
            isLocked = check.locked,
            systemLockMode = reportedMode,
            lastCommandSeq = check.seq,
            lastUpdatedAtMs = System.currentTimeMillis()
          )
        onLog(
          LogCategory.PROTO,
          "Applied SET_DISPLAY_LOCK locked=${check.locked} seq=${check.seq} mode=${reportedMode.wireValue}"
        )
        sendStatusAck(
          sessionId = msg.sessionId,
          messageId = msg.messageId,
          seq = check.seq,
          locked = check.locked,
          mode = reportedMode,
          sendLine = sendLine
        )
      }
      is LockSequenceCheckResult.DuplicateAck -> {
        val cur = _displayState.value
        onLog(LogCategory.PROTO, "Duplicate SET_DISPLAY_LOCK seq=${check.seq}; resending DISPLAY_LOCK_STATUS")
        sendStatusAck(
          sessionId = msg.sessionId,
          messageId = msg.messageId,
          seq = check.seq,
          locked = cur.isLocked,
          mode = cur.systemLockMode,
          sendLine = sendLine
        )
      }
      is LockSequenceCheckResult.Reject -> {
        onLog(LogCategory.ERR, "Rejected SET_DISPLAY_LOCK (${check.code}): ${check.reason}")
        sendProtocolError(check.code, check.reason)
      }
    }
  }

  fun reportSystemLockMode(
    mode: SystemLockMode,
    sessionId: String?,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean
  ) {
    val cur = _displayState.value
    val effectiveMode = if (cur.isLocked) mode else SystemLockMode.NONE
    if (cur.systemLockMode == effectiveMode) return
    _displayState.value =
      cur.copy(
        systemLockMode = effectiveMode,
        lastUpdatedAtMs = System.currentTimeMillis()
      )
    if (isConnected() && !sessionId.isNullOrBlank() && cur.lastCommandSeq > 0L) {
      sendStatusAck(
        sessionId = sessionId,
        messageId = UUID.randomUUID().toString(),
        seq = cur.lastCommandSeq,
        locked = cur.isLocked,
        mode = effectiveMode,
        sendLine = sendLine
      )
    }
  }

  fun resyncStatusOnHello(
    sessionId: String,
    isConnected: () -> Boolean,
    sendLine: suspend (String) -> Boolean
  ) {
    val cur = _displayState.value
    if (!cur.isLocked || !isConnected() || sessionId.isBlank()) return
    sendStatusAck(
      sessionId = sessionId,
      messageId = UUID.randomUUID().toString(),
      seq = cur.lastCommandSeq.coerceAtLeast(1L),
      locked = true,
      mode = cur.systemLockMode,
      sendLine = sendLine
    )
  }

  private fun sendStatusAck(
    sessionId: String,
    messageId: String,
    seq: Long,
    locked: Boolean,
    mode: SystemLockMode,
    sendLine: suspend (String) -> Boolean
  ) {
    val statusMsg =
      ProtocolMessage.DisplayLockStatus(
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        locked = locked,
        systemLockMode = mode
      )
    scope.launch(Dispatchers.IO) {
      sendLine(ProtocolCodec.encodeLine(statusMsg))
    }
  }
}
