package com.tailgunnerx.piccollage

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws the header banner and title text inside [rect].
 * Returns `true` if the text still overflows 2 lines at minimum auto-fit scale so the UI can warn the user.
 */
fun drawTitleBanner(canvas: Canvas, rect: PxRect, title: TitleDecoration): Boolean {
    if (!title.isActive || rect.width <= 2f || rect.height <= 2f) return false

    val bannerColor = title.bannerColor.toArgb()
    val textColor = title.textColor.toArgb()
    val w = rect.width
    val h = rect.height
    val rRect = RectF(rect.left, rect.top, rect.right, rect.bottom)

    when (title.style) {
        BannerStyle.PLAIN -> Unit

        BannerStyle.ROUNDED -> {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bannerColor }
            val corner = h * 0.45f
            canvas.drawRoundRect(rRect, corner, corner, p)
        }

        BannerStyle.RIBBON -> {
            val tailW = minOf(h * 0.48f, w * 0.12f)
            val tailDrop = h * 0.14f
            val bodyL = rect.left + tailW * 0.65f
            val bodyR = rect.right - tailW * 0.65f

            val tailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = darkenArgb(bannerColor, 0.72f) }
            val foldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = darkenArgb(bannerColor, 0.50f) }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bannerColor }

            val leftTail = Path().apply {
                moveTo(rect.left, rect.top + tailDrop)
                lineTo(bodyL + tailW * 0.3f, rect.top + tailDrop)
                lineTo(bodyL + tailW * 0.3f, rect.bottom)
                lineTo(rect.left, rect.bottom)
                lineTo(rect.left + tailW * 0.35f, (rect.top + tailDrop + rect.bottom) / 2f)
                close()
            }
            val rightTail = Path().apply {
                moveTo(rect.right, rect.top + tailDrop)
                lineTo(bodyR - tailW * 0.3f, rect.top + tailDrop)
                lineTo(bodyR - tailW * 0.3f, rect.bottom)
                lineTo(rect.right, rect.bottom)
                lineTo(rect.right - tailW * 0.35f, (rect.top + tailDrop + rect.bottom) / 2f)
                close()
            }
            canvas.drawPath(leftTail, tailPaint)
            canvas.drawPath(rightTail, tailPaint)

            val foldL = Path().apply {
                moveTo(bodyL, rect.bottom - tailDrop)
                lineTo(bodyL + tailW * 0.3f, rect.bottom - tailDrop)
                lineTo(bodyL + tailW * 0.3f, rect.bottom)
                close()
            }
            val foldR = Path().apply {
                moveTo(bodyR, rect.bottom - tailDrop)
                lineTo(bodyR - tailW * 0.3f, rect.bottom - tailDrop)
                lineTo(bodyR - tailW * 0.3f, rect.bottom)
                close()
            }
            canvas.drawPath(foldL, foldPaint)
            canvas.drawPath(foldR, foldPaint)

            val body = RectF(bodyL, rect.top, bodyR, rect.bottom - tailDrop)
            canvas.drawRoundRect(body, h * 0.14f, h * 0.14f, bodyPaint)
        }

        BannerStyle.SCALLOPED -> {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bannerColor }
            val inset = h * 0.12f
            val inner = RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
            canvas.drawRoundRect(inner, h * 0.32f, h * 0.32f, p)
            val bumpR = h * 0.22f
            val step = bumpR * 1.45f
            var x = inner.left + bumpR * 0.6f
            while (x <= inner.right - bumpR * 0.4f) {
                canvas.drawCircle(x, inner.top + bumpR * 0.25f, bumpR, p)
                canvas.drawCircle(x, inner.bottom - bumpR * 0.25f, bumpR, p)
                x += step
            }
            canvas.drawCircle(inner.left + bumpR * 0.2f, (inner.top + inner.bottom) / 2f, bumpR * 1.05f, p)
            canvas.drawCircle(inner.right - bumpR * 0.2f, (inner.top + inner.bottom) / 2f, bumpR * 1.05f, p)
        }

        BannerStyle.FRAME -> {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bannerColor }
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = maxOf(1.5f, h * 0.045f)
                color = textColor
                alpha = 190
            }
            val cr = h * 0.18f
            canvas.drawRoundRect(rRect, cr, cr, fill)
            val pad = maxOf(3f, h * 0.10f)
            val inner = RectF(rect.left + pad, rect.top + pad, rect.right - pad, rect.bottom - pad)
            canvas.drawRoundRect(inner, cr * 0.65f, cr * 0.65f, stroke)
        }
    }

    val trimmed = title.text.trim()
    val layout = layoutTitleText(rect, title, trimmed)

    val textPaint = layout.paint
    val cx = (rect.left + rect.right) / 2f
    val centerY = when (title.style) {
        BannerStyle.RIBBON -> (rect.top + rect.bottom - h * 0.14f) / 2f
        else -> (rect.top + rect.bottom) / 2f
    }
    val lineStep = layout.textSize * 1.15f
    val fm = textPaint.fontMetrics
    val baselineOffset = -(fm.ascent + fm.descent) / 2f
    val startY = centerY - ((layout.lines.size - 1) * lineStep) / 2f + baselineOffset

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
    val overflow: Boolean
)

private fun layoutTitleText(rect: PxRect, title: TitleDecoration, trimmed: String): TitleLayoutResult {
    val w = rect.width
    val h = rect.height
    val maxW = when (title.style) {
        BannerStyle.RIBBON -> w * 0.74f
        else -> w * 0.84f
    }.coerceAtLeast(10f)

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = title.textColor.toArgb()
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        if (title.style == BannerStyle.PLAIN) {
            setShadowLayer(maxOf(2f, h * 0.06f), 0f, maxOf(1f, h * 0.03f), 0x88000000.toInt())
        }
    }

    val baseSize = (h * title.size.scale).coerceAtLeast(10f)
    val minSize = baseSize * 0.65f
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
        val totalTextH = lines.size * (candidate * 1.15f)
        if (!overflow && totalTextH <= h * 0.82f) break
    }
    textPaint.textSize = chosenSize
    return TitleLayoutResult(textPaint, chosenSize, lines, overflow)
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
