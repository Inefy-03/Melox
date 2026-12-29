// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.melox.player.ui.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassButtonSurface
import top.yukonga.miuix.kmp.glass.GlassIconButton as MiuixGlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults as Defaults
import top.yukonga.miuix.kmp.glass.internal.LocalGlassHeaderContext
import top.yukonga.miuix.kmp.material.GlassDefaults as MaterialDefaults
import top.yukonga.miuix.kmp.material.GlassShape as MaterialShape
import top.yukonga.miuix.kmp.material.GlassShadows as MaterialShadows

@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    backdrop: Backdrop? = null,
    size: Dp = LocalGlassHeaderContext.current?.size ?: Defaults.ButtonSize,
    content: @Composable () -> Unit,
) {
    if (enabled) {
        MiuixGlassIconButton(onClick = onClick, modifier = modifier, backdrop = backdrop, size = size, content = content)
        return
    }
    val header = LocalGlassHeaderContext.current
    val consumer = header?.onButtonBackdropConsumerChange
    DisposableEffect(consumer) {
        consumer?.invoke(1)
        onDispose { consumer?.invoke(-1) }
    }
    GlassButtonSurface(
        backdrop = header?.buttonBackdrop ?: backdrop,
        surfaceAlpha = header?.alpha ?: 1f,
        style = header?.style ?: MaterialDefaults.Style,
        material = header?.material ?: Defaults.buttonMaterial(),
        underlayMaterial = header?.buttonUnderlayMaterial,
        fill = header?.fill ?: Defaults.buttonFill(),
        shape = header?.shape ?: MaterialShape(size / 2),
        size = size,
        stroke = if (header != null) header.stroke else Defaults.buttonStroke(),
        shadow = if (header != null) header.shadow else MaterialShadows.Regular,
        modifier = modifier.semantics { disabled() },
        headerContext = header,
        content = content,
    )
}
