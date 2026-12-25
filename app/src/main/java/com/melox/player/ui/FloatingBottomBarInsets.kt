package com.melox.player.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.utils.getRoundedCorner

internal val PortraitFloatingNavigationGutter = 16.dp

@Composable
internal fun rememberFloatingBottomBarClearance(): State<Dp> {
    val density = LocalDensity.current
    val cornerRadius = getRoundedCorner()
    val navigationBars = WindowInsets.navigationBars
    val displayCutout = WindowInsets.displayCutout
    val captionBar = WindowInsets.captionBar
    val captionBottom = animateDpAsState(
        targetValue = with(density) { captionBar.getBottom(this).coerceAtLeast(0).toDp() },
        animationSpec = tween(durationMillis = 300),
        label = "floatingNavigationCaptionInset",
    )
    return remember(density, cornerRadius, navigationBars, displayCutout, captionBottom) {
        derivedStateOf {
            with(density) {
                val systemBottom = maxOf(navigationBars.getBottom(this), displayCutout.getBottom(this), captionBottom.value.roundToPx())
                floatingNavigationBarBottomPadding(systemBottom.toDp(), cornerRadius).roundToPx().toDp()
            }
        }
    }
}

// Match the corner-based floating clearance in Miuix ac88df87.
internal fun floatingNavigationBarBottomPadding(systemBottomInset: Dp, cornerRadius: Dp): Dp {
    val minimum = if (cornerRadius <= 0.dp) 21.dp else (cornerRadius * 0.38f).coerceIn(12.dp, 28.dp)
    return maxOf(systemBottomInset, minimum)
}

internal fun Density.remainingFloatingBottomPadding(clearance: Dp, existingPadding: Dp): Dp =
    (clearance.roundToPx() - existingPadding.roundToPx()).coerceAtLeast(0).toDp()
