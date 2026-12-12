package com.tailgunnerx.piccollage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Self-contained Title & Banner popup with a live banner preview at the top over the current
 * border background, so all options and live appearance stay visible together without scrolling.
 */
@Composable
fun TitleEditorDialog(
    initialTitle: TitleDecoration,
    borderStyle: BorderStyle,
    onApply: (TitleDecoration) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(initialTitle) { mutableStateOf(initialTitle) }
    var overflow by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .imePadding()
                .heightIn(max = 640.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Dark800)
                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(22.dp))
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Title & Banner", color = White, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Dark700)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) { Text("✕", color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Live preview strip showing the actual border background + title banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clipToBounds()
                ) {
                    when (borderStyle) {
                        is BorderStyle.SolidColor -> Spacer(Modifier.fillMaxSize().background(borderStyle.color))
                        is BorderStyle.GradientPattern -> Spacer(Modifier.fillMaxSize().background(borderStyle.toBrush(radialCornerRadius = 600f)))
                        is BorderStyle.ThemedPattern -> Canvas(Modifier.fillMaxSize()) {
                            drawIntoCanvas { c ->
                                drawThemedBackground(c.nativeCanvas, size.width, size.height, borderStyle.theme, patternScale = 2.0f)
                            }
                        }
                    }

                    val previewTitle = if (draft.isActive) draft else draft.copy(text = "Your Title Here")
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val density = LocalDensity.current
                        val wPx = constraints.maxWidth.toFloat()
                        val hPx = constraints.maxHeight.toFloat()
                        val pad = with(density) { 8.dp.toPx() }
                        val rect = PxRect(pad, pad, maxOf(wPx - pad, pad + 1f), maxOf(hPx - pad, pad + 1f))
                        LaunchedEffect(draft) {
                            overflow = draft.isActive && doesTitleOverflow(rect, draft)
                        }
                        Canvas(Modifier.fillMaxSize()) {
                            drawIntoCanvas { c ->
                                drawTitleBanner(c.nativeCanvas, rect, previewTitle)
                            }
                        }
                    }
                }

                // Title text field
                OutlinedTextField(
                    value = draft.text,
                    onValueChange = { draft = draft.copy(text = it.take(48)) },
                    singleLine = true,
                    placeholder = { Text("Type title above collage...", color = Subtle, fontSize = 13.sp) },
                    trailingIcon = if (draft.text.isNotEmpty()) {
                        {
                            TextButton(onClick = { draft = draft.copy(text = "") }) {
                                Text("✕", color = Subtle, fontSize = 14.sp)
                            }
                        }
                    } else null,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = White,
                        unfocusedTextColor = White,
                        focusedBorderColor = Pink500,
                        unfocusedBorderColor = Surface,
                        cursorColor = Pink500
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (overflow) {
                    Text(
                        "Title is long — shorten slightly or pick size S so it doesn't clip.",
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
                            val sel = draft.style == style
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (sel) Pink500 else Dark700)
                                    .clickable { draft = draft.copy(style = style) }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Text(style.label, color = White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TitleSize.entries.forEach { sz ->
                            val sel = draft.size == sz
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(if (sel) SettingsAccent else Dark700)
                                    .clickable { draft = draft.copy(size = sz) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(sz.label, color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Banner color
                if (draft.style != BannerStyle.PLAIN) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Banner", color = Subtle, fontSize = 11.sp, modifier = Modifier.width(46.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(BannerPalette) { col ->
                                val sel = draft.bannerColor == col
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(col)
                                        .border(2.dp, if (sel) White else Color(0x44FFFFFF), CircleShape)
                                        .clickable { draft = draft.copy(bannerColor = col) }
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
                            val sel = draft.textColor == col
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(col)
                                    .border(2.dp, if (sel) Pink500 else Color(0x44FFFFFF), CircleShape)
                                    .clickable { draft = draft.copy(textColor = col) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            // Footer actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (initialTitle.isActive) {
                    TextButton(onClick = { onApply(draft.copy(text = "")) }) {
                        Text("Remove", color = Color(0xFFFF6B6B), fontSize = 13.sp)
                    }
                } else {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = Subtle, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                if (initialTitle.isActive) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = Subtle, fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppGradient)
                        .clickable { onApply(draft) }
                        .padding(horizontal = 24.dp, vertical = 10.dp)
                ) { Text("Done", color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/**
 * Compact inline sticker & emoji picker rendered directly beneath the collage preview so the user
 * sees the preview and picker together without scrolling.
 */
@Composable
fun InlineStickerBar(
    stickers: List<StickerItem>,
    onAddSticker: (StickerContent) -> Unit,
    onClearStickers: () -> Unit,
    onClose: () -> Unit
) {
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

    Column(
        modifier = Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Dark700)
            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Tap to add · Drag on collage", color = Subtle, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (stickers.isNotEmpty()) {
                    Text(
                        "Clear all",
                        color = Color(0xFFFF6B6B),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onClearStickers)
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Surface)
                        .clickable(onClick = onClose)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) { Text("Hide", color = White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
            }
        }

        // Local vector stickers
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(LocalVectorStickers) { art ->
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Dark800)
                        .clickable { onAddSticker(art) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Canvas(Modifier.size(26.dp)) {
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
                        .size(36.dp)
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
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Dark800)
                        .clickable { onAddSticker(StickerContent.Emoji(glyph)) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(glyph, fontSize = 20.sp)
                }
            }
        }
    }
}

/**
 * Lightweight invisible tap targets rendered over placed stickers when NOT in sticker-edit mode,
 * so tapping any sticker/emoji directly on the collage immediately selects it for moving without
 * interfering with normal photo pan/zoom elsewhere.
 */
@Composable
fun StickerTapTargets(
    photoRect: PxRect,
    stickers: List<StickerItem>,
    onQuickSelect: (Long) -> Unit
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
    ) {
        stickers.forEach { s ->
            val hitPx = maxOf(with(density) { 42.dp.toPx() }, s.sizeFraction * baseSide)
            val cx = s.x * pw
            val cy = s.y * ph
            Box(
                modifier = Modifier
                    .offset { IntOffset((cx - hitPx / 2f).roundToInt(), (cy - hitPx / 2f).roundToInt()) }
                    .size(with(density) { hitPx.toDp() })
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) { onQuickSelect(s.id) }
            )
        }
    }
}

/**
 * Interactive sticker overlay rendered inside [photoRect] ONLY while [isEditingStickers] is active.
 * Uses a single un-restarted `awaitEachGesture` pipeline (keyed only on canvas size) with:
 * - Immediate hit-testing of any sticker topmost-first
 * - 1-finger drag + 2-finger pinch/rotate
 * - Dedicated 1-finger bottom-right resize & rotate corner handle (`⤡`)
 * - Parent scroll-lock notification while actively manipulating a sticker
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
    onGestureActiveChange: (Boolean) -> Unit,
    onDone: () -> Unit
) {
    val density = LocalDensity.current
    val pw = photoRect.width.coerceAtLeast(1f)
    val ph = photoRect.height.coerceAtLeast(1f)
    val baseSide = minOf(pw, ph)

    val currentStickers by rememberUpdatedState(stickers)
    val currentSelectedId by rememberUpdatedState(selectedId)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnUpdate by rememberUpdatedState(onUpdateSticker)
    val currentOnGestureActive by rememberUpdatedState(onGestureActiveChange)
    val currentOnDone by rememberUpdatedState(onDone)

    fun boxSizeFor(s: StickerItem): Float =
        maxOf(with(density) { 48.dp.toPx() }, s.sizeFraction * baseSide * 1.12f)

    Box(
        modifier = Modifier
            .offset { IntOffset(photoRect.left.roundToInt(), photoRect.top.roundToInt()) }
            .size(with(density) { pw.toDp() }, with(density) { ph.toDp() })
            .clipToBounds()
            .pointerInput(pw, ph) {
                val slop = viewConfiguration.touchSlop
                val handleRadius = 26.dp.toPx()
                val minStickerTouch = 30.dp.toPx()

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val list = currentStickers
                    val sel = list.firstOrNull { it.id == currentSelectedId }

                    // 1) Check bottom-right 1-finger Resize & Rotate handle on selected sticker
                    if (sel != null) {
                        val bSize = boxSizeFor(sel)
                        val cx = sel.x * pw
                        val cy = sel.y * ph
                        val hx = cx + bSize / 2f
                        val hy = cy + bSize / 2f
                        if (hypot(down.position.x - hx, down.position.y - hy) <= handleRadius) {
                            down.consume()
                            currentOnGestureActive(true)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val ch = event.changes.firstOrNull { it.id == down.id }
                                        ?: event.changes.firstOrNull { it.pressed }
                                        ?: break
                                    if (!ch.pressed) break
                                    if (ch.positionChanged()) {
                                        val prevX = ch.previousPosition.x - cx
                                        val prevY = ch.previousPosition.y - cy
                                        val curX = ch.position.x - cx
                                        val curY = ch.position.y - cy
                                        val prevDist = hypot(prevX, prevY).coerceAtLeast(10f)
                                        val curDist = hypot(curX, curY).coerceAtLeast(10f)
                                        var angleDelta = ((atan2(curY.toDouble(), curX.toDouble()) -
                                            atan2(prevY.toDouble(), prevX.toDouble())) * 180.0 / PI).toFloat()
                                        if (angleDelta > 180f) angleDelta -= 360f
                                        if (angleDelta < -180f) angleDelta += 360f
                                        currentOnUpdate(sel.id) { s ->
                                            s.copy(
                                                sizeFraction = (s.sizeFraction * (curDist / prevDist)).coerceIn(0.06f, 0.55f),
                                                rotationDeg = (s.rotationDeg + angleDelta) % 360f
                                            )
                                        }
                                        ch.consume()
                                    }
                                    if (event.changes.none { it.pressed }) break
                                }
                            } finally {
                                currentOnGestureActive(false)
                            }
                            return@awaitEachGesture
                        }
                    }

                    // 2) Hit-test topmost sticker under pointer
                    val hit = list.asReversed().firstOrNull { s ->
                        val cx = s.x * pw
                        val cy = s.y * ph
                        val half = maxOf(minStickerTouch, s.sizeFraction * baseSide * 0.65f)
                        hypot(down.position.x - cx, down.position.y - cy) <= half
                    }

                    if (hit != null) {
                        var pastSlop = false
                        var totalMove = 0f
                        var lockSignaled = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val anyPressed = event.changes.any { it.pressed }
                                val pan = event.calculatePan()
                                val zoom = event.calculateZoom()
                                val rot = event.calculateRotation()
                                totalMove += hypot(pan.x, pan.y)

                                if (!pastSlop && (totalMove > slop || kotlin.math.abs(zoom - 1f) > 0.02f || kotlin.math.abs(rot) > 1f)) {
                                    pastSlop = true
                                    if (currentSelectedId != hit.id) currentOnSelect(hit.id)
                                    currentOnGestureActive(true)
                                    lockSignaled = true
                                }

                                if (pastSlop && (pan != Offset.Zero || zoom != 1f || rot != 0f)) {
                                    currentOnUpdate(hit.id) { s ->
                                        s.copy(
                                            x = (s.x + pan.x / pw).coerceIn(0.03f, 0.97f),
                                            y = (s.y + pan.y / ph).coerceIn(0.03f, 0.97f),
                                            sizeFraction = (s.sizeFraction * zoom).coerceIn(0.06f, 0.55f),
                                            rotationDeg = (s.rotationDeg + rot) % 360f
                                        )
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                } else if (!anyPressed) {
                                    // Tap without drag: only select sticker if no badge button consumed the tap
                                    if (event.changes.none { it.isConsumed }) {
                                        currentOnSelect(hit.id)
                                    }
                                    break
                                }
                                if (!anyPressed) break
                            }
                        } finally {
                            if (lockSignaled) currentOnGestureActive(false)
                        }
                    } else {
                        // 3) Empty space tap: deselect or exit sticker mode; ignore drags so scroll still works
                        var totalMove = 0f
                        while (true) {
                            val event = awaitPointerEvent()
                            val ch = event.changes.firstOrNull { it.id == down.id }
                            if (ch != null) {
                                totalMove += hypot(ch.position.x - ch.previousPosition.x, ch.position.y - ch.previousPosition.y)
                            }
                            if (event.changes.none { it.pressed }) {
                                if (totalMove <= slop && event.changes.none { it.isConsumed }) {
                                    if (currentSelectedId != null) currentOnSelect(null)
                                    else currentOnDone()
                                }
                                break
                            }
                        }
                    }
                }
            }
    ) {
        val selected = stickers.firstOrNull { it.id == selectedId }
        if (selected != null) {
            val boxPx = boxSizeFor(selected)
            val cx = selected.x * pw
            val cy = selected.y * ph
            val left = cx - boxPx / 2f
            val top = cy - boxPx / 2f

            Canvas(Modifier.fillMaxSize()) {
                drawRect(
                    color = Color.White,
                    topLeft = Offset(left, top),
                    size = androidx.compose.ui.geometry.Size(boxPx, boxPx),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                    )
                )
            }

            val badgePx = with(density) { 26.dp.toPx() }
            val handlePx = with(density) { 28.dp.toPx() }
            val maxX = (pw - badgePx).roundToInt().coerceAtLeast(0)
            val maxY = (ph - badgePx).roundToInt().coerceAtLeast(0)

            // Top-left: Bring to front ↑ (when multiple stickers exist)
            if (stickers.size > 1) {
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (left - badgePx / 2f).roundToInt().coerceIn(0, maxX),
                                (top - badgePx / 2f).roundToInt().coerceIn(0, maxY)
                            )
                        }
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Dark900.copy(alpha = 0.9f))
                        .border(1.5.dp, White, CircleShape)
                        .clickable { onBringToFront(selected.id) },
                    contentAlignment = Alignment.Center
                ) { Text("↑", color = White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }

            // Top-right: Delete ✕
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (left + boxPx - badgePx / 2f).roundToInt().coerceIn(0, maxX),
                            (top - badgePx / 2f).roundToInt().coerceIn(0, maxY)
                        )
                    }
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Pink500)
                    .border(1.5.dp, White, CircleShape)
                    .clickable { onDelete(selected.id) },
                contentAlignment = Alignment.Center
            ) { Text("✕", color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }

            // Bottom-right: 1-finger Resize & Rotate handle ⤡ (handled by parent pointerInput)
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (left + boxPx - handlePx / 2f).roundToInt().coerceIn(0, (pw - handlePx).roundToInt().coerceAtLeast(0)),
                            (top + boxPx - handlePx / 2f).roundToInt().coerceIn(0, (ph - handlePx).roundToInt().coerceAtLeast(0))
                        )
                    }
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(SettingsAccent)
                    .border(1.5.dp, White, CircleShape),
                contentAlignment = Alignment.Center
            ) { Text("⤡", color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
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
