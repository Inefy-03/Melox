package com.melox.player.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.glass.GlassMotion

private const val HIDDEN_BAR_OFFSET_DP = 15f

internal fun <T> floatingBottomBarSpring() = GlassMotion.springOf<T>(0.82f, 0.3f)

/** Keep the backdrop consumers composed across the ActionBar enter and exit motion. */
@Composable
internal fun FloatingBottomBarVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    playerNavigationOffset: () -> Float,
    content: @Composable () -> Unit,
) {
    val transition = updateTransition(visible, label = "floatingBottomBar")
    val offset by transition.animateFloat(
        transitionSpec = { floatingBottomBarSpring() },
        label = "bottomBarOffset",
    ) { if (it) 0f else HIDDEN_BAR_OFFSET_DP }
    Box(
        modifier = modifier
            // The sliding layer overlaps the mini player as its layout reservation shrinks.
            .zIndex(if (visible) 0f else -1f)
            .layout { measurable, constraints ->
                // The bar is always measured at full size. Only its reservation shrinks.
                val bar = measurable.measure(constraints)
                val fraction = (1f - offset / HIDDEN_BAR_OFFSET_DP).coerceIn(0f, 1f)
                val reservedHeight = (bar.height * fraction).roundToInt()
                layout(bar.width, reservedHeight) {
                    // The navigation bar owns its scale, opacity and blur until the spring settles.
                    bar.placeRelativeWithLayer(0, reservedHeight - bar.height) {
                        translationY = offset.dp.toPx() + playerNavigationOffset()
                    }
                }
            },
    ) {
        content()
    }
}
