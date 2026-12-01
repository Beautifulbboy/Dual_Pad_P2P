package com.example.p2p.protocol

import com.example.p2p.model.DeviceRole
import com.example.p2p.model.ImageId

sealed interface HandshakeValidation {
  data class Accepted(val resolvedSessionId: String, val peerRole: DeviceRole) : HandshakeValidation
  data class Rejected(val code: String, val reason: String) : HandshakeValidation
}

object HandshakeValidator {
  fun validate(
    localRole: DeviceRole,
    localSessionId: String,
    peerHello: ProtocolMessage.Hello,
    alreadyBoundToDifferentPeer: Boolean
  ): HandshakeValidation {
    if (alreadyBoundToDifferentPeer) {
      return HandshakeValidation.Rejected(
        "SECOND_CLIENT_REJECTED",
        "Session already active; second client rejected"
      )
    }
    if (peerHello.v != ProtocolConstants.PROTOCOL_VERSION) {
      return HandshakeValidation.Rejected(
        "UNSUPPORTED_VERSION",
        "Incompatible protocol version ${peerHello.v}"
      )
    }
    if (peerHello.app != ProtocolConstants.APP_ID) {
      return HandshakeValidation.Rejected(
        "INVALID_APP",
        "Unexpected app id ${peerHello.app}"
      )
    }
    if (peerHello.role == localRole) {
      return HandshakeValidation.Rejected(
        "ROLE_CONFLICT",
        "Both devices selected ${localRole.labelZh} (${localRole.wireValue})"
      )
    }
    val resolvedSessionId =
      if (localRole == DeviceRole.CONTROLLER) localSessionId else peerHello.sessionId
    return HandshakeValidation.Accepted(
      resolvedSessionId = resolvedSessionId,
      peerRole = peerHello.role
    )
  }
}

sealed interface SequenceCheckResult {
  data class AcceptNew(val seq: Long, val imageId: ImageId) : SequenceCheckResult
  data class DuplicateAck(val seq: Long, val imageId: ImageId) : SequenceCheckResult
  data class Reject(val code: String, val reason: String) : SequenceCheckResult
}

sealed interface QuestionSequenceCheckResult {
  data class AcceptNew(val seq: Long, val questionId: String) : QuestionSequenceCheckResult
  data class DuplicateAck(val seq: Long, val questionId: String) : QuestionSequenceCheckResult
  data class Reject(val code: String, val reason: String) : QuestionSequenceCheckResult
}

sealed interface DrawingSequenceCheckResult {
  data class AcceptNew(val seq: Long, val questionId: String) : DrawingSequenceCheckResult
  data class DuplicateAck(val seq: Long, val questionId: String) : DrawingSequenceCheckResult
  data class Reject(val code: String, val reason: String) : DrawingSequenceCheckResult
}

sealed interface VoiceSequenceCheckResult {
  data class AcceptNew(val seq: Long, val questionId: String) : VoiceSequenceCheckResult
  data class DuplicateAck(val seq: Long, val questionId: String) : VoiceSequenceCheckResult
  data class Reject(val code: String, val reason: String) : VoiceSequenceCheckResult
}

sealed interface CancellationSequenceCheckResult {
  data class AcceptNew(val seq: Long, val questionId: String) : CancellationSequenceCheckResult
  data class DuplicateAck(val seq: Long, val questionId: String) : CancellationSequenceCheckResult
  data class Reject(val code: String, val reason: String) : CancellationSequenceCheckResult
}

sealed interface LockSequenceCheckResult {
  data class AcceptNew(val seq: Long, val locked: Boolean) : LockSequenceCheckResult
  data class DuplicateAck(val seq: Long, val locked: Boolean) : LockSequenceCheckResult
  data class Reject(val code: String, val reason: String) : LockSequenceCheckResult
}

/**
 * Enforces per-session monotonic sequence numbers on the Display side across
 * SHOW_IMAGE, SHOW_QUESTION, SHOW_DRAWING, and SHOW_VOICE_PROMPT commands so stale messages never revert state.
 */
class SessionSequenceGuard {
  var activeSessionId: String? = null
    private set
  var lastAppliedSeq: Long = 0L
    private set
  var lastAppliedImageId: ImageId? = null
    private set
  var lastAppliedQuestionId: String? = null
    private set
  var lastAppliedDrawingId: String? = null
    private set
  var lastAppliedVoiceId: String? = null
    private set
  var lastAppliedCancellationId: String? = null
    private set
  var lastLockSeq: Long = 0L
    private set
  var lastAppliedLockState: Boolean? = null
    private set

  fun bindSession(sessionId: String) {
    if (activeSessionId != sessionId) {
      activeSessionId = sessionId
      lastAppliedSeq = 0L
      lastAppliedImageId = null
      lastAppliedQuestionId = null
      lastAppliedDrawingId = null
      lastAppliedVoiceId = null
      lastAppliedCancellationId = null
      lastLockSeq = 0L
      lastAppliedLockState = null
    }
  }

  fun reset() {
    activeSessionId = null
    lastAppliedSeq = 0L
    lastAppliedImageId = null
    lastAppliedQuestionId = null
    lastAppliedDrawingId = null
    lastAppliedVoiceId = null
    lastAppliedCancellationId = null
    lastLockSeq = 0L
    lastAppliedLockState = null
  }

  fun evaluate(command: ProtocolMessage.ShowImage): SequenceCheckResult {
    val currentSession = activeSessionId
      ?: return SequenceCheckResult.Reject("NO_ACTIVE_SESSION", "Handshake not completed")
    if (command.sessionId != currentSession) {
      return SequenceCheckResult.Reject(
        "SESSION_MISMATCH",
        "Expected session $currentSession but got ${command.sessionId}"
      )
    }
    return when {
      command.seq > lastAppliedSeq -> {
        lastAppliedSeq = command.seq
        lastAppliedImageId = command.imageId
        lastAppliedQuestionId = null
        lastAppliedDrawingId = null
        lastAppliedVoiceId = null
        lastAppliedCancellationId = null
        SequenceCheckResult.AcceptNew(command.seq, command.imageId)
      }
      command.seq == lastAppliedSeq && command.imageId == lastAppliedImageId -> {
        SequenceCheckResult.DuplicateAck(command.seq, command.imageId)
      }
      else -> {
        SequenceCheckResult.Reject(
          "STALE_SEQUENCE",
          "Ignored stale/conflicting seq=${command.seq} (lastAppliedSeq=$lastAppliedSeq)"
        )
      }
    }
  }

  fun evaluateQuestion(command: ProtocolMessage.ShowQuestion): QuestionSequenceCheckResult {
    val currentSession = activeSessionId
      ?: return QuestionSequenceCheckResult.Reject("NO_ACTIVE_SESSION", "Handshake not completed")
    if (command.sessionId != currentSession) {
      return QuestionSequenceCheckResult.Reject(
        "SESSION_MISMATCH",
        "Expected session $currentSession but got ${command.sessionId}"
      )
    }
    return when {
      command.seq > lastAppliedSeq -> {
        lastAppliedSeq = command.seq
        lastAppliedQuestionId = command.question.questionId
        lastAppliedImageId = null
        lastAppliedDrawingId = null
        lastAppliedVoiceId = null
        lastAppliedCancellationId = null
        QuestionSequenceCheckResult.AcceptNew(command.seq, command.question.questionId)
      }
      command.seq == lastAppliedSeq && command.question.questionId == lastAppliedQuestionId -> {
        QuestionSequenceCheckResult.DuplicateAck(command.seq, command.question.questionId)
      }
      else -> {
        QuestionSequenceCheckResult.Reject(
          "STALE_SEQUENCE",
          "Ignored stale/conflicting question seq=${command.seq} (lastAppliedSeq=$lastAppliedSeq)"
        )
      }
    }
  }

  fun evaluateDrawing(command: ProtocolMessage.ShowDrawing): DrawingSequenceCheckResult {
    val currentSession = activeSessionId
      ?: return DrawingSequenceCheckResult.Reject("NO_ACTIVE_SESSION", "Handshake not completed")
    if (command.sessionId != currentSession) {
      return DrawingSequenceCheckResult.Reject(
        "SESSION_MISMATCH",
        "Expected session $currentSession but got ${command.sessionId}"
      )
    }
    return when {
      command.seq > lastAppliedSeq -> {
        lastAppliedSeq = command.seq
        lastAppliedDrawingId = command.question.questionId
        lastAppliedImageId = null
        lastAppliedQuestionId = null
        lastAppliedVoiceId = null
        lastAppliedCancellationId = null
        DrawingSequenceCheckResult.AcceptNew(command.seq, command.question.questionId)
      }
      command.seq == lastAppliedSeq && command.question.questionId == lastAppliedDrawingId -> {
        DrawingSequenceCheckResult.DuplicateAck(command.seq, command.question.questionId)
      }
      else -> {
        DrawingSequenceCheckResult.Reject(
          "STALE_SEQUENCE",
          "Ignored stale/conflicting drawing seq=${command.seq} (lastAppliedSeq=$lastAppliedSeq)"
        )
      }
    }
  }

  fun evaluateVoice(command: ProtocolMessage.ShowVoicePrompt): VoiceSequenceCheckResult {
    val currentSession = activeSessionId
      ?: return VoiceSequenceCheckResult.Reject("NO_ACTIVE_SESSION", "Handshake not completed")
    if (command.sessionId != currentSession) {
      return VoiceSequenceCheckResult.Reject(
        "SESSION_MISMATCH",
        "Expected session $currentSession but got ${command.sessionId}"
      )
    }
    return when {
      command.seq > lastAppliedSeq -> {
        lastAppliedSeq = command.seq
        lastAppliedVoiceId = command.question.questionId
        lastAppliedImageId = null
        lastAppliedQuestionId = null
        lastAppliedDrawingId = null
        lastAppliedCancellationId = null
        VoiceSequenceCheckResult.AcceptNew(command.seq, command.question.questionId)
      }
      command.seq == lastAppliedSeq && command.question.questionId == lastAppliedVoiceId -> {
        VoiceSequenceCheckResult.DuplicateAck(command.seq, command.question.questionId)
      }
      else -> {
        VoiceSequenceCheckResult.Reject(
          "STALE_SEQUENCE",
          "Ignored stale/conflicting voice seq=${command.seq} (lastAppliedSeq=$lastAppliedSeq)"
        )
      }
    }
  }

  fun evaluateCancellation(command: ProtocolMessage.ShowCancellation): CancellationSequenceCheckResult {
    val currentSession = activeSessionId
      ?: return CancellationSequenceCheckResult.Reject("NO_ACTIVE_SESSION", "Handshake not completed")
    if (command.sessionId != currentSession) {
      return CancellationSequenceCheckResult.Reject(
        "SESSION_MISMATCH",
        "Expected session $currentSession but got ${command.sessionId}"
      )
    }
    return when {
      command.seq > lastAppliedSeq -> {
        lastAppliedSeq = command.seq
        lastAppliedCancellationId = command.question.questionId
        lastAppliedImageId = null
        lastAppliedQuestionId = null
        lastAppliedDrawingId = null
        lastAppliedVoiceId = null
        CancellationSequenceCheckResult.AcceptNew(command.seq, command.question.questionId)
      }
      command.seq == lastAppliedSeq && command.question.questionId == lastAppliedCancellationId -> {
        CancellationSequenceCheckResult.DuplicateAck(command.seq, command.question.questionId)
      }
      else -> {
        CancellationSequenceCheckResult.Reject(
          "STALE_SEQUENCE",
          "Ignored stale/conflicting cancellation seq=${command.seq} (lastAppliedSeq=$lastAppliedSeq)"
        )
      }
    }
  }

  fun evaluateLock(command: ProtocolMessage.SetDisplayLock): LockSequenceCheckResult {
    val currentSession = activeSessionId
      ?: return LockSequenceCheckResult.Reject("NO_ACTIVE_SESSION", "Handshake not completed")
    if (command.sessionId != currentSession) {
      return LockSequenceCheckResult.Reject(
        "SESSION_MISMATCH",
        "Expected session $currentSession but got ${command.sessionId}"
      )
    }
    return when {
      command.seq > lastLockSeq -> {
        lastLockSeq = command.seq
        lastAppliedLockState = command.locked
        LockSequenceCheckResult.AcceptNew(command.seq, command.locked)
      }
      command.seq == lastLockSeq && command.locked == lastAppliedLockState -> {
        LockSequenceCheckResult.DuplicateAck(command.seq, command.locked)
      }
      else -> {
        LockSequenceCheckResult.Reject(
          "STALE_LOCK_SEQUENCE",
          "Ignored stale/conflicting lock seq=${command.seq} (lastLockSeq=$lastLockSeq)"
        )
      }
    }
  }
}
