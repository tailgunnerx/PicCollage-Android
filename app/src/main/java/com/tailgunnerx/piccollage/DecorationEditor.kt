package com.tailgunnerx.piccollage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Collapsible "Decorate" drawer below Themed Borders with two tabs:
 *  - Title & Banner (header text above the collage)
 *  - Stickers & Emoji (offline local art + system-supported emoji picker)
 */
@Composable
fun DecorateDrawer(
    settings: AppSettings,
    title: TitleDecoration,
    titleOverflow: Boolean,
    onTitleChange: (TitleDecoration) -> Unit,
    stickers: List<StickerItem>,
    isEditingStickers: Boolean,
    onToggleEditStickers: (Boolean) -> Unit,
    onAddSticker: (StickerContent) -> Unit,
    onClearStickers: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf(0) } // 0 = Title, 1 = Stickers
    var showCustomEmojiDialog by remember { mutableStateOf(false) }
    var customEmojiText by remember { mutableStateOf("") }
    val supportedEmojis = remember { supportedEmojiStickers() }

    if (showCustomEmojiDialog) {
        AlertDialog(
            onDismissRequest = { showCustomEmojiDialog = false },
            containerColor = Dark800,
            title = { Text("Add Custom Emoji or Text", color = White) },
            text = {
                OutlinedTextField(
                    value = customEmojiText,
                    onValueChange = { if (it.length <= 8) customEmojiText = it },
                    singleLine = true,
                    placeholder = { Text("Type an emoji from keyboard", color = Subtle) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = White,
                        unfocusedTextColor = White,
                        focusedBorderColor = Pink500,
                        unfocusedBorderColor = Surface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = customEmojiText.trim()
                        if (trimmed.isNotEmpty()) {
                            onAddSticker(StickerContent.Emoji(trimmed))
                            customEmojiText = ""
                            showCustomEmojiDialog = false
                        }
                    }
                ) { Text("Add", color = Pink500) }
            },
            dismissButton = {
                TextButton(onClick = { showCustomEmojiDialog = false }) {
                    Text("Cancel", color = Subtle)
                }
            }
        )
    }

    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Dark700)
            .clickable { expanded = !expanded }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val summary = buildString {
            if (title.isActive) append("Title")
            if (stickers.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append("${stickers.size} sticker${if (stickers.size == 1) "" else "s"}")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Text(settings.e("🎀", "Decorate (Title & Stickers)"), color = White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (summary.isNotEmpty()) {
                Text("  ·  $summary", color = Pink500, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(if (expanded) "▲" else "▼", color = Subtle, fontSize = 11.sp)
    }

    AnimatedVisibility(visible = expanded) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Dark800.copy(alpha = 0.6f))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Sub-tabs
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                TabChip("Title & Banner", selected = activeTab == 0, modifier = Modifier.weight(1f)) { activeTab = 0 }
                TabChip("Stickers (${stickers.size})", selected = activeTab == 1, modifier = Modifier.weight(1f)) { activeTab = 1 }
            }

            if (activeTab == 0) {
                // ── Title & Banner Controls ──────────────────────────────────
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title.text,
                        onValueChange = { onTitleChange(title.copy(text = it.take(48))) },
                        singleLine = true,
                        placeholder = { Text("Add a title above collage...", color = Subtle, fontSize = 13.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = White,
                            unfocusedTextColor = White,
                            focusedBorderColor = Pink500,
                            unfocusedBorderColor = Surface,
                            cursorColor = Pink500
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    if (title.text.isNotEmpty()) {
                        TextButton(onClick = { onTitleChange(title.copy(text = "")) }) {
                            Text("Clear", color = Pink500, fontSize = 12.sp)
                        }
                    }
                }

                if (titleOverflow) {
                    Text(
                        "Title is long — shorten slightly or pick size S to avoid clipping on export.",
                        color = Color(0xFFFFB74D),
                        fontSize = 11.sp
                    )
                }

                // Banner style + size
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(BannerStyle.entries) { style ->
                            val sel = title.style == style
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (sel) Pink500 else Dark700)
                                    .clickable { onTitleChange(title.copy(style = style)) }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Text(style.label, color = White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TitleSize.entries.forEach { sz ->
                            val sel = title.size == sz
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(if (sel) SettingsAccent else Dark700)
                                    .clickable { onTitleChange(title.copy(size = sz)) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(sz.label, color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Banner color
                if (title.style != BannerStyle.PLAIN) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Banner", color = Subtle, fontSize = 11.sp, modifier = Modifier.width(46.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(BannerPalette) { col ->
                                val sel = title.bannerColor == col
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(col)
                                        .border(2.dp, if (sel) White else Color(0x44FFFFFF), CircleShape)
                                        .clickable { onTitleChange(title.copy(bannerColor = col)) }
                                )
                            }
                        }
                    }
                }

                // Text color
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Text", color = Subtle, fontSize = 11.sp, modifier = Modifier.width(46.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(TitleTextPalette) { col ->
                            val sel = title.textColor == col
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(col)
                                    .border(2.dp, if (sel) Pink500 else Color(0x44FFFFFF), CircleShape)
                                    .clickable { onTitleChange(title.copy(textColor = col)) }
                            )
                        }
                    }
                }
            } else {
                // ── Stickers & Emoji Picker ──────────────────────────────────
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tap a sticker to add:", color = Subtle, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (stickers.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isEditingStickers) Pink500 else Dark700)
                                    .clickable { onToggleEditStickers(!isEditingStickers) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    if (isEditingStickers) "Done Editing" else "Move Stickers",
                                    color = White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            TextButton(
                                onClick = onClearStickers,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text("Clear all", color = Subtle, fontSize = 11.sp)
                            }
                        }
                    }
                }

                // Local vector artwork stickers
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(LocalVectorStickers) { art ->
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Dark700)
                                .clickable { onAddSticker(art) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Canvas(Modifier.size(28.dp)) {
                                drawIntoCanvas { c ->
                                    c.nativeCanvas.save()
                                    c.nativeCanvas.translate(size.width / 2f, size.height / 2f)
                                    drawVectorSticker(c.nativeCanvas, art.key, size.minDimension * 0.44f)
                                    c.nativeCanvas.restore()
                                }
                            }
                            Text(art.label, color = Subtle, fontSize = 9.sp)
                        }
                    }
                }

                // System-supported emoji stickers + Custom
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Surface)
                                .clickable { showCustomEmojiDialog = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("＋", color = Pink500, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    items(supportedEmojis) { glyph ->
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Dark700)
                                .clickable { onAddSticker(StickerContent.Emoji(glyph)) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(glyph, fontSize = 20.sp)
                        }
                    }
                }

                if (isEditingStickers && stickers.isNotEmpty()) {
                    Text(
                        "Drag to move · Pinch to resize & twist · Tap Done Editing to move photos again.",
                        color = SettingsAccent,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun TabChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Pink500 else Dark700)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Interactive sticker overlay rendered inside [photoRect] ONLY while [isEditingStickers] is active.
 * Intercepts taps (topmost first), drag, pinch-zoom, and two-finger rotation without interfering
 * with photo pan/zoom gestures during normal editing. Selection boxes are Compose-only.
 */
@Composable
fun StickerCanvasOverlay(
    photoRect: PxRect,
    stickers: List<StickerItem>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    onUpdateSticker: (Long, (StickerItem) -> StickerItem) -> Unit,
    onBringToFront: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onDone: () -> Unit
) {
    val density = LocalDensity.current
    val pw = photoRect.width.coerceAtLeast(1f)
    val ph = photoRect.height.coerceAtLeast(1f)
    val baseSide = minOf(pw, ph)

    Box(
        modifier = Modifier
            .offset { IntOffset(photoRect.left.roundToInt(), photoRect.top.roundToInt()) }
            .size(with(density) { pw.toDp() }, with(density) { ph.toDp() })
            .clipToBounds()
            .pointerInput(stickers, pw, ph) {
                detectTapGestures { tap ->
                    val hit = stickers.asReversed().firstOrNull { s ->
                        val cx = s.x * pw
                        val cy = s.y * ph
                        val half = maxOf(28.dp.toPx(), s.sizeFraction * baseSide * 0.62f)
                        hypot(tap.x - cx, tap.y - cy) <= half
                    }
                    onSelect(hit?.id)
                }
            }
            .pointerInput(selectedId, stickers, pw, ph) {
                detectTransformGestures { centroid, pan, zoom, rotation ->
                    val targetId = selectedId ?: stickers.asReversed().firstOrNull { s ->
                        val cx = s.x * pw
                        val cy = s.y * ph
                        val half = maxOf(34.dp.toPx(), s.sizeFraction * baseSide * 0.7f)
                        hypot(centroid.x - cx, centroid.y - cy) <= half
                    }?.id ?: return@detectTransformGestures

                    if (selectedId != targetId) onSelect(targetId)
                    onUpdateSticker(targetId) { s ->
                        s.copy(
                            x = (s.x + pan.x / pw).coerceIn(0.05f, 0.95f),
                            y = (s.y + pan.y / ph).coerceIn(0.05f, 0.95f),
                            sizeFraction = (s.sizeFraction * zoom).coerceIn(0.07f, 0.45f),
                            rotationDeg = (s.rotationDeg + rotation) % 360f
                        )
                    }
                }
            }
    ) {
        val selected = stickers.firstOrNull { it.id == selectedId }
        if (selected != null) {
            val boxPx = maxOf(with(density) { 44.dp.toPx() }, selected.sizeFraction * baseSide * 1.08f)
            val cx = selected.x * pw
            val cy = selected.y * ph

            Canvas(Modifier.fillMaxSize()) {
                drawRect(
                    color = Color.White,
                    topLeft = Offset(cx - boxPx / 2f, cy - boxPx / 2f),
                    size = androidx.compose.ui.geometry.Size(boxPx, boxPx),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                    )
                )
            }

            // Floating mini actions (Bring to Front ↑ + Delete ✕) above selection ring
            Row(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (cx - with(density) { 27.dp.toPx() }).roundToInt().coerceIn(0, (pw - with(density) { 56.dp.toPx() }).roundToInt().coerceAtLeast(0)),
                            (cy - boxPx / 2f - with(density) { 30.dp.toPx() }).roundToInt().coerceAtLeast(4)
                        )
                    },
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Dark900.copy(alpha = 0.85f))
                        .border(1.dp, White, CircleShape)
                        .clickable { onBringToFront(selected.id) },
                    contentAlignment = Alignment.Center
                ) { Text("↑", color = White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }

                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Pink500)
                        .border(1.dp, White, CircleShape)
                        .clickable { onDelete(selected.id) },
                    contentAlignment = Alignment.Center
                ) { Text("✕", color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
        }

        // Quick Done pill in bottom-right of photo area
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Pink500)
                .clickable(onClick = onDone)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text("Done", color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}
