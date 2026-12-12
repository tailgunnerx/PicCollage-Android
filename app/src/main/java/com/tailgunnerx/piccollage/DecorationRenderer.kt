package com.tailgunnerx.piccollage

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Builds a native Android [Shader] for [gradient] bounded to [bounds]. */
fun createGradientShader(bounds: RectF, gradient: BorderStyle.GradientPattern): Shader {
    val rawColors = gradient.colors.map { it.toArgb() }
    val colors = if (rawColors.size >= 2) rawColors.toIntArray() else {
        val c = rawColors.firstOrNull() ?: 0xFFFFFFFF.toInt()
        intArrayOf(c, c)
    }
    val positions = FloatArray(colors.size) { i -> i.toFloat() / (colors.size - 1) }
    val w = maxOf(bounds.width(), 1f)
    val h = maxOf(bounds.height(), 1f)
    return when (gradient.dir) {
        GradientDir.TOP_BOTTOM -> LinearGradient(bounds.left, bounds.top, bounds.left, bounds.bottom, colors, positions, Shader.TileMode.CLAMP)
        GradientDir.LEFT_RIGHT -> LinearGradient(bounds.left, bounds.top, bounds.right, bounds.top, colors, positions, Shader.TileMode.CLAMP)
        GradientDir.REVERSE_DIAGONAL -> LinearGradient(bounds.right, bounds.top, bounds.left, bounds.bottom, colors, positions, Shader.TileMode.CLAMP)
        GradientDir.RADIAL_CENTER -> RadialGradient(bounds.centerX(), bounds.centerY(), maxOf(w, h) / 2f, colors, positions, Shader.TileMode.CLAMP)
        GradientDir.RADIAL_CORNER -> RadialGradient(bounds.left, bounds.top, maxOf(w, h), colors, positions, Shader.TileMode.CLAMP)
        GradientDir.SWEEP -> SweepGradient(bounds.centerX(), bounds.centerY(), colors, positions)
        else -> LinearGradient(bounds.left, bounds.top, bounds.right, bounds.bottom, colors, positions, Shader.TileMode.CLAMP)
    }
}

/**
 * Draws the header banner and title text inside [rect].
 * Returns `true` if the text still overflows 2 lines at minimum auto-fit scale so the UI can warn the user.
 */
fun drawTitleBanner(canvas: Canvas, rect: PxRect, title: TitleDecoration): Boolean {
    if (!title.isActive || rect.width <= 2f || rect.height <= 2f) return false

    val bannerColor = title.bannerColor.toArgb()
    val bannerGrad = title.bannerGradient
    val textColor = title.textColor.toArgb()
    val w = rect.width
    val h = rect.height
    val cx = (rect.left + rect.right) / 2f
    val cy = (rect.top + rect.bottom) / 2f

    // Measure & wrap text first so pill/ribbon/ticket shape sizes snugly around the actual text.
    val trimmed = title.text.trim()
    val layout = layoutTitleText(rect, title, trimmed)
    val textW = layout.maxLineWidth
    val shadowOff = maxOf(1.5f, h * 0.055f)
    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x36000000 }

    fun fillPaintForBox(box: RectF, baseColor: Int = bannerColor) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = if (bannerGrad != null && bannerGrad.colors.isNotEmpty()) {
            createGradientShader(box, bannerGrad)
        } else {
            LinearGradient(
                0f, box.top, 0f, box.bottom,
                lightenArgb(baseColor, 0.14f),
                darkenArgb(baseColor, 0.90f),
                Shader.TileMode.CLAMP
            )
        }
    }

    var textCenterY = cy

    when (title.style) {
        BannerStyle.PLAIN -> Unit

        BannerStyle.ROUNDED -> {
            val pillW = (textW + h * 1.25f).coerceIn(minOf(w, maxOf(h * 2.4f, textW + h * 0.6f)), w)
            val l = cx - pillW / 2f
            val r = cx + pillW / 2f
            val corner = h * 0.48f
            val box = RectF(l, rect.top, r, rect.bottom)
            val sBox = RectF(l, rect.top + shadowOff, r, rect.bottom + shadowOff)
            canvas.drawRoundRect(sBox, corner, corner, shadowPaint)
            canvas.drawRoundRect(box, corner, corner, fillPaintForBox(box))
            val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = maxOf(1f, h * 0.03f)
                color = 0x38FFFFFF
            }
            val inset = rim.strokeWidth * 0.8f
            canvas.drawRoundRect(
                RectF(l + inset, rect.top + inset, r - inset, rect.bottom - inset),
                corner - inset, corner - inset, rim
            )
        }

        BannerStyle.RIBBON -> {
            val tailW = minOf(h * 0.56f, w * 0.14f)
            val tailDrop = h * 0.15f
            val bodyW = (textW + h * 1.15f).coerceIn(minOf(w - tailW * 1.3f, maxOf(w * 0.46f, h * 2.5f)), w - tailW * 1.25f)
            val bodyL = cx - bodyW / 2f
            val bodyR = cx + bodyW / 2f
            val leftEnd = maxOf(rect.left, bodyL - tailW * 0.72f)
            val rightEnd = minOf(rect.right, bodyR + tailW * 0.72f)

            val tailLeftBase = bannerGrad?.colors?.firstOrNull()?.toArgb() ?: bannerColor
            val tailRightBase = bannerGrad?.colors?.lastOrNull()?.toArgb() ?: bannerColor
            val leftTailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = darkenArgb(tailLeftBase, 0.74f) }
            val rightTailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = darkenArgb(tailRightBase, 0.74f) }
            val leftFoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = darkenArgb(tailLeftBase, 0.48f) }
            val rightFoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = darkenArgb(tailRightBase, 0.48f) }

            val leftTail = Path().apply {
                moveTo(leftEnd, rect.top + tailDrop)
                lineTo(bodyL + tailW * 0.28f, rect.top + tailDrop)
                lineTo(bodyL + tailW * 0.28f, rect.bottom)
                lineTo(leftEnd, rect.bottom)
                lineTo(leftEnd + tailW * 0.36f, (rect.top + tailDrop + rect.bottom) / 2f)
                close()
            }
            val rightTail = Path().apply {
                moveTo(rightEnd, rect.top + tailDrop)
                lineTo(bodyR - tailW * 0.28f, rect.top + tailDrop)
                lineTo(bodyR - tailW * 0.28f, rect.bottom)
                lineTo(rightEnd, rect.bottom)
                lineTo(rightEnd - tailW * 0.36f, (rect.top + tailDrop + rect.bottom) / 2f)
                close()
            }
            // Tail shadow
            canvas.save()
            canvas.translate(0f, shadowOff * 0.7f)
            canvas.drawPath(leftTail, shadowPaint)
            canvas.drawPath(rightTail, shadowPaint)
            canvas.restore()

            canvas.drawPath(leftTail, leftTailPaint)
            canvas.drawPath(rightTail, rightTailPaint)

            val foldL = Path().apply {
                moveTo(bodyL, rect.bottom - tailDrop)
                lineTo(bodyL + tailW * 0.28f, rect.bottom - tailDrop)
                lineTo(bodyL + tailW * 0.28f, rect.bottom)
                close()
            }
            val foldR = Path().apply {
                moveTo(bodyR, rect.bottom - tailDrop)
                lineTo(bodyR - tailW * 0.28f, rect.bottom - tailDrop)
                lineTo(bodyR - tailW * 0.28f, rect.bottom)
                close()
            }
            canvas.drawPath(foldL, leftFoldPaint)
            canvas.drawPath(foldR, rightFoldPaint)

            val bodyTop = rect.top
            val bodyBot = rect.bottom - tailDrop
            val body = RectF(bodyL, bodyTop, bodyR, bodyBot)
            val bodyShadow = RectF(bodyL, bodyTop + shadowOff, bodyR, bodyBot + shadowOff)
            canvas.drawRoundRect(bodyShadow, h * 0.14f, h * 0.14f, shadowPaint)
            canvas.drawRoundRect(body, h * 0.14f, h * 0.14f, fillPaintForBox(body))

            // Crisp top & bottom trim stitching lines inside the ribbon body
            val trimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor
                alpha = 90
                strokeWidth = maxOf(1f, h * 0.025f)
            }
            val trimYOff = h * 0.10f
            canvas.drawLine(bodyL + h * 0.14f, bodyTop + trimYOff, bodyR - h * 0.14f, bodyTop + trimYOff, trimPaint)
            canvas.drawLine(bodyL + h * 0.14f, bodyBot - trimYOff, bodyR - h * 0.14f, bodyBot - trimYOff, trimPaint)
            textCenterY = (bodyTop + bodyBot) / 2f
        }

        BannerStyle.FULL_BAR -> {
            val corner = h * 0.20f
            val box = RectF(rect.left, rect.top, rect.right, rect.bottom)
            val sBox = RectF(rect.left, rect.top + shadowOff, rect.right, rect.bottom + shadowOff)
            canvas.drawRoundRect(sBox, corner, corner, shadowPaint)
            canvas.drawRoundRect(box, corner, corner, fillPaintForBox(box))
            val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor
                alpha = 95
                strokeWidth = maxOf(1.2f, h * 0.032f)
            }
            val ruleY = rect.bottom - h * 0.11f
            canvas.drawLine(rect.left + h * 0.22f, ruleY, rect.right - h * 0.22f, ruleY, rulePaint)
        }

        BannerStyle.PLAQUE -> {
            val plaqueW = (textW + h * 1.55f).coerceIn(minOf(w, maxOf(h * 2.8f, textW + h * 0.8f)), w * 0.96f)
            val l = cx - plaqueW / 2f
            val r = cx + plaqueW / 2f
            val notchR = h * 0.19f
            val box = RectF(l, rect.top, r, rect.bottom)

            val base = Path().apply { addRect(l, rect.top, r, rect.bottom, Path.Direction.CW) }
            val notches = Path().apply {
                addCircle(l, rect.top, notchR, Path.Direction.CW)
                addCircle(r, rect.top, notchR, Path.Direction.CW)
                addCircle(l, rect.bottom, notchR, Path.Direction.CW)
                addCircle(r, rect.bottom, notchR, Path.Direction.CW)
            }
            base.op(notches, Path.Op.DIFFERENCE)

            canvas.save()
            canvas.translate(0f, shadowOff)
            canvas.drawPath(base, shadowPaint)
            canvas.restore()

            canvas.drawPath(base, fillPaintForBox(box))

            val inset = maxOf(3f, h * 0.095f)
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = maxOf(1.2f, h * 0.036f)
                color = textColor
                alpha = 185
            }
            val innerRect = RectF(l + inset + notchR * 0.35f, rect.top + inset, r - inset - notchR * 0.35f, rect.bottom - inset)
            canvas.drawRoundRect(innerRect, h * 0.08f, h * 0.08f, stroke)
        }

        BannerStyle.OUTLINE -> {
            val pillW = (textW + h * 1.35f).coerceIn(minOf(w, maxOf(h * 2.5f, textW + h * 0.7f)), w)
            val l = cx - pillW / 2f
            val r = cx + pillW / 2f
            val corner = h * 0.48f
            val box = RectF(l, rect.top, r, rect.bottom)
            val sBox = RectF(l, rect.top + shadowOff, r, rect.bottom + shadowOff)
            canvas.drawRoundRect(sBox, corner, corner, shadowPaint)
            canvas.drawRoundRect(box, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xD812121C.toInt() })

            val glowStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = maxOf(2.5f, h * 0.095f)
                if (bannerGrad != null && bannerGrad.colors.isNotEmpty()) {
                    shader = createGradientShader(box, bannerGrad)
                } else {
                    color = bannerColor
                }
                alpha = 90
            }
            canvas.drawRoundRect(box, corner, corner, glowStroke)

            val rimStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = maxOf(1.5f, h * 0.052f)
                if (bannerGrad != null && bannerGrad.colors.isNotEmpty()) {
                    shader = createGradientShader(box, bannerGrad)
                } else {
                    color = bannerColor
                }
            }
            val inset = rimStroke.strokeWidth * 0.6f
            canvas.drawRoundRect(
                RectF(l + inset, rect.top + inset, r - inset, rect.bottom - inset),
                corner - inset, corner - inset, rimStroke
            )
        }
    }

    val textPaint = layout.paint
    val lineStep = layout.textSize * 1.12f
    val fm = textPaint.fontMetrics
    val baselineOffset = -(fm.ascent + fm.descent) / 2f
    val startY = textCenterY - ((layout.lines.size - 1) * lineStep) / 2f + baselineOffset

    if (title.style == BannerStyle.PLAIN) {
        val textShadow = Paint(textPaint).apply { color = 0x88000000.toInt() }
        val drop = maxOf(1.5f, h * 0.045f)
        layout.lines.forEachIndexed { idx, line ->
            canvas.drawText(line, cx, startY + idx * lineStep + drop, textShadow)
        }
    }

    layout.lines.forEachIndexed { idx, line ->
        canvas.drawText(line, cx, startY + idx * lineStep, textPaint)
    }

    return layout.overflow
}

/** Measures whether [title] overflows 2 lines inside [rect] without mutating a Canvas. */
fun doesTitleOverflow(rect: PxRect?, title: TitleDecoration): Boolean {
    if (rect == null || !title.isActive || rect.width <= 2f || rect.height <= 2f) return false
    return layoutTitleText(rect, title, title.text.trim()).overflow
}

private data class TitleLayoutResult(
    val paint: Paint,
    val textSize: Float,
    val lines: List<String>,
    val maxLineWidth: Float,
    val overflow: Boolean
)

private fun typefaceForFont(font: TitleFont): Pair<Typeface, Float> = when (font) {
    TitleFont.MODERN -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) to 0.01f
    TitleFont.STORYBOOK -> Typeface.create(Typeface.SERIF, Typeface.BOLD) to 0.02f
    TitleFont.PLAYFUL -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC) to 0.03f
    TitleFont.STAMP -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) to 0.05f
}

private fun layoutTitleText(rect: PxRect, title: TitleDecoration, trimmed: String): TitleLayoutResult {
    val w = rect.width
    val h = rect.height
    val maxW = when (title.style) {
        BannerStyle.RIBBON -> w * 0.68f
        BannerStyle.PLAQUE -> w * 0.78f
        else -> w * 0.84f
    }.coerceAtLeast(10f)

    val (tf, tracking) = typefaceForFont(title.font)
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = title.textColor.toArgb()
        typeface = tf
        letterSpacing = tracking
        textAlign = Paint.Align.CENTER
    }

    val baseSize = (h * title.size.scale).coerceAtLeast(10f)
    val minSize = baseSize * 0.62f
    var chosenSize = baseSize
    var lines: List<String> = emptyList()
    var overflow = false

    for (step in 0..8) {
        val candidate = (baseSize - step * ((baseSize - minSize) / 8f)).coerceAtLeast(8f)
        textPaint.textSize = candidate
        val wrapped = wrapIntoTwoLines(trimmed, textPaint, maxW)
        lines = wrapped.first
        overflow = wrapped.second
        chosenSize = candidate
        val totalTextH = lines.size * (candidate * 1.12f)
        if (!overflow && totalTextH <= h * 0.80f) break
    }
    textPaint.textSize = chosenSize
    val maxLineW = lines.maxOfOrNull { textPaint.measureText(it) } ?: 0f
    return TitleLayoutResult(textPaint, chosenSize, lines, maxLineW, overflow)
}

private fun wrapIntoTwoLines(text: String, paint: Paint, maxW: Float): Pair<List<String>, Boolean> {
    val clean = text.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
    if (clean.isEmpty()) return emptyList<String>() to false
    if (paint.measureText(clean) <= maxW) return listOf(clean) to false

    val words = clean.split(' ')
    if (words.size == 1) {
        val split = breakWord(clean, paint, maxW)
        val overflow = paint.measureText(split.second) > maxW
        return listOf(split.first, split.second).filter { it.isNotEmpty() } to overflow
    }

    var line1 = ""
    var idx = 0
    while (idx < words.size) {
        val next = if (line1.isEmpty()) words[idx] else "$line1 ${words[idx]}"
        if (paint.measureText(next) <= maxW || line1.isEmpty()) {
            line1 = next
            idx++
        } else {
            break
        }
    }
    if (idx >= words.size) {
        val overflow = paint.measureText(line1) > maxW
        return listOf(line1) to overflow
    }
    val line2 = words.subList(idx, words.size).joinToString(" ")
    val overflow = paint.measureText(line1) > maxW || paint.measureText(line2) > maxW
    return listOf(line1, line2) to overflow
}

private fun breakWord(word: String, paint: Paint, maxW: Float): Pair<String, String> {
    val count = paint.breakText(word, true, maxW, null).coerceIn(1, word.length)
    return word.substring(0, count) to word.substring(count)
}

/**
 * Draws all placed stickers & emojis inside [photoRect] in list stacking order.
 */
fun drawStickers(canvas: Canvas, photoRect: PxRect, stickers: List<StickerItem>) {
    if (stickers.isEmpty() || photoRect.width <= 1f || photoRect.height <= 1f) return
    val baseSide = minOf(photoRect.width, photoRect.height)
    val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    stickers.forEach { s ->
        val cx = photoRect.left + s.x * photoRect.width
        val cy = photoRect.top + s.y * photoRect.height
        val sizePx = (s.sizeFraction * baseSide).coerceAtLeast(8f)

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(s.rotationDeg)
        when (val c = s.content) {
            is StickerContent.Emoji -> {
                emojiPaint.textSize = sizePx * 0.85f
                val fm = emojiPaint.fontMetrics
                val baseline = -(fm.ascent + fm.descent) / 2f
                canvas.drawText(c.glyph, 0f, baseline, emojiPaint)
            }
            is StickerContent.VectorArt -> {
                drawVectorSticker(canvas, c.key, sizePx * 0.48f)
            }
        }
        canvas.restore()
    }
}

/** Draws one of the 8 original local vector stickers centered at (0, 0) with radius [r]. */
fun drawVectorSticker(canvas: Canvas, key: String, r: Float) {
    if (r <= 1f) return
    when (key) {
        "sun" -> {
            val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFB300.toInt()
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = maxOf(1.5f, r * 0.14f)
            }
            for (i in 0 until 8) {
                val a = (i * 45.0) * PI / 180.0
                canvas.drawLine(
                    cos(a).toFloat() * r * 0.65f,
                    sin(a).toFloat() * r * 0.65f,
                    cos(a).toFloat() * r * 0.96f,
                    sin(a).toFloat() * r * 0.96f,
                    rayPaint
                )
            }
            canvas.drawCircle(0f, 0f, r * 0.52f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFD54F.toInt() })
        }

        "rainbow" -> {
            val bands = intArrayOf(
                0xFFFF5252.toInt(),
                0xFFFF9800.toInt(),
                0xFFFFEB3B.toInt(),
                0xFF4CAF50.toInt(),
                0xFF448AFF.toInt()
            )
            val strokeW = r * 0.14f
            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = strokeW
            }
            bands.forEachIndexed { i, col ->
                val rad = r * (0.86f - i * 0.13f)
                arcPaint.color = col
                canvas.drawArc(RectF(-rad, -rad + r * 0.18f, rad, rad + r * 0.18f), 180f, 180f, false, arcPaint)
            }
            val cloudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
            for (dir in intArrayOf(-1, 1)) {
                val cx = dir * r * 0.62f
                val cy = r * 0.24f
                canvas.drawCircle(cx, cy, r * 0.20f, cloudPaint)
                canvas.drawCircle(cx - r * 0.14f, cy + r * 0.04f, r * 0.14f, cloudPaint)
                canvas.drawCircle(cx + r * 0.14f, cy + r * 0.04f, r * 0.14f, cloudPaint)
            }
        }

        "star" -> {
            val path = Path()
            for (i in 0 until 10) {
                val rad = if (i % 2 == 0) r else r * 0.44f
                val a = (-90.0 + i * 36.0) * PI / 180.0
                val px = cos(a).toFloat() * rad
                val py = sin(a).toFloat() * rad
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFD54F.toInt() })
            canvas.drawPath(
                path,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = maxOf(1.2f, r * 0.08f)
                    color = 0xFFFF8F00.toInt()
                }
            )
        }

        "heart" -> {
            val p = Path().apply {
                moveTo(0f, 0.85f * r)
                cubicTo(-0.18f * r, 0.56f * r, -1.06f * r, 0.14f * r, -0.96f * r, -0.34f * r)
                cubicTo(-0.85f * r, -0.82f * r, -0.18f * r, -0.84f * r, 0f, -0.34f * r)
                cubicTo(0.18f * r, -0.84f * r, 0.85f * r, -0.82f * r, 0.96f * r, -0.34f * r)
                cubicTo(1.06f * r, 0.14f * r, 0.18f * r, 0.56f * r, 0f, 0.85f * r)
                close()
            }
            canvas.drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF4D6D.toInt() })
            canvas.drawCircle(-r * 0.38f, -r * 0.34f, r * 0.12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FFFFFF.toInt() })
        }

        "flower" -> {
            val petalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF80AB.toInt() }
            for (i in 0 until 6) {
                canvas.save()
                canvas.rotate(i * 60f)
                canvas.drawOval(RectF(-r * 0.25f, -r * 0.95f, r * 0.25f, -r * 0.15f), petalPaint)
                canvas.restore()
            }
            canvas.drawCircle(0f, 0f, r * 0.30f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFEB3B.toInt() })
        }

        "crown" -> {
            val p = Path().apply {
                moveTo(-r * 0.85f, r * 0.55f)
                lineTo(-r * 0.92f, -r * 0.36f)
                lineTo(-r * 0.42f, r * 0.08f)
                lineTo(0f, -r * 0.58f)
                lineTo(r * 0.42f, r * 0.08f)
                lineTo(r * 0.92f, -r * 0.36f)
                lineTo(r * 0.85f, r * 0.55f)
                close()
            }
            canvas.drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFCA28.toInt() })
            canvas.drawCircle(0f, -r * 0.62f, r * 0.11f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE91E8C.toInt() })
            canvas.drawCircle(-r * 0.92f, -r * 0.40f, r * 0.09f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF40C4FF.toInt() })
            canvas.drawCircle(r * 0.92f, -r * 0.40f, r * 0.09f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF40C4FF.toInt() })
        }

        "balloon" -> {
            val stringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = maxOf(1.2f, r * 0.07f)
                color = 0xFFECEFF1.toInt()
            }
            val stringPath = Path().apply {
                moveTo(0f, r * 0.44f)
                quadTo(r * 0.16f, r * 0.68f, -r * 0.05f, r * 0.95f)
            }
            canvas.drawPath(stringPath, stringPaint)
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF29B6F6.toInt() }
            canvas.drawOval(RectF(-r * 0.58f, -r * 0.85f, r * 0.58f, r * 0.42f), bodyPaint)
            val knot = Path().apply {
                moveTo(0f, r * 0.38f)
                lineTo(-r * 0.10f, r * 0.50f)
                lineTo(r * 0.10f, r * 0.50f)
                close()
            }
            canvas.drawPath(knot, bodyPaint)
            canvas.drawOval(RectF(-r * 0.30f, -r * 0.58f, -r * 0.10f, -r * 0.25f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x88FFFFFF.toInt() })
        }

        else -> {
            fun draw4Star(cx: Float, cy: Float, rad: Float, color: Int) {
                val p = Path().apply {
                    moveTo(cx, cy - rad)
                    quadTo(cx, cy, cx + rad, cy)
                    quadTo(cx, cy, cx, cy + rad)
                    quadTo(cx, cy, cx - rad, cy)
                    quadTo(cx, cy, cx, cy - rad)
                    close()
                }
                canvas.drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
            }
            draw4Star(-r * 0.10f, 0f, r * 0.72f, 0xFFFFEB3B.toInt())
            draw4Star(r * 0.58f, -r * 0.46f, r * 0.30f, 0xFF00E5FF.toInt())
            draw4Star(r * 0.52f, r * 0.50f, r * 0.24f, 0xFFFF80AB.toInt())
        }
    }
}

private fun darkenArgb(argb: Int, factor: Float): Int {
    val a = (argb ushr 24) and 0xFF
    val r = (((argb ushr 16) and 0xFF) * factor).toInt().coerceIn(0, 255)
    val g = (((argb ushr 8) and 0xFF) * factor).toInt().coerceIn(0, 255)
    val b = ((argb and 0xFF) * factor).toInt().coerceIn(0, 255)
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

private fun lightenArgb(argb: Int, amount: Float): Int {
    val a = (argb ushr 24) and 0xFF
    val r = ((argb ushr 16) and 0xFF)
    val g = ((argb ushr 8) and 0xFF)
    val b = (argb and 0xFF)
    val nr = (r + (255 - r) * amount).toInt().coerceIn(0, 255)
    val ng = (g + (255 - g) * amount).toInt().coerceIn(0, 255)
    val nb = (b + (255 - b) * amount).toInt().coerceIn(0, 255)
    return (a shl 24) or (nr shl 16) or (ng shl 8) or nb
}
