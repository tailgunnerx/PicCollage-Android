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
    fun suggestLayoutForCountPicksPresetsAndCompactCustomGrids() {
        assertEquals(SuggestedLayout(CollageType.CUSTOM, 1, 1), suggestLayoutForCount(1))
        assertEquals(SuggestedLayout(CollageType.SPLIT_VERTICAL), suggestLayoutForCount(2))
        assertEquals(SuggestedLayout(CollageType.BIG_LEFT), suggestLayoutForCount(3))
        assertEquals(SuggestedLayout(CollageType.GRID_2X2), suggestLayoutForCount(4))
        assertEquals(SuggestedLayout(CollageType.GRID_ASYMMETRIC), suggestLayoutForCount(5))
        assertEquals(SuggestedLayout(CollageType.GRID_2X3), suggestLayoutForCount(6))
        assertEquals(SuggestedLayout(CollageType.GRID_3X3), suggestLayoutForCount(9))

        val for7 = suggestLayoutForCount(7)
        assertEquals(CollageType.CUSTOM, for7.type)
        assertTrue(for7.customCols!! * for7.customRows!! >= 7)

        assertEquals(SuggestedLayout(CollageType.CUSTOM, 2, 4), suggestLayoutForCount(8))
        assertEquals(SuggestedLayout(CollageType.CUSTOM, 3, 4), suggestLayoutForCount(12))
        assertEquals(SuggestedLayout(CollageType.CUSTOM, 4, 4), suggestLayoutForCount(16))
        assertEquals(SuggestedLayout(CollageType.CUSTOM, 5, 5), suggestLayoutForCount(25))
        assertEquals(SuggestedLayout(CollageType.CUSTOM, 5, 5), suggestLayoutForCount(40))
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
