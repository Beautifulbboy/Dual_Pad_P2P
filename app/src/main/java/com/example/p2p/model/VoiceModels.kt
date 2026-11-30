package com.example.p2p.model

import kotlin.random.Random

data class VoiceQuestion(
  val questionId: String,
  val title: String,
  val prompt: String,
  val digits: List<String>,
  val points: Int = 1,
  val digitIntervalMs: Long = 650L,
  val speechRate: Float = 0.9f
) {
  val digitsDisplayText: String
    get() = digits.joinToString(" · ")
}

enum class VoiceSessionPhase(val labelZh: String) {
  IDLE("未开始"),
  SENDING("正在下发播报指令…"),
  SPEAKING("展示端正在语音播报数字…"),
  RECORDING("展示端录音中（等待主控评分）"),
  STOPPING("正在暂停录音并保存音频…"),
  GRADED("已暂停录音并记录得分与录音"),
  PERMISSION_REQUIRED("展示端缺少麦克风录音权限"),
  FAILED("语音指令下发失败");

  companion object {
    fun fromWire(value: String?): VoiceSessionPhase? =
      entries.firstOrNull { it.name == value }
  }
}

data class VoiceRecordItem(
  val id: Long,
  val seq: Long,
  val recordingId: String,
  val questionId: String,
  val title: String,
  val digitsText: String,
  val isCorrect: Boolean,
  val scoreAwarded: Int,
  val maxScore: Int,
  val audioDurationMs: Long,
  val audioBytes: Int,
  val sampleRate: Int,
  val wavFilePath: String?,
  val recordedAtMs: Long,
  val audioReceivedComplete: Boolean
)

data class ControllerVoiceTelemetry(
  val activeQuestion: VoiceQuestion? = null,
  val activeSeq: Long = 0L,
  val activeRecordingId: String? = null,
  val phase: VoiceSessionPhase = VoiceSessionPhase.IDLE,
  val displayRttMs: Long? = null,
  val currentDigitIndex: Int = -1,
  val receivedAudioBytes: Int = 0,
  val recordingDurationMs: Long = 0L,
  val latestAudioLevel: Float = 0f,
  val pendingGradeIsCorrect: Boolean? = null,
  val totalScore: Int = 0,
  val maxTotalScore: Int = 0,
  val records: List<VoiceRecordItem> = emptyList(),
  val playingRecordId: String? = null,
  val playbackPositionMs: Long = 0L,
  val playbackDurationMs: Long = 0L,
  val errorMessage: String? = null
)

data class DisplayVoiceState(
  val sessionId: String = "",
  val messageId: String = "",
  val seq: Long = 0L,
  val question: VoiceQuestion? = null,
  val phase: VoiceSessionPhase = VoiceSessionPhase.IDLE,
  val currentDigitIndex: Int = -1,
  val recordingId: String? = null,
  val recordingElapsedMs: Long = 0L,
  val micLevel: Float = 0f,
  val lastGradeIsCorrect: Boolean? = null,
  val lastScoreAwarded: Int? = null,
  val hasMicPermission: Boolean = true,
  val statusMessage: String? = null,
  val acknowledgedByController: Boolean = false
)

object DemoVoiceBank {
  val presets: List<VoiceQuestion> =
    listOf(
      VoiceQuestion(
        questionId = "V1",
        title = "语音 1 · 3位数字",
        prompt = "请仔细聆听展示端播报的数字，播报完成后大声复述刚才听到的数字。",
        digits = listOf("3", "8", "5"),
        points = 1,
        digitIntervalMs = 650L,
        speechRate = 0.9f
      ),
      VoiceQuestion(
        questionId = "V2",
        title = "语音 2 · 4位数字",
        prompt = "请仔细聆听展示端播报的数字，播报完成后按顺序大声复述。",
        digits = listOf("7", "2", "9", "4"),
        points = 1,
        digitIntervalMs = 650L,
        speechRate = 0.9f
      ),
      VoiceQuestion(
        questionId = "V3",
        title = "语音 3 · 5位数字",
        prompt = "请仔细聆听展示端播报的 5 个数字，播报完成后按顺序口头作答。",
        digits = listOf("6", "1", "8", "3", "9"),
        points = 2,
        digitIntervalMs = 600L,
        speechRate = 0.9f
      )
    )

  fun randomQuestion(length: Int = 4, points: Int = 1): VoiceQuestion {
    val count = length.coerceIn(2, 9)
    val digits = List(count) { Random.nextInt(0, 10).toString() }
    return VoiceQuestion(
      questionId = "VR_${System.currentTimeMillis() % 10000}",
      title = "随机 · ${count}位数字",
      prompt = "请仔细聆听展示端播报的 $count 个数字，播报完成后按顺序大声复述。",
      digits = digits,
      points = points.coerceIn(1, 10),
      digitIntervalMs = 650L,
      speechRate = 0.9f
    )
  }
}
