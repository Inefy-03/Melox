@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.melox.player.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import top.yukonga.miuix.kmp.basic.IconButtonDefaults
import androidx.compose.foundation.LocalIndication
import top.yukonga.miuix.kmp.utils.MiuixIndication
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import top.yukonga.miuix.kmp.glass.GlassButtonSurface
import top.yukonga.miuix.kmp.glass.internal.LocalGlassHeaderContext
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.glass.GlassIconButton as MiuixGlassIconButton

internal val LocalTopBarButtonHaptics = staticCompositionLocalOf { false }

@Composable
internal fun TopBarButtonHaptics(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalTopBarButtonHaptics provides true, content = content)
}

@Composable
internal fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    holdDownState: Boolean = false,
    backgroundColor: Color = Color.Unspecified,
    cornerRadius: Dp = IconButtonDefaults.CornerRadius,
    minHeight: Dp = IconButtonDefaults.MinHeight,
    minWidth: Dp = IconButtonDefaults.MinWidth,
    glassEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val buttonModifier = modifier.glassTopBarButtonTransition()
    val hapticFeedback = LocalHapticFeedback.current
    val topBarButtonHaptics = LocalTopBarButtonHaptics.current
    val onClickWithHaptic = {
        if (topBarButtonHaptics) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
        }
        onClick()
    }
    // Custom/no indication and display-only wrappers retain their original interaction owner.
    if (glassEnabled && !holdDownState && LocalIndication.current is MiuixIndication) {
        if (topBarButtonHaptics) {
            if (enabled) {
                MiuixGlassIconButton(onClick = onClickWithHaptic, modifier = buttonModifier, content = content)
            } else {
                DisabledGlassTopBarButton(buttonModifier, content)
            }
            return
        }
        com.melox.player.ui.glass.GlassIconButton(
            onClick = onClickWithHaptic,
            modifier = buttonModifier,
            enabled = enabled,
            content = content,
            size = maxOf(minHeight, minWidth),
            // The root scene includes this button; only the separate wallpaper layer is safe here.
            backdrop = if (com.melox.player.ui.component.LocalGlassTopBackdrop.current == null) LocalPageSurfaceBackdrop.current else null,
        )
        return
    }
    MiuixIconButton(
        onClick = onClickWithHaptic,
        modifier = buttonModifier,
        enabled = enabled,
        holdDownState = holdDownState,
        backgroundColor = backgroundColor,
        cornerRadius = cornerRadius,
        minHeight = minHeight,
        minWidth = minWidth,
        content = content,
    )
}

@Composable
private fun DisabledGlassTopBarButton(modifier: Modifier, content: @Composable () -> Unit) {
    val header = LocalGlassHeaderContext.current
    if (header == null) {
        com.melox.player.ui.glass.GlassIconButton(
            onClick = {},
            modifier = modifier,
            enabled = false,
            content = content,
        )
        return
    }
    val backdropConsumer = header.onButtonBackdropConsumerChange
    DisposableEffect(backdropConsumer) {
        backdropConsumer?.invoke(1)
        onDispose { backdropConsumer?.invoke(-1) }
    }
    val shadowAlpha = remember(header.alpha, header.materialProgress) {
        { header.alpha * header.materialProgress.value }
    }
    GlassButtonSurface(
        backdrop = header.buttonBackdrop,
        floating = header.floating,
        surfaceAlpha = header.alpha,
        shadowAlpha = shadowAlpha,
        style = header.style,
        material = header.material,
        underlayMaterial = header.buttonUnderlayMaterial,
        fill = header.fill,
        shape = header.shape,
        size = header.size,
        stroke = header.stroke,
        shadow = header.shadow,
        modifier = modifier.semantics { disabled() },
        sharedProgress = header.materialProgress,
        sharedKeepMaterial = header.keepMaterial,
        content = content,
    )
}
