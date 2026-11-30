package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val ShapeCardPaper = Color(0xFFF8FAFC)
private val ShapeCardBorder = Color(0xFFCBD5E1)
private val ShapeRed = Color(0xFFDC2626)
private val ShapeBlue = Color(0xFF2563EB)
private val ShapeGreen = Color(0xFF16A34A)
private val ShapeYellow = Color(0xFFEAB308)

@Composable
fun ShapeGraphicBox(
  shapeKey: String,
  modifier: Modifier = Modifier
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .clip(RoundedCornerShape(12.dp))
        .background(ShapeCardPaper)
        .border(1.dp, ShapeCardBorder, RoundedCornerShape(12.dp))
        .padding(8.dp)
  ) {
    Canvas(modifier = Modifier.matchParentSize()) {
      drawShapeByKey(shapeKey)
    }
  }
}

private fun DrawScope.drawShapeByKey(shapeKey: String) {
  val cx = size.width / 2f
  val cy = size.height / 2f
  val r = min(size.width, size.height) * 0.40f

  when (shapeKey) {
    "red_triangle" -> {
      drawRegularPolygon(cx, cy + r * 0.1f, r, sides = 3, startAngleDeg = -90f, color = ShapeRed)
    }
    "blue_circle_star" -> {
      drawCircle(color = ShapeBlue, radius = r, center = Offset(cx, cy))
      drawStar(cx, cy, outerR = r * 0.56f, innerR = r * 0.25f, color = Color.White)
    }
    "blue_circle_ring" -> {
      drawCircle(color = ShapeBlue, radius = r, center = Offset(cx, cy), style = Stroke(width = r * 0.22f))
      drawCircle(color = ShapeBlue, radius = r * 0.52f, center = Offset(cx, cy), style = Stroke(width = r * 0.18f))
    }
    "yellow_star" -> {
      drawStar(cx, cy, outerR = r, innerR = r * 0.44f, color = ShapeYellow)
    }
    "blue_circle" -> {
      drawCircle(color = ShapeBlue, radius = r, center = Offset(cx, cy))
    }
    "blue_star" -> {
      drawStar(cx, cy, outerR = r, innerR = r * 0.44f, color = ShapeBlue)
    }
    "green_square" -> {
      val side = r * 1.62f
      drawRect(
        color = ShapeGreen,
        topLeft = Offset(cx - side / 2f, cy - side / 2f),
        size = Size(side, side)
      )
    }
    "green_hexagon" -> {
      drawRegularPolygon(cx, cy, r, sides = 6, startAngleDeg = 0f, color = ShapeGreen)
    }
    else -> {
      drawCircle(color = ShapeBlue, radius = r, center = Offset(cx, cy))
    }
  }
}

private fun DrawScope.drawRegularPolygon(
  cx: Float,
  cy: Float,
  radius: Float,
  sides: Int,
  startAngleDeg: Float,
  color: Color
) {
  val path = Path()
  for (i in 0 until sides) {
    val rad = (startAngleDeg + i * 360f / sides) * (PI / 180.0)
    val x = cx + (radius * cos(rad)).toFloat()
    val y = cy + (radius * sin(rad)).toFloat()
    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
  }
  path.close()
  drawPath(path = path, color = color)
  drawPath(path = path, color = color, style = Stroke(width = 3f, join = StrokeJoin.Round, cap = StrokeCap.Round))
}

private fun DrawScope.drawStar(
  cx: Float,
  cy: Float,
  outerR: Float,
  innerR: Float,
  color: Color
) {
  val path = Path()
  val totalPoints = 10
  for (i in 0 until totalPoints) {
    val rad = (-90.0 + i * 36.0) * (PI / 180.0)
    val dist = if (i % 2 == 0) outerR else innerR
    val x = cx + (dist * cos(rad)).toFloat()
    val y = cy + (dist * sin(rad)).toFloat()
    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
  }
  path.close()
  drawPath(path = path, color = color)
}
