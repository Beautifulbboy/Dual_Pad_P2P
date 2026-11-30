package com.example.p2p.protocol

import com.example.p2p.model.VoiceQuestion
import com.example.p2p.model.VoiceSessionPhase

internal object VoiceProtocolCodec {

  fun toEnvelope(message: ProtocolMessage): WireEnvelope? =
    when (message) {
      is ProtocolMessage.ShowVoicePrompt ->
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
              digits = message.question.digits,
              pointsValue = message.question.points,
              digitIntervalMs = message.question.digitIntervalMs,
              speechRate = message.question.speechRate
            )
        )
      is ProtocolMessage.VoiceStatusUpdate ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload =
            WirePayload(
              questionId = message.questionId,
              recordingId = message.recordingId,
              voicePhase = message.voicePhase.name,
              currentDigitIndex = message.currentDigitIndex,
              durationMs = message.durationMs,
              micLevel = message.micLevel,
              message = message.message
            )
        )
      is ProtocolMessage.VoiceStopAndGrade ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload =
            WirePayload(
              questionId = message.questionId,
              recordingId = message.recordingId,
              isCorrect = message.isCorrect,
              scoreAwarded = message.scoreAwarded
            )
        )
      is ProtocolMessage.VoiceAudioChunk ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload =
            WirePayload(
              questionId = message.questionId,
              recordingId = message.recordingId,
              chunkIndex = message.chunkIndex,
              sampleRate = message.sampleRate,
              audioDataBase64 = message.audioDataBase64,
              isLast = message.isLast,
              durationMs = message.durationMs,
              micLevel = message.micLevel
            )
        )
      is ProtocolMessage.VoiceRecordingAck ->
        WireEnvelope(
          v = message.v,
          type = message.type,
          sessionId = message.sessionId,
          messageId = message.messageId,
          seq = message.seq,
          payload =
            WirePayload(
              questionId = message.questionId,
              recordingId = message.recordingId,
              savedFilePath = message.savedFilePath,
              status = message.status
            )
        )
      else -> null
    }

  fun decode(type: String, env: WireEnvelope): DecodeResult? =
    when (type) {
      ProtocolMessage.TYPE_SHOW_VOICE_PROMPT -> decodeShowVoicePrompt(env)
      ProtocolMessage.TYPE_VOICE_STATUS_UPDATE -> decodeVoiceStatusUpdate(env)
      ProtocolMessage.TYPE_VOICE_STOP_AND_GRADE -> decodeVoiceStopAndGrade(env)
      ProtocolMessage.TYPE_VOICE_AUDIO_CHUNK -> decodeVoiceAudioChunk(env)
      ProtocolMessage.TYPE_VOICE_RECORDING_ACK -> decodeVoiceRecordingAck(env)
      else -> null
    }

  private fun decodeShowVoicePrompt(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in SHOW_VOICE_PROMPT")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in SHOW_VOICE_PROMPT")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in SHOW_VOICE_PROMPT")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in SHOW_VOICE_PROMPT")
    val qId = p.questionId?.trim()?.takeIf { it.isNotBlank() }?.take(32)
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in SHOW_VOICE_PROMPT")
    val title = p.title?.trim()?.takeIf { it.isNotBlank() }?.take(80)
      ?: return DecodeResult.Failure("MISSING_QUESTION_TITLE", "Missing title in SHOW_VOICE_PROMPT")
    val prompt = p.prompt?.trim()?.takeIf { it.isNotBlank() }?.take(300)
      ?: return DecodeResult.Failure("MISSING_QUESTION_PROMPT", "Missing prompt in SHOW_VOICE_PROMPT")
    val digits = p.digits.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.map { it.take(8) }
    if (digits.size < 2 || digits.size > 12) {
      return DecodeResult.Failure("INVALID_VOICE_DIGITS", "Voice question must contain 2..12 digits")
    }
    return DecodeResult.Success(
      ProtocolMessage.ShowVoicePrompt(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        question =
          VoiceQuestion(
            questionId = qId,
            title = title,
            prompt = prompt,
            digits = digits,
            points = (p.pointsValue ?: 1).coerceIn(1, 100),
            digitIntervalMs = (p.digitIntervalMs ?: 650L).coerceIn(200L, 2_500L),
            speechRate = (p.speechRate ?: 0.9f).coerceIn(0.4f, 1.8f)
          )
      )
    )
  }

  private fun decodeVoiceStatusUpdate(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in VOICE_STATUS_UPDATE")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in VOICE_STATUS_UPDATE")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in VOICE_STATUS_UPDATE")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in VOICE_STATUS_UPDATE")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in VOICE_STATUS_UPDATE")
    val phase = VoiceSessionPhase.fromWire(p.voicePhase)
      ?: return DecodeResult.Failure("INVALID_VOICE_PHASE", "Invalid voicePhase: ${p.voicePhase}")
    return DecodeResult.Success(
      ProtocolMessage.VoiceStatusUpdate(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        recordingId = p.recordingId?.takeIf { it.isNotBlank() },
        voicePhase = phase,
        currentDigitIndex = p.currentDigitIndex ?: -1,
        durationMs = (p.durationMs ?: 0L).coerceAtLeast(0L),
        micLevel = (p.micLevel ?: 0f).coerceIn(0f, 1f),
        message = p.message?.take(200)
      )
    )
  }

  private fun decodeVoiceStopAndGrade(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in VOICE_STOP_AND_GRADE")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in VOICE_STOP_AND_GRADE")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in VOICE_STOP_AND_GRADE")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in VOICE_STOP_AND_GRADE")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in VOICE_STOP_AND_GRADE")
    val isCorrect = p.isCorrect
      ?: return DecodeResult.Failure("MISSING_GRADE", "Missing isCorrect in VOICE_STOP_AND_GRADE")
    val scoreAwarded = (p.scoreAwarded ?: if (isCorrect) 1 else 0).coerceAtLeast(0)
    return DecodeResult.Success(
      ProtocolMessage.VoiceStopAndGrade(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        recordingId = p.recordingId?.takeIf { it.isNotBlank() },
        isCorrect = isCorrect,
        scoreAwarded = scoreAwarded
      )
    )
  }

  private fun decodeVoiceAudioChunk(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in VOICE_AUDIO_CHUNK")
    val messageId = env.messageId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in VOICE_AUDIO_CHUNK")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in VOICE_AUDIO_CHUNK")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in VOICE_AUDIO_CHUNK")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in VOICE_AUDIO_CHUNK")
    val recId = p.recordingId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_RECORDING_ID", "Missing recordingId in VOICE_AUDIO_CHUNK")
    val chunkIndex = p.chunkIndex?.takeIf { it >= 0 }
      ?: return DecodeResult.Failure("INVALID_CHUNK_INDEX", "Invalid chunkIndex in VOICE_AUDIO_CHUNK")
    val sampleRate = (p.sampleRate ?: 16000).coerceIn(8000, 48000)
    val audioData = p.audioDataBase64 ?: ""
    return DecodeResult.Success(
      ProtocolMessage.VoiceAudioChunk(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        recordingId = recId,
        chunkIndex = chunkIndex,
        sampleRate = sampleRate,
        audioDataBase64 = audioData,
        isLast = p.isLast ?: false,
        durationMs = (p.durationMs ?: 0L).coerceAtLeast(0L),
        micLevel = (p.micLevel ?: 0f).coerceIn(0f, 1f)
      )
    )
  }

  private fun decodeVoiceRecordingAck(env: WireEnvelope): DecodeResult {
    val sessionId = env.sessionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_SESSION_ID", "Missing sessionId in VOICE_RECORDING_ACK")
    val messageId = (env.messageId ?: env.ackFor)?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_MESSAGE_ID", "Missing messageId in VOICE_RECORDING_ACK")
    val seq = env.seq?.takeIf { it > 0L }
      ?: return DecodeResult.Failure("INVALID_SEQ", "Invalid seq in VOICE_RECORDING_ACK")
    val p = env.payload
      ?: return DecodeResult.Failure("MISSING_PAYLOAD", "Missing payload in VOICE_RECORDING_ACK")
    val qId = p.questionId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_QUESTION_ID", "Missing questionId in VOICE_RECORDING_ACK")
    val recId = p.recordingId?.takeIf { it.isNotBlank() }
      ?: return DecodeResult.Failure("MISSING_RECORDING_ID", "Missing recordingId in VOICE_RECORDING_ACK")
    val status = p.status?.takeIf { it.isNotBlank() } ?: ProtocolMessage.STATUS_SAVED
    return DecodeResult.Success(
      ProtocolMessage.VoiceRecordingAck(
        v = env.v!!,
        sessionId = sessionId,
        messageId = messageId,
        seq = seq,
        questionId = qId,
        recordingId = recId,
        savedFilePath = p.savedFilePath,
        status = status
      )
    )
  }
}
