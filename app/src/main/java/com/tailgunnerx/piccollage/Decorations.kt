package com.tailgunnerx.piccollage

import android.graphics.Paint
import androidx.compose.ui.graphics.Color

enum class BannerStyle(val label: String) {
    PLAIN("Plain"),
    ROUNDED("Pill"),
    RIBBON("Ribbon"),
    SCALLOPED("Cloud"),
    FRAME("Frame")
}

enum class TitleSize(val label: String, val scale: Float) {
    SMALL("S", 0.36f),
    MEDIUM("M", 0.46f),
    LARGE("L", 0.56f)
}

/**
 * Immutable session-only title & banner configuration.
 * Intentionally never persisted to SharedPreferences for privacy (e.g. daycare use).
 */
data class TitleDecoration(
    val text: String = "",
    val style: BannerStyle = BannerStyle.ROUNDED,
    val size: TitleSize = TitleSize.MEDIUM,
    val textColor: Color = Color.White,
    val bannerColor: Color = Pink500
) {
    val isActive: Boolean get() = text.trim().isNotEmpty()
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
    Pink500, Purple600, Color(0xFF2196F3), Color(0xFF00BFA5),
    Color(0xFF4CAF50), Color(0xFFFF9800), Color(0xFFF44336),
    Color(0xFF1E1E2C), Color.White
)

val TitleTextPalette = listOf(
    Color.White, Color(0xFF14141F), Color(0xFFFFEB3B), Pink500, Color(0xFF00E5FF)
)
