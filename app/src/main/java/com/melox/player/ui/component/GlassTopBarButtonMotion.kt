@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.melox.player.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import top.yukonga.miuix.kmp.glass.internal.LocalGlassTopAppBarButtonProgress
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import top.yukonga.miuix.kmp.glass.rememberVisibilityPressGuard
import top.yukonga.miuix.kmp.glass.internal.LocalGlassHeaderContext
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.glass.barTransitionOutsets

/** The alternate-button motion from Miuix GlassTopAppBar, applied per control. */
@Composable
internal fun GlassTopBarButtonVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    exitAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable () -> Unit,
) {
    val pressGuard = rememberVisibilityPressGuard(visible)
    AnimatedVisibility(
        visible = visible,
        modifier = if (visible) modifier.zIndex(1f) else modifier
            .layout { measurable, constraints ->
                // Keep the outgoing controls anchored without reserving their width.
                val child = measurable.measure(constraints)
                layout(constraints.minWidth, child.height) {
                    child.place(exitAlignment.align(child.width, constraints.minWidth, layoutDirection), 0)
                }
            }
            .clearAndSetSemantics { }
            .focusProperties { canFocus = false },
        enter = EnterTransition.None,
        exit = ExitTransition.None,
    ) {
        val progress = transition.animateFloat(
            transitionSpec = { GlassMotion.navShowHide() },
            label = "glassTopBarButtonVisibility",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        val density = LocalDensity.current
        val shadow = LocalGlassHeaderContext.current?.shadow
        val bounds = remember(density, shadow) { with(density) { barTransitionOutsets(shadow) } }
        Box(pressGuard.graphicsLayer {
            alpha = progress.value.coerceIn(0f, 1f)
            outsets = if (alpha < 1f) bounds else LayerOutsets.Zero
        }) {
            CompositionLocalProvider(LocalGlassTopAppBarButtonProgress provides progress, content = content)
        }
    }
}

@Composable
internal fun Modifier.glassBarVisibilityMotion(buttonProgress: State<Float>): Modifier {
    val density = LocalDensity.current
    val effectsSupported = isRuntimeShaderSupported()
    val shadowOutsets = remember(density) { with(density) { barTransitionOutsets(GlassShadows.Regular) } }
    return Modifier.graphicsLayer {
        val progress = buttonProgress.value.coerceIn(0f, 1f)
        val scale = GlassMotion.NAV_HIDE_SCALE + (1f - GlassMotion.NAV_HIDE_SCALE) * progress
        scaleX = scale
        scaleY = scale
        alpha = progress
        val blur = ((1f - progress) * GlassMotion.NAV_HIDE_BLUR_DP).dp.toPx()
        renderEffect = if (effectsSupported && blur > 0.5f) BlurEffect(blur, blur, TileMode.Decal) else null
        outsets = if (progress < 1f) shadowOutsets else LayerOutsets.Zero
    }.then(this)
}
