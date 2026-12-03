package com.melox.player.ui.screen.playback

import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.tween
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection

internal const val PLAYER_TEXT_ALIGNMENT_DURATION_MS = 240

internal fun playerTextAlignmentSpec() = tween<Float>(
    durationMillis = PLAYER_TEXT_ALIGNMENT_DURATION_MS,
    easing = EaseInOut,
)

internal fun playerTextAlignmentOffset(
    lineLeft: Float,
    lineRight: Float,
    containerWidth: Float,
    progress: Float,
    endAligned: Boolean = false,
    centerOffsetPx: Float = 0f,
    edgeFadePx: Float = 0f,
): Float {
    if (endAligned) return containerWidth - lineRight
    if (progress == 0f) return 0f
    val lineWidth = lineRight - lineLeft
    val centeredStart = (containerWidth - lineWidth) / 2f
    // Keep the text clear of the header's edge fade when shifting the center.
    val shiftLimit = (centeredStart - edgeFadePx).coerceAtLeast(0f)
    val shift = centerOffsetPx.coerceIn(-shiftLimit, shiftLimit)
    return (centeredStart + shift - lineLeft) * progress
}

internal fun playerMarqueeAlignmentWidth(viewportWidth: Float, lineWidth: Float): Float =
    maxOf(viewportWidth, lineWidth)

internal fun Modifier.animatedPlayerTextAlignment(
    layout: TextLayoutResult?,
    progress: State<Float>,
    viewportInsetPx: Float = 0f,
    endAligned: Boolean = false,
    centerOffsetPx: Float = 0f,
): Modifier {
    if (layout == null || layout.lineCount == 0) return this
    return drawWithCache {
        val lines = Array(layout.lineCount) { index ->
            Rect(
                layout.getLineLeft(index), layout.getLineTop(index),
                layout.getLineRight(index), layout.getLineBottom(index),
            )
        }
        onDrawWithContent {
            val fraction = if (endAligned) 0f else progress.value
            val physicalCenterOffset = if (layoutDirection == LayoutDirection.Rtl) -centerOffsetPx else centerOffsetPx
            for (line in lines) {
                val containerWidth = if (viewportInsetPx > 0f) {
                    playerMarqueeAlignmentWidth(size.width - viewportInsetPx, line.width)
                } else size.width
                val offset = playerTextAlignmentOffset(
                    line.left, line.right, containerWidth, fraction, endAligned,
                    centerOffsetPx = physicalCenterOffset,
                    edgeFadePx = viewportInsetPx,
                )
                withTransform({
                    translate(left = offset)
                    clipRect(-size.width, line.top, size.width * 2f, line.bottom)
                }) { this@onDrawWithContent.drawContent() }
            }
        }
    }
}
