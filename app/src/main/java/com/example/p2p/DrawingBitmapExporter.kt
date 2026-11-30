package com.example.p2p

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.example.p2p.model.DrawingStroke
import java.io.File
import java.io.FileOutputStream

object DrawingBitmapExporter {
  private const val EXPORT_WIDTH = 1200
  private const val EXPORT_HEIGHT = 800

  fun saveDrawingPng(
    context: Context?,
    seq: Long,
    questionId: String,
    strokes: List<DrawingStroke>,
    savedAtMs: Long
  ): String? {
    if (context == null) return null
    return runCatching {
      val dir = File(context.filesDir, "drawings")
      if (!dir.exists()) {
        dir.mkdirs()
      }
      val file = File(dir, "draw_seq${seq}_${questionId}_${savedAtMs}.png")
      val bitmap = Bitmap.createBitmap(EXPORT_WIDTH, EXPORT_HEIGHT, Bitmap.Config.ARGB_8888)
      try {
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor("#F8FAFC"))

        val borderPaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 3f
          }
        canvas.drawRect(1.5f, 1.5f, EXPORT_WIDTH - 1.5f, EXPORT_HEIGHT - 1.5f, borderPaint)

        val strokePaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
          }
        val dotPaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
          }

        strokes.forEach { stroke ->
          if (stroke.points.isEmpty()) return@forEach
          val parsedColor =
            runCatching { Color.parseColor(stroke.colorHex) }.getOrDefault(Color.parseColor("#0F172A"))
          val baseWidth = (stroke.strokeWidthNorm * EXPORT_WIDTH).coerceIn(3f, 24f)
          if (stroke.points.size == 1) {
            dotPaint.color = parsedColor
            val pt = stroke.points.first()
            canvas.drawCircle(pt.x * EXPORT_WIDTH, pt.y * EXPORT_HEIGHT, baseWidth * 0.55f, dotPaint)
          } else {
            strokePaint.color = parsedColor
            val avgPressure = stroke.points.map { it.p }.average().toFloat().coerceIn(0.2f, 1.2f)
            strokePaint.strokeWidth = (baseWidth * (0.7f + 0.5f * avgPressure)).coerceIn(2.5f, 28f)
            val path = Path()
            val first = stroke.points.first()
            var prevX = first.x * EXPORT_WIDTH
            var prevY = first.y * EXPORT_HEIGHT
            path.moveTo(prevX, prevY)
            for (i in 1 until stroke.points.size) {
              val cur = stroke.points[i]
              val curX = cur.x * EXPORT_WIDTH
              val curY = cur.y * EXPORT_HEIGHT
              val midX = (prevX + curX) * 0.5f
              val midY = (prevY + curY) * 0.5f
              path.quadTo(prevX, prevY, midX, midY)
              prevX = curX
              prevY = curY
            }
            path.lineTo(prevX, prevY)
            canvas.drawPath(path, strokePaint)
          }
        }

        FileOutputStream(file).use { fos ->
          bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
        }
        file.absolutePath
      } finally {
        bitmap.recycle()
      }
    }.getOrNull()
  }
}
