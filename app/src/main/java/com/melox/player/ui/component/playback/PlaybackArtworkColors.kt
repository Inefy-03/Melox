package com.melox.player.ui.component.playback

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces

private const val ARTWORK_SAMPLE_SIZE = 96
private const val ARTWORK_LIGHTNESS_THRESHOLD = 0.65f

internal fun playbackArtworkBackgroundIsDark(artworkColor: Color?, lightCoverage: Float?): Boolean? =
    lightCoverage?.let { it < 0.5f } ?: artworkColor?.let { !isLightArtworkColor(it) }

private fun isLightArtworkColor(color: Color): Boolean =
    color.convert(ColorSpaces.Oklab).red >= ARTWORK_LIGHTNESS_THRESHOLD

internal fun playbackArtworkLightCoverage(artworkCoverage: Float, edgeCoverage: Float?): Float =
    if (edgeCoverage == null) artworkCoverage else artworkCoverage * 0.6f + edgeCoverage * 0.4f

internal inline fun <T> withPlaybackArtworkSample(
    source: Bitmap,
    cropToSquare: Boolean = true,
    block: (Bitmap) -> T,
): T {
    val sampled = Bitmap.createBitmap(ARTWORK_SAMPLE_SIZE, ARTWORK_SAMPLE_SIZE, Bitmap.Config.ARGB_8888)
    val edge = minOf(source.width, source.height)
    val sourceRect = if (cropToSquare) {
        val left = (source.width - edge) / 2
        val top = (source.height - edge) / 2
        Rect(left, top, left + edge, top + edge)
    } else Rect(0, 0, source.width, source.height)
    try {
        Canvas(sampled).drawBitmap(
            source,
            sourceRect,
            Rect(0, 0, sampled.width, sampled.height),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        return block(sampled)
    } finally {
        sampled.recycle()
    }
}

internal data class PlaybackArtworkColors(val lightCoverage: Float, val edgeColor: Color?)

internal fun Bitmap.samplePlaybackArtworkColors(): PlaybackArtworkColors? {
    val step = ARTWORK_SAMPLE_SIZE / 32
    val edgeWidth = step * 3
    var light = 0
    var opaque = 0
    var lightEdge = 0
    var opaqueEdge = 0
    var edgeRed = 0f
    var edgeGreen = 0f
    var edgeBlue = 0f
    val row = IntArray(width)
    for (sampleY in step / 2 until height step step) {
        getPixels(row, 0, width, 0, sampleY, width, 1)
        for (sampleX in step / 2 until width step step) {
            val pixel = Color(row[sampleX])
            if (pixel.alpha < 0.5f) continue
            opaque++
            val isLight = isLightArtworkColor(pixel)
            if (isLight) light++
            if (sampleX < edgeWidth || sampleX >= width - edgeWidth ||
                sampleY < edgeWidth || sampleY >= height - edgeWidth
            ) {
                opaqueEdge++
                if (isLight) lightEdge++
                edgeRed += pixel.red
                edgeGreen += pixel.green
                edgeBlue += pixel.blue
            }
        }
    }
    if (opaque == 0) return null
    return PlaybackArtworkColors(
        lightCoverage = playbackArtworkLightCoverage(light.toFloat() / opaque, if (opaqueEdge > 0) {
            lightEdge.toFloat() / opaqueEdge
        } else null),
        edgeColor = if (opaqueEdge > 0) Color(edgeRed / opaqueEdge, edgeGreen / opaqueEdge, edgeBlue / opaqueEdge)
            else null,
    )
}
