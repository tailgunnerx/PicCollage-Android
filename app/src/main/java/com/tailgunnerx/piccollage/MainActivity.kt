package com.tailgunnerx.piccollage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// ─── Palette ────────────────────────────────────────────────────────────────
val Pink500   = Color(0xFFE91E8C)
val Purple600 = Color(0xFF6A1BDB)
val Dark900   = Color(0xFF0D0D14)
val Dark800   = Color(0xFF16161F)
val Dark700   = Color(0xFF1E1E2C)
val Surface   = Color(0xFF242435)
val Subtle    = Color(0xFF9090A8)
val White     = Color(0xFFFFFFFF)

enum class GradientDir { DIAGONAL, REVERSE_DIAGONAL, TOP_BOTTOM, LEFT_RIGHT, RADIAL_CENTER, RADIAL_CORNER, SWEEP }

sealed class BorderStyle {
    data class SolidColor(val color: Color) : BorderStyle()
    data class GradientPattern(val colors: List<Color>, val label: String, val dir: GradientDir = GradientDir.DIAGONAL) : BorderStyle()
    data class ThemedPattern(val theme: PatternTheme) : BorderStyle()
}

val AppGradient = Brush.linearGradient(listOf(Pink500, Purple600))

class PhotoState(initialBitmap: Bitmap) {
    var bitmap by mutableStateOf(initialBitmap)
    var panX by mutableStateOf(0f)
    var panY by mutableStateOf(0f)
    var zoom by mutableStateOf(1f)
    var scaleModeOverride by mutableStateOf<PhotoScaleMode?>(null)

    fun effectiveMode(defaultMode: PhotoScaleMode): PhotoScaleMode = scaleModeOverride ?: defaultMode

    fun toPhotoData(defaultMode: PhotoScaleMode) = PhotoData(
        bitmap = bitmap,
        panX = panX,
        panY = panY,
        zoom = zoom,
        scaleMode = effectiveMode(defaultMode)
    )
}

// ─── Activity ────────────────────────────────────────────────────────────────
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            PicCollageApp()
        }
    }
}

/**
 * Decodes an image downsampled so its longest side is at most [maxDim].
 * Full-resolution camera photos are ~50 MB each in memory, which would quickly
 * run out of memory with 9+ photo layouts.
 */
fun decodeSampledBitmap(context: Context, uri: Uri, maxDim: Int = 2400): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null

    val orientation = runCatching {
        context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

    val matrix = android.graphics.Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.preScale(-1f, 1f) }
        ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.preScale(-1f, 1f) }
        else -> return raw
    }
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
}

/**
 * Lists image document URIs directly inside a SAF folder selected via [ActivityResultContracts.OpenDocumentTree].
 */
fun listImageUrisInTree(context: Context, treeUri: Uri): List<Uri> {
    val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME
    )
    val uris = mutableListOf<Uri>()
    runCatching {
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val docId = if (idCol >= 0) cursor.getString(idCol) else null
                val mime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                val name = if (nameCol >= 0) cursor.getString(nameCol) else null
                if (!docId.isNullOrBlank() && isImageDocument(mime, name)) {
                    uris.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId))
                }
            }
        }
    }
    return uris
}

private fun recommendedMaxDim(photoCount: Int): Int = if (photoCount >= 9) 1400 else 2000

fun BorderStyle.GradientPattern.toBrush(radialCornerRadius: Float): Brush = when (dir) {
    GradientDir.TOP_BOTTOM -> Brush.verticalGradient(colors)
    GradientDir.LEFT_RIGHT -> Brush.horizontalGradient(colors)
    GradientDir.REVERSE_DIAGONAL -> Brush.linearGradient(colors, start = Offset(Float.POSITIVE_INFINITY, 0f), end = Offset(0f, Float.POSITIVE_INFINITY))
    GradientDir.RADIAL_CENTER -> Brush.radialGradient(colors)
    GradientDir.RADIAL_CORNER -> Brush.radialGradient(colors, center = Offset(0f, 0f), radius = radialCornerRadius)
    GradientDir.SWEEP -> Brush.sweepGradient(colors)
    else -> Brush.linearGradient(colors)
}

val GradientPatterns = listOf(
        BorderStyle.GradientPattern(listOf(Color(0xFF00FFFF), Color(0xFF7B00FF), Color(0xFFFF00FF), Color(0xFF00FFCC), Color(0xFF0055FF)), "Neon Night", GradientDir.DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFF4B0082), Color(0xFF7B00FF), Color(0xFF00FFD5), Color(0xFF00BFFF), Color(0xFF8A2BE2)), "Cyber Violet", GradientDir.TOP_BOTTOM),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF6600), Color(0xFFFF0066), Color(0xFFFFD700), Color(0xFFFF3300), Color(0xFFFF9900)), "Blaze", GradientDir.LEFT_RIGHT),
        BorderStyle.GradientPattern(listOf(Color(0xFF003366), Color(0xFF00BFFF), Color(0xFF7FFFD4), Color(0xFF00FFFF), Color(0xFF1E90FF)), "Electric Ocean", GradientDir.REVERSE_DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFF39FF14), Color(0xFF00FF7F), Color(0xFF00FFCC), Color(0xFFADFF2F), Color(0xFF39FF14)), "Matrix Green", GradientDir.RADIAL_CENTER),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF007F), Color(0xFFFF4500), Color(0xFFFFD700), Color(0xFFFF69B4), Color(0xFFFF6347)), "Sunset Rave", GradientDir.DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFF00F5D4), Color(0xFF7209B7), Color(0xFFF72585), Color(0xFF4361EE), Color(0xFF4CC9F0)), "Aurora", GradientDir.TOP_BOTTOM),
        BorderStyle.GradientPattern(listOf(Color(0xFFFFB3C6), Color(0xFFCDB4DB), Color(0xFFA2D2FF), Color(0xFFBDE0FE), Color(0xFFFFAFCC)), "Cotton Candy", GradientDir.LEFT_RIGHT),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF0080), Color(0xFF8B00FF), Color(0xFF001AFF), Color(0xFF00BFFF), Color(0xFFFF0080)), "Retrowave", GradientDir.REVERSE_DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF4500), Color(0xFFFF8C00), Color(0xFFFFD700), Color(0xFFFFFFE0), Color(0xFFFF6347)), "Lava Core", GradientDir.RADIAL_CENTER),
        BorderStyle.GradientPattern(listOf(Color(0xFF00FF00), Color(0xFF00FFAA), Color(0xFF0088FF), Color(0xFFAA00FF), Color(0xFFFF0088)), "Tropic Fusion", GradientDir.DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF8C00), Color(0xFFFFB300), Color(0xFFFFD700), Color(0xFFFFEA00), Color(0xFFFF6500)), "Golden Hour", GradientDir.LEFT_RIGHT),
        BorderStyle.GradientPattern(listOf(Color(0xFFE0F7FA), Color(0xFF80DEEA), Color(0xFF00BCD4), Color(0xFF006064), Color(0xFF80CBC4)), "Ice Storm", GradientDir.TOP_BOTTOM),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF0000), Color(0xFFFF7700), Color(0xFFFFFF00), Color(0xFF00FF00), Color(0xFF0000FF), Color(0xFF8B00FF)), "Carnival", GradientDir.REVERSE_DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFFB76E79), Color(0xFFD4A017), Color(0xFFE8C4A0), Color(0xFFC9956C), Color(0xFFB76E79)), "Rose Gold", GradientDir.RADIAL_CORNER),
        BorderStyle.GradientPattern(listOf(Color(0xFF2E0047), Color(0xFF7B2D8B), Color(0xFFE040FB), Color(0xFFFF6E40), Color(0xFFFFD740)), "Deep Galaxy", GradientDir.RADIAL_CENTER),
        // 5 new dynamic entries
        BorderStyle.GradientPattern(listOf(Color(0xFF0FF0FC), Color(0xFF00B4D8), Color(0xFF9B5DE5), Color(0xFFF15BB5), Color(0xFFFEE440), Color(0xFF00F5D4)), "Prism", GradientDir.DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF1744), Color(0xFFFF6D00), Color(0xFFFFEA00), Color(0xFF76FF03), Color(0xFF00E5FF), Color(0xFFD500F9)), "Full Spectrum", GradientDir.LEFT_RIGHT),
        BorderStyle.GradientPattern(listOf(Color(0xFF212121), Color(0xFF37474F), Color(0xFF00E5FF), Color(0xFF1DE9B6), Color(0xFF212121)), "Obsidian Glow", GradientDir.RADIAL_CENTER),
        BorderStyle.GradientPattern(listOf(Color(0xFFAA00FF), Color(0xFFFF6EC7), Color(0xFFFFD700), Color(0xFFFF4081), Color(0xFF40C4FF), Color(0xFFAA00FF)), "Holographic", GradientDir.REVERSE_DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF6B6B), Color(0xFFFF8E53), Color(0xFFFF6B6B), Color(0xFFFF8E53), Color(0xFFFECE00), Color(0xFFFF6B6B)), "Phoenix", GradientDir.RADIAL_CORNER),
        // 5 additional dynamic gradients
        BorderStyle.GradientPattern(listOf(Color(0xFF0B0033), Color(0xFF3700B3), Color(0xFF6200EE), Color(0xFFBB86FC), Color(0xFFFF00FF)), "Starry Nebula", GradientDir.DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFF1A1A1A), Color(0xFF32CD32), Color(0xFF00CED1), Color(0xFF1A1A1A)), "Cyber Lime", GradientDir.LEFT_RIGHT),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF4E50), Color(0xFFFC913A), Color(0xFFF9D423), Color(0xFFEDE574)), "Sunset Silk", GradientDir.TOP_BOTTOM),
        BorderStyle.GradientPattern(listOf(Color(0xFF000428), Color(0xFF004e92), Color(0xFF0083B0), Color(0xFF00B4DB)), "Oceanic Drift", GradientDir.REVERSE_DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFF000000), Color(0xFF4B0000), Color(0xFFB22222), Color(0xFFFF4500), Color(0xFFFFD700)), "Solar Eclipse", GradientDir.RADIAL_CENTER),
        // 24 v1.1 luxury, pastel, botanical, metallic & conical sweep gradients (50 total)
        BorderStyle.GradientPattern(listOf(Color(0xFF062C1E), Color(0xFF0F6B4A), Color(0xFF2ECC71), Color(0xFFD4AF37), Color(0xFFF9E79F)), "Emerald Gold", GradientDir.DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFFFFF0F5), Color(0xFFFFC1CC), Color(0xFFFF8DA1), Color(0xFFE75480), Color(0xFFFFD1DC)), "Sakura Bloom", GradientDir.TOP_BOTTOM),
        BorderStyle.GradientPattern(listOf(Color(0xFF0A0A0F), Color(0xFF1C1C28), Color(0xFF8E6E2F), Color(0xFFD4AF37), Color(0xFFFFF1A8), Color(0xFF1C1C28)), "Midnight Gold", GradientDir.REVERSE_DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFFFFFBF0), Color(0xFFF7E7CE), Color(0xFFEAD2AC), Color(0xFFD4B895), Color(0xFFFFF8E7)), "Champagne Pearl", GradientDir.DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFF2C3E50), Color(0xFF7F8C8D), Color(0xFFECF0F1), Color(0xFFBDC3C7), Color(0xFF34495E), Color(0xFFECF0F1)), "Brushed Silver", GradientDir.LEFT_RIGHT),
        BorderStyle.GradientPattern(listOf(Color(0xFF3E1F0D), Color(0xFFB87333), Color(0xFFE59866), Color(0xFF48C9B0), Color(0xFF1ABC9C)), "Copper Patina", GradientDir.DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFFF4F9E9), Color(0xFFC8E6C9), Color(0xFF81C784), Color(0xFF4CAF50), Color(0xFFE8F5E9)), "Matcha Latte", GradientDir.TOP_BOTTOM),
        BorderStyle.GradientPattern(listOf(Color(0xFFF3E5F5), Color(0xFFE1BEE7), Color(0xFFCE93D8), Color(0xFF9575CD), Color(0xFFD1C4E9)), "Lavender Mist", GradientDir.DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFFFFF3E0), Color(0xFFFFCCBC), Color(0xFFFF8A65), Color(0xFFFF7043), Color(0xFFFFAB91)), "Peach Sorbet", GradientDir.LEFT_RIGHT),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF5252), Color(0xFFD50000), Color(0xFF8E0000), Color(0xFF3B0000), Color(0xFF1A0000)), "Crimson Velvet", GradientDir.RADIAL_CENTER),
        BorderStyle.GradientPattern(listOf(Color(0xFF03045E), Color(0xFF023E8A), Color(0xFF0077B6), Color(0xFF00B4D8), Color(0xFF90E0EF)), "Royal Sapphire", GradientDir.REVERSE_DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFF4A1208), Color(0xFF9B2226), Color(0xFFCA6702), Color(0xFFEE9B00), Color(0xFFE9D8A6)), "Autumn Maple", GradientDir.DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFFF4E1D2), Color(0xFFE07A5F), Color(0xFFC85A32), Color(0xFF81B29A), Color(0xFFF2CC8F)), "Desert Terracotta", GradientDir.TOP_BOTTOM),
        BorderStyle.GradientPattern(listOf(Color(0xFF081C15), Color(0xFF1B4332), Color(0xFF2D6A4F), Color(0xFF52B788), Color(0xFF95D5B2)), "Forest Canopy", GradientDir.TOP_BOTTOM),
        BorderStyle.GradientPattern(listOf(Color(0xFFEDF2F4), Color(0xFFCFD8DC), Color(0xFF90A4AE), Color(0xFF546E7A), Color(0xFF263238)), "Nordic Frost", GradientDir.DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFF1B0F0A), Color(0xFF3E2723), Color(0xFF6D4C41), Color(0xFFA1887F), Color(0xFFD7CCC8)), "Espresso Roast", GradientDir.REVERSE_DIAGONAL),
        BorderStyle.GradientPattern(listOf(Color(0xFFF8E8FF), Color(0xFFD05CE3), Color(0xFF8E24AA), Color(0xFF4A148C), Color(0xFF1A0033)), "Amethyst Crystal", GradientDir.RADIAL_CORNER),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF1E56), Color(0xFFFF6B81), Color(0xFFFFF59D), Color(0xFF2ED573), Color(0xFF00A86B)), "Watermelon Pop", GradientDir.LEFT_RIGHT),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF71CE), Color(0xFF01CDFE), Color(0xFF05FFA1), Color(0xFFB967FF), Color(0xFFFFFB96)), "Vaporwave Mall", GradientDir.TOP_BOTTOM),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF8A65), Color(0xFFE53935), Color(0xFF880E4F), Color(0xFF311B92), Color(0xFF070510)), "Blood Moon", GradientDir.RADIAL_CENTER),
        BorderStyle.GradientPattern(listOf(Color(0xFF80FFDB), Color(0xFF00F5D4), Color(0xFF00BBF9), Color(0xFF0A1128), Color(0xFF000814)), "Bioluminescence", GradientDir.RADIAL_CENTER),
        BorderStyle.GradientPattern(listOf(Color(0xFFFF1744), Color(0xFFFF9100), Color(0xFFFFEA00), Color(0xFF00E676), Color(0xFF00E5FF), Color(0xFF2979FF), Color(0xFFD500F9), Color(0xFFFF1744)), "Color Wheel", GradientDir.SWEEP),
        BorderStyle.GradientPattern(listOf(Color(0xFFFFC8DD), Color(0xFFBDE0FE), Color(0xFFCFFAFE), Color(0xFFD8F3DC), Color(0xFFFEF9C3), Color(0xFFE9D5FF), Color(0xFFFFC8DD)), "Iridescent Pearl", GradientDir.SWEEP),
        BorderStyle.GradientPattern(listOf(Color(0xFF000000), Color(0xFF3A3A3A), Color(0xFFFFFFFF), Color(0xFF555555), Color(0xFF0A0A0A)), "Noir Monochrome", GradientDir.DIAGONAL)
)

// ─── Root composable ─────────────────────────────────────────────────────────
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PicCollageApp() {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()

    var settings by remember { mutableStateOf(SettingsStore.load(context)) }
    var showSettings by remember { mutableStateOf(false) }
    val customGrid = remember { SettingsStore.loadCustomGrid(context) }

    // Persist the custom grid (debounced, since dragging lines fires many updates).
    LaunchedEffect(customGrid) {
        snapshotFlow { listOf(customGrid.cols, customGrid.rows, customGrid.colStops.toList(), customGrid.rowStops.toList()) }
            .collectLatest {
                delay(400)
                SettingsStore.saveCustomGrid(context, customGrid)
            }
    }

    var selectedType by remember { mutableStateOf(CollageType.GRID_2X2) }
    var autoLayoutCells by remember { mutableStateOf<List<CellRect>?>(null) }
    val photos = remember { mutableStateListOf<PhotoState?>() }
    var isSaving by remember { mutableStateOf(false) }
    var outerBorder by remember { mutableStateOf(8f) }
    var hSpacing by remember { mutableStateOf(8f) }
    var vSpacing by remember { mutableStateOf(8f) }
    var linkSpacing by remember { mutableStateOf(true) }
    var borderStyle by remember { mutableStateOf<BorderStyle>(BorderStyle.SolidColor(Color.White)) }
    var previewWidthDp by remember { mutableStateOf(320f) }

    // Session-only decorations (not persisted for privacy).
    var titleDecoration by remember { mutableStateOf(TitleDecoration()) }
    var showTitleDialog by remember { mutableStateOf(false) }
    var showStickerBar by remember { mutableStateOf(false) }
    val stickers = remember { mutableStateListOf<StickerItem>() }
    var nextStickerId by remember { mutableLongStateOf(1L) }
    var selectedStickerId by remember { mutableStateOf<Long?>(null) }
    var isEditingStickers by remember { mutableStateOf(false) }
    var isDraggingSticker by remember { mutableStateOf(false) }
    val decorations = CollageDecorations(titleDecoration, stickers.toList())

    val spacing = BorderSpacing(outerBorder, hSpacing, vSpacing)
    val cells = autoLayoutCells ?: cellsFor(selectedType, customGrid)
    val requiredCount = cells.size
    val previewBitmaps = List(requiredCount) { photos.getOrNull(it) }
    val photoAspects = previewBitmaps.map { state ->
        state?.bitmap?.let { bmp ->
            if (bmp.height > 0) bmp.width.toFloat() / bmp.height else null
        }
    }
    val autoRatio = computeAutoCanvasRatio(
        cells = cells,
        photoAspects = photoAspects,
        spacing = spacing,
        referenceWidth = previewWidthDp,
        hasTitle = titleDecoration.isActive,
        titleStripFraction = titleDecoration.effectiveStripFraction
    )

    fun updateSettings(next: AppSettings) {
        val modeChanged = next.scaleMode != settings.scaleMode
        settings = next
        SettingsStore.save(context, next)
        if (modeChanged) {
            photos.forEach { p ->
                if (p != null) {
                    p.scaleModeOverride = null
                    p.panX = 0f
                    p.panY = 0f
                    p.zoom = 1f
                }
            }
        }
    }

    var activeIndexToFill by remember { mutableStateOf(-1) }
    var isLoadingPhotos by remember { mutableStateOf(false) }
    var folderImageUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    fun populateFromFolder(pool: List<Uri>, slotCount: Int) {
        if (pool.isEmpty() || slotCount <= 0) {
            Toast.makeText(context, "No images found in selected folder", Toast.LENGTH_SHORT).show()
            return
        }
        val selected = pickRandomImages(pool, slotCount)
        val maxDim = recommendedMaxDim(selected.size)
        scope.launch {
            isLoadingPhotos = true
            try {
                val decoded = withContext(Dispatchers.IO) {
                    selected.map { uri ->
                        runCatching { decodeSampledBitmap(context, uri, maxDim) }.getOrNull()
                    }
                }
                val loadedCount = decoded.count { it != null }
                if (loadedCount == 0) {
                    Toast.makeText(context, "Couldn't load images from folder", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                photos.clear()
                decoded.forEach { bmp -> photos.add(bmp?.let { PhotoState(it) }) }
                val msg = if (pool.size < slotCount) {
                    "Filled $loadedCount/$slotCount slots (${pool.size} unique in folder)"
                } else {
                    "Filled $loadedCount photos from folder"
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } finally {
                isLoadingPhotos = false
            }
        }
    }

    // Single-photo picker launcher
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val target = activeIndexToFill
        if (uri != null && target >= 0) {
            scope.launch(Dispatchers.IO) {
                try {
                    val bmp = decodeSampledBitmap(context, uri) ?: return@launch
                    withContext(Dispatchers.Main) {
                        while (photos.size <= target) photos.add(null)
                        photos[target] = PhotoState(bmp)
                    }
                } catch (_: Exception) {}
            }
        }
    }

    // Multi-photo picker launcher (#10): auto-selects a layout matching the picked count
    val multiPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val totalPicked = uris.size
        val toLoad = uris.take(CustomGridState.MAX_CELLS)
        val maxDim = recommendedMaxDim(toLoad.size)
        scope.launch {
            isLoadingPhotos = true
            try {
                val decoded = withContext(Dispatchers.IO) {
                    toLoad.mapNotNull { uri ->
                        runCatching { decodeSampledBitmap(context, uri, maxDim) }.getOrNull()
                    }
                }
                if (decoded.isEmpty()) {
                    Toast.makeText(context, "Couldn't load selected photos", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val suggested = suggestLayoutForCount(decoded.size)
                selectedType = suggested.type
                autoLayoutCells = suggested.autoCells
                photos.clear()
                decoded.forEach { photos.add(PhotoState(it)) }
                val layoutLabel = suggested.label
                val msg = if (totalPicked > CustomGridState.MAX_CELLS) {
                    "Loaded first ${decoded.size} of $totalPicked photos ($layoutLabel)"
                } else {
                    "Loaded ${decoded.size} ${if (decoded.size == 1) "photo" else "photos"} ($layoutLabel)"
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } finally {
                isLoadingPhotos = false
            }
        }
    }

    // Folder picker launcher (#9): selects a folder and randomly populates all slots
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        scope.launch {
            isLoadingPhotos = true
            try {
                val found = withContext(Dispatchers.IO) { listImageUrisInTree(context, treeUri) }
                folderImageUris = found
                if (found.isEmpty()) {
                    Toast.makeText(context, "No images found in selected folder", Toast.LENGTH_SHORT).show()
                } else {
                    populateFromFolder(found, requiredCount)
                }
            } finally {
                if (folderImageUris.isEmpty()) isLoadingPhotos = false
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            settings = settings,
            autoRatio = autoRatio,
            onChange = { updateSettings(it) },
            onDismiss = { showSettings = false }
        )
    }

    if (showTitleDialog) {
        TitleEditorDialog(
            initialTitle = titleDecoration,
            borderStyle = borderStyle,
            onApply = {
                if (!it.isActive) {
                    stickers.forEachIndexed { idx, s ->
                        if (s.y < 0.03f) stickers[idx] = s.copy(y = 0.03f)
                    }
                }
                titleDecoration = it
                showTitleDialog = false
            },
            onDismiss = { showTitleDialog = false }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Dark900)
            .systemBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState(), enabled = !isDraggingSticker)) {
            // ── Header ───────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppGradient),
                    contentAlignment = Alignment.Center
                ) {
                    Text("✦", color = White, fontSize = 16.sp)
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "PicCollage",
                    color = White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { showSettings = true },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = SettingsIcon,
                        contentDescription = "Settings",
                        tint = SettingsAccent,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            // ── Layout picker ────────────────────────────────────────────────
            Text(
                "Choose a Layout",
                color = Subtle,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 20.dp, bottom = 10.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(CollageType.entries) { type ->
                    val chipCells = if (type == CollageType.CUSTOM && autoLayoutCells != null) {
                        autoLayoutCells!!
                    } else {
                        cellsFor(type, customGrid)
                    }
                    LayoutChip(
                        type = type,
                        cells = chipCells,
                        isSelected = type == selectedType,
                        onClick = {
                            autoLayoutCells = null
                            selectedType = type
                        }
                    )
                }
            }

            // ── Custom grid controls ─────────────────────────────────────────
            if (selectedType == CollageType.CUSTOM && autoLayoutCells == null) {
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Dark700)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Stepper(
                            label = "Columns",
                            value = customGrid.cols,
                            onMinus = { customGrid.changeCols(customGrid.cols - 1) },
                            onPlus = { customGrid.changeCols(customGrid.cols + 1) },
                            minusEnabled = customGrid.cols > 1,
                            plusEnabled = customGrid.cols < CustomGridState.MAX_LINES
                        )
                        Stepper(
                            label = "Rows",
                            value = customGrid.rows,
                            onMinus = { customGrid.changeRows(customGrid.rows - 1) },
                            onPlus = { customGrid.changeRows(customGrid.rows + 1) },
                            minusEnabled = customGrid.rows > 1,
                            plusEnabled = customGrid.rows < CustomGridState.MAX_LINES
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Drag the pink handles on the preview to move the lines.",
                            color = Subtle,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f)
                        )
                        val isSingleAxis = (customGrid.cols == 1 && customGrid.rows > 1) || (customGrid.rows == 1 && customGrid.cols > 1)
                        if (isSingleAxis && photoAspects.any { it != null }) {
                            TextButton(
                                onClick = {
                                    customGrid.fitStopsToPhotos(photoAspects)
                                    updateSettings(settings.copy(aspect = AspectRatioOption.AUTO))
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("Match photos", color = SettingsAccent, fontSize = 12.sp)
                            }
                        }
                        TextButton(
                            onClick = { customGrid.resetLines() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("Even out", color = Pink500, fontSize = 12.sp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // ── Quick photo source actions (#9 & #10) ────────────────────────
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Dark700)
                        .border(1.dp, Subtle.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
                        .clickable(enabled = !isLoadingPhotos) {
                            multiPhotoPickerLauncher.launch("image/*")
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        settings.e("🖼️", "Pick Photos"),
                        color = if (isLoadingPhotos) Subtle else White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Dark700)
                        .border(1.dp, Subtle.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
                        .clickable(enabled = !isLoadingPhotos) {
                            folderPickerLauncher.launch(null)
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        settings.e("📁", if (folderImageUris.isEmpty()) "From Folder" else "Folder (${folderImageUris.size})"),
                        color = if (isLoadingPhotos) Subtle else White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (folderImageUris.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (isLoadingPhotos) Dark700 else Pink500)
                            .clickable(enabled = !isLoadingPhotos) {
                                populateFromFolder(folderImageUris, requiredCount)
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            settings.e("🔀", "Shuffle"),
                            color = if (isLoadingPhotos) Subtle else White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                if (isLoadingPhotos) {
                    CircularProgressIndicator(
                        color = Pink500,
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .size(20.dp)
                            .align(Alignment.CenterVertically)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // ── Preview canvas ───────────────────────────────────────────────
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                val ratio = settings.effectiveRatio(autoRatio)
                val maxPreviewHeight = 520.dp
                val previewWidth = if (maxWidth / ratio > maxPreviewHeight) maxPreviewHeight * ratio else maxWidth
                SideEffect { previewWidthDp = previewWidth.value }
                Box(
                    modifier = Modifier
                        .width(previewWidth)
                        .aspectRatio(ratio)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Dark800)
                ) {
                    CollagePreview(
                        cells = cells,
                        photos = previewBitmaps,
                        defaultScaleMode = settings.scaleMode,
                        spacing = spacing,
                        cornerRadius = settings.cornerRadius,
                        borderStyle = borderStyle,
                        decorations = decorations,
                        isEditingStickers = isEditingStickers,
                        selectedStickerId = selectedStickerId,
                        onEditTitle = { showTitleDialog = true },
                        onSelectSticker = { selectedStickerId = it },
                        onUpdateSticker = { id, transform ->
                            val idx = stickers.indexOfFirst { it.id == id }
                            if (idx >= 0) stickers[idx] = transform(stickers[idx])
                        },
                        onBringStickerToFront = { id ->
                            val idx = stickers.indexOfFirst { it.id == id }
                            if (idx in 0 until stickers.lastIndex) {
                                val item = stickers.removeAt(idx)
                                stickers.add(item)
                            }
                        },
                        onDeleteSticker = { id ->
                            stickers.removeAll { it.id == id }
                            if (selectedStickerId == id) selectedStickerId = null
                            if (stickers.isEmpty()) isEditingStickers = false
                        },
                        onStickerGestureActive = { isDraggingSticker = it },
                        onDoneEditingStickers = {
                            isEditingStickers = false
                            isDraggingSticker = false
                            selectedStickerId = null
                            showStickerBar = false
                        },
                        customGrid = if (selectedType == CollageType.CUSTOM && autoLayoutCells == null) customGrid else null,
                        onAddPhoto = { index ->
                            activeIndexToFill = index
                            photoPickerLauncher.launch("image/*")
                        },
                        onRemovePhoto = { index ->
                            if (index < photos.size) {
                                photos[index] = null
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            val outSize = settings.outputSize(autoRatio = autoRatio)
            val isFitDefault = settings.scaleMode == PhotoScaleMode.FIT
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Dark700)
                        .clickable { showSettings = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        "${settings.ratioLabel} · ${outSize.width}×${outSize.height}",
                        color = Subtle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (isFitDefault) Pink500 else Dark700)
                        .clickable {
                            val nextMode = if (isFitDefault) PhotoScaleMode.FILL else PhotoScaleMode.FIT
                            updateSettings(settings.copy(scaleMode = nextMode))
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (isFitDefault) FitInsideIcon else ExpandFillIcon,
                        contentDescription = "Toggle Fit or Fill",
                        tint = if (isFitDefault) White else Subtle,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        if (isFitDefault) "Scale: Fit" else "Scale: Fill",
                        color = if (isFitDefault) White else Subtle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (settings.aspect != AspectRatioOption.AUTO && photoAspects.any { it != null }) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Dark700)
                            .clickable {
                                if (selectedType == CollageType.CUSTOM && autoLayoutCells == null) {
                                    customGrid.fitStopsToPhotos(photoAspects)
                                }
                                updateSettings(settings.copy(aspect = AspectRatioOption.AUTO))
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            "Auto Ratio",
                            color = SettingsAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (titleDecoration.isActive) Pink500 else Dark700)
                        .clickable { showTitleDialog = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        if (titleDecoration.isActive) "✎ Title" else "+ Title",
                        color = if (titleDecoration.isActive) White else Subtle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (showStickerBar || isEditingStickers) Pink500 else Dark700)
                        .clickable {
                            val next = !showStickerBar
                            showStickerBar = next
                            if (next && stickers.isNotEmpty()) {
                                isEditingStickers = true
                                if (selectedStickerId == null) selectedStickerId = stickers.lastOrNull()?.id
                            } else if (!next) {
                                isEditingStickers = false
                                isDraggingSticker = false
                                selectedStickerId = null
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        if (stickers.isEmpty()) "+ Sticker" else "Stickers (${stickers.size})",
                        color = if (showStickerBar || isEditingStickers) White else Subtle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            androidx.compose.animation.AnimatedVisibility(visible = showStickerBar) {
                Column {
                    Spacer(Modifier.height(8.dp))
                    InlineStickerBar(
                        stickers = stickers,
                        onAddSticker = { content ->
                            val offset = (stickers.size % 5 - 2) * 0.04f
                            val item = StickerItem(
                                id = nextStickerId++,
                                content = content,
                                x = (0.5f + offset).coerceIn(0.15f, 0.85f),
                                y = (0.5f + offset).coerceIn(0.15f, 0.85f)
                            )
                            stickers.add(item)
                            selectedStickerId = item.id
                            isEditingStickers = true
                        },
                        onClearStickers = {
                            stickers.clear()
                            selectedStickerId = null
                            isEditingStickers = false
                            isDraggingSticker = false
                        },
                        onClose = {
                            showStickerBar = false
                            isEditingStickers = false
                            isDraggingSticker = false
                            selectedStickerId = null
                        }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // ── Border & Spacing Controls ──────────────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
            ) {
                if (linkSpacing) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Border:", color = White, fontSize = 14.sp)
                        Spacer(Modifier.width(8.dp))
                        Slider(
                            value = outerBorder,
                            onValueChange = {
                                outerBorder = it
                                hSpacing = it
                                vSpacing = it
                            },
                            valueRange = 0f..40f,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(thumbColor = Pink500, activeTrackColor = Pink500)
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Dark700)
                                .clickable { linkSpacing = false }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text("Split", color = SettingsAccent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Border & Spacing", color = Subtle, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Pink500.copy(alpha = 0.2f))
                                .border(1.dp, Pink500, RoundedCornerShape(14.dp))
                                .clickable {
                                    hSpacing = outerBorder
                                    vSpacing = outerBorder
                                    linkSpacing = true
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Link All", color = Pink500, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    SpacingSliderRow("Outer", outerBorder) { outerBorder = it }
                    SpacingSliderRow("Horizontal", hSpacing) { hSpacing = it }
                    SpacingSliderRow("Vertical", vSpacing) { vSpacing = it }
                }
            }
            var showColorPicker by remember { mutableStateOf(false) }

            if (showColorPicker) {
                val initColor = (borderStyle as? BorderStyle.SolidColor)?.color ?: Color.White
                AlertDialog(
                    onDismissRequest = { showColorPicker = false },
                    title = { Text("Pick Border Color", color = White) },
                    text = {
                        Column {
                            Box(Modifier.fillMaxWidth().height(40.dp).background(initColor).clip(RoundedCornerShape(8.dp)))
                            Spacer(Modifier.height(16.dp))
                            ColorSpectrumPicker(
                                initialColor = initColor,
                                onColorChanged = { borderStyle = BorderStyle.SolidColor(it) }
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showColorPicker = false }) { Text("Done", color = Pink500) }
                    },
                    containerColor = Dark800
                )
            }

            Spacer(Modifier.height(12.dp))

            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val currentStyle = borderStyle
                val availableColors = listOf(Color.White, Color.Black, Pink500, Purple600, Color(0xFFF44336), Color(0xFF4CAF50), Color(0xFF2196F3))
                val isCustomSelected = currentStyle is BorderStyle.SolidColor && !availableColors.contains(currentStyle.color)
                item {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
                            .border(2.dp, if (isCustomSelected) White else Color.Transparent, CircleShape)
                            .clickable { showColorPicker = true }
                    )
                }
                items(availableColors) { c ->
                    val isSel = currentStyle is BorderStyle.SolidColor && currentStyle.color == c
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(2.dp, if (isSel) White else Color.Transparent, CircleShape)
                            .clickable { borderStyle = BorderStyle.SolidColor(c) }
                    )
                }
            }

            var showGradients by remember { mutableStateOf(false) }

            // ── Gradients ────────────────────────────────────────────────────
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Dark700)
                    .clickable { showGradients = !showGradients }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activeGradLabel = (borderStyle as? BorderStyle.GradientPattern)?.label
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Text(settings.e("✨", "Gradient Borders (${GradientPatterns.size})"), color = White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    if (activeGradLabel != null) {
                        Text("  ·  $activeGradLabel", color = Pink500, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text(if (showGradients) "▲" else "▼", color = Subtle, fontSize = 11.sp)
            }
            androidx.compose.animation.AnimatedVisibility(visible = showGradients) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(GradientPatterns) { p ->
                        val isSel = borderStyle == p
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(p.toBrush(radialCornerRadius = 110f))
                                .border(2.dp, if (isSel) White else Color(0x44FFFFFF), CircleShape)
                                .clickable { borderStyle = p }
                        )
                    }
                }
            }

            // ── Themed Borders ───────────────────────────────────────────────
            var showThemes by remember { mutableStateOf(false) }
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Dark700)
                    .clickable { showThemes = !showThemes }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activeTheme = (borderStyle as? BorderStyle.ThemedPattern)?.theme
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Text(settings.e("🎨", "Themed Borders (${PatternTheme.entries.size})"), color = White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    if (activeTheme != null) {
                        val tag = if (settings.showEmojis) "${activeTheme.emoji} ${activeTheme.label}" else activeTheme.label
                        Text("  ·  $tag", color = Pink500, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text(if (showThemes) "▲" else "▼", color = Subtle, fontSize = 11.sp)
            }
            androidx.compose.animation.AnimatedVisibility(visible = showThemes) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(PatternTheme.entries) { theme ->
                        val isSel = (borderStyle as? BorderStyle.ThemedPattern)?.theme == theme
                        Column(
                            modifier = Modifier
                                .width(76.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSel) Pink500.copy(alpha = 0.25f) else Dark800)
                                .border(2.dp, if (isSel) Pink500 else Color(0x33FFFFFF), RoundedCornerShape(12.dp))
                                .clickable {
                                    borderStyle = BorderStyle.ThemedPattern(theme)
                                    if (linkSpacing && outerBorder < 12f) {
                                        outerBorder = 16f
                                        hSpacing = 16f
                                        vSpacing = 16f
                                    } else if (!linkSpacing && outerBorder < 12f && hSpacing < 12f && vSpacing < 12f) {
                                        outerBorder = 16f
                                    }
                                }
                                .padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clipToBounds()
                            ) {
                                drawIntoCanvas { c ->
                                    drawThemedBackground(c.nativeCanvas, size.width, size.height, theme, patternScale = 2.6f)
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = if (settings.showEmojis) "${theme.emoji} ${theme.label}" else theme.label,
                                color = White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            } // Close scrollable Column

            // ── Action buttons ───────────────────────────────────────────────
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Save collage
                val filledCount = previewBitmaps.count { it != null }
                val canSave = canSaveCollage(filledCount, requiredCount, isSaving)
                val doSave: () -> Unit = {
                    val snapshotDecorations = CollageDecorations(titleDecoration, stickers.toList())
                    scope.launch {
                        isSaving = true
                        try {
                            val uri = renderAndSaveCollage(
                                context = context,
                                cells = cells,
                                photos = previewBitmaps.filterNotNull().map { it.toPhotoData(settings.scaleMode) },
                                outputSize = settings.outputSize(autoRatio = autoRatio),
                                spacing = spacing,
                                cornerRadius = settings.cornerRadius,
                                previewWidthDp = previewWidthDp,
                                borderStyle = borderStyle,
                                decorations = snapshotDecorations
                            )
                            withContext(Dispatchers.Main) {
                                if (uri != null) {
                                    Toast.makeText(context, settings.e("✅", "Saved to Pictures/PicCollage!"), Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, settings.e("❌", "Save failed"), Toast.LENGTH_SHORT).show()
                                }
                            }
                        } catch (e: Exception) {
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, settings.e("❌", "Save failed: ${e.message}"), Toast.LENGTH_SHORT).show()
                            }
                        } finally {
                            isSaving = false
                        }
                    }
                }
                val writePermLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) doSave()
                    else Toast.makeText(context, "Storage permission is needed to save collages", Toast.LENGTH_SHORT).show()
                }
                val saveShape = RoundedCornerShape(14.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .pointerInput(canSave, isSaving, filledCount, requiredCount) {
                            detectTapGestures {
                                if (!canSave && !isSaving) {
                                    Toast.makeText(
                                        context,
                                        saveBlockedMessage(filledCount, requiredCount),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                ) {
                    Button(
                        onClick = {
                            if (!canSave) return@Button
                            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                            ) {
                                writePermLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            } else {
                                doSave()
                            }
                        },
                        enabled = canSave,
                        modifier = Modifier.fillMaxSize(),
                        shape = saveShape,
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent
                        )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (canSave) {
                                        Modifier.background(AppGradient, saveShape)
                                    } else {
                                        Modifier
                                            .background(Dark700.copy(alpha = 0.6f), saveShape)
                                            .border(1.dp, Subtle.copy(alpha = 0.25f), saveShape)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(color = White, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            } else {
                                Text(
                                    text = settings.e("💾", saveButtonText(filledCount, requiredCount)),
                                    color = if (canSave) White else Subtle.copy(alpha = 0.7f),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─── Save state helpers ──────────────────────────────────────────────────────

internal fun canSaveCollage(filledCount: Int, requiredCount: Int, isSaving: Boolean): Boolean =
    requiredCount > 0 && filledCount >= requiredCount && !isSaving

internal fun saveButtonText(filledCount: Int, requiredCount: Int): String = when {
    requiredCount > 0 && filledCount >= requiredCount -> "Save Collage"
    filledCount <= 0 -> "Add photos to save"
    else -> "Save Collage ($filledCount/$requiredCount)"
}

internal fun saveBlockedMessage(filledCount: Int, requiredCount: Int): String = when {
    filledCount <= 0 -> "Add a photo first"
    else -> {
        val remaining = (requiredCount - filledCount).coerceAtLeast(1)
        "Add $remaining more ${if (remaining == 1) "photo" else "photos"} to save ($filledCount/$requiredCount)"
    }
}

// ─── Layout chip ─────────────────────────────────────────────────────────────
@Composable
fun LayoutChip(type: CollageType, cells: List<CellRect>, isSelected: Boolean, onClick: () -> Unit) {
    val bgColor by animateColorAsState(
        if (isSelected) Pink500 else Dark700,
        animationSpec = tween(200), label = "chip_bg"
    )
    val scale by animateFloatAsState(
        if (isSelected) 1.06f else 1f,
        animationSpec = tween(200), label = "chip_scale"
    )
    Column(
        modifier = Modifier
            .scale(scale)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LayoutThumbnail(cells = cells, isSelected = isSelected)
        Spacer(Modifier.height(6.dp))
        Text(
            type.displayName,
            color = White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ─── Mini thumbnail showing the grid shape ───────────────────────────────────
@Composable
fun LayoutThumbnail(cells: List<CellRect>, isSelected: Boolean) {
    val cellColor = if (isSelected) Color.White.copy(alpha = 0.35f) else Color(0xFF3A3A55)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (isSelected) Color.White.copy(alpha = 0.15f) else Dark900)
    ) {
        Canvas(Modifier.fillMaxSize().padding(1.dp)) {
            val gap = 2.dp.toPx()
            val corner = CornerRadius(3.dp.toPx())
            cells.forEach { c ->
                val r = c.toPx(size.width, size.height, gap)
                drawRoundRect(cellColor, topLeft = Offset(r.left, r.top), size = Size(r.width, r.height), cornerRadius = corner)
            }
        }
    }
}

@Composable
private fun SpacingSliderRow(label: String, value: Float, onValueChange: (Float) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = White, fontSize = 12.sp, modifier = Modifier.width(70.dp))
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..40f,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = Pink500, activeTrackColor = Pink500)
        )
        Text(
            "${value.roundToInt()}",
            color = Subtle,
            fontSize = 12.sp,
            modifier = Modifier.width(26.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End
        )
    }
}

// ─── Live collage preview (same aspect as saved output) ──────────────────────
@Composable
fun CollagePreview(
    cells: List<CellRect>,
    photos: List<PhotoState?>,
    defaultScaleMode: PhotoScaleMode,
    spacing: BorderSpacing,
    cornerRadius: Float,
    borderStyle: BorderStyle,
    decorations: CollageDecorations,
    isEditingStickers: Boolean,
    selectedStickerId: Long?,
    onEditTitle: () -> Unit,
    onSelectSticker: (Long?) -> Unit,
    onUpdateSticker: (Long, (StickerItem) -> StickerItem) -> Unit,
    onBringStickerToFront: (Long) -> Unit,
    onDeleteSticker: (Long) -> Unit,
    onStickerGestureActive: (Boolean) -> Unit,
    onDoneEditingStickers: () -> Unit,
    customGrid: CustomGridState?,
    onAddPhoto: (Int) -> Unit,
    onRemovePhoto: (Int) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val spacingPx = with(density) {
            BorderSpacing(spacing.outer.dp.toPx(), spacing.horizontal.dp.toPx(), spacing.vertical.dp.toPx())
        }
        val regions = computeCanvasRegions(
            width = wPx,
            height = hPx,
            hasTitle = decorations.hasTitle,
            outerBorder = spacingPx.outer,
            stripFraction = decorations.title.effectiveStripFraction
        )

        when (val style = borderStyle) {
            is BorderStyle.SolidColor -> Spacer(Modifier.fillMaxSize().background(style.color))
            is BorderStyle.GradientPattern -> Spacer(Modifier.fillMaxSize().background(style.toBrush(radialCornerRadius = maxOf(wPx, hPx))))
            is BorderStyle.ThemedPattern -> Canvas(Modifier.fillMaxSize().clipToBounds()) {
                drawIntoCanvas { c ->
                    drawThemedBackground(c.nativeCanvas, size.width, size.height, style.theme)
                }
            }
        }

        cells.forEachIndexed { i, cell ->
            val r = cell.toPxIn(regions.photoRect, spacingPx)
            key(i) {
                PhotoCellBox(
                    state = photos.getOrNull(i),
                    index = i,
                    defaultScaleMode = defaultScaleMode,
                    cornerRadius = cornerRadius,
                    onAddPhoto = onAddPhoto,
                    onRemovePhoto = onRemovePhoto,
                    modifier = Modifier
                        .offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                        .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                )
            }
        }

        // Title & banner above the photo grid (tap to edit)
        if (regions.titleRect != null) {
            Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas { c ->
                    drawTitleBanner(c.nativeCanvas, regions.titleRect, decorations.title)
                }
            }
            Box(
                modifier = Modifier
                    .offset { IntOffset(regions.titleRect.left.roundToInt(), regions.titleRect.top.roundToInt()) }
                    .size(
                        with(density) { regions.titleRect.width.toDp() },
                        with(density) { regions.titleRect.height.toDp() }
                    )
                    .semantics { contentDescription = "Title banner: ${decorations.title.text}" }
                    .clickable(onClick = onEditTitle)
            )
        }

        // Stickers & emoji drawn above photos (identical order & coordinates to export)
        if (decorations.stickers.isNotEmpty()) {
            Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas { c ->
                    drawStickers(c.nativeCanvas, regions.photoRect, decorations.stickers)
                }
            }
        }

        // Draggable line handles for the custom grid (hidden while editing stickers)
        if (customGrid != null && !isEditingStickers) {
            val pr = regions.photoRect
            val pW = pr.width.coerceAtLeast(1f)
            val pH = pr.height.coerceAtLeast(1f)
            val handleTouch = 28.dp
            val handleTouchPx = with(density) { handleTouch.toPx() }
            customGrid.colStops.forEachIndexed { i, stop ->
                Box(
                    modifier = Modifier
                        .offset { IntOffset((pr.left + stop * pW - handleTouchPx / 2f).roundToInt(), pr.top.roundToInt()) }
                        .width(handleTouch)
                        .height(with(density) { pH.toDp() })
                        .pointerInput(customGrid, i, pW) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                customGrid.moveColStop(i, drag.x / pW)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) { GridHandle(vertical = true) }
            }
            customGrid.rowStops.forEachIndexed { i, stop ->
                Box(
                    modifier = Modifier
                        .offset { IntOffset(pr.left.roundToInt(), (pr.top + stop * pH - handleTouchPx / 2f).roundToInt()) }
                        .width(with(density) { pW.toDp() })
                        .height(handleTouch)
                        .pointerInput(customGrid, i, pH) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                customGrid.moveRowStop(i, drag.y / pH)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) { GridHandle(vertical = false) }
            }
        }

        if (isEditingStickers && decorations.stickers.isNotEmpty()) {
            StickerCanvasOverlay(
                photoRect = regions.photoRect,
                canvasWidth = wPx,
                canvasHeight = hPx,
                stickers = decorations.stickers,
                selectedId = selectedStickerId,
                onSelect = onSelectSticker,
                onUpdateSticker = onUpdateSticker,
                onBringToFront = onBringStickerToFront,
                onDelete = onDeleteSticker,
                onGestureActiveChange = onStickerGestureActive,
                onDone = onDoneEditingStickers
            )
        }
    }
}

@Composable
private fun GridHandle(vertical: Boolean) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier
            .size(if (vertical) 8.dp else 36.dp, if (vertical) 36.dp else 8.dp)
            .clip(shape)
            .background(Pink500)
            .border(1.5.dp, White, shape)
    )
}

@Composable
fun PhotoCellBox(
    state: PhotoState?,
    index: Int,
    defaultScaleMode: PhotoScaleMode,
    cornerRadius: Float,
    onAddPhoto: (Int) -> Unit,
    onRemovePhoto: (Int) -> Unit,
    modifier: Modifier
) {
    val shape = RoundedCornerShape(cornerRadius.dp)
    if (state != null) {
        val mode = state.effectiveMode(defaultScaleMode)
        val isFit = mode == PhotoScaleMode.FIT
        Box(modifier = modifier) {
            PhotoCell(
                state = state,
                scaleMode = mode,
                cornerRadius = cornerRadius,
                modifier = Modifier.fillMaxSize()
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (isFit) Pink500.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.6f))
                        .clickable {
                            state.scaleModeOverride = if (isFit) PhotoScaleMode.FILL else PhotoScaleMode.FIT
                            state.panX = 0f
                            state.panY = 0f
                            state.zoom = 1f
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isFit) FitInsideIcon else ExpandFillIcon,
                        contentDescription = if (isFit) "Switch to Fill" else "Switch to Fit",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable {
                            val matrix = android.graphics.Matrix().apply { postRotate(90f) }
                            state.bitmap = Bitmap.createBitmap(state.bitmap, 0, 0, state.bitmap.width, state.bitmap.height, matrix, true)
                            state.panX = 0f
                            state.panY = 0f
                            state.zoom = 1f
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("↻", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.offset(y = (-1).dp))
                }
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable { onRemovePhoto(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text("✕", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    } else {
        Box(
            modifier = modifier
                .clip(shape)
                .background(Dark700)
                .clickable { onAddPhoto(index) },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(Surface),
                contentAlignment = Alignment.Center
            ) {
                Text("＋", color = Pink500, fontSize = 22.sp)
            }
        }
    }
}

// ─── Color Spectrum Picker ───────────────────────────────────────────────────
@Composable
fun ColorSpectrumPicker(
    initialColor: Color,
    onColorChanged: (Color) -> Unit
) {
    var hsv by remember { 
        val hsvArr = FloatArray(3)
        android.graphics.Color.colorToHSV(initialColor.toArgb(), hsvArr)
        mutableStateOf(hsvArr) 
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(8.dp))
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.isNotEmpty()) {
                                val pos = event.changes.first().position
                                val sat = (pos.x / size.width).coerceIn(0f, 1f)
                                val value = 1f - (pos.y / size.height).coerceIn(0f, 1f)
                                hsv = floatArrayOf(hsv[0], sat, value)
                                onColorChanged(Color(android.graphics.Color.HSVToColor(hsv)))
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val hueColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)))
                drawRect(brush = Brush.horizontalGradient(colors = listOf(Color.White, hueColor)))
                drawRect(brush = Brush.verticalGradient(colors = listOf(Color.Transparent, Color.Black)))

                val thumbX = hsv[1] * size.width
                val thumbY = (1f - hsv[2]) * size.height
                drawCircle(
                    color = Color.White,
                    radius = 8.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(thumbX, thumbY),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .clip(RoundedCornerShape(15.dp))
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.isNotEmpty()) {
                                val pos = event.changes.first().position
                                val hue = (pos.x / size.width).coerceIn(0f, 1f) * 360f
                                hsv = floatArrayOf(hue, hsv[1], hsv[2])
                                onColorChanged(Color(android.graphics.Color.HSVToColor(hsv)))
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Red, Color.Yellow, Color.Green, Color.Cyan,
                            Color.Blue, Color.Magenta, Color.Red
                        )
                    )
                )
                val thumbX = (hsv[0] / 360f) * size.width
                drawCircle(
                    color = Color.White,
                    radius = 12.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(thumbX, size.height / 2f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                )
            }
        }
    }
}

@Composable
fun PhotoCell(
    state: PhotoState,
    scaleMode: PhotoScaleMode,
    cornerRadius: Float,
    modifier: Modifier
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val bmp = state.bitmap
    val shader = remember(bmp) {
        android.graphics.BitmapShader(bmp, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
    }
    val matrix = remember { android.graphics.Matrix() }
    val paint = remember(shader) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
            this.shader = shader
        }
    }
    val currentScaleMode by rememberUpdatedState(scaleMode)
    Canvas(
        modifier = modifier
            .clipToBounds()
            .pointerInput(state) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val cw = canvasSize.width.toFloat()
                    val ch = canvasSize.height.toFloat()
                    if (cw > 0f && ch > 0f) {
                        val b = state.bitmap
                        val newZoom = (state.zoom * zoom).coerceIn(1f, 5f)
                        state.zoom = newZoom
                        val p = computePhotoPlacement(
                            bmpW = b.width.toFloat(),
                            bmpH = b.height.toFloat(),
                            cellLeft = 0f,
                            cellTop = 0f,
                            cellWidth = cw,
                            cellHeight = ch,
                            mode = currentScaleMode,
                            zoom = newZoom,
                            panX = state.panX + pan.x / cw,
                            panY = state.panY + pan.y / ch
                        )
                        state.panX = (state.panX + pan.x / cw).coerceIn(-p.maxPanX, p.maxPanX)
                        state.panY = (state.panY + pan.y / ch).coerceIn(-p.maxPanY, p.maxPanY)
                    }
                }
            }
    ) {
        val dstWidth = size.width
        val dstHeight = size.height
        if (dstWidth <= 0f || dstHeight <= 0f) return@Canvas
        canvasSize = IntSize(dstWidth.toInt(), dstHeight.toInt())
        val bmpWidth = bmp.width.toFloat()
        val bmpHeight = bmp.height.toFloat()
        if (bmpWidth <= 0f || bmpHeight <= 0f) return@Canvas

        val placement = computePhotoPlacement(
            bmpW = bmpWidth,
            bmpH = bmpHeight,
            cellLeft = 0f,
            cellTop = 0f,
            cellWidth = dstWidth,
            cellHeight = dstHeight,
            mode = scaleMode,
            zoom = state.zoom,
            panX = state.panX,
            panY = state.panY
        )
        val src = android.graphics.RectF(placement.srcLeft, placement.srcTop, placement.srcRight, placement.srcBottom)
        val dst = android.graphics.RectF(placement.dstLeft, placement.dstTop, placement.dstRight, placement.dstBottom)
        matrix.setRectToRect(src, dst, android.graphics.Matrix.ScaleToFit.FILL)
        shader.setLocalMatrix(matrix)
        val rPx = cornerRadius.dp.toPx()
        drawIntoCanvas { c ->
            if (rPx > 0f) c.nativeCanvas.drawRoundRect(dst, rPx, rPx, paint)
            else c.nativeCanvas.drawRect(dst, paint)
        }
    }
}
