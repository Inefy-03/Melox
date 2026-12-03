package com.melox.player.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.material.RuntimeShader
import top.yukonga.miuix.kmp.material.asBrush
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

@Composable
internal fun BoxScope.WelcomeGlow(
    dark: Boolean,
    animate: Boolean,
    centerY: () -> Float?,
    alpha: () -> Float,
) {
    if (!isRuntimeShaderSupported()) return
    val shader = remember { runCatching { RuntimeShader(WelcomeLightShader) }.getOrNull() } ?: return
    val brush = remember(shader) { shader.asBrush() }
    var seconds by remember { mutableFloatStateOf(if (animate) 0f else 1.2f) }
    LaunchedEffect(dark, animate) {
        if (!animate) return@LaunchedEffect
        val start = withFrameNanos { it }
        val offset = seconds
        while (isActive && (!dark || seconds < 1f / 0.9f)) {
            withFrameNanos { seconds = offset + (it - start) / 1e9f }
        }
    }
    BoxWithConstraints(Modifier.matchParentSize()) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        if (width <= 0f || height <= 0f) return@BoxWithConstraints

        // Like the reference glow, rasterize the soft field at one fifth of each dimension.
        Spacer(
            Modifier.align(Alignment.Center).fillMaxSize(0.2f).graphicsLayer {
                scaleX = width / size.width.coerceAtLeast(1f)
                scaleY = height / size.height.coerceAtLeast(1f)
                this.alpha = alpha() * if (dark) 0.6f else 0.9f
                compositingStrategy = CompositingStrategy.Offscreen
            }.drawWithCache {
                shader.setFloatUniform("viewport", size.width, size.height)
                shader.setFloatUniform("darkMode", if (dark) 1f else 0f)
                onDrawBehind {
                    if (size.isEmpty() || (dark && seconds >= 1f / 0.9f)) return@onDrawBehind
                    shader.setFloatUniform("elapsed", seconds)
                    shader.setFloatUniform("originY", centerY()?.div(height) ?: 0.5f)
                    drawRect(brush)
                    if (!dark) drawRect(Color.White, alpha = 0.15f)
                }
            },
        )
    }
}

private const val WelcomeLightShader = """
    uniform float2 viewport;
    uniform float elapsed;
    uniform float originY;
    uniform float darkMode;

    float3 gradientAt(float3 vertex) {
        float3 seed = fract(vertex * float3(0.1031, 0.11369, 0.13787));
        seed += dot(seed, seed.yxz + 19.19);
        return 2.0 * fract((seed.xxy + seed.yzz) * seed.zyx) - 1.0;
    }

    float contribution(float3 corner, float3 offset) {
        float falloff = max(0.6 - dot(offset, offset), 0.0);
        falloff *= falloff;
        return falloff * falloff * dot(offset, gradientAt(corner));
    }

    float field(float3 point) {
        float3 cell = floor(point + (point.x + point.y + point.z) / 3.0);
        float3 local = point - cell + (cell.x + cell.y + cell.z) / 6.0;
        float3 order = step(local.yzx, local);
        float3 first = order * (1.0 - order.zxy);
        float3 second = 1.0 - order.zxy * (1.0 - order);
        return 31.316 * (
            contribution(cell, local) +
            contribution(cell + first, local - first + 1.0 / 6.0) +
            contribution(cell + second, local - second + 1.0 / 3.0) +
            contribution(cell + 1.0, local - 0.5)
        );
    }

    float3 mixLight(float3 a, float3 b, float amount) {
        const float3x3 toCone = float3x3(
            0.4121656120, 0.2118591070, 0.0883097947,
            0.5362752080, 0.6807189584, 0.2818474174,
            0.0514575653, 0.1074065790, 0.6302613616
        );
        const float3x3 fromCone = float3x3(
            4.0767245293, -1.2681437731, -0.0041119885,
            -3.3072168827, 2.6093323231, -0.7034763098,
            0.2307590544, -0.3411344290, 1.7068625689
        );
        float3 roots = mix(pow(toCone * a, float3(1.0 / 3.0)), pow(toCone * b, float3(1.0 / 3.0)), amount);
        roots *= 1.0 + 0.2 * amount * (1.0 - amount);
        return fromCone * (roots * roots * roots);
    }

    half4 main(float2 pixel) {
        float scale = max(viewport.x, viewport.y);
        float2 uv = pixel / scale;
        float2 origin = float2(viewport.x * 0.5, viewport.y * originY) / scale;
        float distance = length(uv - origin);
        float clock = elapsed * 0.9;
        float wave = min(clock / max(1.4 - 0.4 * clock, 1.0), 1.0);
        float bandPosition = clamp((wave - distance) / 0.4, 0.0, 1.0);
        float band = 4.0 * bandPosition * (1.0 - bandPosition);
        band = clock < 1.0 ? band * band * band : 0.0;
        float3 hue = 0.5 + 0.5 * cos(6.2831853 * (bandPosition + float3(0.25, 0.35, 0.45)));
        float maskTime = min(clock - 0.3, 1.0);
        float radius = 1.0 - (1.0 - maskTime) * (1.0 - maskTime);
        float mask = 1.0 - smoothstep(radius - 0.3, radius + 0.3, distance);

        if (darkMode > 0.5) {
            float envelope = smoothstep(0.0, 0.12, wave) * (1.0 - smoothstep(0.72, 1.0, wave));
            float opacity = 0.55 * band * mask * envelope;
            return half4(hue * opacity, opacity);
        }

        float light = clamp(0.5 + 0.5 * field(float3(uv, elapsed * 0.4) * 1.3), 0.25, 1.0);
        float tone = 0.3 + 0.56 * clamp((0.2 + 0.5 * field(float3(uv, elapsed * 0.49) * 0.82)) / 0.7, 0.0, 1.0);
        float3 warm = float3(0.961, 0.157, 0.157);
        float3 middle = float3(0.604, 0.659, 0.961);
        float3 cool = float3(0.302, 0.29, 0.843);
        float3 base = tone < 0.47
            ? mixLight(warm, middle, tone / 0.47)
            : mixLight(middle, cool, (tone - 0.47) / 0.53);
        float3 glow = hue * band;
        float3 rgb = 1.0 - (1.0 - base) * (1.0 - light) * (1.0 - glow) + 0.04 * glow;
        return half4(clamp(rgb * mask, 0.0, 1.0), 1.0);
    }
"""
