package com.melox.player.util

import android.graphics.Bitmap
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.sqrt

internal fun blurBitmapWithBoxPasses(source: Bitmap, radius: Int, checkActive: () -> Unit = {}): Bitmap {
    checkActive()
    val width = source.width
    val height = source.height
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    val horizontalPixels = IntArray(pixels.size)
    var channelAverages = ByteArray(0)
    createRenderScriptBlurBoxSizes(radius).forEach { boxSize ->
        val boxRadius = boxSize / 2
        // Every sum is between zero and 255 times the window size.
        val averageCount = 255 * boxSize + 1
        if (channelAverages.size != averageCount) {
            channelAverages = ByteArray(averageCount) { sum -> (sum / boxSize).toByte() }
        }
        boxBlurHorizontal(
            source = pixels,
            destination = horizontalPixels,
            width = width,
            height = height,
            radius = boxRadius,
            channelAverages = channelAverages,
            checkActive = checkActive,
        )
        boxBlurVertical(
            source = horizontalPixels,
            destination = pixels,
            width = width,
            height = height,
            radius = boxRadius,
            channelAverages = channelAverages,
            checkActive = checkActive,
        )
    }

    checkActive()
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

internal fun createRenderScriptBlurBoxSizes(radius: Int): IntArray {
    val boundedRadius = radius.coerceIn(1, 25)
    val sigma = 0.4f * boundedRadius + 0.6f
    val passCount = 3
    val idealWidth = sqrt((12f * sigma * sigma / passCount) + 1f)
    var lowerWidth = floor(idealWidth).toInt()
    if (lowerWidth % 2 == 0) lowerWidth -= 1
    val upperWidth = lowerWidth + 2
    val lowerPassCount = round(
        (12f * sigma * sigma -
            passCount * lowerWidth * lowerWidth -
            4f * passCount * lowerWidth -
            3f * passCount) /
            (-4f * lowerWidth - 4f),
    ).toInt().coerceIn(0, passCount)
    return IntArray(passCount) { index ->
        if (index < lowerPassCount) lowerWidth else upperWidth
    }
}

private fun boxBlurHorizontal(
    source: IntArray,
    destination: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    channelAverages: ByteArray,
    checkActive: () -> Unit,
) {
    for (y in 0 until height) {
        checkActive()
        val rowOffset = y * width
        var alpha = 0
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -radius..radius) {
            val color = source[rowOffset + offset.coerceIn(0, width - 1)]
            alpha += color ushr 24 and 0xff
            red += color ushr 16 and 0xff
            green += color ushr 8 and 0xff
            blue += color and 0xff
        }
        for (x in 0 until width) {
            destination[rowOffset + x] = packAveragedArgb(
                alpha = alpha,
                red = red,
                green = green,
                blue = blue,
                channelAverages = channelAverages,
            )
            val removed = source[rowOffset + (x - radius).coerceIn(0, width - 1)]
            val added = source[rowOffset + (x + radius + 1).coerceIn(0, width - 1)]
            alpha += (added ushr 24 and 0xff) - (removed ushr 24 and 0xff)
            red += (added ushr 16 and 0xff) - (removed ushr 16 and 0xff)
            green += (added ushr 8 and 0xff) - (removed ushr 8 and 0xff)
            blue += (added and 0xff) - (removed and 0xff)
        }
    }
}

private fun boxBlurVertical(
    source: IntArray,
    destination: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    channelAverages: ByteArray,
    checkActive: () -> Unit,
) {
    for (x in 0 until width) {
        checkActive()
        var alpha = 0
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -radius..radius) {
            val color = source[offset.coerceIn(0, height - 1) * width + x]
            alpha += color ushr 24 and 0xff
            red += color ushr 16 and 0xff
            green += color ushr 8 and 0xff
            blue += color and 0xff
        }
        for (y in 0 until height) {
            destination[y * width + x] = packAveragedArgb(
                alpha = alpha,
                red = red,
                green = green,
                blue = blue,
                channelAverages = channelAverages,
            )
            val removed = source[(y - radius).coerceIn(0, height - 1) * width + x]
            val added = source[(y + radius + 1).coerceIn(0, height - 1) * width + x]
            alpha += (added ushr 24 and 0xff) - (removed ushr 24 and 0xff)
            red += (added ushr 16 and 0xff) - (removed ushr 16 and 0xff)
            green += (added ushr 8 and 0xff) - (removed ushr 8 and 0xff)
            blue += (added and 0xff) - (removed and 0xff)
        }
    }
}

private fun packAveragedArgb(
    alpha: Int,
    red: Int,
    green: Int,
    blue: Int,
    channelAverages: ByteArray,
): Int =
    (channelAverages[alpha].toInt() shl 24) or
        ((channelAverages[red].toInt() and 0xff) shl 16) or
        ((channelAverages[green].toInt() and 0xff) shl 8) or
        (channelAverages[blue].toInt() and 0xff)
