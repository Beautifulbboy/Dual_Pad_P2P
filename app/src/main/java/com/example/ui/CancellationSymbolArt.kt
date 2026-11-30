package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.p2p.model.CancellationSymbol
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CancellationSymbolGraphic(
  symbol: CancellationSymbol,
  modifier: Modifier = Modifier
) {
  Canvas(modifier = modifier) {
    val s = minOf(size.width, size.height)
    val cx = size.width / 2f
    val cy = size.height / 2f
    val fillScale = if (symbol == CancellationSymbol.STAR || symbol == CancellationSymbol.SUN) 1.24f else 1.34f
    withTransform({
      scale(scaleX = fillScale, scaleY = fillScale, pivot = Offset(cx, cy))
    }) {
      when (symbol) {
        CancellationSymbol.APPLE -> drawApple(cx, cy, s)
        CancellationSymbol.STAR -> drawStar(cx, cy, s)
        CancellationSymbol.UMBRELLA -> drawUmbrella(cx, cy, s)
        CancellationSymbol.HOUSE -> drawHouse(cx, cy, s)
        CancellationSymbol.SUN -> drawSun(cx, cy, s)
        CancellationSymbol.MOON -> drawMoon(cx, cy, s)
        CancellationSymbol.LEAF -> drawLeaf(cx, cy, s)
        CancellationSymbol.CLOCK -> drawClock(cx, cy, s)
        CancellationSymbol.FISH -> drawFish(cx, cy, s)
        CancellationSymbol.BELL -> drawBell(cx, cy, s)
        CancellationSymbol.TRIANGLE -> drawTriangle(cx, cy, s)
        CancellationSymbol.FLOWER -> drawFlower(cx, cy, s)
      }
    }
  }
}

private fun DrawScope.drawApple(cx: Float, cy: Float, s: Float) {
  val r = s * 0.28f
  drawCircle(color = Color(0xFFEF4444), radius = r, center = Offset(cx - r * 0.22f, cy + s * 0.05f))
  drawCircle(color = Color(0xFFDC2626), radius = r, center = Offset(cx + r * 0.22f, cy + s * 0.05f))
  drawLine(
    color = Color(0xFF78350F),
    start = Offset(cx, cy - r * 0.65f),
    end = Offset(cx + s * 0.04f, cy - r * 1.15f),
    strokeWidth = (s * 0.06f).coerceAtLeast(2f),
    cap = StrokeCap.Round
  )
  val leaf = Path().apply {
    moveTo(cx + s * 0.02f, cy - r * 0.95f)
    quadraticTo(cx + s * 0.24f, cy - r * 1.25f, cx + s * 0.26f, cy - r * 0.72f)
    close()
  }
  drawPath(leaf, color = Color(0xFF16A34A))
}

private fun DrawScope.drawStar(cx: Float, cy: Float, s: Float) {
  val outerR = s * 0.38f
  val innerR = s * 0.16f
  val path = Path()
  for (i in 0 until 10) {
    val angle = -PI / 2.0 + i * (PI / 5.0)
    val rad = if (i % 2 == 0) outerR else innerR
    val px = cx + (rad * cos(angle)).toFloat()
    val py = cy + (rad * sin(angle)).toFloat()
    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
  }
  path.close()
  drawPath(path, color = Color(0xFFF59E0B))
  drawPath(path, color = Color(0xFFB45309), style = Stroke(width = (s * 0.04f).coerceAtLeast(1.5f), join = StrokeJoin.Round))
}

private fun DrawScope.drawUmbrella(cx: Float, cy: Float, s: Float) {
  val domeW = s * 0.68f
  val domeH = s * 0.50f
  drawArc(
    color = Color(0xFF2563EB),
    startAngle = 180f,
    sweepAngle = 180f,
    useCenter = true,
    topLeft = Offset(cx - domeW / 2f, cy - s * 0.30f),
    size = Size(domeW, domeH)
  )
  drawLine(
    color = Color(0xFF1E3A8A),
    start = Offset(cx, cy - s * 0.34f),
    end = Offset(cx, cy + s * 0.24f),
    strokeWidth = (s * 0.055f).coerceAtLeast(2f),
    cap = StrokeCap.Round
  )
  drawArc(
    color = Color(0xFF1E3A8A),
    startAngle = 0f,
    sweepAngle = 180f,
    useCenter = false,
    topLeft = Offset(cx, cy + s * 0.14f),
    size = Size(s * 0.16f, s * 0.16f),
    style = Stroke(width = (s * 0.055f).coerceAtLeast(2f), cap = StrokeCap.Round)
  )
}

private fun DrawScope.drawHouse(cx: Float, cy: Float, s: Float) {
  val roof = Path().apply {
    moveTo(cx, cy - s * 0.34f)
    lineTo(cx - s * 0.36f, cy - s * 0.02f)
    lineTo(cx + s * 0.36f, cy - s * 0.02f)
    close()
  }
  drawPath(roof, color = Color(0xFFEA580C))
  drawRect(
    color = Color(0xFFFED7AA),
    topLeft = Offset(cx - s * 0.26f, cy - s * 0.02f),
    size = Size(s * 0.52f, s * 0.34f)
  )
  drawRect(
    color = Color(0xFF9A3412),
    topLeft = Offset(cx - s * 0.08f, cy + s * 0.10f),
    size = Size(s * 0.16f, s * 0.22f)
  )
}

private fun DrawScope.drawSun(cx: Float, cy: Float, s: Float) {
  val coreR = s * 0.20f
  drawCircle(color = Color(0xFFFACC15), radius = coreR, center = Offset(cx, cy))
  drawCircle(color = Color(0xFFEA580C), radius = coreR, center = Offset(cx, cy), style = Stroke(width = (s * 0.04f).coerceAtLeast(1.5f)))
  for (i in 0 until 8) {
    val ang = i * (PI / 4.0)
    val r1 = s * 0.26f
    val r2 = s * 0.37f
    drawLine(
      color = Color(0xFFF97316),
      start = Offset(cx + (r1 * cos(ang)).toFloat(), cy + (r1 * sin(ang)).toFloat()),
      end = Offset(cx + (r2 * cos(ang)).toFloat(), cy + (r2 * sin(ang)).toFloat()),
      strokeWidth = (s * 0.055f).coerceAtLeast(2f),
      cap = StrokeCap.Round
    )
  }
}

private fun DrawScope.drawMoon(cx: Float, cy: Float, s: Float) {
  val path = Path().apply {
    moveTo(cx + s * 0.14f, cy - s * 0.32f)
    cubicTo(cx - s * 0.30f, cy - s * 0.26f, cx - s * 0.30f, cy + s * 0.26f, cx + s * 0.14f, cy + s * 0.32f)
    cubicTo(cx - s * 0.06f, cy + s * 0.16f, cx - s * 0.06f, cy - s * 0.16f, cx + s * 0.14f, cy - s * 0.32f)
    close()
  }
  drawPath(path, color = Color(0xFF6366F1))
}

private fun DrawScope.drawLeaf(cx: Float, cy: Float, s: Float) {
  val leaf = Path().apply {
    moveTo(cx - s * 0.28f, cy + s * 0.24f)
    cubicTo(cx - s * 0.30f, cy - s * 0.28f, cx + s * 0.18f, cy - s * 0.36f, cx + s * 0.30f, cy - s * 0.28f)
    cubicTo(cx + s * 0.32f, cy + s * 0.18f, cx - s * 0.08f, cy + s * 0.34f, cx - s * 0.28f, cy + s * 0.24f)
    close()
  }
  drawPath(leaf, color = Color(0xFF16A34A))
  drawLine(
    color = Color(0xFFDCFCE7),
    start = Offset(cx - s * 0.22f, cy + s * 0.20f),
    end = Offset(cx + s * 0.20f, cy - s * 0.20f),
    strokeWidth = (s * 0.045f).coerceAtLeast(1.5f),
    cap = StrokeCap.Round
  )
}

private fun DrawScope.drawClock(cx: Float, cy: Float, s: Float) {
  val r = s * 0.32f
  drawCircle(color = Color(0xFFE0F2FE), radius = r, center = Offset(cx, cy))
  drawCircle(
    color = Color(0xFF0284C7),
    radius = r,
    center = Offset(cx, cy),
    style = Stroke(width = (s * 0.06f).coerceAtLeast(2f))
  )
  drawLine(
    color = Color(0xFF0F172A),
    start = Offset(cx, cy),
    end = Offset(cx, cy - r * 0.62f),
    strokeWidth = (s * 0.05f).coerceAtLeast(2f),
    cap = StrokeCap.Round
  )
  drawLine(
    color = Color(0xFFDC2626),
    start = Offset(cx, cy),
    end = Offset(cx + r * 0.56f, cy),
    strokeWidth = (s * 0.045f).coerceAtLeast(2f),
    cap = StrokeCap.Round
  )
}

private fun DrawScope.drawFish(cx: Float, cy: Float, s: Float) {
  val bodyW = s * 0.46f
  val bodyH = s * 0.30f
  drawOval(
    color = Color(0xFF06B6D4),
    topLeft = Offset(cx - s * 0.30f, cy - bodyH / 2f),
    size = Size(bodyW, bodyH)
  )
  val tail = Path().apply {
    moveTo(cx + s * 0.14f, cy)
    lineTo(cx + s * 0.34f, cy - s * 0.18f)
    lineTo(cx + s * 0.34f, cy + s * 0.18f)
    close()
  }
  drawPath(tail, color = Color(0xFF0891B2))
  drawCircle(color = Color(0xFF0F172A), radius = (s * 0.04f).coerceAtLeast(1.5f), center = Offset(cx - s * 0.16f, cy - s * 0.04f))
}

private fun DrawScope.drawBell(cx: Float, cy: Float, s: Float) {
  val bell = Path().apply {
    moveTo(cx, cy - s * 0.30f)
    cubicTo(cx - s * 0.24f, cy - s * 0.28f, cx - s * 0.22f, cy + s * 0.10f, cx - s * 0.32f, cy + s * 0.20f)
    lineTo(cx + s * 0.32f, cy + s * 0.20f)
    cubicTo(cx + s * 0.22f, cy + s * 0.10f, cx + s * 0.24f, cy - s * 0.28f, cx, cy - s * 0.30f)
    close()
  }
  drawPath(bell, color = Color(0xFFEAB308))
  drawCircle(color = Color(0xFFB45309), radius = s * 0.08f, center = Offset(cx, cy + s * 0.27f))
}

private fun DrawScope.drawTriangle(cx: Float, cy: Float, s: Float) {
  val path = Path().apply {
    moveTo(cx, cy - s * 0.32f)
    lineTo(cx - s * 0.32f, cy + s * 0.28f)
    lineTo(cx + s * 0.32f, cy + s * 0.28f)
    close()
  }
  drawPath(path, color = Color(0xFF9333EA))
  drawRoundRect(
    color = Color(0xFF581C87),
    topLeft = Offset(cx - s * 0.04f, cy - s * 0.04f),
    size = Size(s * 0.08f, s * 0.08f),
    cornerRadius = CornerRadius(4f, 4f)
  )
}

private fun DrawScope.drawFlower(cx: Float, cy: Float, s: Float) {
  val petalOffset = s * 0.18f
  val petalR = s * 0.14f
  for (i in 0 until 6) {
    val ang = i * (PI / 3.0)
    drawCircle(
      color = Color(0xFFEC4899),
      radius = petalR,
      center = Offset(cx + (petalOffset * cos(ang)).toFloat(), cy + (petalOffset * sin(ang)).toFloat())
    )
  }
  drawCircle(color = Color(0xFFFACC15), radius = s * 0.13f, center = Offset(cx, cy))
}
