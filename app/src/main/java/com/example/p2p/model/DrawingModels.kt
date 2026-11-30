package com.example.p2p.model

data class DrawingPoint(
  val x: Float,
  val y: Float,
  val p: Float = 0.5f
)

data class DrawingStroke(
  val strokeId: Long,
  val colorHex: String = "#0F172A",
  val strokeWidthNorm: Float = 0.006f,
  val pointerType: String = "stylus",
  val points: List<DrawingPoint>
)

data class DrawingQuestion(
  val questionId: String,
  val title: String,
  val prompt: String,
  val durationSeconds: Int = 15,
  val stylusOnly: Boolean = true
)

data class DisplayedDrawingCommand(
  val sessionId: String,
  val messageId: String,
  val seq: Long,
  val question: DrawingQuestion,
  val receivedAtMs: Long
)

enum class DrawingSyncStatus(val labelZh: String) {
  NONE("未下发画图题"),
  PENDING("等待展示端打开画板…"),
  RETRYING("重发画图题中…"),
  DRAWING("展示端作画同步中"),
  COMPLETED_SAVED("15秒结束 · 已保存最终画作"),
  FAILED("画图题下发失败")
}

data class SavedDrawingRecord(
  val id: Long,
  val seq: Long,
  val questionId: String,
  val title: String,
  val prompt: String,
  val strokes: List<DrawingStroke>,
  val durationMs: Long,
  val strokeCount: Int,
  val pointCount: Int,
  val stylusPointCount: Int,
  val savedFilePath: String?,
  val savedAtMs: Long
)

data class ControllerDrawingTelemetry(
  val activeQuestion: DrawingQuestion? = null,
  val activeSeq: Long = 0L,
  val status: DrawingSyncStatus = DrawingSyncStatus.NONE,
  val remainingMs: Long = 0L,
  val liveStrokes: List<DrawingStroke> = emptyList(),
  val displayRttMs: Long? = null,
  val latestSaved: SavedDrawingRecord? = null,
  val savedDrawings: List<SavedDrawingRecord> = emptyList()
)

data class DisplayDrawingState(
  val command: DisplayedDrawingCommand? = null,
  val strokes: List<DrawingStroke> = emptyList(),
  val remainingMs: Long = 0L,
  val isFinished: Boolean = false,
  val acknowledgedByController: Boolean = false,
  val stylusOnly: Boolean = true,
  val rejectedTouchCount: Int = 0
)

object DemoDrawingBank {
  val presets: List<DrawingQuestion> =
    listOf(
      DrawingQuestion(
        questionId = "D1",
        title = "画图 1 · 小房子",
        prompt = "请在 15 秒内用主动笔在画布上画一座带屋顶、门和窗户的小房子。",
        durationSeconds = 15,
        stylusOnly = true
      ),
      DrawingQuestion(
        questionId = "D2",
        title = "画图 2 · 钟表 (3点整)",
        prompt = "请在 15 秒内用主动笔画出圆形表盘，并标出指向 3 点整的时针与分针。",
        durationSeconds = 15,
        stylusOnly = true
      ),
      DrawingQuestion(
        questionId = "D3",
        title = "画图 3 · 曲线连线",
        prompt = "请在 15 秒内用主动笔绘制一条从左上到右下的连续波浪线或几何图形。",
        durationSeconds = 15,
        stylusOnly = true
      )
    )
}
