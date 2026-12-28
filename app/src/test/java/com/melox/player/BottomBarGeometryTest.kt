package com.melox.player

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.ui.landscapeMiniPlayerBottomInsets
import com.melox.player.ui.LandscapeContentScale
import com.melox.player.ui.LandscapeDockEasing
import com.melox.player.ui.component.playback.FLOATING_MINI_PLAYER_BOTTOM_PADDING
import com.melox.player.ui.floatingBottomBarAvailableWidth
import com.melox.player.ui.floatingBottomBarSpring
import com.melox.player.ui.floatingMiniPlayerPadding
import com.melox.player.ui.floatingNavigationBarBottomPadding
import com.melox.player.ui.normalMiniPlayerBottomPadding
import com.melox.player.ui.remainingFloatingBottomPadding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import com.melox.player.ui.MiniPlayerChrome
import com.melox.player.model.BottomBarStyle
import org.junit.Test
import top.yukonga.miuix.kmp.upstream.glass.glassNavigationRailBottomInsets

class BottomBarGeometryTest {
    @Test
    fun progressiveBandUsesCollapsedBarAndMeasuredBottomContent() {
        for (scale in listOf(1f, 2f, 3f)) {
            val density = androidx.compose.ui.unit.Density(scale)
            val topInset = (24 * scale).toInt()
            // The compact layout reserves the stable status bar and measured bottom slot.
            for (bottom in listOf(0, 48, 104)) {
                val expected = ((24 + 52 + bottom + 10) * scale).toInt()
                assertEquals(expected, com.melox.player.ui.glass.GlassTopAppBarDefaults
                    .progressiveBandHeight(0, (bottom * scale).toInt(), topInset, 10.dp, density))
                val tallForeground = expected + (40 * scale).toInt()
                assertEquals(tallForeground + (10 * scale).toInt(), com.melox.player.ui.glass.GlassTopAppBarDefaults
                    .progressiveBandHeight(tallForeground, (bottom * scale).toInt(), topInset, 10.dp, density))
            }
        }
    }

    @Test
    fun glassPlaybackGeometryUsesTheFixedHeight() {
        val chrome = MiniPlayerChrome(
            style = BottomBarStyle.GLASS,
            backdrop = null,
            blurActive = false,
            liquidGlassActive = false,
            isDark = false,
            smallPlayerBar = true,
        )
        assertEquals(52.dp, com.melox.player.ui.component.playback.miniPlayerHeight(BottomBarStyle.GLASS, false))
        assertEquals(52.dp, chrome.height)
        assertEquals(26.dp, chrome.cornerRadius)
        assertEquals(36.dp, chrome.artworkSize)
        assertEquals(16.dp, chrome.glassArtworkStartPadding(circular = false))
        assertEquals(8.dp, chrome.glassArtworkStartPadding(circular = true))
        assertEquals(6.dp, chrome.glassArtworkCornerRadius)
        assertEquals(6.dp, chrome.artworkCornerRadius(circular = false))
        assertEquals(0.25f, chrome.contentFraction)
        assertEquals(52.dp, chrome.copy(smallPlayerBar = false).height)
        assertEquals(64.dp, chrome.copy(style = BottomBarStyle.LIQUID_GLASS, smallPlayerBar = false).height)
        for (compact in listOf(false, true)) {
            val landscapeGlass = chrome.copy(smallPlayerBar = compact, useIosLikeLayout = true)
            val iosLike = chrome.copy(style = BottomBarStyle.LIQUID_GLASS, smallPlayerBar = false)
            assertEquals(iosLike.height, landscapeGlass.height)
            assertEquals(iosLike.artworkSize, landscapeGlass.artworkSize)
            assertEquals(8.dp, landscapeGlass.artworkCornerRadius(circular = false))
            assertEquals(iosLike.artworkCornerRadius(circular = true), landscapeGlass.artworkCornerRadius(circular = true))
        }
    }

    @Test
    fun floatingPortraitWidthReservesSixteenDpOnEachSide() {
        assertEquals(358.dp, floatingBottomBarAvailableWidth(390.dp, 844.dp, 378.dp, 390.dp))
        assertEquals(796.dp, floatingBottomBarAvailableWidth(844.dp, 390.dp, 796.dp, 390.dp))
        assertEquals(1152.dp, floatingBottomBarAvailableWidth(1200.dp, 800.dp, 1152.dp, 800.dp))
    }

    @Test
    fun floatingNavigationUsesTheLargerOfTheCornerClearanceAndSystemInset() {
        assertEquals(21.dp, floatingNavigationBarBottomPadding(0.dp, 0.dp))
        assertEquals(12.dp, floatingNavigationBarBottomPadding(4.dp, 20.dp))
        assertEquals(19.dp, floatingNavigationBarBottomPadding(0.dp, 50.dp))
        assertEquals(28.dp, floatingNavigationBarBottomPadding(24.dp, 100.dp))
        assertEquals(48.dp, floatingNavigationBarBottomPadding(48.dp, 100.dp))
    }

    @Test
    fun iosLikeMiniPlayerPaddingStaysNonNegativeWhenBottomBarReturns() {
        val hiddenGap = with(Density(1f)) {
            remainingFloatingBottomPadding(24.dp, FLOATING_MINI_PLAYER_BOTTOM_PADDING)
        }
        val animation = TargetBasedAnimation(floatingBottomBarSpring<Dp>(), Dp.VectorConverter, hiddenGap, 0.dp)
        assertEquals(hiddenGap, floatingMiniPlayerPadding(animation.getValueFromNanos(0)).calculateBottomPadding())
        for (time in 0L..animation.durationNanos step 1_000_000L) {
            val gap = animation.getValueFromNanos(time)
            assertEquals(gap.coerceAtLeast(0.dp), floatingMiniPlayerPadding(gap).calculateBottomPadding())
        }
        assertEquals(0.dp, floatingMiniPlayerPadding(animation.getValueFromNanos(animation.durationNanos)).calculateBottomPadding())
    }

    @Test
    fun landscapeMiniPlayerAndGlassRailShareTheLargerOfSystemInsetAndTwelveDp() {
        for (density in listOf(Density(1f), Density(2.625f))) {
            with(density) {
                for (systemBottom in listOf(0.dp, 8.dp, 12.dp, 24.dp, 48.dp)) {
                    val windowInsets = WindowInsets(bottom = systemBottom.roundToPx(), top = 20.dp.roundToPx())
                    val railInsets = glassNavigationRailBottomInsets(windowInsets)
                    val miniPlayerInsets = landscapeMiniPlayerBottomInsets(railInsets)
                    val expected = maxOf(systemBottom.roundToPx(), 12.dp.roundToPx())
                    assertEquals(expected, railInsets.getBottom(this))
                    assertEquals(expected, miniPlayerInsets.getBottom(this) + FLOATING_MINI_PLAYER_BOTTOM_PADDING.roundToPx())
                    assertEquals(0, miniPlayerInsets.getTop(this))
                }
            }
        }
    }

    @Test
    fun floatingMiniPlayerAndNavigationEndAtTheSamePixel() {
        for (density in listOf(Density(1f), Density(1.5f), Density(2.625f), Density(3.5f))) {
            with(density) {
                for (clearance in listOf(12.dp, 20.9.dp, 21.dp, 24.dp, 28.dp, 48.dp)) {
                    val expectedBottom = clearance.roundToPx()
                    val playerPadding = FLOATING_MINI_PLAYER_BOTTOM_PADDING
                    val navigationShadowPadding = 10.dp
                    val glassBottom = remainingFloatingBottomPadding(clearance, 0.dp)
                    val playerBottom = remainingFloatingBottomPadding(clearance, playerPadding)
                    val iosLikeBottom = remainingFloatingBottomPadding(clearance, navigationShadowPadding)
                    assertEquals(expectedBottom, glassBottom.roundToPx())
                    assertEquals(expectedBottom, playerBottom.roundToPx() + playerPadding.roundToPx())
                    assertEquals(expectedBottom, iosLikeBottom.roundToPx() + navigationShadowPadding.roundToPx())
                }
            }
        }
    }

    @Test
    fun landscapeBottomBarSharesSingleScaleAndDocksWithHyperbolicEasing() {
        assertEquals(0.78f, LandscapeContentScale)
        assertEquals(0f, LandscapeDockEasing.transform(0f), 1e-6f)
        assertEquals(1f, LandscapeDockEasing.transform(1f), 2e-3f)
        assertTrue(LandscapeDockEasing.transform(0.5f) > LandscapeDockEasing.transform(0.25f))
        assertTrue(LandscapeDockEasing.transform(0.9f) > LandscapeDockEasing.transform(0.5f))
    }

    @Test
    fun landscapeCardBottomAlignedKeepsGlassPlaybackGeometry() {
        val chrome = MiniPlayerChrome(
            style = BottomBarStyle.GLASS,
            backdrop = null,
            blurActive = false,
            liquidGlassActive = false,
            isDark = false,
            cardBottomAligned = true,
        )
        assertTrue(chrome.cardBottomAligned)
        assertEquals(52.dp, chrome.height)
        assertEquals(26.dp, chrome.cornerRadius)
        assertEquals(36.dp, chrome.artworkSize)
        assertEquals(0.25f, chrome.contentFraction)
    }

    @Test
    fun normalPortraitRetainsSixDpAboveInsetsAndUsesTwentyFourWithoutInsets() {
        assertEquals(24.dp, normalMiniPlayerBottomPadding(390.dp, 844.dp, 0.dp) + 6.dp)
        assertEquals(30.dp, normalMiniPlayerBottomPadding(390.dp, 844.dp, 24.dp) + 6.dp)
    }

    @Test
    fun rotatedPhoneAndWideWindowShareSixteenDpZeroInsetFallback() {
        assertEquals(16.dp, normalMiniPlayerBottomPadding(844.dp, 390.dp, 0.dp) + 6.dp)
        assertEquals(16.dp, normalMiniPlayerBottomPadding(1200.dp, 800.dp, 0.dp) + 6.dp)
        assertEquals(16.dp, normalMiniPlayerBottomPadding(900.dp, 1600.dp, 0.dp) + 6.dp)
        for ((width, height) in listOf(844.dp to 390.dp, 1200.dp to 800.dp)) {
            assertEquals(24.dp, normalMiniPlayerBottomPadding(width, height, 24.dp) + 6.dp)
            assertEquals(48.dp, normalMiniPlayerBottomPadding(width, height, 48.dp) + 6.dp)
        }
    }
}
