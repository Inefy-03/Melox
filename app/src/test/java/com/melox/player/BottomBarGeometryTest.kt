package com.melox.player

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.ui.glassPortraitBottomPaddingPx
import com.melox.player.ui.landscapeMiniPlayerBottomInsets
import com.melox.player.ui.component.playback.FLOATING_MINI_PLAYER_BOTTOM_PADDING
import com.melox.player.ui.floatingBottomBarAvailableWidth
import com.melox.player.ui.floatingBottomBarBottomPadding
import com.melox.player.ui.floatingBottomBarSpring
import com.melox.player.ui.floatingMiniPlayerBottomPaddingWhenNavigationIsHidden
import com.melox.player.ui.floatingMiniPlayerPadding
import com.melox.player.ui.normalMiniPlayerBottomPadding
import com.melox.player.ui.component.liquid.floatingNavigationBarBottomPadding
import org.junit.Assert.assertEquals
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
        assertEquals(0.25f, chrome.contentFraction)
        assertEquals(52.dp, chrome.copy(smallPlayerBar = false).height)
        assertEquals(64.dp, chrome.copy(style = BottomBarStyle.LIQUID_GLASS, smallPlayerBar = false).height)
        for (compact in listOf(false, true)) {
            val landscapeGlass = chrome.copy(smallPlayerBar = compact, useIosLikeLayout = true)
            val iosLike = chrome.copy(style = BottomBarStyle.LIQUID_GLASS, smallPlayerBar = false)
            assertEquals(iosLike.height, landscapeGlass.height)
            assertEquals(iosLike.artworkSize, landscapeGlass.artworkSize)
        }
    }

    @Test
    fun floatingPortraitWidthReservesSixteenDpOnEachSide() {
        assertEquals(358.dp, floatingBottomBarAvailableWidth(390.dp, 844.dp, 378.dp, 390.dp))
        assertEquals(796.dp, floatingBottomBarAvailableWidth(844.dp, 390.dp, 796.dp, 390.dp))
        assertEquals(1152.dp, floatingBottomBarAvailableWidth(1200.dp, 800.dp, 1152.dp, 800.dp))
    }

    @Test
    fun floatingPlayerAndNavigationShareTheSuppliedVisibleBottomDistances() {
        for (inset in listOf(0.dp, 24.dp, 48.dp)) {
            val portraitDistance = if (inset > 0.dp) inset + 8.dp else 24.dp
            val landscapeDistance = if (inset > 0.dp) inset + 8.dp else 16.dp
            assertEquals(portraitDistance, floatingNavigationBarBottomPadding(inset))
            assertEquals(landscapeDistance, floatingBottomBarBottomPadding(inset))
            assertEquals(portraitDistance, floatingMiniPlayerBottomPaddingWhenNavigationIsHidden(inset, true) + 8.dp)
            assertEquals(landscapeDistance, floatingMiniPlayerBottomPaddingWhenNavigationIsHidden(inset, false) + 8.dp)
        }
    }

    @Test
    fun iosLikeMiniPlayerPaddingStaysNonNegativeWhenBottomBarReturns() {
        val hiddenGap = floatingMiniPlayerBottomPaddingWhenNavigationIsHidden(24.dp, isPortrait = true)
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
    fun glassMiniPlayerEndsAtTheVisibleNavigationBottomEdge() {
        for (density in listOf(Density(1f), Density(2.625f))) {
            with(density) {
                for (systemBottom in listOf(0, 24.dp.roundToPx(), 48.dp.roundToPx())) {
                    val expectedBottom = maxOf(24.dp.roundToPx(), systemBottom + 8.dp.roundToPx())
                    val playerPadding = FLOATING_MINI_PLAYER_BOTTOM_PADDING
                    assertEquals(expectedBottom, glassPortraitBottomPaddingPx(systemBottom, 0.dp))
                    assertEquals(expectedBottom, glassPortraitBottomPaddingPx(systemBottom, playerPadding) + playerPadding.roundToPx())
                }
            }
        }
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
