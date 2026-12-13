package com.tailgunnerx.piccollage

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TitleDecorationInstrumentedTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun titleWorkflowCustomGradientBoxesAndRenderInPreview() {
        // Open Title & Banner studio
        rule.onNodeWithText("+ Title").performScrollTo().performClick()
        rule.onNodeWithText("Title & Banner").assertIsDisplayed()

        // Trying to apply blank text keeps dialog open and prompts user
        rule.onNodeWithText("Apply Title").performClick()
        rule.onNodeWithText("Enter title text above to add it to your collage.").assertIsDisplayed()

        // Open Custom Banner Gradient dialog from the far-left '+' button
        rule.onNodeWithContentDescription("Custom banner gradient").performScrollTo().performClick()
        rule.onNodeWithText("Custom Banner Gradient").assertIsDisplayed()

        // All 4 direction boxes should align evenly with matching dimensions (no wrapped tall chips)
        val diagBounds = rule.onNodeWithText("Diagonal").getUnclippedBoundsInRoot()
        val lrBounds = rule.onNodeWithText("Left → Right").getUnclippedBoundsInRoot()
        val tbBounds = rule.onNodeWithText("Top → Bottom").getUnclippedBoundsInRoot()
        val radBounds = rule.onNodeWithText("Radial").getUnclippedBoundsInRoot()

        val heights = listOf(diagBounds.height.value, lrBounds.height.value, tbBounds.height.value, radBounds.height.value)
        assertTrue("Direction box heights drifted: $heights", (heights.maxOrNull()!! - heights.minOrNull()!!) <= 2f)
        val widths = listOf(diagBounds.width.value, lrBounds.width.value, tbBounds.width.value, radBounds.width.value)
        assertTrue("Direction box widths drifted: $widths", (widths.maxOrNull()!! - widths.minOrNull()!!) <= 16f)

        rule.onNodeWithText("Done").performClick()

        // Pick a 3D banner style, enter title text, and apply to collage preview
        rule.onNodeWithText("3D Ribbon").performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("Summer Fun")
        rule.onNodeWithText("Apply Title").performClick()

        // Confirm applied title banner exists in CollagePreview ("the building box")
        rule.onNodeWithContentDescription("Title banner: Summer Fun").assertIsDisplayed()
        rule.onNodeWithText("✎ Title").assertIsDisplayed()
    }

    @Test
    fun allEight3dBannersRenderAndScaleCleanlyOnRealBitmaps() {
        val grad = BorderStyle.GradientPattern(listOf(Pink500, Purple600), "Test", GradientDir.DIAGONAL)
        val dimensions = listOf(1080 to 1080, 1440 to 810, 810 to 1440)
        BannerStyle.entries.forEach { style ->
            dimensions.forEach { (w, h) ->
                val title = TitleDecoration(
                    text = "Daycare Friends",
                    style = style,
                    size = TitleSize.MEDIUM,
                    textColor = Color.White,
                    bannerColor = Pink500,
                    bannerGradient = grad
                )
                val regions = computeCanvasRegions(w.toFloat(), h.toFloat(), hasTitle = true, outerBorder = 24f, stripFraction = title.size.stripFraction)
                val titleRect = regions.titleRect!!
                assertTrue(regions.photoRect.top >= titleRect.bottom)

                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.drawColor(android.graphics.Color.WHITE)
                drawTitleBanner(canvas, titleRect, title)

                // Verify pixels inside titleRect are non-white (banner & text visibly rendered)
                val cx = ((titleRect.left + titleRect.right) / 2f).toInt()
                val cy = ((titleRect.top + titleRect.bottom) / 2f).toInt()
                var nonWhiteCount = 0
                for (dx in -40..40 step 4) {
                    for (dy in -20..20 step 4) {
                        val px = (cx + dx).coerceIn(0, w - 1)
                        val py = (cy + dy).coerceIn(0, h - 1)
                        if (abs(bmp.getPixel(px, py) - android.graphics.Color.WHITE) != 0) {
                            nonWhiteCount++
                        }
                    }
                }
                assertTrue("Expected visible 3D pixels for $style on ${w}x$h", nonWhiteCount > 10)
                bmp.recycle()
            }
        }
        assertEquals(8, BannerStyle.entries.size)
    }

    @Test
    fun multiLine3dBannersRenderAndAllowStickersOverTitleArea() {
        val w = 1080
        val h = 1080
        BannerStyle.entries.forEach { style ->
            val title = TitleDecoration(
                text = "Daycare\nSummer Fun\n2026",
                style = style,
                size = TitleSize.MEDIUM,
                textColor = Color.White,
                bannerColor = Pink500
            )
            val regions = computeCanvasRegions(w.toFloat(), h.toFloat(), hasTitle = true, outerBorder = 24f, stripFraction = title.effectiveStripFraction)
            val titleRect = regions.titleRect!!
            assertTrue(regions.photoRect.top >= titleRect.bottom)

            // Verify negative sticker y (placed up into title strip) draws visible pixels over title area
            val topStickerY = ((titleRect.top + titleRect.bottom) / 2f - regions.photoRect.top) / regions.photoRect.height
            val topSticker = StickerItem(id = 1L, content = StickerContent.VectorArt("star", "Star"), x = 0.1f, y = topStickerY)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(android.graphics.Color.WHITE)
            drawTitleBanner(canvas, titleRect, title)
            drawStickers(canvas, regions.photoRect, listOf(topSticker))
            val stickerPixel = bmp.getPixel((regions.photoRect.left + 0.1f * regions.photoRect.width).toInt(), ((titleRect.top + titleRect.bottom) / 2f).toInt())
            assertTrue("Expected sticker over title strip on $style", stickerPixel != android.graphics.Color.WHITE)
            bmp.recycle()
        }
    }
}
