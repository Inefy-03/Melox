package com.melox.player

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.melox.player.ui.SpectrumMapping
import com.melox.player.ui.spectrumBarCount
import com.melox.player.ui.spectrumWaveCount
import com.melox.player.ui.waveSlope
import com.melox.player.ui.spectrumStartInset
import com.melox.player.ui.component.playback.WeightedCrossfadeFrame
import com.melox.player.ui.screen.playback.PLAYER_PORTRAIT_CONTENT_MAX_WIDTH
import com.melox.player.ui.screen.playback.PlayerLayout
import com.melox.player.ui.screen.playback.compactArtworkLayout
import com.melox.player.ui.screen.playback.compactLandscapeArtworkSize
import com.melox.player.ui.screen.playback.compactLandscapeArtworkPaneWidth
import com.melox.player.ui.screen.playback.compactLandscapeHeaderTop
import com.melox.player.ui.screen.playback.compactLandscapeLyricsToggleStart
import com.melox.player.ui.screen.playback.compactLandscapePaneContentWidth
import com.melox.player.ui.screen.playback.compactLandscapeSidePadding
import com.melox.player.ui.screen.playback.compactLandscapePlayerSpacing
import com.melox.player.ui.screen.playback.landscapePlayerDesignContentWidth
import com.melox.player.ui.screen.playback.landscapePlayerLyricsContentWidth
import com.melox.player.ui.screen.playback.landscapePlayerLyricsPaneWidth
import com.melox.player.ui.screen.playback.landscapePlayerPaneSpacing
import com.melox.player.ui.screen.playback.landscapePlayerPlaybackPaneWidth
import com.melox.player.ui.screen.playback.landscapePlayerSpacing
import com.melox.player.ui.screen.playback.landscapePlayerArtworkSize
import com.melox.player.ui.screen.playback.landscapePlayerArtworkAlignmentSize
import com.melox.player.ui.screen.playback.playerContentWidth
import com.melox.player.ui.screen.playback.playerControlsBottomPadding
import com.melox.player.ui.screen.playback.playerArtworkContentSize
import com.melox.player.ui.screen.playback.playerArtworkAlignmentContentSize
import com.melox.player.ui.screen.playback.playerArtworkSizeForContent
import com.melox.player.ui.screen.playback.playerHeaderTopPadding
import com.melox.player.ui.screen.playback.playerLayout
import com.melox.player.ui.screen.playback.playerHidesSystemNavigation
import com.melox.player.ui.screen.playback.playerLyricsAreActive
import com.melox.player.ui.screen.playback.playerPrimaryControlLayout
import com.melox.player.ui.screen.playback.playerUnboundedContentWidth
import com.melox.player.ui.screen.playback.playerVerticalSpacing
import com.melox.player.ui.screen.playback.fitPlayerArtworkSize
import com.melox.player.ui.screen.playback.ImmersiveCoverLayout
import com.melox.player.ui.screen.playback.immersiveArtworkFrame
import com.melox.player.ui.screen.playback.immersiveCoverBounds
import com.melox.player.ui.screen.playback.immersiveLyricsArtworkFrame
import com.melox.player.ui.component.playback.portraitLyricsArtworkFrame
import com.melox.player.ui.component.playback.playbackArtworkLightCoverage
import com.melox.player.ui.screen.playback.immersiveArtworkPalette
import com.melox.player.ui.screen.playback.immersiveOuterShade
import com.melox.player.ui.screen.playback.immersiveBackdropTone
import com.melox.player.ui.screen.playback.immersiveBackdropColorGrid
import com.melox.player.ui.screen.playback.ImmersiveColorField
import com.melox.player.ui.screen.playback.immersiveArtworkFeather
import com.melox.player.ui.screen.playback.immersiveLyricsGradient
import com.melox.player.ui.screen.playback.immersiveRasterDrawBounds
import com.melox.player.ui.screen.playback.immersiveRasterGeometry
import com.melox.player.ui.screen.playback.immersiveForegroundColor
import com.melox.player.ui.screen.playback.usesWidePlayerLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerResponsiveLayoutTest {
    @Test
    fun waveDensityGrowsMoreSlowlyOnWideScreens() {
        val widths = listOf(200, 320, 360, 400, 480, 600, 840, 1024, 1280, 1800)
        assertEquals(listOf(32, 32, 36, 40, 44, 48, 56, 64, 72, 72), widths.map { spectrumWaveCount(it.dp) })
    }

    @Test
    fun waveKeepsContinuousSlopesAndLevelsOffAtTurns() {
        assertEquals(.25f, waveSlope(.25f, .25f), .0001f)
        assertEquals(-.25f, waveSlope(-.25f, -.25f), .0001f)
        assertEquals(0f, waveSlope(.2f, -.3f), 0f)
        assertEquals(0f, waveSlope(0f, 0f), 0f)
        assertTrue(waveSlope(.01f, .9f) in .01f.. .02f)
    }

    @Test
    fun spectrumOnlyAvoidsImmersiveArtworkInCompactLandscape() {
        val compact = PlayerLayout.COMPACT_LANDSCAPE
        assertEquals(0f, spectrumStartInset(compact, 840f, false), 0f)
        assertEquals(403.2f, spectrumStartInset(compact, 840f, true), .001f)
        assertEquals(480f, spectrumStartInset(compact, 1000f, true), .001f)
        for (layout in listOf(PlayerLayout.PORTRAIT, PlayerLayout.WIDE_TWO_PANE)) {
            assertEquals(0f, spectrumStartInset(layout, 840f, true), 0f)
        }
    }

    @Test
    fun spectrumDensityTracksAvailableWidthWithoutOvershooting() {
        assertEquals(64, spectrumBarCount(100.dp))
        assertEquals(96, spectrumBarCount(400.dp))
        assertEquals(104, spectrumBarCount(440.dp))
        assertEquals(200, spectrumBarCount(840.dp))
        assertEquals(288, spectrumBarCount(1280.dp))
        val mapping = SpectrumMapping(3, 5)
        val values = mapping.sample(floatArrayOf(0f, 1f, .5f))
        assertTrue(values.contentEquals(floatArrayOf(0f, .5f, 1f, .75f, .5f)))
        assertTrue(mapping.sample(FloatArray(3)).all { it == 0f })
    }


    @Test
    fun immersiveArtworkFillsPortraitWidthAndStaysInTheViewport() {
        val viewport = Rect(0f, 0f, 400f, 800f)
        val artworkSlot = Rect(20f, 60f, 380f, 460f)

        assertEquals(Rect(0f, 60f, 400f, 460f), immersiveArtworkFrame(
            viewport, artworkSlot, PlayerLayout.PORTRAIT,
        ))
        assertEquals(Rect.Zero, immersiveArtworkFrame(viewport, Rect.Zero, PlayerLayout.PORTRAIT))
    }

    @Test
    fun immersiveRectangularCoversKeepTheSquareWidthOrHeight() {
        val square = Rect(0f, 100f, 400f, 500f)
        val viewport = Size(400f, 800f)
        val landscape = immersiveCoverBounds(square, 800, 400, allowRectangular = true)
        val portrait = immersiveCoverBounds(square, 400, 800, allowRectangular = true)

        assertEquals(square, immersiveCoverBounds(square, 800, 400, allowRectangular = false))
        assertEquals(square, immersiveCoverBounds(square, 400, 400, allowRectangular = true))
        assertEquals(Rect(0f, 200f, 400f, 400f), landscape)
        assertEquals(Rect(100f, 100f, 300f, 500f), portrait)
        val wideFeather = immersiveArtworkFeather(landscape, viewport, allowRectangular = true)
        val tallFeather = immersiveArtworkFeather(portrait, viewport, allowRectangular = true)
        assertEquals(0f, wideFeather.left + wideFeather.right, 0f)
        assertTrue(wideFeather.top > 0f && wideFeather.bottom > 0f)
        assertEquals(tallFeather.top, tallFeather.left, 0f)
        assertEquals(tallFeather.bottom, tallFeather.right, 0f)

        val header = Rect(48f, 40f, 96f, 88f)
        assertEquals(Rect(48f, 52f, 96f, 76f),
            immersiveLyricsArtworkFrame(landscape, header, 1f, allowRectangular = true))
        assertEquals(Rect(60f, 40f, 84f, 88f),
            immersiveLyricsArtworkFrame(portrait, header, 1f, allowRectangular = true))
    }

    @Test
    fun immersiveBackgroundExtendsFromEachCoversEdgesInTheSameViewport() {
        val viewport = IntSize(400, 800)
        val frame = Rect(0f, 60f, 400f, 460f)
        val backgroundFrame = Rect(0f, 100f, 400f, 500f)
        val base = requireNotNull(immersiveRasterGeometry(Size(400f, 800f), backgroundFrame, 44f))
        val placement = ImmersiveCoverLayout(viewport, frame, backgroundFrame, base)
        val horizontal = requireNotNull(placement.backdropGeometry(800, 400, allowRectangular = true))
        val vertical = requireNotNull(placement.backdropGeometry(400, 800, allowRectangular = true))

        assertEquals(IntRect(0, 48, 96, 96), horizontal.frame)
        assertEquals(IntRect(24, 24, 72, 120), vertical.frame)
        assertEquals(base.size, vertical.size)
        assertEquals(base.blur, horizontal.blur)
        assertTrue(vertical.revealsLyrics)
        assertEquals(base, placement.backdropGeometry(400, 800, allowRectangular = false))
        assertEquals(base, placement.backdropGeometry(400, 400, allowRectangular = true))
    }

    @Test
    fun portraitLyricsArtworkInterpolatesTheTopLeftAndSizeToTheHeader() {
        val artwork = Rect(0f, 60f, 400f, 460f)
        val thumbnail = Rect(48f, 40f, 96f, 88f)

        assertEquals(artwork, immersiveLyricsArtworkFrame(artwork, thumbnail, 0f))
        assertEquals(Rect(12f, 55f, 324f, 367f), immersiveLyricsArtworkFrame(artwork, thumbnail, 0.25f))
        assertEquals(Rect(24f, 50f, 248f, 274f), immersiveLyricsArtworkFrame(artwork, thumbnail, 0.5f))
        assertEquals(thumbnail, immersiveLyricsArtworkFrame(artwork, thumbnail, 1f))
        assertEquals(artwork, immersiveLyricsArtworkFrame(artwork, Rect.Zero, 1f))
    }

    @Test
    fun ordinaryPortraitLyricsArtworkFitsTheHeaderWithoutStretching() {
        val artwork = Rect(60f, 160f, 260f, 260f)
        val anchor = Rect(28f, 32f, 84f, 88f)

        assertEquals(artwork, portraitLyricsArtworkFrame(artwork, anchor, 0f))
        assertEquals(Rect(44f, 103f, 172f, 167f), portraitLyricsArtworkFrame(artwork, anchor, 0.5f))
        assertEquals(Rect(28f, 46f, 84f, 74f), portraitLyricsArtworkFrame(artwork, anchor, 1f))
        assertEquals(anchor, portraitLyricsArtworkFrame(Rect(60f, 160f, 260f, 360f), anchor, 1f))
        assertEquals(Rect(36f, 50f, 76f, 70f), portraitLyricsArtworkFrame(Rect(0f, 0f, 40f, 20f), anchor, 1f))
    }

    @Test
    fun immersivePortraitRetainsTheCommonArtworkCenterWhenItsLargerCoverOverlapsLyrics() {
        val slotTop = 120f
        for (height in listOf(300, 600)) {
            val shared = compactArtworkLayout(height.dp, 330.dp)
            val center = slotTop + (shared.artworkTop + shared.artworkHeight / 2f).value
            val artwork = immersiveArtworkFrame(
                viewport = Rect(0f, 0f, 400f, slotTop + height + 100f),
                slot = Rect(20f, slotTop, 380f, slotTop + height),
                layout = PlayerLayout.PORTRAIT,
                portraitCenterY = center,
            )

            assertEquals(center, artwork.center.y, 0.001f)
            assertEquals(400f, artwork.height, 0.001f)
            assertEquals(height == 300, artwork.bottom > slotTop + shared.lyricsTop.value)
        }
    }

    @Test
    fun immersivePortraitUsesTheOrdinaryCoverCenterEvenWhenTheSlotHasNoHeight() {
        val viewport = Rect(0f, 0f, 400f, 440f)
        val slot = Rect(0f, 138f, 400f, 138f)
        val artwork = immersiveArtworkFrame(viewport, slot, PlayerLayout.PORTRAIT, portraitCenterY = 142f)

        assertEquals(Rect(0f, -58f, 400f, 342f), artwork)
        assertEquals(Rect.Zero, immersiveArtworkFrame(viewport, slot, PlayerLayout.WIDE_TWO_PANE))
    }

    @Test
    fun immersiveBackdropExtendsSampledColorWithoutRepeatingAThinOppositeToneEdge() {
        val size = 96
        for ((base, rim) in listOf(Color.Black to Color.White, Color.White to Color.Black)) {
            val pixels = IntArray(size * size) { base.toArgb() }
            for (row in 0 until size) {
                pixels[row * size] = rim.toArgb()
                pixels[(row + 1) * size - 1] = rim.toArgb()
            }
            val grid = immersiveBackdropColorGrid(pixels, size, base)
            assertEquals(16 * 16, grid.size)
            val field = ImmersiveColorField(grid)
            val boundary = field.sample(0f, 0.5f)
            val nearby = field.sample(-0.001f, 0.5f)
            val outside = field.sample(-0.25f, 0.5f)

            assertEquals((base.red * 5f + rim.red) / 6f, boundary.red, 0.005f)
            assertEquals(boundary.red, field.sample(1f, 0.5f).red, 0.005f)
            assertEquals(boundary.red, nearby.red, 0.005f)
            assertTrue(kotlin.math.abs(outside.red - base.red) < kotlin.math.abs(boundary.red - base.red))
        }
    }

    @Test
    fun revealedPortraitBackdropRemovesTheMotifAndBothFeatheredEdgeBands() {
        val width = 3
        val height = 9
        val colors = IntArray(width * height) { Color.Red.toArgb() }
        val other = IntArray(width * height) { Color.Yellow.toArgb() }
        val mean = Color(0xFF808080)
        val gradients = listOf(colors, other).map { pixels ->
            pixels.fill(Color.Green.toArgb(), 0, width)
            pixels.fill(Color.Blue.toArgb(), (height - 1) * width)
            immersiveLyricsGradient(pixels, width, mean)
        }
        val gradient = gradients.first()
        assertEquals(gradient, gradients.last())
        assertEquals(height, gradient.size)
        assertEquals(Color.Green.toArgb(), gradient.first().toArgb())
        assertEquals(Color.Blue.toArgb(), gradient.last().toArgb())
        assertEquals(mean.toArgb(), gradient[4].toArgb())
        assertEquals((1f + mean.green) / 2, gradient[2].green, 0.00025f)
        assertEquals((1f + mean.blue) / 2, gradient[6].blue, 0.00025f)
    }

    @Test
    fun revealedPortraitBackdropKeepsShadesBetweenAdjacentEightBitColors() {
        val edge = Color(0xFF202020)
        val mean = Color(0xFF212121)
        val gradient = immersiveLyricsGradient(IntArray(9) { edge.toArgb() }, width = 1, mean)

        assertTrue(gradient[1].red > gradient[0].red)
        assertEquals(gradient[0].toArgb(), gradient[1].toArgb())
        assertTrue(gradient[3].red < gradient[4].red)
        assertEquals(mean.toArgb(), gradient[4].toArgb())
    }

    @Test
    fun immersiveArtworkFollowsThePlaybackPaneOnWideWindows() {
        val viewport = Rect(0f, 0f, 1000f, 700f)
        val startSlot = Rect(40f, 80f, 440f, 480f)
        val endSlot = Rect(560f, 80f, 960f, 480f)

        for (layout in listOf(PlayerLayout.COMPACT_LANDSCAPE, PlayerLayout.WIDE_TWO_PANE)) {
            val startArtwork = immersiveArtworkFrame(viewport, startSlot, layout)
            val endArtwork = immersiveArtworkFrame(viewport, endSlot, layout)

            assertTrue(startArtwork.width > startSlot.width)
            assertEquals(startArtwork.width, endArtwork.width, 0.01f)
            assertEquals(viewport.width - startArtwork.right, endArtwork.left, 0.01f)
            if (layout == PlayerLayout.COMPACT_LANDSCAPE) {
                assertEquals(viewport.left, startArtwork.left, 0.01f)
                assertEquals(viewport.right, endArtwork.right, 0.01f)
                assertEquals(viewport.top, startArtwork.top, 0.01f)
                assertEquals(viewport.bottom, startArtwork.bottom, 0.01f)
            }
        }
    }

    @Test
    fun immersiveFeatherFollowsWindowEdgesEvenWhenCompactContentIsInset() {
        val viewport = Rect(0f, 0f, 840f, 380f)
        val slot = Rect(44f, 20f, 408f, 360f)
        val compact = immersiveArtworkFrame(viewport, slot, PlayerLayout.COMPACT_LANDSCAPE)
        assertEquals(Rect(0f, 0f, 380f, 380f), compact)
        val edges = immersiveArtworkFeather(compact, viewport.size)
        assertEquals(0f, edges.left, 0f)
        assertTrue(edges.right > 0f)
        assertEquals(0f, edges.top + edges.bottom, 0f)

        val wide = Rect(0f, 0f, 1280f, 800f)
        val wideFrame = immersiveArtworkFrame(wide, slot, PlayerLayout.WIDE_TWO_PANE)
        val wideEdges = immersiveArtworkFeather(wideFrame, wide.size)
        assertEquals(wide.topLeft, wideFrame.topLeft)
        assertTrue(wideEdges.right > 0f && wideEdges.bottom > 0f)
        assertEquals(0f, wideEdges.left + wideEdges.top, 0f)
        val tablet = Rect(0f, 0f, 800f, 1280f)
        val tabletSlot = Rect(40f, 250f, 440f, 600f)
        assertEquals(tabletSlot.center.y,
            immersiveArtworkFrame(tablet, tabletSlot, PlayerLayout.WIDE_TWO_PANE).center.y, 0.01f)
        val raster = requireNotNull(immersiveRasterGeometry(wide.size, wideFrame, 88f))
        assertEquals(192, raster.size.width)
        assertEquals(120, raster.size.height)
        assertEquals(13, raster.blur)
    }

    @Test
    fun immersiveForegroundOnlyInterpolatesBetweenDifferentBackgroundTones() {
        val light = immersiveArtworkPalette(null, appDark = false)
        val dark = immersiveArtworkPalette(null, appDark = true)
        fun foreground(first: Boolean, second: Boolean, lightAccent: Color? = null) = immersiveForegroundColor(
            listOf(WeightedCrossfadeFrame(first, 0.75f), WeightedCrossfadeFrame(second, 0.25f)),
            light,
            lightAccent,
        ) { it }

        assertEquals(light.foreground, foreground(false, false))
        assertEquals(dark.foreground, foreground(true, true))
        val towardDark = foreground(false, true).luminance()
        val towardLight = foreground(true, false).luminance()
        assertTrue(light.foreground.luminance() < towardDark)
        assertTrue(towardDark < towardLight)
        assertTrue(towardLight < dark.foreground.luminance())

        val accent = Color(0xFF345284)
        assertEquals(accent, foreground(false, false, accent))
        assertEquals(Color.White, foreground(true, true, accent))
        assertEquals(lerp(accent, Color.White, 0.25f), foreground(false, true, accent))
        assertEquals(accent, light.foregroundColor(accent))
        assertEquals(Color.White, dark.foregroundColor(accent))
    }

    @Test
    fun immersivePaletteSelectsContrastFromArtworkBeforeAppTheme() {
        val light = immersiveArtworkPalette(Color(0xFFF2DFBE), appDark = true)
        val dark = immersiveArtworkPalette(Color(0xFF102840), appDark = false)

        assertFalse(light.dark)
        assertTrue(light.background.luminance() > light.foreground.luminance())
        assertTrue(dark.dark)
        assertTrue(dark.background.luminance() < dark.foreground.luminance())
        assertTrue(immersiveArtworkPalette(null, appDark = true).dark)
        assertFalse(immersiveArtworkPalette(null, appDark = false).dark)
        assertFalse(immersiveArtworkPalette(Color(0xFF102840), appDark = true, lightCoverage = 0.8f).dark)
        assertTrue(immersiveArtworkPalette(Color(0xFFF2DFBE), appDark = false, lightCoverage = 0.2f).dark)
    }

    @Test
    fun fixedImmersiveToneControlsBackgroundAndForegroundDespiteArtwork() {
        val forcedLight = immersiveArtworkPalette(Color(0xFF102840), appDark = true, forcedDark = false)
        val forcedDark = immersiveArtworkPalette(Color(0xFFF2DFBE), appDark = false, forcedDark = true)

        assertFalse(forcedLight.dark)
        assertTrue(forcedLight.background.luminance() > forcedLight.foreground.luminance())
        assertTrue(forcedDark.dark)
        assertTrue(forcedDark.background.luminance() < forcedDark.foreground.luminance())
        assertTrue(immersiveArtworkPalette(null, appDark = false, forcedDark = true).dark)
    }

    @Test
    fun immersiveBackdropKeepsBrightMagentaAndAccountsForWhiteEdges() {
        val magenta = Color(0xFFFE00E2)
        val darkBlue = Color(0xFF102840)
        val rimCoverage = playbackArtworkLightCoverage(artworkCoverage = 0.26f, edgeCoverage = 1f)

        assertFalse(immersiveArtworkPalette(magenta, appDark = true).dark)
        assertFalse(immersiveArtworkPalette(darkBlue, appDark = true, lightCoverage = rimCoverage).dark)
        assertEquals(magenta, immersiveBackdropTone(magenta, dark = false))
        assertEquals(darkBlue, immersiveBackdropTone(darkBlue, dark = true))
        assertTrue(immersiveBackdropTone(Color.White, dark = true).luminance() < 0.21f)
        assertTrue(immersiveBackdropTone(Color.Black, dark = false).luminance() > 0.21f)
    }

    @Test
    fun immersiveDiagonalExtensionCarriesBothNeighboringEdgeColorsThroughEveryCorner() {
        for (right in listOf(false, true)) for (bottom in listOf(false, true)) {
            val cells = List(16 * 16) { index ->
                val x = if (right) 15 - index % 16 else index % 16
                val y = if (bottom) 15 - index / 16 else index / 16
                when {
                    x in 2..5 && y < 2 -> Color.Red
                    y in 2..5 && x < 2 -> Color.Blue
                    else -> Color.Black
                }
            }
            val field = ImmersiveColorField(cells)
            fun x(distance: Float) = if (right) 1f + distance else -distance
            fun y(distance: Float) = if (bottom) 1f + distance else -distance
            val diagonal = field.sample(x(0.18f), y(0.18f))
            val horizontal = field.sample(x(0.18f), y(0f))
            val vertical = field.sample(x(0f), y(0.18f))
            // The diagonal should transition between the two differently colored strips.
            assertTrue(diagonal.red > horizontal.red + 0.03f && diagonal.red < vertical.red)
            assertTrue(diagonal.blue > vertical.blue + 0.03f && diagonal.blue < horizontal.blue)
            assertEquals(diagonal.red, diagonal.blue, 0.004f)

            val nearHorizontal = field.sample(x(0.18f), y(0.0001f))
            val nearVertical = field.sample(x(0.0001f), y(0.18f))
            assertEquals(horizontal.blue, nearHorizontal.blue, 0.004f)
            assertEquals(vertical.red, nearVertical.red, 0.004f)
        }
    }

    @Test
    fun roundedRasterMatchesEveryCoverCornerAtPreviewAndDetailResolutions() {
        val placements = listOf(
            Size(409f, 865f) to Rect(58.5f, 102.75f, 350.5f, 718.75f),
            Size(1281f, 803f) to Rect(0f, 0f, 509f, 490f),
            Size(1281f, 803f) to Rect(772f, 0f, 1281f, 490f),
        )
        for ((viewport, cover) in placements) for (maxEdge in listOf(48, 192)) {
            val preparationFrame = cover.translate(0f, 13.25f)
            val raster = requireNotNull(immersiveRasterGeometry(viewport, preparationFrame, 44f, maxEdge))
            val aligned = immersiveRasterDrawBounds(viewport, cover, raster.size, raster.frame)
            val scaleX = aligned.width / raster.size.width
            val scaleY = aligned.height / raster.size.height
            assertEquals(cover.left, aligned.left + raster.frame.left * scaleX, 0.001f)
            assertEquals(cover.right, aligned.left + raster.frame.right * scaleX, 0.001f)
            assertEquals(cover.top, aligned.top + raster.frame.top * scaleY, 0.001f)
            assertEquals(cover.bottom, aligned.top + raster.frame.bottom * scaleY, 0.001f)
        }
    }

    @Test
    fun immersivePortraitAndWideRastersFillCornersWithBothEdgeColors() {
        val field = ImmersiveColorField(List(16 * 16) { index ->
            val x = 15 - index % 16
            val y = 15 - index / 16
            when {
                x in 2..5 && y < 2 -> Color.Red
                y in 2..5 && x < 2 -> Color.Blue
                else -> Color.Black
            }
        })
        val layouts = listOf(
            Size(400f, 800f) to Rect(75f, 125f, 325f, 675f),
            Size(1280f, 800f) to Rect(0f, 0f, 480f, 480f),
        )
        for ((viewport, cover) in layouts) for (maxEdge in listOf(48, 192)) {
            val geometry = requireNotNull(immersiveRasterGeometry(viewport, cover, 44f, maxEdge))
            val pixels = field.renderPixels(geometry, dark = true)
            val frame = geometry.frame
            val x = (frame.right + frame.width * 0.18f).toInt()
            val y = (frame.bottom + frame.height * 0.18f).toInt()
            assertTrue(x in frame.right until geometry.size.width)
            assertTrue(y in frame.bottom until geometry.size.height)
            val corner = Color(pixels[y * geometry.size.width + x])
            assertEquals(1f, corner.alpha, 0f)
            assertTrue("Both neighboring edge colors should reach the corner: $geometry", corner.red > 0.02f && corner.blue > 0.02f)
        }
    }

    @Test
    fun immersiveCornerShadeMultipliesTheTwoEdgeTints() {
        assertEquals(1f, immersiveOuterShade(0f, 0f, 0.34f), 0f)
        assertEquals(0.83f, immersiveOuterShade(0.5f, 0f, 0.34f), 0.001f)
        assertEquals(0.6889f, immersiveOuterShade(0.5f, 0.5f, 0.34f), 0.001f)
        assertEquals(0.4356f, immersiveOuterShade(1f, 1f, 0.34f), 0.001f)
    }

    @Test
    fun primaryControlsSpaceTheIconBoundsEvenly() {
        val layout = playerPrimaryControlLayout(320.dp)

        assertEquals(56.5.dp, layout.previousIconOffset)
        assertEquals(
            layout.previousIconOffset,
            layout.playPauseIconOffset - layout.previousIconOffset - 26.dp,
        )
        assertEquals(
            layout.previousIconOffset,
            layout.nextIconOffset - layout.playPauseIconOffset - 42.dp,
        )
        assertEquals(
            layout.previousIconOffset,
            320.dp - layout.nextIconOffset - 26.dp,
        )
    }

    @Test
    fun primaryControlsUseCurrentTouchTargetSpacingOnNarrowWidths() {
        val layout = playerPrimaryControlLayout(264.dp)

        assertEquals(4.5.dp, layout.playPauseTouchOffset - layout.previousTouchOffset - 64.dp)
        assertEquals(12.5.dp, layout.nextTouchOffset - layout.playPauseTouchOffset - 72.dp)
        assertTrue(layout.previousTouchOffset >= 0.dp)
        assertTrue(layout.nextTouchOffset + 64.dp <= 264.dp)
    }

    @Test
    fun landscapeWideFrameReservesLeadingSpacerInsideTheCenteredGroup() {
        assertEquals(976.dp, landscapePlayerDesignContentWidth(1000.dp))
        assertEquals(0.dp, landscapePlayerDesignContentWidth(16.dp))
    }

    @Test
    fun landscapeLyricsPaneUsesItsOwnWidthAndInset() {
        val width = 1000.dp
        val designWidth = landscapePlayerDesignContentWidth(width)
        val playbackPane = landscapePlayerPlaybackPaneWidth(width)
        val lyricsPane = landscapePlayerLyricsPaneWidth(width)
        val contentWidth = playerUnboundedContentWidth(playbackPane)

        assertEquals(976.dp, designWidth)
        assertEquals(428.dp, playbackPane)
        assertEquals(524.dp, lyricsPane)
        assertEquals(372.dp, contentWidth)
        assertEquals(96.dp, lyricsPane - playbackPane)
        assertEquals(460.dp, landscapePlayerLyricsContentWidth(lyricsPane))
        assertEquals(
            32.dp,
            (lyricsPane - landscapePlayerLyricsContentWidth(lyricsPane)) / 2f,
        )
        assertTrue(landscapePlayerPaneSpacing(width) < 32.dp)
        assertTrue(landscapePlayerPaneSpacing(width) > 16.dp)

        val widthAbovePaneLimit = 1248.dp
        val widePlaybackPane = landscapePlayerPlaybackPaneWidth(widthAbovePaneLimit)
        val wideLyricsPane = landscapePlayerLyricsPaneWidth(widthAbovePaneLimit)
        assertEquals(480.dp, widePlaybackPane)
        assertEquals(600.dp, wideLyricsPane)
        assertEquals(24.dp, landscapePlayerPaneSpacing(widthAbovePaneLimit))
        assertEquals(60.dp, (widthAbovePaneLimit - 24.dp - widePlaybackPane -
            landscapePlayerPaneSpacing(widthAbovePaneLimit) - wideLyricsPane) / 2f)
    }

    @Test
    fun widePaneSpacingCompressesBeforeTheFixedLeadingInsetLosesItsMargin() {
        assertEquals(24.dp, landscapePlayerPaneSpacing(1152.dp))
        assertEquals(18.272728f, landscapePlayerPaneSpacing(876.dp).value, 0.00001f)
        assertEquals(12.dp, landscapePlayerPaneSpacing(600.dp))
        assertEquals(12.dp, landscapePlayerPaneSpacing(400.dp))
    }

    @Test
    fun playerHeaderTopPaddingUsesLayoutSpecificInset() {
        assertEquals(40.dp, playerHeaderTopPadding(PlayerLayout.PORTRAIT, 24.dp))
        assertEquals(24.dp, playerHeaderTopPadding(PlayerLayout.COMPACT_LANDSCAPE, 24.dp))
        assertEquals(48.dp, playerHeaderTopPadding(PlayerLayout.WIDE_TWO_PANE, 24.dp))
    }

    @Test
    fun landscapeArtworkUsesParentWidthAndA64DpVerticalInset() {
        assertEquals(340.dp, landscapePlayerArtworkSize(400.dp, 500.dp))
        assertEquals(140.dp, landscapePlayerArtworkSize(400.dp, 300.dp))
    }

    @Test
    fun playerContentUsesTheInsetCoverWidthWithoutItsShadow() {
        assertEquals(394.dp, playerArtworkSizeForContent(400.dp))
        assertEquals(394.dp, playerArtworkContentSize(394.dp, 6.dp))
        assertEquals(346.dp, playerArtworkContentSize(394.dp, 30.dp))
        assertEquals(394.dp, playerArtworkAlignmentContentSize(394.dp))
        assertEquals(440.dp, landscapePlayerArtworkSize(500.dp, 600.dp))
        assertEquals(444.dp, landscapePlayerArtworkAlignmentSize(500.dp))
        assertEquals(
            168.dp,
            fitPlayerArtworkSize(landscapePlayerArtworkSize(500.dp, 600.dp), 200.dp),
        )
        assertEquals(
            444.dp,
            playerArtworkContentSize(landscapePlayerArtworkAlignmentSize(500.dp), 6.dp),
        )
        assertEquals(
            408.dp,
            playerArtworkContentSize(landscapePlayerArtworkAlignmentSize(500.dp), 24.dp),
        )
    }

    @Test
    fun playerLayoutUsesTheMiuixWideThresholdAndKeepsCompactLandscapeSeparate() {
        assertTrue(usesWidePlayerLayout(960.dp, 640.dp))
        assertTrue(usesWidePlayerLayout(840.dp, 1000.dp))
        assertTrue(usesWidePlayerLayout(800.dp, 800.dp))
        assertEquals(
            PlayerLayout.COMPACT_LANDSCAPE,
            playerLayout(599.dp, 400.dp),
        )
        assertEquals(
            PlayerLayout.COMPACT_LANDSCAPE,
            playerLayout(600.dp, 500.dp),
        )
        assertEquals(
            PlayerLayout.COMPACT_LANDSCAPE,
            playerLayout(800.dp, 400.dp),
        )
        assertEquals(
            PlayerLayout.WIDE_TWO_PANE,
            playerLayout(960.dp, 640.dp),
        )
        assertEquals(
            PlayerLayout.WIDE_TWO_PANE,
            playerLayout(840.dp, 1200.dp),
        )
    }

    @Test
    fun lyricsFrameClockRunsOnlyForTheVisibleOrIncomingLyricsPage() {
        assertFalse(playerLyricsAreActive(PlayerLayout.PORTRAIT, 0, 0))
        assertTrue(playerLyricsAreActive(PlayerLayout.PORTRAIT, 0, 1))
        assertTrue(playerLyricsAreActive(PlayerLayout.PORTRAIT, 1, 1))
        assertFalse(playerLyricsAreActive(PlayerLayout.COMPACT_LANDSCAPE, 0, 0))
        assertTrue(playerLyricsAreActive(PlayerLayout.COMPACT_LANDSCAPE, 1, 0))
        assertTrue(playerLyricsAreActive(PlayerLayout.WIDE_TWO_PANE, 0, 0))
    }

    @Test
    fun systemNavigationOnlyHidesForTheVisibleCompactLandscapePlayer() {
        assertTrue(playerHidesSystemNavigation(PlayerLayout.COMPACT_LANDSCAPE, true))
        assertFalse(playerHidesSystemNavigation(PlayerLayout.COMPACT_LANDSCAPE, false))
        assertFalse(playerHidesSystemNavigation(PlayerLayout.PORTRAIT, true))
        assertFalse(playerHidesSystemNavigation(PlayerLayout.WIDE_TWO_PANE, true))
    }

    @Test
    fun compactLandscapeKeepsFullArtworkAndUsesPortraitContentInset() {
        assertEquals(250.dp, compactLandscapeArtworkSize(
            paneWidth = 250.dp,
            availableHeight = 300.dp,
        ))
        assertEquals(194.dp, compactLandscapePaneContentWidth(250.dp))
        assertEquals(180.dp, compactLandscapeArtworkSize(
            paneWidth = 250.dp,
            availableHeight = 180.dp,
        ))
    }

    @Test
    fun compactLandscapeGivesTextMoreWidthAndAnchorsTheHeaderToControls() {
        val artworkPane = compactLandscapeArtworkPaneWidth(800.dp)
        assertEquals(360.dp, artworkPane)
        assertEquals(440.dp, 800.dp - artworkPane)
        assertEquals(320.dp, compactLandscapeArtworkSize(artworkPane, 320.dp))
        assertEquals(56.dp, compactLandscapeHeaderTop(400.dp, 52.dp, 200.dp))
        assertEquals(0.dp, compactLandscapeHeaderTop(200.dp, 52.dp, 200.dp))
        assertEquals(360.dp, compactLandscapeLyricsToggleStart(440.dp, 40.dp))
        assertEquals(260.dp, compactLandscapeLyricsToggleStart(320.dp, 40.dp))
    }

    @Test
    fun compactLandscapeBalancesOppositeHorizontalSafeInsets() {
        assertEquals(24.dp, compactLandscapeSidePadding(0.dp, 24.dp))
        assertEquals(0.dp, compactLandscapeSidePadding(24.dp, 0.dp))
        assertEquals(0.dp, compactLandscapeSidePadding(24.dp, 24.dp))
    }

    @Test
    fun widePortraitArtworkSharesContentWidthUnlessHeightIsInsufficient() {
        for (width in listOf(420, 500, 600, 800)) {
            val content = playerContentWidth(width.dp, PLAYER_PORTRAIT_CONTENT_MAX_WIDTH)
            assertEquals(content, fitPlayerArtworkSize(content, content + 32.dp))
            assertEquals(content - 1.dp, fitPlayerArtworkSize(content, content + 31.dp))
            assertEquals((width - 56).coerceAtMost(560).dp, content)
        }
        assertEquals(264.dp, playerContentWidth(320.dp, PLAYER_PORTRAIT_CONTENT_MAX_WIDTH))
        assertEquals(944.dp, playerUnboundedContentWidth(1000.dp))
    }

    @Test
    fun shortWindowsKeepReadableColumnsWhileArtworkShrinks() {
        val width = 400.dp
        val controls = playerContentWidth(width, PLAYER_PORTRAIT_CONTENT_MAX_WIDTH)
        val lyrics = playerContentWidth(width, 560.dp)
        val artwork = fitPlayerArtworkSize(controls, 200.dp)
        assertEquals(344.dp, controls)
        assertEquals(344.dp, lyrics)
        assertTrue(artwork < controls)
        assertEquals(560.dp, playerContentWidth(1000.dp, 560.dp))
        assertEquals(560.dp, fitPlayerArtworkSize(
            playerContentWidth(1000.dp, PLAYER_PORTRAIT_CONTENT_MAX_WIDTH), 1000.dp,
        ))
        assertEquals(0.dp, playerContentWidth(40.dp, 344.dp))
    }

    @Test
    fun playerControlGroupSpacingIsTwentyDpAcrossLayouts() {
        val portrait = playerVerticalSpacing(700.dp, 344.dp)
        assertEquals(12.dp, portrait.headerToArtwork)
        assertEquals(16.dp, portrait.artworkToProgress)
        assertEquals(32.dp, portrait.progressToPrimary)
        assertEquals(20.dp, portrait.controlGroup)
        assertEquals(32.dp, portrait.panelBottom)
        assertEquals(
            32.dp,
            playerVerticalSpacing(
                availableHeight = 700.dp,
                preferredArtworkSize = 344.dp,
                panelBottom = 32.dp,
            ).panelBottom,
        )

        val landscape = landscapePlayerSpacing()
        assertEquals(12.dp, landscape.headerToArtwork)
        assertEquals(12.dp, landscape.artworkToProgress)
        assertEquals(32.dp, landscape.progressToPrimary)
        assertEquals(20.dp, landscape.controlGroup)
        assertEquals(0.dp, landscape.panelBottom)

        assertEquals(20.dp, compactLandscapePlayerSpacing().controlGroup)
        assertEquals(344.dp, fitPlayerArtworkSize(344.dp, 376.dp))
        assertEquals(343.dp, fitPlayerArtworkSize(344.dp, 375.dp))
        assertEquals(0.dp, fitPlayerArtworkSize(344.dp, 32.dp))
    }

    @Test
    fun playerControlsBottomPaddingUsesTheSafeAreaWhenAvailable() {
        assertEquals(32.dp, playerControlsBottomPadding(0.dp))
        assertEquals(36.dp, playerControlsBottomPadding(24.dp))
    }

    @Test
    fun playerSpacingRemainsStableAcrossWindowHeights() {
        val expected = playerVerticalSpacing(0.dp, 344.dp)
        for (height in 1..1200) {
            val current = playerVerticalSpacing(height.dp, 344.dp)
            assertEquals(expected.headerToArtwork, current.headerToArtwork)
            assertEquals(expected.artworkToProgress, current.artworkToProgress)
            assertEquals(expected.progressToPrimary, current.progressToPrimary)
            assertEquals(expected.controlGroup, current.controlGroup)
            assertEquals(expected.panelBottom, current.panelBottom)
        }
    }
}
