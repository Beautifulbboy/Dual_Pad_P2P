package com.example.p2p.model

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

enum class CancellationSymbol(
  val id: String,
  val labelZh: String
) {
  APPLE("APPLE", "红苹果"),
  STAR("STAR", "五角星"),
  UMBRELLA("UMBRELLA", "蓝色雨伞"),
  HOUSE("HOUSE", "小房子"),
  SUN("SUN", "太阳"),
  MOON("MOON", "弯月"),
  LEAF("LEAF", "绿树叶"),
  CLOCK("CLOCK", "时钟"),
  FISH("FISH", "小鱼"),
  BELL("BELL", "铃铛"),
  TRIANGLE("TRIANGLE", "三角形"),
  FLOWER("FLOWER", "花朵");

  companion object {
    fun fromId(raw: String?): CancellationSymbol? =
      entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) }
  }
}

enum class CancellationLayoutMode(
  val wireValue: String,
  val labelZh: String
) {
  SCATTERED("scattered", "无序散落"),
  GRID("grid", "顺序网格");

  companion object {
    fun fromWire(raw: String?): CancellationLayoutMode =
      entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: SCATTERED
  }
}

data class CancellationTileItem(
  val index: Int,
  val symbolId: String,
  val cx: Float,
  val cy: Float,
  val wNorm: Float,
  val hNorm: Float,
  val rotationDeg: Float = 0f
)

data class CancellationQuestion(
  val questionId: String,
  val title: String,
  val prompt: String,
  val columns: Int = 8,
  val rows: Int = 5,
  val layoutMode: CancellationLayoutMode = CancellationLayoutMode.SCATTERED,
  val boardAspectRatio: Float = 1.75f,
  val targetSymbolIds: List<String>,
  val tiles: List<String>,
  val items: List<CancellationTileItem> = emptyList(),
  val durationSeconds: Int = 45,
  val stylusOnly: Boolean = true,
  val pointsPerCorrect: Int = 2,
  val penaltyPerWrong: Int = 1
) {
  val effectiveItems: List<CancellationTileItem>
    get() =
      if (items.isNotEmpty()) {
        items
      } else {
        DemoCancellationBank.buildGridItems(
          tileIds = tiles,
          columns = columns.coerceAtLeast(1),
          rows = rows.coerceAtLeast(1),
          boardAspectRatio = boardAspectRatio
        )
      }

  val totalTiles: Int
    get() = if (items.isNotEmpty()) items.size else tiles.size

  val targetCountInBoard: Int
    get() = effectiveItems.count { it.symbolId in targetSymbolIds }

  val targetSymbols: List<CancellationSymbol>
    get() = targetSymbolIds.mapNotNull { CancellationSymbol.fromId(it) }
}

data class DisplayedCancellationCommand(
  val sessionId: String,
  val messageId: String,
  val seq: Long,
  val question: CancellationQuestion,
  val receivedAtMs: Long
)

enum class CancellationSyncStatus(val labelZh: String) {
  NONE("未开始找图划消"),
  PENDING("等待展示端打开图板…"),
  RETRYING("重发找图题中…"),
  ACTIVE("展示端 45s 作答划线中"),
  PAUSED("计时结束已自动暂停 · 待主控核对判分"),
  GRADED("已完成最终判分并保存"),
  FAILED("找图题下发失败")
}

data class CancellationEvaluation(
  val autoMarkedIndices: Set<Int> = emptySet(),
  val effectiveMarkedIndices: Set<Int> = emptySet(),
  val correctIndices: Set<Int> = emptySet(),
  val wrongIndices: Set<Int> = emptySet(),
  val missedIndices: Set<Int> = emptySet(),
  val autoCorrectCount: Int = 0,
  val autoWrongCount: Int = 0,
  val autoMissedCount: Int = 0,
  val finalCorrectCount: Int = 0,
  val finalWrongCount: Int = 0,
  val finalMissedCount: Int = 0,
  val totalTargets: Int = 0,
  val suggestedScore: Int = 0,
  val maxScore: Int = 0,
  val wasManuallyAdjusted: Boolean = false
)

data class CancellationRecordItem(
  val id: Long,
  val seq: Long,
  val questionId: String,
  val title: String,
  val layoutMode: CancellationLayoutMode = CancellationLayoutMode.SCATTERED,
  val boardAspectRatio: Float = 1.75f,
  val targetSymbolIds: List<String>,
  val tiles: List<String>,
  val items: List<CancellationTileItem> = emptyList(),
  val columns: Int,
  val rows: Int,
  val strokes: List<DrawingStroke>,
  val autoMarkedIndices: Set<Int>,
  val finalMarkedIndices: Set<Int>,
  val autoCorrectCount: Int,
  val autoWrongCount: Int,
  val finalCorrectCount: Int,
  val finalWrongCount: Int,
  val missedCount: Int,
  val totalTargets: Int,
  val finalScore: Int,
  val maxScore: Int,
  val wasManuallyAdjusted: Boolean,
  val durationMs: Long,
  val stylusPointCount: Int,
  val savedAtMs: Long
)

data class ControllerCancellationTelemetry(
  val activeQuestion: CancellationQuestion? = null,
  val activeSeq: Long = 0L,
  val status: CancellationSyncStatus = CancellationSyncStatus.NONE,
  val remainingMs: Long = 0L,
  val liveStrokes: List<DrawingStroke> = emptyList(),
  val evaluation: CancellationEvaluation = CancellationEvaluation(),
  val manualFinalScore: Int = 0,
  val displayRttMs: Long? = null,
  val latestRecord: CancellationRecordItem? = null,
  val records: List<CancellationRecordItem> = emptyList()
)

data class DisplayCancellationState(
  val command: DisplayedCancellationCommand? = null,
  val strokes: List<DrawingStroke> = emptyList(),
  val markedTileIndices: Set<Int> = emptySet(),
  val remainingMs: Long = 0L,
  val isPaused: Boolean = false,
  val isGraded: Boolean = false,
  val finalScore: Int? = null,
  val finalCorrectCount: Int? = null,
  val finalWrongCount: Int? = null,
  val acknowledgedByController: Boolean = false,
  val stylusOnly: Boolean = true,
  val rejectedTouchCount: Int = 0
)

object CancellationGeometry {
  fun hitTestTileIndices(
    strokes: List<DrawingStroke>,
    question: CancellationQuestion
  ): Set<Int> {
    val items = question.effectiveItems
    if (items.isNotEmpty()) {
      return hitTestItems(strokes, items)
    }
    return hitTestTileIndices(strokes, question.columns, question.rows)
  }

  fun hitTestItems(
    strokes: List<DrawingStroke>,
    items: List<CancellationTileItem>
  ): Set<Int> {
    if (items.isEmpty() || strokes.isEmpty()) return emptySet()
    val hit = LinkedHashSet<Int>()
    for (stroke in strokes) {
      val pts = stroke.points
      if (pts.isEmpty()) continue
      if (pts.size == 1) {
        val p = pts[0]
        testSegmentAgainstItems(p, p, items, hit)
      } else {
        for (i in 0 until pts.size - 1) {
          testSegmentAgainstItems(pts[i], pts[i + 1], items, hit)
        }
      }
    }
    return hit
  }

  private fun testSegmentAgainstItems(
    a: DrawingPoint,
    b: DrawingPoint,
    items: List<CancellationTileItem>,
    out: MutableSet<Int>
  ) {
    val segMinX = min(a.x, b.x)
    val segMaxX = max(a.x, b.x)
    val segMinY = min(a.y, b.y)
    val segMaxY = max(a.y, b.y)
    for (item in items) {
      val halfW = item.wNorm * 0.45f
      val halfH = item.hNorm * 0.45f
      val left = (item.cx - halfW).coerceIn(0f, 1f)
      val right = (item.cx + halfW).coerceIn(0f, 1f)
      val top = (item.cy - halfH).coerceIn(0f, 1f)
      val bottom = (item.cy + halfH).coerceIn(0f, 1f)
      if (segMaxX < left || segMinX > right || segMaxY < top || segMinY > bottom) continue
      if (segmentIntersectsRect(a.x, a.y, b.x, b.y, left, top, right, bottom)) {
        out.add(item.index)
      }
    }
  }

  /**
   * Fallback grid hit-test when explicit item coordinates are omitted.
   */
  fun hitTestTileIndices(
    strokes: List<DrawingStroke>,
    columns: Int,
    rows: Int
  ): Set<Int> {
    if (columns <= 0 || rows <= 0 || strokes.isEmpty()) return emptySet()
    val hit = LinkedHashSet<Int>()
    for (stroke in strokes) {
      val pts = stroke.points
      if (pts.isEmpty()) continue
      if (pts.size == 1) {
        hitTestSegment(pts[0], pts[0], columns, rows, hit)
      } else {
        for (i in 0 until pts.size - 1) {
          hitTestSegment(pts[i], pts[i + 1], columns, rows, hit)
        }
      }
    }
    return hit
  }

  private fun hitTestSegment(
    a: DrawingPoint,
    b: DrawingPoint,
    columns: Int,
    rows: Int,
    out: MutableSet<Int>
  ) {
    val cellW = 1f / columns
    val cellH = 1f / rows
    val insetX = cellW * 0.08f
    val insetY = cellH * 0.08f
    val segMinX = min(a.x, b.x).coerceIn(0f, 1f)
    val segMaxX = max(a.x, b.x).coerceIn(0f, 1f)
    val segMinY = min(a.y, b.y).coerceIn(0f, 1f)
    val segMaxY = max(a.y, b.y).coerceIn(0f, 1f)

    val startCol = (segMinX / cellW).toInt().coerceIn(0, columns - 1)
    val endCol = (segMaxX / cellW).toInt().coerceIn(0, columns - 1)
    val startRow = (segMinY / cellH).toInt().coerceIn(0, rows - 1)
    val endRow = (segMaxY / cellH).toInt().coerceIn(0, rows - 1)

    for (r in startRow..endRow) {
      val top = r * cellH + insetY
      val bottom = (r + 1) * cellH - insetY
      for (c in startCol..endCol) {
        val left = c * cellW + insetX
        val right = (c + 1) * cellW - insetX
        if (segmentIntersectsRect(a.x, a.y, b.x, b.y, left, top, right, bottom)) {
          out.add(r * columns + c)
        }
      }
    }
  }

  private fun segmentIntersectsRect(
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float
  ): Boolean {
    // Liang-Barsky line-box clipping
    val dx = x1 - x0
    val dy = y1 - y0
    var t0 = 0f
    var t1 = 1f
    val p = floatArrayOf(-dx, dx, -dy, dy)
    val q = floatArrayOf(x0 - left, right - x0, y0 - top, bottom - y0)
    for (i in 0 until 4) {
      if (p[i] == 0f) {
        if (q[i] < 0f) return false
      } else {
        val r = q[i] / p[i]
        if (p[i] < 0f) {
          if (r > t1) return false
          if (r > t0) t0 = r
        } else {
          if (r < t0) return false
          if (r < t1) t1 = r
        }
      }
    }
    return t0 <= t1
  }

  fun evaluateBoard(
    question: CancellationQuestion,
    autoMarkedIndices: Set<Int>,
    effectiveMarkedIndices: Set<Int>
  ): CancellationEvaluation {
    val items = question.effectiveItems
    val total = items.size
    val validAuto = autoMarkedIndices.filter { it in 0 until total }.toSet()
    val validEff = effectiveMarkedIndices.filter { it in 0 until total }.toSet()
    val targets = question.targetSymbolIds.toSet()

    val correct = LinkedHashSet<Int>()
    val wrong = LinkedHashSet<Int>()
    val missed = LinkedHashSet<Int>()
    var autoCorrect = 0
    var autoWrong = 0
    var autoMissed = 0
    var totalTargets = 0

    for (idx in 0 until total) {
      val isTarget = items[idx].symbolId in targets
      if (isTarget) totalTargets++

      val isAutoMarked = idx in validAuto
      if (isTarget && isAutoMarked) autoCorrect++
      else if (!isTarget && isAutoMarked) autoWrong++
      else if (isTarget) autoMissed++

      val isEffMarked = idx in validEff
      if (isTarget && isEffMarked) correct.add(idx)
      else if (!isTarget && isEffMarked) wrong.add(idx)
      else if (isTarget) missed.add(idx)
    }

    val maxScore = totalTargets * question.pointsPerCorrect
    val rawScore = correct.size * question.pointsPerCorrect - wrong.size * question.penaltyPerWrong
    val suggested = rawScore.coerceIn(0, maxScore)
    return CancellationEvaluation(
      autoMarkedIndices = validAuto,
      effectiveMarkedIndices = validEff,
      correctIndices = correct,
      wrongIndices = wrong,
      missedIndices = missed,
      autoCorrectCount = autoCorrect,
      autoWrongCount = autoWrong,
      autoMissedCount = autoMissed,
      finalCorrectCount = correct.size,
      finalWrongCount = wrong.size,
      finalMissedCount = missed.size,
      totalTargets = totalTargets,
      suggestedScore = suggested,
      maxScore = maxScore,
      wasManuallyAdjusted = validAuto != validEff
    )
  }
}

object DemoCancellationBank {
  const val DEFAULT_ASPECT_RATIO = 1.75f

  val presets: List<CancellationQuestion> =
    listOf(
      createShuffledQuestion(
        questionId = "C1",
        title = "划消 1 · 无序散落 40图（找3种）",
        targetSymbols = listOf(CancellationSymbol.APPLE, CancellationSymbol.STAR, CancellationSymbol.UMBRELLA),
        layoutMode = CancellationLayoutMode.SCATTERED,
        totalCount = 40,
        occurrencesPerTarget = 4,
        seed = 101L
      ),
      createShuffledQuestion(
        questionId = "C2",
        title = "划消 2 · 无序散落 48图（找3种）",
        targetSymbols = listOf(CancellationSymbol.SUN, CancellationSymbol.LEAF, CancellationSymbol.MOON),
        layoutMode = CancellationLayoutMode.SCATTERED,
        totalCount = 48,
        occurrencesPerTarget = 5,
        seed = 202L
      ),
      createShuffledQuestion(
        questionId = "C3",
        title = "划消 3 · 顺序网格 40图（找4种）",
        targetSymbols = listOf(
          CancellationSymbol.HOUSE,
          CancellationSymbol.CLOCK,
          CancellationSymbol.FISH,
          CancellationSymbol.BELL
        ),
        layoutMode = CancellationLayoutMode.GRID,
        totalCount = 40,
        occurrencesPerTarget = 3,
        seed = 303L
      )
    )

  fun gridDimensionsForCount(totalCount: Int): Pair<Int, Int> =
    when {
      totalCount <= 24 -> 6 to 4
      totalCount <= 36 -> 9 to 4
      totalCount <= 40 -> 8 to 5
      else -> 8 to 6
    }

  fun createShuffledQuestion(
    questionId: String = "CR_${System.currentTimeMillis() % 10000}",
    title: String? = null,
    targetSymbols: List<CancellationSymbol>,
    layoutMode: CancellationLayoutMode = CancellationLayoutMode.SCATTERED,
    totalCount: Int = 40,
    occurrencesPerTarget: Int = if (totalCount >= 44) 4 else 4,
    boardAspectRatio: Float = DEFAULT_ASPECT_RATIO,
    durationSeconds: Int = 45,
    stylusOnly: Boolean = true,
    seed: Long = System.nanoTime()
  ): CancellationQuestion {
    val cleanTargets =
      targetSymbols.distinct().ifEmpty {
        listOf(CancellationSymbol.APPLE, CancellationSymbol.STAR, CancellationSymbol.UMBRELLA)
      }.take(5)
    val (cols, rows) = gridDimensionsForCount(totalCount)
    val resolvedTotal = if (layoutMode == CancellationLayoutMode.GRID) cols * rows else totalCount.coerceIn(24, 60)

    val rng = Random(seed)
    val targetIds = cleanTargets.map { it.id }
    val distractors = CancellationSymbol.entries.filter { it !in cleanTargets }

    val tiles = ArrayList<String>(resolvedTotal)
    val adjustedOccurrences =
      minOf(occurrencesPerTarget.coerceAtLeast(2), (resolvedTotal / 2) / cleanTargets.size)
        .coerceAtLeast(2)
    for (t in cleanTargets) {
      repeat(adjustedOccurrences) {
        if (tiles.size < resolvedTotal) tiles.add(t.id)
      }
    }
    var dIdx = 0
    val shuffledDistractors = distractors.shuffled(rng)
    while (tiles.size < resolvedTotal) {
      val sym = shuffledDistractors[dIdx % shuffledDistractors.size]
      tiles.add(sym.id)
      dIdx++
    }
    tiles.shuffle(rng)

    val items =
      when (layoutMode) {
        CancellationLayoutMode.GRID ->
          buildGridItems(tiles, cols, rows, boardAspectRatio)
        CancellationLayoutMode.SCATTERED ->
          buildScatteredItems(tiles, boardAspectRatio, rng)
      }

    val targetLabelStr = cleanTargets.joinToString("、") { it.labelZh }
    return CancellationQuestion(
      questionId = questionId,
      title = title ?: "${layoutMode.labelZh} · ${resolvedTotal}图找${cleanTargets.size}种",
      prompt = "请在 ${durationSeconds} 秒内用主动笔找出所有【$targetLabelStr】并划线标记。",
      columns = cols,
      rows = rows,
      layoutMode = layoutMode,
      boardAspectRatio = boardAspectRatio,
      targetSymbolIds = targetIds,
      tiles = tiles,
      items = items,
      durationSeconds = durationSeconds,
      stylusOnly = stylusOnly,
      pointsPerCorrect = 2,
      penaltyPerWrong = 1
    )
  }

  fun createRandomQuestion(
    targetTypeCount: Int,
    layoutMode: CancellationLayoutMode = CancellationLayoutMode.SCATTERED,
    totalCount: Int = 40,
    seed: Long = System.nanoTime()
  ): CancellationQuestion {
    val count = targetTypeCount.coerceIn(2, 5)
    val rng = Random(seed)
    val targets = CancellationSymbol.entries.shuffled(rng).take(count)
    val occurrences =
      when {
        totalCount >= 46 && count <= 3 -> 5
        count >= 4 -> 3
        else -> 4
      }
    return createShuffledQuestion(
      questionId = "C${count}T_${(seed and 0xFFF)}",
      title = "${layoutMode.labelZh} ${totalCount}图 · 找 $count 种目标",
      targetSymbols = targets,
      layoutMode = layoutMode,
      totalCount = totalCount,
      occurrencesPerTarget = occurrences,
      seed = seed
    )
  }

  fun buildGridItems(
    tileIds: List<String>,
    columns: Int,
    rows: Int,
    boardAspectRatio: Float = DEFAULT_ASPECT_RATIO
  ): List<CancellationTileItem> {
    if (tileIds.isEmpty() || columns <= 0 || rows <= 0) return emptyList()
    val padX = 0.006f
    val padY = 0.008f
    val usableW = 1f - 2f * padX
    val usableH = 1f - 2f * padY
    val cellW = usableW / columns
    val cellH = usableH / rows
    val squareSizeY = min(cellW * boardAspectRatio, cellH) * 0.92f
    val wNorm = squareSizeY / boardAspectRatio
    val hNorm = squareSizeY

    return tileIds.mapIndexed { idx, symbolId ->
      val r = (idx / columns).coerceAtMost(rows - 1)
      val c = idx % columns
      CancellationTileItem(
        index = idx,
        symbolId = symbolId,
        cx = padX + (c + 0.5f) * cellW,
        cy = padY + (r + 0.5f) * cellH,
        wNorm = wNorm,
        hNorm = hNorm,
        rotationDeg = 0f
      )
    }
  }

  /**
   * Generates organic, non-equidistant, varied-size unordered picture positions that stay
   * non-overlapping while hugging tight margins near the edges.
   */
  fun buildScatteredItems(
    tileIds: List<String>,
    boardAspectRatio: Float = DEFAULT_ASPECT_RATIO,
    rng: Random = Random.Default
  ): List<CancellationTileItem> {
    if (tileIds.isEmpty()) return emptyList()
    val n = tileIds.size
    val aspect = boardAspectRatio.coerceIn(1.1f, 2.4f)
    val baseCell = sqrt(aspect / n.toFloat())
    val minR = baseCell * 0.31f
    val maxR = baseCell * 0.48f
    val edgePad = 0.006f

    data class Placed(val idx: Int, val symbolId: String, val px: Float, val py: Float, val r: Float, val rot: Float)

    // Assign varied sizes per index (largest placed first to pack organically without grid regularity)
    val desiredRadii =
      List(n) { idx ->
        val raw = minR + rng.nextFloat() * (maxR - minR)
        idx to raw
      }.sortedByDescending { it.second }

    val placed = ArrayList<Placed>(n)
    for ((idx, baseRadius) in desiredRadii) {
      var chosenX = aspect * 0.5f
      var chosenY = 0.5f
      var chosenR = baseRadius
      var foundClean = false

      var scale = 1.0f
      while (scale >= 0.72f && !foundClean) {
        val r = (baseRadius * scale).coerceAtLeast(0.036f)
        val xLo = r + edgePad
        val xHi = (aspect - r - edgePad).coerceAtLeast(xLo + 0.001f)
        val yLo = r + edgePad
        val yHi = (1f - r - edgePad).coerceAtLeast(yLo + 0.001f)

        var bestFallbackClearance = Float.NEGATIVE_INFINITY
        var bestFallbackX = xLo
        var bestFallbackY = yLo

        for (attempt in 0 until 420) {
          // Slight bias toward filling edge bands as well as interior so margin hugs outermost pictures
          val rx =
            if (attempt < 48) {
              if (attempt % 2 == 0) xLo + rng.nextFloat() * r * 1.4f
              else xHi - rng.nextFloat() * r * 1.4f
            } else {
              xLo + rng.nextFloat() * (xHi - xLo)
            }.coerceIn(xLo, xHi)
          val ry =
            if (attempt in 48 until 96) {
              if (attempt % 2 == 0) yLo + rng.nextFloat() * r * 1.4f
              else yHi - rng.nextFloat() * r * 1.4f
            } else {
              yLo + rng.nextFloat() * (yHi - yLo)
            }.coerceIn(yLo, yHi)

          var minClearance = Float.POSITIVE_INFINITY
          for (other in placed) {
            val dx = rx - other.px
            val dy = ry - other.py
            val dist = sqrt(dx * dx + dy * dy)
            val clearance = dist - (r + other.r) * 1.04f
            if (clearance < minClearance) {
              minClearance = clearance
            }
            if (clearance < 0f && scale > 0.78f) {
              break
            }
          }
          if (placed.isEmpty() || minClearance >= 0f) {
            chosenX = rx
            chosenY = ry
            chosenR = r
            foundClean = true
            break
          }
          if (minClearance > bestFallbackClearance) {
            bestFallbackClearance = minClearance
            bestFallbackX = rx
            bestFallbackY = ry
          }
        }
        if (!foundClean) {
          chosenX = bestFallbackX
          chosenY = bestFallbackY
          chosenR = r
        }
        scale -= 0.09f
      }

      placed.add(
        Placed(
          idx = idx,
          symbolId = tileIds[idx],
          px = chosenX,
          py = chosenY,
          r = chosenR,
          rot = rng.nextInt(-18, 19).toFloat()
        )
      )
    }

    return placed
      .sortedBy { it.idx }
      .map { p ->
        CancellationTileItem(
          index = p.idx,
          symbolId = p.symbolId,
          cx = (p.px / aspect).coerceIn(0.01f, 0.99f),
          cy = p.py.coerceIn(0.01f, 0.99f),
          wNorm = (2f * p.r) / aspect,
          hNorm = 2f * p.r,
          rotationDeg = p.rot
        )
      }
  }
}
