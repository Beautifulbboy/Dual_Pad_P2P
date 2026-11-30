package com.example.p2p.model

data class QuestionOption(
  val id: String,
  val label: String,
  val shapeKey: String? = null
)

data class DemoQuestion(
  val questionId: String,
  val title: String,
  val prompt: String,
  val options: List<QuestionOption>,
  val correctOptionId: String? = null,
  val allowMultiple: Boolean = false,
  val correctOptionIds: List<String> = emptyList(),
  val promptShapeKey: String? = null,
  val requiresSubmitButton: Boolean = false
) {
  val resolvedCorrectIds: List<String>
    get() =
      when {
        correctOptionIds.isNotEmpty() -> correctOptionIds
        !correctOptionId.isNullOrBlank() ->
          correctOptionId.split(',').map { it.trim() }.filter { it.isNotBlank() }
        else -> emptyList()
      }

  val isVisualQuestion: Boolean
    get() = promptShapeKey != null || options.any { it.shapeKey != null }

  val needsExplicitSubmit: Boolean
    get() = allowMultiple || requiresSubmitButton || isVisualQuestion
}

data class DisplayedQuestionCommand(
  val sessionId: String,
  val messageId: String,
  val seq: Long,
  val question: DemoQuestion,
  val receivedAtMs: Long,
  val resetEpoch: Int = 0
)

enum class QuestionDisplayAckStatus(val labelZh: String) {
  NONE("未下发题目"),
  PENDING("等待展示端呈现…"),
  RETRYING("重发题目中…"),
  DISPLAYED("展示端已呈现，等待作答"),
  ANSWERED("已收到展示端答案"),
  FAILED("题目下发失败/超时")
}

data class SubmittedAnswerState(
  val sessionId: String,
  val messageId: String,
  val seq: Long,
  val questionId: String,
  val selectedOptionId: String,
  val selectedOptionLabel: String,
  val selectedOptionIds: List<String> = listOf(selectedOptionId),
  val attemptNumber: Int = 1,
  val responseTimeMs: Long,
  val submittedAtMs: Long,
  val acknowledgedByController: Boolean = false
)

data class QuestionAnswerRecord(
  val id: Long,
  val seq: Long,
  val questionId: String,
  val questionTitle: String,
  val selectedOptionId: String,
  val selectedOptionLabel: String,
  val selectedOptionIds: List<String> = listOf(selectedOptionId),
  val attemptNumber: Int = 1,
  val wasReset: Boolean = false,
  val isCorrect: Boolean?,
  val responseTimeMs: Long,
  val roundTripFromPushMs: Long?,
  val answeredAtMs: Long
)

data class ControllerQuestionTelemetry(
  val activeQuestion: DemoQuestion? = null,
  val activeSeq: Long = 0L,
  val resetEpoch: Int = 0,
  val resetPendingAck: Boolean = false,
  val pushedAtMs: Long? = null,
  val displayRttMs: Long? = null,
  val status: QuestionDisplayAckStatus = QuestionDisplayAckStatus.NONE,
  val latestAnswer: QuestionAnswerRecord? = null,
  val answerRecords: List<QuestionAnswerRecord> = emptyList()
)

enum class DisplayContentMode {
  NONE,
  IMAGE,
  QUESTION,
  DRAWING,
  VOICE,
  CANCELLATION
}

object DemoQuestionBank {
  val presets: List<DemoQuestion> =
    listOf(
      DemoQuestion(
        questionId = "VQ1",
        title = "看图单选 · 图形匹配",
        prompt = "请观察参考图形，从下方选出【形状与颜色完全相同】的一项并点击提交：",
        options =
          listOf(
            QuestionOption("A", "红色三角形", shapeKey = "red_triangle"),
            QuestionOption("B", "蓝底白星圆", shapeKey = "blue_circle_star"),
            QuestionOption("C", "蓝色双圆环", shapeKey = "blue_circle_ring"),
            QuestionOption("D", "黄色五角星", shapeKey = "yellow_star")
          ),
        correctOptionId = "B",
        allowMultiple = false,
        correctOptionIds = listOf("B"),
        promptShapeKey = "blue_circle_star",
        requiresSubmitButton = true
      ),
      DemoQuestion(
        questionId = "VQ2",
        title = "看图多选 · 蓝色图形",
        prompt = "请看图选出所有【蓝色图形】（多选，选好后点击提交）：",
        options =
          listOf(
            QuestionOption("A", "蓝色圆形", shapeKey = "blue_circle"),
            QuestionOption("B", "红色三角形", shapeKey = "red_triangle"),
            QuestionOption("C", "蓝色五角星", shapeKey = "blue_star"),
            QuestionOption("D", "绿色正方形", shapeKey = "green_square")
          ),
        correctOptionId = "A,C",
        allowMultiple = true,
        correctOptionIds = listOf("A", "C"),
        promptShapeKey = null,
        requiresSubmitButton = true
      ),
      DemoQuestion(
        questionId = "Q1",
        title = "第 1 题 · 图形辨识",
        prompt = "请从以下选项中选出「蓝色圆形」对应的描述：",
        options =
          listOf(
            QuestionOption("A", "红色正方形"),
            QuestionOption("B", "蓝色圆形"),
            QuestionOption("C", "绿色三角形"),
            QuestionOption("D", "黄色五角星")
          ),
        correctOptionId = "B"
      ),
      DemoQuestion(
        questionId = "Q2",
        title = "第 2 题 · 数字规律",
        prompt = "请观察数列规律并选择括号中应填入的数字：2、4、6、8、（  ）",
        options =
          listOf(
            QuestionOption("A", "9"),
            QuestionOption("B", "10"),
            QuestionOption("C", "11"),
            QuestionOption("D", "12")
          ),
        correctOptionId = "B"
      ),
      DemoQuestion(
        questionId = "Q3",
        title = "第 3 题 · 语义归类",
        prompt = "下列哪一项与「苹果、香蕉」属于同一类别？",
        options =
          listOf(
            QuestionOption("A", "汽车"),
            QuestionOption("B", "铅笔"),
            QuestionOption("C", "西瓜"),
            QuestionOption("D", "桌子")
          ),
        correctOptionId = "C"
      ),
      DemoQuestion(
        questionId = "Q4",
        title = "第 4 题 · 空间方向",
        prompt = "面向东方站立时，你的左手边对应的是哪一个方向？",
        options =
          listOf(
            QuestionOption("A", "北方"),
            QuestionOption("B", "南方"),
            QuestionOption("C", "西方"),
            QuestionOption("D", "东北方")
          ),
        correctOptionId = "A"
      )
    )
}
