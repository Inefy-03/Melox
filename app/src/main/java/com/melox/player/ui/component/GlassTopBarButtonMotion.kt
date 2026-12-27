package com.melox.player.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.upstream.glass.barTransitionOutsets

private val LocalGlassTopBarButtonProgress = staticCompositionLocalOf<State<Float>?> { null }

/** The alternate-button motion from Miuix GlassTopAppBar, applied per control. */
@Composable
internal fun GlassTopBarButtonVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    exitAlignment: Alignment.Horizontal? = null,
    content: @Composable () -> Unit,
) {
    val parentProgress = LocalGlassTopBarButtonProgress.current
    AnimatedVisibility(
        visible = visible,
        modifier = if (visible) modifier.zIndex(1f) else modifier
            .then(if (exitAlignment == null) Modifier else Modifier.layout { measurable, constraints ->
                // Keep the outgoing controls anchored without reserving their width.
                val child = measurable.measure(constraints)
                layout(constraints.minWidth, child.height) {
                    child.place(exitAlignment.align(child.width, constraints.minWidth, layoutDirection), 0)
                }
            })
            .clearAndSetSemantics { }
            .focusProperties { canFocus = false }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            },
        enter = EnterTransition.None,
        exit = ExitTransition.None,
    ) {
        val progress = transition.animateFloat(
            transitionSpec = { GlassMotion.navShowHide() },
            label = "glassTopBarButtonVisibility",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        val buttonProgress = remember(parentProgress, progress) {
            derivedStateOf { (parentProgress?.value ?: 1f) * progress.value }
        }
        CompositionLocalProvider(LocalGlassTopBarButtonProgress provides buttonProgress, content = content)
    }
}

@Composable
internal fun Modifier.glassTopBarButtonTransition(): Modifier {
    val buttonProgress = LocalGlassTopBarButtonProgress.current ?: return this
    return glassBarVisibilityMotion(buttonProgress)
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
