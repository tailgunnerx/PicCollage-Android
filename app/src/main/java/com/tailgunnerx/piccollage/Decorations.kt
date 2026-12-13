package com.tailgunnerx.piccollage

import android.graphics.Paint
import androidx.compose.ui.graphics.Color

enum class BannerStyle(val label: String) {
    ROUNDED("3D Pill"),
    RIBBON("3D Ribbon"),
    EXTRUDED("3D Block"),
    GLASS("3D Glass"),
    PLAQUE("3D Ticket"),
    OUTLINE("3D Neon"),
    FULL_BAR("3D Bar"),
    PLAIN("3D Text")
}

enum class TitleFont(val label: String) {
    MODERN("Modern"),
    STORYBOOK("Serif"),
    PLAYFUL("Playful"),
    STAMP("Mono")
}

enum class TitleSize(val label: String, val scale: Float, val stripFraction: Float) {
    SMALL("Small", 0.38f, 0.13f),
    MEDIUM("Medium", 0.45f, 0.165f),
    LARGE("Large", 0.52f, 0.205f)
}

/**
 * Immutable session-only title & banner configuration.
 * Intentionally never persisted to SharedPreferences for privacy (e.g. daycare use).
 */
data class TitleDecoration(
    val text: String = "",
    val style: BannerStyle = BannerStyle.ROUNDED,
    val font: TitleFont = TitleFont.MODERN,
    val size: TitleSize = TitleSize.MEDIUM,
    val textColor: Color = Color.White,
    val bannerColor: Color = Pink500,
    val bannerGradient: BorderStyle.GradientPattern? = null
) {
    val isActive: Boolean get() = text.trim().isNotEmpty()

    val explicitLineCount: Int
        get() = text.replace("\r\n", "\n").replace('\r', '\n')
            .split('\n')
            .count { it.isNotBlank() }
            .coerceIn(0, 3)

    val effectiveStripFraction: Float
        get() = when (explicitLineCount) {
            2 -> (size.stripFraction * 1.18f).coerceAtMost(0.24f)
            3 -> (size.stripFraction * 1.34f).coerceAtMost(0.27f)
            else -> size.stripFraction
        }
}

sealed class StickerContent {
    data class Emoji(val glyph: String) : StickerContent()
    data class VectorArt(val key: String, val label: String) : StickerContent()
}

/**
 * A single placed sticker or emoji, stored in normalized coordinates relative to the photo area
 * so it maps identically between preview and any export resolution.
 */
data class StickerItem(
    val id: Long,
    val content: StickerContent,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val sizeFraction: Float = 0.16f,
    val rotationDeg: Float = 0f
)

data class CollageDecorations(
    val title: TitleDecoration = TitleDecoration(),
    val stickers: List<StickerItem> = emptyList()
) {
    val hasTitle: Boolean get() = title.isActive
}

val LocalVectorStickers = listOf(
    StickerContent.VectorArt("sun", "Sun"),
    StickerContent.VectorArt("rainbow", "Rainbow"),
    StickerContent.VectorArt("star", "Star"),
    StickerContent.VectorArt("heart", "Heart"),
    StickerContent.VectorArt("flower", "Flower"),
    StickerContent.VectorArt("crown", "Crown"),
    StickerContent.VectorArt("balloon", "Balloon"),
    StickerContent.VectorArt("sparkles", "Sparkle")
)

private val RawEmojiStickers = listOf(
    // Kids, Daycare & Fun
    "🌈", "⭐", "🎨", "🎈", "🎉", "🧸", "🖍️", "🧩", "🪁", "🎵",
    // Animals
    "🦋", "🦖", "🐶", "🐱", "🐻", "🐼", "🦊", "🐸", "🐝", "🦄",
    // Hearts & Nature
    "❤️", "💖", "✨", "☀️", "🌸", "🌻", "🍀", "🍎", "🍓", "🧁"
)

/** Filters emoji candidates to only those supported by the device's system font (avoids tofu boxes). */
fun supportedEmojiStickers(): List<String> {
    val paint = Paint()
    return RawEmojiStickers.filter { glyph ->
        runCatching { paint.hasGlyph(glyph) }.getOrDefault(true)
    }
}

val BannerPalette = listOf(
    Pink500,
    Purple600,
    Color(0xFFE94F37), // Coral
    Color(0xFFFF9800), // Tangerine
    Color(0xFFD4AF37), // Gold
    Color(0xFF2EC4B6), // Mint Teal
    Color(0xFF4CAF50), // Meadow Green
    Color(0xFF2196F3), // Sky Blue
    Color(0xFF1D3557), // Navy
    Color(0xFF1E1E2C), // Charcoal
    Color(0xFFFFF3E0), // Warm Cream
    Color.White
)

val TitleTextPalette = listOf(
    Color.White,
    Color(0xFF14141F), // Charcoal
    Color(0xFFFFF8E7), // Warm Cream
    Color(0xFFFFEB3B), // Butter Yellow
    Pink500,
    Color(0xFF00E5FF), // Cyan
    Color(0xFF1D3557), // Navy
    Color(0xFFFF6B6B)  // Coral
)
