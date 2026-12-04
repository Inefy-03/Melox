package com.melox.player.ui.screen.playback

import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MarqueeDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainWidth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.ceil
import kotlin.math.roundToInt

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

internal fun playerLyricsHeaderTextOffset(
    viewportWidth: Float,
    textWidth: Float,
    coverInset: Int,
    progress: Float,
    centerPreference: Float,
): Float {
    val inset = coverInset * progress
    val placedInset = inset.roundToInt()
    val fullWidth = viewportWidth + placedInset
    val playbackStart = (fullWidth - textWidth).coerceAtLeast(0f) * centerPreference / 2f
    // Interpolate the absolute start positions, then subtract the inset already applied by layout.
    return playbackStart * (1f - progress) + inset - placedInset
}

@Composable
internal fun Modifier.playerHeaderMarquee(
    enabled: Boolean,
    startOffset: (viewportWidth: Float, textWidth: Float) -> Float,
): Modifier {
    val density = LocalDensity.current
    var contentWidth by remember { mutableIntStateOf(0) }
    var viewportWidth by remember { mutableIntStateOf(0) }
    var distance by remember { mutableFloatStateOf(0f) }
    var offset by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(enabled, contentWidth, density) {
        if (!enabled || contentWidth == 0) return@LaunchedEffect
        val width = contentWidth
        do {
            snapshotFlow { viewportWidth }.first { it in 1 until width }
            delay(MarqueeDefaults.RepeatDelayMillis.toLong())
        } while (viewportWidth !in 1 until width)

        // A swipe changes the clip, while this pass keeps its speed and spacing.
        distance = width + (viewportWidth * PLAYER_HEADER_MARQUEE_SPACING_FRACTION).roundToInt().toFloat()
        val speed = with(density) { MarqueeDefaults.Velocity.toPx() }
        try {
            animate(
                initialValue = 0f,
                targetValue = distance,
                animationSpec = tween(ceil(distance * 1000f / speed).toInt(), easing = LinearEasing),
            ) { value, _ -> offset = value }
        } finally {
            offset = 0f
        }
    }

    // Clip each sliding track at its viewport before drawing the unbounded title.
    return drawWithContent {
        val direction = if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
        val availableSpace = size.width - contentWidth
        val start = if (direction > 0f) 0f else availableSpace
        val placement = if (offset == 0f) startOffset(size.width, contentWidth.toFloat()) else 0f
        val left = start + direction * (placement - offset)
        clipRect {
            if (left < size.width && left + contentWidth > 0f) {
                translate(left = left) { this@drawWithContent.drawContent() }
            }
            if (offset > 0f) {
                val repeatLeft = left + direction * distance
                if (repeatLeft < size.width && repeatLeft + contentWidth > 0f) {
                    translate(left = repeatLeft) { this@drawWithContent.drawContent() }
                }
            }
        }
    }.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        val width = constraints.constrainWidth(placeable.width)
        contentWidth = placeable.width
        viewportWidth = width
        layout(width, placeable.height) {
            placeable.placeWithLayer(0, 0)
        }
    }
}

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
