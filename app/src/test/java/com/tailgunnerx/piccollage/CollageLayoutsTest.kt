package com.tailgunnerx.piccollage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CollageLayoutsTest {

    @Test
    fun blankTitleUsesFullCanvas() {
        val regions = computeCanvasRegions(1080f, 1080f, hasTitle = false, outerBorder = 24f)
        assertNull(regions.titleRect)
        assertEquals(0f, regions.photoRect.left, 0.01f)
        assertEquals(0f, regions.photoRect.top, 0.01f)
        assertEquals(1080f, regions.photoRect.width, 0.01f)
        assertEquals(1080f, regions.photoRect.height, 0.01f)
    }

    @Test
    fun activeTitleReservesTopStripAndLeavesRoomForGrid() {
        val regions = computeCanvasRegions(1080f, 1080f, hasTitle = true, outerBorder = 24f)
        val title = regions.titleRect!!
        assertEquals(24f, title.left, 0.01f)
        assertEquals(24f, title.top, 0.01f)
        assertEquals(1056f, title.right, 0.01f)
        assertTrue(regions.photoRect.top >= title.bottom)
        assertTrue(regions.photoRect.height >= 1080f * 0.65f)
    }

    @Test
    fun cellsInsidePhotoRectRespectTitleOffset() {
        val regions = computeCanvasRegions(1000f, 1000f, hasTitle = true, outerBorder = 20f)
        val spacing = BorderSpacing(20f, 10f, 10f)
        val cells = gridCells(2, 2)
        val topLeft = cells[0].toPxIn(regions.photoRect, spacing)
        assertEquals(20f, topLeft.left, 0.01f)
        assertEquals(regions.photoRect.top + 20f, topLeft.top, 0.01f)
    }

    @Test
    fun autoRatioRespectsClampsAndIncludesTitleSpace() {
        val stackedCells = gridCells(1, 2)
        val photoAspects = listOf(4f / 3f, 4f / 3f)
        val withoutTitle = computeAutoCanvasRatio(stackedCells, photoAspects, hasTitle = false)
        val withTitle = computeAutoCanvasRatio(stackedCells, photoAspects, hasTitle = true)
        assertEquals(2f / 3f, withoutTitle, 0.01f)
        assertTrue("Expected title strip to make auto canvas slightly taller", withTitle < withoutTitle)
        assertTrue(withTitle in 0.25f..4f)

        val extremeWide = computeAutoCanvasRatio(gridCells(4, 1), listOf(3f, 3f, 3f, 3f), hasTitle = false)
        assertTrue(extremeWide in 0.25f..4f)
        assertEquals(4f, extremeWide, 0.01f)
    }

    @Test
    fun customGridMovesStayWithinBounds() {
        val custom = CustomGridState(initialCols = 3, initialRows = 3)
        custom.moveColStop(0, -10f)
        assertTrue(custom.colStops[0] >= CustomGridState.MIN_CELL)
        custom.moveRowStop(1, 10f)
        assertTrue(custom.rowStops[1] <= 1f - CustomGridState.MIN_CELL)
    }

    @Test
    fun fitModeNeverCropsSourceAndCentersInsideCell() {
        val p = computePhotoPlacement(
            bmpW = 2000f,
            bmpH = 1000f,
            cellLeft = 100f,
            cellTop = 50f,
            cellWidth = 400f,
            cellHeight = 400f,
            mode = PhotoScaleMode.FIT,
            zoom = 1f,
            panX = 0f,
            panY = 0f
        )
        assertEquals(2000f, p.srcWidth, 0.01f)
        assertEquals(1000f, p.srcHeight, 0.01f)
        assertEquals(400f, p.dstWidth, 0.01f)
        assertEquals(200f, p.dstHeight, 0.01f)
        assertEquals(150f, p.dstTop, 0.01f)
    }

    @Test
    fun bannerWidthClampNeverThrowsOnCompactOrTinySizes() {
        // Exact thumbnail dimensions that previously triggered min > max on PLAQUE
        val w = clampBannerWidth(desired = 180f, minDesired = 178.5f, maxAllowed = 171.36f)
        assertEquals(171.36f, w, 0.01f)
        assertEquals(1f, clampBannerWidth(100f, 50f, 0f), 0.01f)
        assertEquals(1f, clampBannerWidth(100f, 50f, -10f), 0.01f)
        assertEquals(50f, clampBannerWidth(10f, 50f, 200f), 0.01f)
    }

    @Test
    fun computeCanvasRegionsHandlesTinyCanvasSafely() {
        listOf(1f, 10f, 40f, 92f).forEach { h ->
            val regions = computeCanvasRegions(width = 180f, height = h, hasTitle = true, outerBorder = 12f)
            assertTrue(regions.titleRect != null)
            assertTrue(regions.photoRect.height >= 1f)
        }
    }

    @Test
    fun bannerStylesExcludeCloudAndContain3dDesigns() {
        val labels = BannerStyle.entries.map { it.label }
        assertTrue(labels.none { it.contains("Cloud", ignoreCase = true) })
        assertEquals(8, BannerStyle.entries.size)
        assertTrue(labels.all { it.startsWith("3D ") })
    }

    @Test
    fun titleStripScalesAcrossPortraitSquareAndWideWithoutOverlappingPhotos() {
        val sizes = listOf(1080f to 1080f, 1920f to 1080f, 1080f to 1920f)
        sizes.forEach { (w, h) ->
            val regions = computeCanvasRegions(w, h, hasTitle = true, outerBorder = 40f, stripFraction = TitleSize.LARGE.stripFraction)
            val title = regions.titleRect!!
            assertTrue("photoRect top should never sit above title bottom on ${w}x$h", regions.photoRect.top >= title.bottom)
            assertTrue("title should occupy a readable strip on ${w}x$h", title.height >= minOf(w, h) * 0.13f)
        }
    }

    @Test
    fun multiLineTitleSplitsNewlinesAndScalesStripHeight() {
        assertEquals(listOf("Summer", "Fun", "2026"), splitExplicitLines("Summer\r\n  Fun \n 2026\nExtra"))
        assertEquals(listOf("Hello", "World"), splitExplicitLines("Hello\n\nWorld"))

        val single = TitleDecoration(text = "Hello", size = TitleSize.MEDIUM)
        val doubleLine = TitleDecoration(text = "Hello\nWorld", size = TitleSize.MEDIUM)
        val tripleLine = TitleDecoration(text = "One\nTwo\nThree", size = TitleSize.MEDIUM)
        assertEquals(TitleSize.MEDIUM.stripFraction, single.effectiveStripFraction, 0.001f)
        assertTrue(doubleLine.effectiveStripFraction > single.effectiveStripFraction)
        assertTrue(tripleLine.effectiveStripFraction > doubleLine.effectiveStripFraction)
    }

    @Test
    fun saveStateReflectsEmptyPartialAndReadyCollage() {
        assertFalse(canSaveCollage(filledCount = 0, requiredCount = 4, isSaving = false))
        assertFalse(canSaveCollage(filledCount = 2, requiredCount = 4, isSaving = false))
        assertFalse(canSaveCollage(filledCount = 0, requiredCount = 0, isSaving = false))
        assertFalse(canSaveCollage(filledCount = 4, requiredCount = 4, isSaving = true))
        assertTrue(canSaveCollage(filledCount = 4, requiredCount = 4, isSaving = false))

        assertEquals("Add photos to save", saveButtonText(0, 4))
        assertEquals("Save Collage (2/4)", saveButtonText(2, 4))
        assertEquals("Save Collage", saveButtonText(4, 4))

        assertEquals("Add a photo first", saveBlockedMessage(0, 4))
        assertEquals("Add 2 more photos to save (2/4)", saveBlockedMessage(2, 4))
        assertEquals("Add 1 more photo to save (3/4)", saveBlockedMessage(3, 4))
    }

    @Test
    fun suggestLayoutForCountCreatesExactNonOverlappingFullCoverageForEveryCount1To25() {
        val custom = CustomGridState(initialCols = 3, initialRows = 3)
        val expectedPresets = mapOf(
            2 to CollageType.SPLIT_VERTICAL,
            3 to CollageType.BIG_LEFT,
            4 to CollageType.GRID_2X2,
            5 to CollageType.GRID_ASYMMETRIC,
            6 to CollageType.GRID_2X3,
            9 to CollageType.GRID_3X3
        )

        for (n in 1..CustomGridState.MAX_CELLS) {
            val suggested = suggestLayoutForCount(n)
            val cells = suggested.autoCells ?: cellsFor(suggested.type, custom)

            if (n in expectedPresets) {
                assertEquals("Preset type for $n", expectedPresets[n], suggested.type)
                assertNull("Preset should not use autoCells for $n", suggested.autoCells)
            } else {
                assertEquals("Auto layout type for $n", CollageType.CUSTOM, suggested.type)
                assertTrue("Auto layout should use session-only autoCells for $n", suggested.autoCells != null)
            }

            // Exact cell count and Save enabled when all N photos are loaded
            assertEquals("Exact cell count for $n", n, cells.size)
            assertTrue("Save must be enabled when $n/$n filled", canSaveCollage(n, cells.size, isSaving = false))
            if (n > 1) {
                assertFalse("Save must remain disabled when ${n - 1}/$n filled", canSaveCollage(n - 1, cells.size, isSaving = false))
            }

            // Valid bounds & exact unit area coverage
            var totalArea = 0.0
            cells.forEachIndexed { idx, c ->
                assertTrue("left < right for $n[$idx]", c.left < c.right)
                assertTrue("top < bottom for $n[$idx]", c.top < c.bottom)
                assertTrue("in [0,1] bounds for $n[$idx]", c.left >= -1e-5f && c.top >= -1e-5f && c.right <= 1f + 1e-5f && c.bottom <= 1f + 1e-5f)
                totalArea += (c.right - c.left).toDouble() * (c.bottom - c.top).toDouble()
            }
            assertEquals("Full canvas area for $n", 1.0, totalArea, 1e-4)

            // Zero overlaps between any pair of cells
            for (i in cells.indices) {
                for (j in i + 1 until cells.size) {
                    val a = cells[i]
                    val b = cells[j]
                    val overlapW = minOf(a.right, b.right) - maxOf(a.left, b.left)
                    val overlapH = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                    assertTrue("Cells $i and $j overlap for count $n", overlapW <= 1e-5f || overlapH <= 1e-5f)
                }
            }
        }

        // Clamps above MAX_CELLS (25) cleanly
        val over = suggestLayoutForCount(40)
        assertEquals(25, over.autoCells!!.size)

        // Verify 7 photos produces rows of 3, 2, 2
        val seven = suggestLayoutForCount(7).autoCells!!
        val rowCounts7 = seven.groupBy { (it.top * 1000).toInt() }.toSortedMap().values.map { it.size }
        assertEquals(listOf(3, 2, 2), rowCounts7)

        // Verify 2160p Ultra export dimensions stay valid and even
        val ultra7 = AppSettings(aspect = AspectRatioOption.AUTO, quality = ExportQuality.ULTRA)
            .outputSize(autoRatio = computeAutoCanvasRatio(seven, List(7) { 4f / 3f }))
        assertTrue(ultra7.width >= 2160 || ultra7.height >= 2160)
        assertEquals(0, ultra7.width % 2)
        assertEquals(0, ultra7.height % 2)
    }

    @Test
    fun suggestLayoutNeverMutatesPersistedCustomGridState() {
        val savedCustom = CustomGridState(initialCols = 2, initialRows = 5)
        savedCustom.moveColStop(0, 0.12f)
        val savedCols = savedCustom.colStops.toList()
        val savedRows = savedCustom.rowStops.toList()

        listOf(1, 7, 8, 11, 13, 14, 17, 18, 19, 21, 22, 23, 24, 25).forEach { n ->
            val suggested = suggestLayoutForCount(n)
            assertEquals(n, suggested.autoCells!!.size)
        }

        assertEquals(2, savedCustom.cols)
        assertEquals(5, savedCustom.rows)
        assertEquals(savedCols, savedCustom.colStops.toList())
        assertEquals(savedRows, savedCustom.rowStops.toList())
    }

    @Test
    fun isImageDocumentAcceptsMimeTypesAndExtensions() {
        assertTrue(isImageDocument("image/jpeg", "photo.bin"))
        assertTrue(isImageDocument("IMAGE/PNG", null))
        assertTrue(isImageDocument("application/octet-stream", "vacation.HEIC"))
        assertTrue(isImageDocument(null, "clip.webp"))
        assertFalse(isImageDocument("video/mp4", "movie.mp4"))
        assertFalse(isImageDocument("application/pdf", "notes.pdf"))
        assertFalse(isImageDocument(null, "noext"))
    }

    @Test
    fun pickRandomImagesAvoidsDuplicatesWhenPoolSufficesAndFillsOtherwise() {
        val rng = kotlin.random.Random(42)
        val largePool = (1..10).toList()
        val picked = pickRandomImages(largePool, 6, rng)
        assertEquals(6, picked.size)
        assertEquals(6, picked.toSet().size)
        assertTrue(picked.all { it in largePool })

        val smallPool = listOf("a", "b", "c")
        val filled = pickRandomImages(smallPool, 9, rng)
        assertEquals(9, filled.size)
        assertTrue(filled.all { it in smallPool })
        assertEquals(3, filled.count { it == "a" })

        assertTrue(pickRandomImages(emptyList<String>(), 4, rng).isEmpty())
        assertTrue(pickRandomImages(smallPool, 0, rng).isEmpty())
    }
}
