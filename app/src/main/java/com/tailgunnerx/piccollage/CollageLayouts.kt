package com.tailgunnerx.piccollage

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.exp
import kotlin.math.ln

enum class PhotoScaleMode(val label: String, val subtitle: String) {
    FILL("Fill", "Crop to fill cell"),
    FIT("Fit", "Full uncropped image")
}

/**
 * Exact source-crop and destination-draw rectangles for a photo inside a cell,
 * shared by both the live Compose preview and the exported JPEG renderer.
 */
data class PhotoPlacement(
    val srcLeft: Float,
    val srcTop: Float,
    val srcRight: Float,
    val srcBottom: Float,
    val dstLeft: Float,
    val dstTop: Float,
    val dstRight: Float,
    val dstBottom: Float,
    val maxPanX: Float,
    val maxPanY: Float
) {
    val srcWidth get() = srcRight - srcLeft
    val srcHeight get() = srcBottom - srcTop
    val dstWidth get() = dstRight - dstLeft
    val dstHeight get() = dstBottom - dstTop
}

fun computePhotoPlacement(
    bmpW: Float,
    bmpH: Float,
    cellLeft: Float,
    cellTop: Float,
    cellWidth: Float,
    cellHeight: Float,
    mode: PhotoScaleMode,
    zoom: Float,
    panX: Float,
    panY: Float
): PhotoPlacement {
    val cw = cellWidth.coerceAtLeast(1f)
    val ch = cellHeight.coerceAtLeast(1f)
    val bw = bmpW.coerceAtLeast(1f)
    val bh = bmpH.coerceAtLeast(1f)
    val z = zoom.coerceIn(1f, 5f)

    val baseScale = when (mode) {
        PhotoScaleMode.FILL -> maxOf(cw / bw, ch / bh)
        PhotoScaleMode.FIT -> minOf(cw / bw, ch / bh)
    }
    val s = (baseScale * z).coerceAtLeast(1e-4f)
    val drawnW = bw * s
    val drawnH = bh * s

    val visDstW = minOf(cw, drawnW)
    val visDstH = minOf(ch, drawnH)
    val dstL = cellLeft + (cw - visDstW) / 2f
    val dstT = cellTop + (ch - visDstH) / 2f

    val visSrcW = (visDstW / s).coerceIn(1f, bw)
    val visSrcH = (visDstH / s).coerceIn(1f, bh)

    val maxPanX = ((bw - visSrcW) / (2f * visSrcW)).coerceAtLeast(0f)
    val maxPanY = ((bh - visSrcH) / (2f * visSrcH)).coerceAtLeast(0f)
    val px = panX.coerceIn(-maxPanX, maxPanX)
    val py = panY.coerceIn(-maxPanY, maxPanY)

    val srcL = (((bw - visSrcW) / 2f) - px * visSrcW).coerceIn(0f, bw - visSrcW)
    val srcT = (((bh - visSrcH) / 2f) - py * visSrcH).coerceIn(0f, bh - visSrcH)

    return PhotoPlacement(
        srcLeft = srcL,
        srcTop = srcT,
        srcRight = srcL + visSrcW,
        srcBottom = srcT + visSrcH,
        dstLeft = dstL,
        dstTop = dstT,
        dstRight = dstL + visDstW,
        dstBottom = dstT + visDstH,
        maxPanX = maxPanX,
        maxPanY = maxPanY
    )
}

/**
 * Independent outer frame and inner column/row gaps (in preview dp or scaled export px).
 */
data class BorderSpacing(
    val outer: Float = 8f,
    val horizontal: Float = 8f,
    val vertical: Float = 8f
) {
    fun scaled(factor: Float) = BorderSpacing(outer * factor, horizontal * factor, vertical * factor)
}

/** Top title banner strip (if active) and the remaining photo grid region. */
data class CanvasRegions(
    val titleRect: PxRect?,
    val photoRect: PxRect
)

/**
 * Computes the title banner rectangle and photo grid rectangle for a canvas of [width] × [height].
 * When [hasTitle] is false, [titleRect] is null and [photoRect] is the full canvas.
 */
fun computeCanvasRegions(
    width: Float,
    height: Float,
    hasTitle: Boolean,
    outerBorder: Float,
    stripFraction: Float = 0.165f
): CanvasRegions {
    val w = width.coerceAtLeast(1f)
    val h = height.coerceAtLeast(1f)
    if (!hasTitle) {
        return CanvasRegions(null, PxRect(0f, 0f, w, h))
    }
    val pad = outerBorder.coerceIn(0f, minOf(w, h) * 0.18f)
    val maxStripH = minOf((h * 0.30f).coerceAtLeast(1f), (h * 0.42f - pad).coerceAtLeast(1f))
    val minStripH = minOf(26f, maxStripH)
    val stripH = ((w * 0.45f + h * 0.55f) * stripFraction).coerceIn(minStripH, maxStripH)
    val titleRect = PxRect(
        left = pad,
        top = pad,
        right = maxOf(w - pad, pad + 1f),
        bottom = pad + stripH
    )
    val photoTop = maxOf(titleRect.bottom + pad * 0.25f, titleRect.bottom).coerceAtMost(h * 0.48f)
    val photoRect = PxRect(0f, photoTop, w, maxOf(h, photoTop + 1f))
    return CanvasRegions(titleRect, photoRect)
}

/**
 * Computes the ideal canvas aspect ratio (W / H) so loaded photos match their cell shapes
 * with minimal or zero cropping, accounting for outer/inner [spacing] and an optional title strip.
 */
fun computeAutoCanvasRatio(
    cells: List<CellRect>,
    photoAspects: List<Float?>,
    spacing: BorderSpacing = BorderSpacing(0f, 0f, 0f),
    referenceWidth: Float = 320f,
    hasTitle: Boolean = false,
    titleStripFraction: Float = 0.165f
): Float {
    val logRatios = ArrayList<Double>(cells.size)
    cells.forEachIndexed { i, cell ->
        val pAspect = photoAspects.getOrNull(i) ?: return@forEachIndexed
        val cw = (cell.right - cell.left).coerceAtLeast(0.01f)
        val ch = (cell.bottom - cell.top).coerceAtLeast(0.01f)
        val desiredCanvasRatio = pAspect * (ch / cw)
        if (desiredCanvasRatio > 0f && desiredCanvasRatio.isFinite()) {
            logRatios.add(ln(desiredCanvasRatio.toDouble()))
        }
    }
    if (logRatios.isEmpty()) {
        return if (hasTitle) (1f / (1f + titleStripFraction)).coerceIn(0.25f, 4f) else 1f
    }
    var r = exp(logRatios.average()).toFloat().coerceIn(0.25f, 4f)

    // Refine canvas ratio so actual pixel cell aspect ratios account for outer/inner spacing & title strip.
    if (spacing.outer > 0f || spacing.horizontal > 0f || spacing.vertical > 0f || hasTitle) {
        val w = referenceWidth.coerceAtLeast(64f)
        repeat(4) {
            val h = w / r
            val regions = computeCanvasRegions(w, h, hasTitle, spacing.outer, titleStripFraction)
            val adjustments = ArrayList<Double>(cells.size)
            cells.forEachIndexed { i, cell ->
                val pAspect = photoAspects.getOrNull(i) ?: return@forEachIndexed
                val px = cell.toPxIn(regions.photoRect, spacing)
                val actualAspect = px.width / px.height.coerceAtLeast(1f)
                if (actualAspect > 0f && actualAspect.isFinite()) {
                    adjustments.add(ln((pAspect / actualAspect).toDouble()))
                }
            }
            if (adjustments.isNotEmpty()) {
                r = (r * exp(adjustments.average()).toFloat()).coerceIn(0.25f, 4f)
            }
        }
    }
    return r
}

/**
 * A single photo cell, expressed as fractions (0..1) of the collage canvas.
 * Because cells are fractional, every layout works with any aspect ratio, and the
 * live preview, the thumbnails and the exported image all share one definition.
 */
data class CellRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** A cell resolved to pixels for a concrete canvas size + border (gap) width. */
data class PxRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
}

private const val EDGE_EPS = 0.0005f

/**
 * Converts a fractional cell to pixels using independent outer, horizontal (column),
 * and vertical (row) spacing.
 */
fun CellRect.toPx(width: Float, height: Float, spacing: BorderSpacing): PxRect {
    val halfH = spacing.horizontal / 2f
    val halfV = spacing.vertical / 2f
    val l = if (left <= EDGE_EPS) spacing.outer else left * width + halfH
    val t = if (top <= EDGE_EPS) spacing.outer else top * height + halfV
    val r = if (right >= 1f - EDGE_EPS) width - spacing.outer else right * width - halfH
    val b = if (bottom >= 1f - EDGE_EPS) height - spacing.outer else bottom * height - halfV
    return PxRect(l, t, maxOf(r, l + 1f), maxOf(b, t + 1f))
}

/**
 * Converts a fractional cell to pixels inside [bounds], using independent outer,
 * horizontal (column), and vertical (row) spacing.
 */
fun CellRect.toPxIn(bounds: PxRect, spacing: BorderSpacing): PxRect {
    val local = toPx(bounds.width, bounds.height, spacing)
    return PxRect(
        left = bounds.left + local.left,
        top = bounds.top + local.top,
        right = bounds.left + local.right,
        bottom = bounds.top + local.bottom
    )
}

fun CellRect.toPx(width: Float, height: Float, gap: Float): PxRect =
    toPx(width, height, BorderSpacing(gap, gap, gap))

enum class CollageType(val displayName: String, val description: String) {
    // 2 photos
    SPLIT_VERTICAL("Side by Side", "Two columns, left & right"),
    SPLIT_HORIZONTAL("Top & Bottom", "Two rows, top & bottom"),
    // 3 photos
    BIG_LEFT("Big Left", "One large left + two stacked right"),
    BIG_RIGHT("Big Right", "Two stacked left + one large right"),
    // 4 photos
    GRID_2X2("Grid 2×2", "Classic four-square grid"),
    BIG_TOP("Big Top", "One wide top + three below"),
    BIG_BOTTOM("Big Bottom", "Three on top + one wide bottom"),
    // 5 photos
    GRID_ASYMMETRIC("Asymmetric 5", "Two large + three small"),
    // 6 photos
    GRID_2X3("Grid 2×3", "Six equal cells, 2 columns × 3 rows"),
    // 9 photos
    GRID_3X3("Grid 3×3", "Nine equal cells, 3 columns × 3 rows"),
    // N photos
    CUSTOM("Custom", "Choose rows & columns, drag the lines")
}

fun evenStops(n: Int): List<Float> = List((n - 1).coerceAtLeast(0)) { (it + 1f) / n }

/** Builds a rows × cols grid. Stops are the interior line positions (fractions). */
fun gridCells(
    cols: Int,
    rows: Int,
    colStops: List<Float> = evenStops(cols),
    rowStops: List<Float> = evenStops(rows)
): List<CellRect> {
    val xs = listOf(0f) + colStops + listOf(1f)
    val ys = listOf(0f) + rowStops + listOf(1f)
    return buildList {
        for (r in 0 until rows) for (c in 0 until cols) {
            add(CellRect(xs[c], ys[r], xs[c + 1], ys[r + 1]))
        }
    }
}

private const val THIRD = 1f / 3f
private const val TWO_THIRDS = 2f / 3f

private fun threeAcross(top: Float, bottom: Float) = listOf(
    CellRect(0f, top, THIRD, bottom),
    CellRect(THIRD, top, TWO_THIRDS, bottom),
    CellRect(TWO_THIRDS, top, 1f, bottom)
)

fun cellsFor(type: CollageType, custom: CustomGridState): List<CellRect> = when (type) {
    CollageType.SPLIT_VERTICAL -> gridCells(2, 1)
    CollageType.SPLIT_HORIZONTAL -> gridCells(1, 2)
    CollageType.BIG_LEFT -> listOf(
        CellRect(0f, 0f, 0.6f, 1f),
        CellRect(0.6f, 0f, 1f, 0.5f),
        CellRect(0.6f, 0.5f, 1f, 1f)
    )
    CollageType.BIG_RIGHT -> listOf(
        CellRect(0f, 0f, 0.4f, 0.5f),
        CellRect(0f, 0.5f, 0.4f, 1f),
        CellRect(0.4f, 0f, 1f, 1f)
    )
    CollageType.GRID_2X2 -> gridCells(2, 2)
    CollageType.BIG_TOP -> listOf(CellRect(0f, 0f, 1f, 0.6f)) + threeAcross(0.6f, 1f)
    CollageType.BIG_BOTTOM -> threeAcross(0f, 0.4f) + listOf(CellRect(0f, 0.4f, 1f, 1f))
    CollageType.GRID_ASYMMETRIC -> listOf(
        CellRect(0f, 0f, 0.5f, 0.6f),
        CellRect(0.5f, 0f, 1f, 0.6f)
    ) + threeAcross(0.6f, 1f)
    CollageType.GRID_2X3 -> gridCells(2, 3)
    CollageType.GRID_3X3 -> gridCells(3, 3)
    CollageType.CUSTOM -> gridCells(custom.cols, custom.rows, custom.colStops, custom.rowStops)
}

/**
 * State for the user-defined grid: number of rows/columns plus the position of
 * every interior line (draggable in the preview).
 */
class CustomGridState(initialCols: Int = 3, initialRows: Int = 3) {
    var cols by mutableStateOf(initialCols.coerceIn(1, MAX_LINES))
        private set
    var rows by mutableStateOf(initialRows.coerceIn(1, MAX_LINES))
        private set
    val colStops = mutableStateListOf<Float>().apply { addAll(evenStops(cols)) }
    val rowStops = mutableStateListOf<Float>().apply { addAll(evenStops(rows)) }

    fun changeCols(n: Int) {
        cols = n.coerceIn(1, MAX_LINES)
        colStops.clear(); colStops.addAll(evenStops(cols))
    }

    fun changeRows(n: Int) {
        rows = n.coerceIn(1, MAX_LINES)
        rowStops.clear(); rowStops.addAll(evenStops(rows))
    }

    fun resetLines() {
        colStops.clear(); colStops.addAll(evenStops(cols))
        rowStops.clear(); rowStops.addAll(evenStops(rows))
    }

    /**
     * Sizes single-column rows (or single-row columns) proportionally to each photo's
     * natural aspect ratio so mixed-aspect stacks fit edge-to-edge without bars or cropping.
     */
    fun fitStopsToPhotos(photoAspects: List<Float?>) {
        if (cols == 1 && rows > 1) {
            val weights = (0 until rows).map { i -> 1f / (photoAspects.getOrNull(i) ?: 1f).coerceIn(0.2f, 5f) }
            applyWeights(rowStops, weights)
        } else if (rows == 1 && cols > 1) {
            val weights = (0 until cols).map { i -> (photoAspects.getOrNull(i) ?: 1f).coerceIn(0.2f, 5f) }
            applyWeights(colStops, weights)
        }
    }

    private fun applyWeights(target: MutableList<Float>, weights: List<Float>) {
        val sum = weights.sum().coerceAtLeast(0.01f)
        var acc = 0f
        val newStops = ArrayList<Float>(weights.size - 1)
        for (i in 0 until weights.lastIndex) {
            acc += weights[i] / sum
            val prev = if (i == 0) 0f else newStops[i - 1]
            val maxAllowed = 1f - (weights.lastIndex - i) * MIN_CELL
            newStops.add(acc.coerceIn(prev + MIN_CELL, maxAllowed))
        }
        if (newStops.size == target.size && isValid(newStops)) {
            target.clear()
            target.addAll(newStops)
        }
    }

    fun moveColStop(i: Int, delta: Float) = moveStop(colStops, i, delta)
    fun moveRowStop(i: Int, delta: Float) = moveStop(rowStops, i, delta)

    /** Restores saved line positions if they are valid for the current counts. */
    fun restoreStops(savedCols: List<Float>, savedRows: List<Float>) {
        if (savedCols.size == cols - 1 && isValid(savedCols)) { colStops.clear(); colStops.addAll(savedCols) }
        if (savedRows.size == rows - 1 && isValid(savedRows)) { rowStops.clear(); rowStops.addAll(savedRows) }
    }

    private fun isValid(stops: List<Float>): Boolean =
        stops.zipWithNext().all { (a, b) -> b > a } && stops.all { it > 0f && it < 1f }

    private fun moveStop(stops: MutableList<Float>, i: Int, delta: Float) {
        if (i !in stops.indices) return
        val min = (if (i == 0) 0f else stops[i - 1]) + MIN_CELL
        val max = (if (i == stops.lastIndex) 1f else stops[i + 1]) - MIN_CELL
        if (max <= min) return
        stops[i] = (stops[i] + delta).coerceIn(min, max)
    }

    companion object {
        const val MAX_LINES = 5
        const val MAX_CELLS = MAX_LINES * MAX_LINES
        /** Smallest allowed cell size as a fraction of the canvas. */
        const val MIN_CELL = 0.08f
    }
}

/**
 * Target layout suggested when a user picks multiple photos at once.
 * When [autoCells] is non-null, it defines a session-only exact-count layout that must
 * NOT overwrite the user's persisted [CustomGridState].
 */
data class SuggestedLayout(
    val type: CollageType,
    val autoCells: List<CellRect>? = null,
    val label: String = type.displayName
)

/**
 * Generates a balanced, full-coverage row layout containing **exact** [count] cells
 * (no empty slots, no overlaps, covering [0..1] × [0..1]).
 *
 * Rows are chosen as close to square as possible, distributing remainder photos across
 * the top rows so row counts differ by at most 1 (for example, 7 → rows of 3, 2, 2).
 */
fun exactCountCells(count: Int): List<CellRect> {
    val n = count.coerceIn(1, CustomGridState.MAX_CELLS)
    val rows = kotlin.math.ceil(kotlin.math.sqrt(n.toDouble())).toInt().coerceAtLeast(1)
    val base = n / rows
    val remainder = n % rows
    return buildList(n) {
        for (r in 0 until rows) {
            val cols = base + if (r < remainder) 1 else 0
            val top = r.toFloat() / rows
            val bottom = (r + 1f) / rows
            for (c in 0 until cols) {
                val left = c.toFloat() / cols
                val right = (c + 1f) / cols
                add(CellRect(left, top, right, bottom))
            }
        }
    }
}

/**
 * Picks the best collage layout for [count] selected photos.
 * Exact preset layouts are preferred for 2, 3, 4, 5, 6, and 9 photos.
 * All other counts (1, 7, 8, 10..25) produce a session-only balanced layout with
 * **exact** [count] cells (capped at [CustomGridState.MAX_CELLS]).
 */
fun suggestLayoutForCount(count: Int): SuggestedLayout {
    val n = count.coerceIn(1, CustomGridState.MAX_CELLS)
    return when (n) {
        2 -> SuggestedLayout(CollageType.SPLIT_VERTICAL)
        3 -> SuggestedLayout(CollageType.BIG_LEFT)
        4 -> SuggestedLayout(CollageType.GRID_2X2)
        5 -> SuggestedLayout(CollageType.GRID_ASYMMETRIC)
        6 -> SuggestedLayout(CollageType.GRID_2X3)
        9 -> SuggestedLayout(CollageType.GRID_3X3)
        else -> {
            val label = if (n == 1) "Single" else "$n-photo grid"
            SuggestedLayout(CollageType.CUSTOM, autoCells = exactCountCells(n), label = label)
        }
    }
}

private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp")

/** Returns true if a SAF document entry looks like a decodable image. */
fun isImageDocument(mimeType: String?, displayName: String?): Boolean {
    if (mimeType != null && mimeType.startsWith("image/", ignoreCase = true)) return true
    val ext = displayName?.substringAfterLast('.', missingDelimiterValue = "")?.lowercase() ?: ""
    return ext in IMAGE_EXTENSIONS
}

/**
 * Selects [count] items randomly from [pool].
 * Avoids duplicates whenever [pool] has at least [count] items; when [pool] is smaller,
 * cycles through freshly shuffled passes until [count] items are collected.
 */
fun <T> pickRandomImages(
    pool: List<T>,
    count: Int,
    random: kotlin.random.Random = kotlin.random.Random.Default
): List<T> {
    if (pool.isEmpty() || count <= 0) return emptyList()
    if (pool.size >= count) return pool.shuffled(random).take(count)
    val result = ArrayList<T>(count)
    while (result.size < count) {
        val pass = pool.shuffled(random)
        val remaining = count - result.size
        result.addAll(pass.take(remaining))
    }
    return result
}
