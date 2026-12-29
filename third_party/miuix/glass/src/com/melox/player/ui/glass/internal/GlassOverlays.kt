// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.melox.player.ui.glass.internal

import android.os.Build
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.LayoutDirection
import com.melox.player.ui.glass.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import com.melox.player.ui.glass.GlassStyle
import top.yukonga.miuix.kmp.material.RuntimeShader
import top.yukonga.miuix.kmp.material.setGlassSilhouetteUniforms
import top.yukonga.miuix.kmp.material.asBrush
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sqrt

private const val LIGHT_REF_X = 0.5f
private const val LIGHT_REF_Y = 0.7f

/**
 * Shared shader instances require every uniform to be set immediately before each draw.
 */
private val maskShader: RuntimeShader? by lazy {
    if (isRuntimeShaderSupported()) RuntimeShader(GLASS_MASK_SHADER) else null
}

private val rimShader: RuntimeShader? by lazy {
    if (isRuntimeShaderSupported()) RuntimeShader(GLASS_RIM_SHADER) else null
}

/**
 * Draws rim lighting at full resolution.
 *
 * @param shape Surface shape.
 * @param layoutDirection Resolves the shape's start and end corners.
 * @param style Rim geometry and lighting.
 * @param surface Surface color used beneath the rim.
 * @param alpha Surface opacity multiplier.
 */
internal fun DrawScope.drawGlassRim(
    shape: GlassShape,
    layoutDirection: LayoutDirection,
    style: GlassStyle,
    surface: Color,
    alpha: Float,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val shader = rimShader ?: return
    if (alpha <= 0f || size.width <= 0f || size.height <= 0f) return
    if (style.background.unShade >= 0.999f) return

    // Tiny surfaces take precedence over the nominal minimum band width.
    val edge = (style.edge.width * density / GlassDefaults.SourceDensity)
        .coerceAtLeast(1f)
        .coerceAtMost(size.minDimension * 0.5f)

    shader.setGlassSilhouetteUniforms(shape, layoutDirection, size, this)
    shader.setFloatUniform("in_rimEdge", edge, style.edge.pow.coerceAtLeast(0.01f), alpha, 0f)
    shader.setFloatUniform(
        "in_lightDir",
        style.light.directionX,
        style.light.directionY,
        style.light.directionZ,
        style.light.angleRange * PI.toFloat(),
    )
    shader.setFloatUniform("in_lightAmt", style.light.intensity, style.light.oppositeIntensity, 0f, 0f)
    shader.setFloatUniform("in_surface", surface.red, surface.green, surface.blue, 1f)

    drawRect(brush = shader.asBrush(), blendMode = BlendMode.Plus)
}

/**
 * Trims the surface to [shape] at full resolution.
 *
 * @param shape The silhouette to cut to.
 * @param layoutDirection Resolves the shape's start and end corners.
 */
internal fun DrawScope.drawGlassMask(shape: GlassShape, layoutDirection: LayoutDirection) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val shader = maskShader ?: return
    if (size.width <= 0f || size.height <= 0f) return
    shader.setGlassSilhouetteUniforms(shape, layoutDirection, size, this)
    drawRect(brush = shader.asBrush(), blendMode = BlendMode.DstIn)
}
