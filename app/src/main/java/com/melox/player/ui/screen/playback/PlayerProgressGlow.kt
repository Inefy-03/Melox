package com.melox.player.ui.screen.playback

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.melox.player.R

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class PlayerProgressGlow(context: Context) {
    private val shader = RuntimeShader(ProgressHeadShader).apply {
        val head = BitmapFactory.decodeResource(context.resources, R.drawable.player_progress_head_glow)
        val texture = BitmapShader(head, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
        }
        setInputShader("headTexture", texture)
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = this@PlayerProgressGlow.shader }
    private var lastTrackWidth = Float.NaN
    private var lastTrackHeight = Float.NaN
    private var lastTextureLeft = Float.NaN
    private var lastTextureTop = Float.NaN
    private var lastAlpha = Float.NaN
    private var lastTint = Color.Unspecified
    private var lastRtl: Boolean? = null

    fun draw(scope: DrawScope, progress: Float, trackHeight: Float, alpha: Float, tint: Color, rtl: Boolean) {
        with(scope) {
            if (alpha <= 0f || trackHeight <= 0f || size.width <= 0f || size.height <= 0f) return
            val height = trackHeight.coerceAtMost(size.width)
            val textureScale = height / 6f
            val headCenter = height / 2f + (size.width - height) * progress.coerceIn(0f, 1f)
            val textureLeft = headCenter - 52f * textureScale
            val textureTop = (size.height - 38f * textureScale) / 2f
            val textureWidth = 75f * textureScale
            val drawLeft = if (rtl) size.width - textureLeft - textureWidth else textureLeft
            if (lastTrackWidth != size.width) {
                shader.setFloatUniform("trackWidth", size.width)
                lastTrackWidth = size.width
            }
            if (lastTrackHeight != height) {
                shader.setFloatUniform("textureScale", textureScale)
                shader.setFloatUniform("startFadeWidth", height * (75f / 38f) * 1.5f)
                lastTrackHeight = height
            }
            if (lastTextureLeft != textureLeft || lastTextureTop != textureTop) {
                shader.setFloatUniform("textureOrigin", textureLeft, textureTop)
                lastTextureLeft = textureLeft
                lastTextureTop = textureTop
            }
            if (lastAlpha != alpha) {
                shader.setFloatUniform("headAlpha", alpha)
                lastAlpha = alpha
            }
            if (lastTint != tint) {
                shader.setFloatUniform("tint", tint.red, tint.green, tint.blue)
                lastTint = tint
            }
            if (lastRtl != rtl) {
                shader.setIntUniform("rtl", if (rtl) 1 else 0)
                lastRtl = rtl
            }
            drawIntoCanvas {
                it.nativeCanvas.drawRect(
                    drawLeft, textureTop, drawLeft + textureWidth, textureTop + 38f * textureScale, paint,
                )
            }
        }
    }
}

private const val ProgressHeadShader = """
uniform shader headTexture;
uniform float trackWidth;
uniform float2 textureOrigin;
uniform float textureScale;
uniform float startFadeWidth;
uniform float headAlpha;
uniform float3 tint;
uniform int rtl;

half4 main(float2 coord) {
    float distanceAlongTrack = rtl == 1 ? trackWidth - coord.x : coord.x;
    float2 textureCoord = (float2(distanceAlongTrack, coord.y) - textureOrigin) / textureScale;
    float startFade = smoothstep(0.0, startFadeWidth, distanceAlongTrack);
    half4 head = headTexture.eval(textureCoord);
    return half4(head.rgb * tint, head.a) * (startFade * headAlpha);
}
"""
