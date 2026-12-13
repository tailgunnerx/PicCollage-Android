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

/** Safely clamps a banner width so invalid min > max ranges can never throw on compact previews. */
internal fun clampBannerWidth(desired: Float, minDesired: Float, maxAllowed: Float): Float {
    val hi = maxAllowed.coerceAtLeast(1f)
    val lo = minDesired.coerceIn(1f, hi)
    return desired.coerceIn(lo, hi)
}

/** Builds a native Android [Shader] for [gradient] bounded to [bounds], with optional 3D shading/alpha. */
fun createGradientShader(
    bounds: RectF,
    gradient: BorderStyle.GradientPattern,
    shadeFactor: Float = 1f,
    alphaMul: Float = 1f
): Shader {
    val rawColors = gradient.colors.map { col ->
        var argb = col.toArgb()
        argb = when {
            shadeFactor < 0.999f -> darkenArgb(argb, shadeFactor)
            shadeFactor > 1.001f -> lightenArgb(argb, (shadeFactor - 1f).coerceIn(0f, 1f))
            else -> argb
        }
        if (alphaMul < 0.999f) multiplyAlpha(argb, alphaMul) else argb
    }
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

    // Measure & wrap text first so banners size snugly around the actual text.
    val trimmed = title.text.trim()
    val layout = layoutTitleText(rect, title, trimmed)
    val textW = layout.maxLineWidth
    val depth = maxOf(2f, h * 0.13f)
    val softShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x28000000 }
    val contactShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x42000000 }

    fun fillPaintForBox(box: RectF, shadeFactor: Float = 1f, alphaMul: Float = 1f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = if (bannerGrad != null && bannerGrad.colors.isNotEmpty()) {
            createGradientShader(box, bannerGrad, shadeFactor = shadeFactor, alphaMul = alphaMul)
        } else {
            val baseShaded = if (shadeFactor < 0.999f) darkenArgb(bannerColor, shadeFactor) else bannerColor
            val topC = multiplyAlpha(lightenArgb(baseShaded, 0.16f), alphaMul)
            val botC = multiplyAlpha(darkenArgb(baseShaded, 0.86f), alphaMul)
            LinearGradient(0f, box.top, 0f, box.bottom, topC, botC, Shader.TileMode.CLAMP)
        }
    }

    fun extrusionPaintForBox(box: RectF, shadeFactor: Float = 0.54f, alphaMul: Float = 1f) =
        fillPaintForBox(box, shadeFactor = shadeFactor, alphaMul = alphaMul)

    fun drawBevelRoundRect(
        box: RectF,
        corner: Float,
        glossAlpha: Int = 0x52,
        strokeTopAlpha: Int = 0x7A,
        strokeBotAlpha: Int = 0x38
    ) {
        val glossH = maxOf(2f, box.height() * 0.52f)
        val glossInset = maxOf(0.8f, box.height() * 0.03f)
        if (box.width() > glossInset * 2f + 2f && glossH > glossInset + 1f) {
            val glossBox = RectF(box.left + glossInset, box.top + glossInset * 0.6f, box.right - glossInset, box.top + glossH)
            val glossCorner = maxOf(0f, corner - glossInset)
            val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, glossBox.top, 0f, glossBox.bottom,
                    (glossAlpha shl 24) or 0x00FFFFFF,
                    0x00FFFFFF,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(glossBox, glossCorner, glossCorner, glossPaint)
        }
        val rimStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1f, h * 0.028f)
            shader = LinearGradient(
                0f, box.top, 0f, box.bottom,
                (strokeTopAlpha shl 24) or 0x00FFFFFF,
                (strokeBotAlpha shl 24) or 0x00000000,
                Shader.TileMode.CLAMP
            )
        }
        val rimInset = rimStroke.strokeWidth * 0.5f
        if (box.width() > rimInset * 2f + 1f && box.height() > rimInset * 2f + 1f) {
            canvas.drawRoundRect(
                RectF(box.left + rimInset, box.top + rimInset, box.right - rimInset, box.bottom - rimInset),
                maxOf(0f, corner - rimInset),
                maxOf(0f, corner - rimInset),
                rimStroke
            )
        }
    }

    var textCenterX = cx
    var textCenterY = cy

    when (title.style) {
        BannerStyle.PLAIN -> Unit

        BannerStyle.ROUNDED -> {
            val pillW = clampBannerWidth(textW + h * 1.30f, maxOf(h * 2.15f, textW + h * 0.60f), w)
            val l = cx - pillW / 2f
            val r = cx + pillW / 2f
            val faceTop = rect.top
            val faceBot = (rect.bottom - depth).coerceAtLeast(rect.top + 2f)
            val corner = (faceBot - faceTop) * if (layout.lines.size >= 2) 0.34f else 0.5f

            canvas.drawRoundRect(RectF(l, faceTop + depth * 1.30f, r, faceBot + depth * 1.30f), corner, corner, softShadowPaint)
            canvas.drawRoundRect(RectF(l, faceTop + depth * 1.05f, r, faceBot + depth * 1.05f), corner, corner, contactShadowPaint)

            val extBox = RectF(l, faceTop + depth, r, faceBot + depth)
            canvas.drawRoundRect(extBox, corner, corner, extrusionPaintForBox(extBox, shadeFactor = 0.52f))

            val box = RectF(l, faceTop, r, faceBot)
            canvas.drawRoundRect(box, corner, corner, fillPaintForBox(box))
            drawBevelRoundRect(box, corner)
            textCenterY = (faceTop + faceBot) / 2f
        }

        BannerStyle.RIBBON -> {
            val tailW = minOf(h * 0.54f, w * 0.16f)
            val tailDrop = h * 0.19f
            val maxBodyW = (w - tailW * 1.25f).coerceAtLeast(w * 0.52f)
            val bodyW = clampBannerWidth(textW + h * 1.10f, maxOf(w * 0.44f, h * 2.0f), maxBodyW)
            val bodyL = cx - bodyW / 2f
            val bodyR = cx + bodyW / 2f
            val leftEnd = maxOf(rect.left, bodyL - tailW * 0.72f)
            val rightEnd = minOf(rect.right, bodyR + tailW * 0.72f)

            val tailLeftBase = bannerGrad?.colors?.firstOrNull()?.toArgb() ?: bannerColor
            val tailRightBase = bannerGrad?.colors?.lastOrNull()?.toArgb() ?: bannerColor
            val leftTailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    leftEnd, 0f, bodyL + tailW * 0.28f, 0f,
                    darkenArgb(tailLeftBase, 0.82f),
                    darkenArgb(tailLeftBase, 0.46f),
                    Shader.TileMode.CLAMP
                )
            }
            val rightTailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    bodyR - tailW * 0.28f, 0f, rightEnd, 0f,
                    darkenArgb(tailRightBase, 0.46f),
                    darkenArgb(tailRightBase, 0.82f),
                    Shader.TileMode.CLAMP
                )
            }
            val leftFoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = darkenArgb(tailLeftBase, 0.34f) }
            val rightFoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = darkenArgb(tailRightBase, 0.34f) }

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
            canvas.save()
            canvas.translate(0f, maxOf(1.5f, h * 0.045f))
            canvas.drawPath(leftTail, softShadowPaint)
            canvas.drawPath(rightTail, softShadowPaint)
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
            val bodyBot = (rect.bottom - tailDrop).coerceAtLeast(rect.top + 2f)
            val bodyCorner = h * 0.14f
            val body = RectF(bodyL, bodyTop, bodyR, bodyBot)
            val lipOff = maxOf(1.5f, h * 0.055f)
            canvas.drawRoundRect(RectF(bodyL, bodyTop + lipOff * 1.4f, bodyR, bodyBot + lipOff * 1.4f), bodyCorner, bodyCorner, softShadowPaint)
            val lipBox = RectF(bodyL, bodyTop + lipOff, bodyR, bodyBot + lipOff)
            canvas.drawRoundRect(lipBox, bodyCorner, bodyCorner, extrusionPaintForBox(lipBox, shadeFactor = 0.56f))
            canvas.drawRoundRect(body, bodyCorner, bodyCorner, fillPaintForBox(body))

            // Convex 3D cylindrical ribbon highlight across the front strip
            val curveOverlay = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    bodyL, 0f, bodyR, 0f,
                    intArrayOf(0x28000000, 0x2EFFFFFF, 0x28000000),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(body, bodyCorner, bodyCorner, curveOverlay)
            drawBevelRoundRect(body, bodyCorner, glossAlpha = 0x3A, strokeTopAlpha = 0x60, strokeBotAlpha = 0x30)

            val trimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor
                alpha = 95
                strokeWidth = maxOf(1f, h * 0.024f)
            }
            val trimYOff = h * 0.095f
            canvas.drawLine(bodyL + h * 0.14f, bodyTop + trimYOff, bodyR - h * 0.14f, bodyTop + trimYOff, trimPaint)
            canvas.drawLine(bodyL + h * 0.14f, bodyBot - trimYOff, bodyR - h * 0.14f, bodyBot - trimYOff, trimPaint)
            textCenterY = (bodyTop + bodyBot) / 2f
        }

        BannerStyle.EXTRUDED -> {
            val dx = maxOf(2f, h * 0.09f)
            val dy = maxOf(2.5f, h * 0.13f)
            val maxPlateW = (w - dx - 2f).coerceAtLeast(1f)
            val plateW = clampBannerWidth(textW + h * 1.35f, maxOf(h * 2.15f, textW + h * 0.65f), maxPlateW)
            val l = cx - (plateW + dx) / 2f
            val r = l + plateW
            val faceTop = rect.top
            val faceBot = (rect.bottom - dy).coerceAtLeast(rect.top + 2f)
            val corner = minOf(faceBot - faceTop, plateW) * 0.18f

            canvas.drawRoundRect(RectF(l + dx * 1.35f, faceTop + dy * 1.35f, r + dx * 1.35f, faceBot + dy * 1.35f), corner, corner, softShadowPaint)

            // Stepped isometric 3D extrusion layers so diagonal sides & bottom join seamlessly
            for (step in 4 downTo 1) {
                val frac = step / 4f
                val stepBox = RectF(l + dx * frac, faceTop + dy * frac, r + dx * frac, faceBot + dy * frac)
                val shade = 0.42f + (1f - frac) * 0.18f
                canvas.drawRoundRect(stepBox, corner, corner, extrusionPaintForBox(stepBox, shadeFactor = shade))
            }

            val box = RectF(l, faceTop, r, faceBot)
            canvas.drawRoundRect(box, corner, corner, fillPaintForBox(box))

            val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(l, faceTop, r, faceBot, 0x42FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            }
            canvas.drawRoundRect(box, corner, corner, sheenPaint)

            val bevelStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = maxOf(1.2f, h * 0.032f)
                shader = LinearGradient(l, faceTop, r, faceBot, 0x99FFFFFF.toInt(), 0x55000000, Shader.TileMode.CLAMP)
            }
            val inset = bevelStroke.strokeWidth * 0.5f
            canvas.drawRoundRect(RectF(l + inset, faceTop + inset, r - inset, faceBot - inset), maxOf(0f, corner - inset), maxOf(0f, corner - inset), bevelStroke)

            textCenterX = (l + r) / 2f
            textCenterY = (faceTop + faceBot) / 2f
        }

        BannerStyle.GLASS -> {
            val glassW = clampBannerWidth(textW + h * 1.35f, maxOf(h * 2.15f, textW + h * 0.65f), w)
            val l = cx - glassW / 2f
            val r = cx + glassW / 2f
            val faceTop = rect.top
            val faceBot = (rect.bottom - depth * 0.75f).coerceAtLeast(rect.top + 2f)
            val corner = (faceBot - faceTop) * 0.34f
            val box = RectF(l, faceTop, r, faceBot)

            canvas.drawRoundRect(RectF(l, faceTop + depth * 0.95f, r, faceBot + depth * 0.95f), corner, corner, softShadowPaint)
            canvas.drawRoundRect(RectF(l, faceTop + depth * 0.45f, r, faceBot + depth * 0.45f), corner, corner, contactShadowPaint)

            val edgeBox = RectF(l, faceTop + depth * 0.35f, r, faceBot + depth * 0.35f)
            canvas.drawRoundRect(edgeBox, corner, corner, extrusionPaintForBox(edgeBox, shadeFactor = 0.64f, alphaMul = 0.82f))

            canvas.drawRoundRect(box, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x50101422 })
            canvas.drawRoundRect(box, corner, corner, fillPaintForBox(box, alphaMul = 0.78f))

            val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(l, faceTop, l + glassW * 0.68f, faceBot, 0x60FFFFFF, 0x06FFFFFF, Shader.TileMode.CLAMP)
            }
            canvas.drawRoundRect(box, corner, corner, sheen)
            drawBevelRoundRect(box, corner, glossAlpha = 0x5A, strokeTopAlpha = 0xCC, strokeBotAlpha = 0x45)
            textCenterY = (faceTop + faceBot) / 2f
        }

        BannerStyle.FULL_BAR -> {
            val faceTop = rect.top
            val faceBot = (rect.bottom - depth * 0.85f).coerceAtLeast(rect.top + 2f)
            val corner = (faceBot - faceTop) * 0.22f
            val box = RectF(rect.left, faceTop, rect.right, faceBot)

            canvas.drawRoundRect(RectF(rect.left, faceTop + depth * 1.15f, rect.right, faceBot + depth * 1.15f), corner, corner, softShadowPaint)
            val extBox = RectF(rect.left, faceTop + depth * 0.75f, rect.right, faceBot + depth * 0.75f)
            canvas.drawRoundRect(extBox, corner, corner, extrusionPaintForBox(extBox, shadeFactor = 0.52f))
            canvas.drawRoundRect(box, corner, corner, fillPaintForBox(box))
            drawBevelRoundRect(box, corner, glossAlpha = 0x48, strokeTopAlpha = 0x78, strokeBotAlpha = 0x35)

            val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textColor
                alpha = 105
                strokeWidth = maxOf(1.2f, h * 0.030f)
            }
            val ruleY = faceBot - h * 0.095f
            canvas.drawLine(rect.left + h * 0.22f, ruleY, rect.right - h * 0.22f, ruleY, rulePaint)
            textCenterY = (faceTop + faceBot) / 2f
        }

        BannerStyle.PLAQUE -> {
            val maxPlaqueW = (w * 0.96f).coerceAtLeast(1f)
            val plaqueW = clampBannerWidth(textW + h * 1.50f, maxOf(h * 2.20f, textW + h * 0.72f), maxPlaqueW)
            val l = cx - plaqueW / 2f
            val r = cx + plaqueW / 2f
            val faceTop = rect.top
            val faceBot = (rect.bottom - depth * 0.85f).coerceAtLeast(rect.top + 2f)
            val faceH = faceBot - faceTop
            val notchR = minOf(faceH * 0.21f, plaqueW * 0.14f)
            val box = RectF(l, faceTop, r, faceBot)

            val base = Path().apply { addRect(l, faceTop, r, faceBot, Path.Direction.CW) }
            val notches = Path().apply {
                addCircle(l, faceTop, notchR, Path.Direction.CW)
                addCircle(r, faceTop, notchR, Path.Direction.CW)
                addCircle(l, faceBot, notchR, Path.Direction.CW)
                addCircle(r, faceBot, notchR, Path.Direction.CW)
            }
            base.op(notches, Path.Op.DIFFERENCE)

            canvas.save()
            canvas.translate(0f, depth * 1.1f)
            canvas.drawPath(base, softShadowPaint)
            canvas.restore()

            canvas.save()
            canvas.translate(0f, depth * 0.75f)
            val extBox = RectF(l, faceTop + depth * 0.75f, r, faceBot + depth * 0.75f)
            canvas.drawPath(base, extrusionPaintForBox(extBox, shadeFactor = 0.52f))
            canvas.restore()

            canvas.drawPath(base, fillPaintForBox(box))

            canvas.save()
            canvas.clipPath(base)
            val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, faceTop, 0f, faceTop + faceH * 0.55f, 0x48FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            }
            canvas.drawRect(l, faceTop, r, faceTop + faceH * 0.55f, glossPaint)
            canvas.restore()

            val inset = maxOf(3f, faceH * 0.105f)
            val inL = l + inset + notchR * 0.35f
            val inR = r - inset - notchR * 0.35f
            val inT = faceTop + inset
            val inB = faceBot - inset
            if (inR > inL + 2f && inB > inT + 2f) {
                val frameSw = maxOf(1.1f, h * 0.032f)
                val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = frameSw
                    color = 0x44000000
                }
                val embossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = frameSw
                    color = textColor
                    alpha = 190
                }
                canvas.drawRoundRect(RectF(inL, inT - frameSw * 0.45f, inR, inB - frameSw * 0.45f), faceH * 0.08f, faceH * 0.08f, groovePaint)
                canvas.drawRoundRect(RectF(inL, inT + frameSw * 0.25f, inR, inB + frameSw * 0.25f), faceH * 0.08f, faceH * 0.08f, embossPaint)
            }
            textCenterY = (faceTop + faceBot) / 2f
        }

        BannerStyle.OUTLINE -> {
            val pillW = clampBannerWidth(textW + h * 1.35f, maxOf(h * 2.15f, textW + h * 0.65f), w)
            val l = cx - pillW / 2f
            val r = cx + pillW / 2f
            val faceTop = rect.top
            val faceBot = (rect.bottom - depth * 0.75f).coerceAtLeast(rect.top + 2f)
            val corner = (faceBot - faceTop) * if (layout.lines.size >= 2) 0.34f else 0.5f
            val box = RectF(l, faceTop, r, faceBot)

            canvas.drawRoundRect(RectF(l, faceTop + depth * 1.1f, r, faceBot + depth * 1.1f), corner, corner, softShadowPaint)
            canvas.drawRoundRect(RectF(l, faceTop + depth * 0.65f, r, faceBot + depth * 0.65f), corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF06060E.toInt() })
            canvas.drawRoundRect(box, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xEA11111C.toInt() })

            // Subtle dark glass upper reflection
            val glassHighlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, faceTop, 0f, (faceTop + faceBot) / 2f, 0x22FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            }
            canvas.drawRoundRect(RectF(l + 2f, faceTop + 1.5f, r - 2f, (faceTop + faceBot) / 2f), corner * 0.8f, corner * 0.8f, glassHighlight)

            val glowStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = maxOf(3.2f, h * 0.13f)
                if (bannerGrad != null && bannerGrad.colors.isNotEmpty()) {
                    shader = createGradientShader(box, bannerGrad, alphaMul = 0.36f)
                } else {
                    color = bannerColor
                    alpha = 85
                }
            }
            canvas.drawRoundRect(box, corner, corner, glowStroke)

            val rimStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = maxOf(1.8f, h * 0.060f)
                if (bannerGrad != null && bannerGrad.colors.isNotEmpty()) {
                    shader = createGradientShader(box, bannerGrad)
                } else {
                    color = bannerColor
                }
            }
            val inset = rimStroke.strokeWidth * 0.55f
            val tubeBox = RectF(l + inset, faceTop + inset, r - inset, faceBot - inset)
            canvas.drawRoundRect(tubeBox, maxOf(0f, corner - inset), maxOf(0f, corner - inset), rimStroke)

            val filament = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = maxOf(0.8f, h * 0.020f)
                color = 0xB8FFFFFF.toInt()
            }
            canvas.drawRoundRect(tubeBox, maxOf(0f, corner - inset), maxOf(0f, corner - inset), filament)
            textCenterY = (faceTop + faceBot) / 2f
        }
    }

    val textPaint = layout.paint
    val lineStep = layout.lineStep
    val fm = textPaint.fontMetrics
    val baselineOffset = -(fm.ascent + fm.descent) / 2f
    val startY = textCenterY - ((layout.lines.size - 1) * lineStep) / 2f + baselineOffset

    if (title.style == BannerStyle.PLAIN) {
        val lum = (((textColor ushr 16) and 0xFF) * 0.299f +
            ((textColor ushr 8) and 0xFF) * 0.587f +
            (textColor and 0xFF) * 0.114f)
        val deepColor = if (lum > 90f) 0xCC12121F.toInt() else 0xCCF2F4F8.toInt()
        val farColor = if (lum > 90f) 0x66000000 else 0x66C0C8D6
        val dxUnit = maxOf(0.8f, h * 0.018f)
        val dyUnit = maxOf(1.1f, h * 0.024f)
        val stepPaint = Paint(textPaint)
        for (step in 4 downTo 1) {
            stepPaint.color = if (step == 4) farColor else deepColor
            layout.lines.forEachIndexed { idx, line ->
                canvas.drawText(line, textCenterX + step * dxUnit, startY + idx * lineStep + step * dyUnit, stepPaint)
            }
        }
        val outlinePaint = Paint(textPaint).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1.5f, h * 0.040f)
            color = deepColor
        }
        layout.lines.forEachIndexed { idx, line ->
            canvas.drawText(line, textCenterX, startY + idx * lineStep, outlinePaint)
        }
    } else {
        val dropX = if (title.style == BannerStyle.EXTRUDED) maxOf(1f, h * 0.022f) else 0f
        val dropY = maxOf(1.2f, h * 0.036f)
        val textShadow = Paint(textPaint).apply { color = 0x5A000000 }
        layout.lines.forEachIndexed { idx, line ->
            canvas.drawText(line, textCenterX + dropX, startY + idx * lineStep + dropY, textShadow)
        }
    }

    layout.lines.forEachIndexed { idx, line ->
        canvas.drawText(line, textCenterX, startY + idx * lineStep, textPaint)
    }

    return layout.overflow
}

/** Measures whether [title] overflows up to 3 lines inside [rect] without mutating a Canvas. */
fun doesTitleOverflow(rect: PxRect?, title: TitleDecoration): Boolean {
    if (rect == null || !title.isActive || rect.width <= 2f || rect.height <= 2f) return false
    return layoutTitleText(rect, title, title.text.trim()).overflow
}

internal fun splitExplicitLines(text: String, maxLines: Int = 3): List<String> =
    text.replace("\r\n", "\n")
        .replace('\r', '\n')
        .split('\n')
        .map { it.replace(Regex("[ \t]+"), " ").trim() }
        .filter { it.isNotEmpty() }
        .take(maxLines.coerceAtLeast(1))

private data class TitleLayoutResult(
    val paint: Paint,
    val textSize: Float,
    val lineStep: Float,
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
        BannerStyle.PLAQUE, BannerStyle.EXTRUDED -> w * 0.78f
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
    val minSize = (baseSize * 0.34f).coerceAtLeast(8f)
    var chosenSize = baseSize
    var lines: List<String> = emptyList()
    var overflow = false
    var chosenStep = baseSize * 1.12f

    for (step in 0..14) {
        val candidate = (baseSize - step * ((baseSize - minSize) / 14f)).coerceAtLeast(8f)
        textPaint.textSize = candidate
        val wrapped = wrapTitleLines(trimmed, textPaint, maxW, maxLines = 3)
        lines = wrapped.first
        overflow = wrapped.second
        chosenSize = candidate
        val lineMult = if (lines.size >= 3) 1.06f else 1.12f
        chosenStep = candidate * lineMult
        val totalTextH = lines.size * chosenStep
        val maxTextH = if (lines.size >= 3) h * 0.76f else h * 0.70f
        if (!overflow && totalTextH <= maxTextH) break
    }
    textPaint.textSize = chosenSize
    val maxLineW = lines.maxOfOrNull { textPaint.measureText(it) } ?: 0f
    val maxTextHFinal = if (lines.size >= 3) h * 0.76f else h * 0.70f
    overflow = overflow || (lines.size * chosenStep > maxTextHFinal)
    return TitleLayoutResult(textPaint, chosenSize, chosenStep, lines, maxLineW, overflow)
}

private fun wrapTitleLines(text: String, paint: Paint, maxW: Float, maxLines: Int = 3): Pair<List<String>, Boolean> {
    val paragraphs = splitExplicitLines(text, maxLines)
    if (paragraphs.isEmpty()) return emptyList<String>() to false

    val result = mutableListOf<String>()
    paragraphs.forEachIndexed { pIdx, paragraph ->
        val remainingAfter = paragraphs.lastIndex - pIdx
        val budget = (maxLines - result.size - remainingAfter).coerceAtLeast(1)
        if (paint.measureText(paragraph) <= maxW || budget == 1) {
            result.add(paragraph)
        } else {
            val words = paragraph.split(' ')
            if (words.size == 1) {
                var rest = paragraph
                var parts = 0
                while (rest.isNotEmpty() && parts < budget - 1 && paint.measureText(rest) > maxW) {
                    val split = breakWord(rest, paint, maxW)
                    if (split.first.isNotEmpty()) result.add(split.first)
                    rest = split.second
                    parts++
                }
                if (rest.isNotEmpty()) result.add(rest)
            } else {
                var currentLine = ""
                var idx = 0
                var usedLines = 0
                while (idx < words.size) {
                    val word = words[idx]
                    val next = if (currentLine.isEmpty()) word else "$currentLine $word"
                    if (paint.measureText(next) <= maxW || currentLine.isEmpty()) {
                        currentLine = next
                        idx++
                    } else if (usedLines < budget - 1) {
                        result.add(currentLine)
                        usedLines++
                        currentLine = ""
                    } else {
                        currentLine = "$currentLine ${words.subList(idx, words.size).joinToString(" ")}"
                        idx = words.size
                    }
                }
                if (currentLine.isNotEmpty()) result.add(currentLine)
            }
        }
    }
    val overflow = result.any { paint.measureText(it) > maxW }
    return result to overflow
}

private fun breakWord(word: String, paint: Paint, maxW: Float): Pair<String, String> {
    if (word.isEmpty()) return "" to ""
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

private fun multiplyAlpha(argb: Int, alphaMul: Float): Int {
    val a = (((argb ushr 24) and 0xFF) * alphaMul.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
    return (a shl 24) or (argb and 0x00FFFFFF)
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
