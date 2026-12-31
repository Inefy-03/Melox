// SPDX-License-Identifier: Apache-2.0
package com.melox.player.ui.screen.playback

import android.graphics.Typeface
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyLayoutScrollScope
import com.melox.player.ui.component.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocaleList
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.utils.overScrollVertical
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.LyricAnimationMode
import com.melox.player.model.LyricInterlude
import com.melox.player.model.LyricLine
import com.melox.player.model.LyricPlaybackFrame
import com.melox.player.model.LyricWord
import com.melox.player.model.LyricAlignment
import com.melox.player.model.LyricAuxiliaryText
import com.melox.player.model.LyricsDocument
import com.melox.player.model.PlaybackUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.abs
import java.util.Locale
import kotlin.math.cos
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.utils.MiuixIndication

private const val LYRIC_EDGE_FADE_DP = 100f
private const val LYRIC_ANIMATION_BLEED_DP = 8f
internal const val LYRIC_INACTIVE_TEXT_ALPHA = 0.4f
internal const val LYRICS_MANUAL_FOLLOW_RESUME_DELAY_MS = 5_000L
private const val LYRIC_BLUR_ANIMATION_DURATION_MS = 300
internal const val LYRIC_PRIMARY_FONT_SIZE_SP = 24f
internal const val LYRIC_PRIMARY_LINE_HEIGHT_SP = 28f
internal const val LYRIC_ROMANIZATION_FONT_SIZE_SP = 14f
internal const val LYRIC_ROMANIZATION_LINE_HEIGHT_SP = 16f
internal const val LYRIC_INLINE_READING_FONT_SIZE_SP = 12f
internal const val LYRIC_TRANSLATION_FONT_SIZE_SP = LYRIC_PRIMARY_FONT_SIZE_SP * 0.75f
internal const val LYRIC_TRANSLATION_LINE_HEIGHT_SP = 22f
internal const val LYRIC_TRANSLATION_GAP_DP = 2f
private val LyricLayerPaint = Paint()
internal val LyricLineHeightStyle = LineHeightStyle(
    LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None, LineHeightStyle.Mode.Minimum,
)

@Composable
internal fun rememberLyricFontFamily(weight: Int): FontFamily = remember(weight) {
    FontFamily(Typeface.create(Typeface.DEFAULT, weight.coerceIn(1, 1000), false))
}

internal fun lyricEdgeFadeHeights(showBottomFade: Boolean): Pair<Float, Float> =
    LYRIC_EDGE_FADE_DP to if (showBottomFade) LYRIC_EDGE_FADE_DP else 0f

internal fun lyricCenterScrollDelta(
    itemOffset: Int,
    anchorFromItemTopPx: Float,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    centerOffsetPx: Float = 0f,
): Float = itemOffset + anchorFromItemTopPx -
    ((viewportStartOffset + viewportEndOffset) / 2f + centerOffsetPx)

internal fun lyricTargetScrollOffset(
    anchorFromItemTopPx: Float,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    centerOffsetPx: Float = 0f,
): Int = -(
    (viewportStartOffset + viewportEndOffset) / 2f +
        centerOffsetPx -
        anchorFromItemTopPx
    ).roundToInt()

private val FirstMainLyricLineBottom = HorizontalAlignmentLine(::minOf)

private fun Modifier.firstMainLyricLineBottom(lineBottom: () -> Float?): Modifier =
    layout { measurable, constraints ->
        val text = measurable.measure(constraints)
        val alignmentLines = lineBottom()?.let {
            mapOf<AlignmentLine, Int>(FirstMainLyricLineBottom to it.roundToInt())
        }.orEmpty()
        layout(text.width, text.height, alignmentLines) { text.place(0, 0) }
    }

internal fun lyricBlurRadiusTarget(
    lyricBlurEnabled: Boolean,
    distanceFromFocus: Int,
    isUserBrowsingLyrics: Boolean,
): Float = if (
    lyricBlurEnabled && distanceFromFocus > 0 && !isUserBrowsingLyrics
) {
    distanceFromFocus * 3f
} else {
    0f
}

internal fun lyricRowIntersectsViewport(
    top: Float,
    height: Int,
    viewportHeight: Int,
    topOutset: Float,
    bottomOutset: Float,
): Boolean = viewportHeight <= 0 ||
    (top - topOutset < viewportHeight + 1f && top + height + bottomOutset > -1f)

internal fun lyricTranslationAlpha(lineAlpha: Float): Float = (
    LYRIC_INACTIVE_TEXT_ALPHA / lineAlpha.coerceAtLeast(LYRIC_INACTIVE_TEXT_ALPHA)
).coerceIn(0f, 1f)

internal fun lyricLineLayerAlpha(
    lineAlpha: Float,
    usesWordProgress: Boolean,
): Float = if (usesWordProgress) 1f else lineAlpha

internal fun lyricWordProgressActiveAlpha(
    lineAlpha: Float,
    usesWordProgress: Boolean,
): Float = if (usesWordProgress) lineAlpha else 1f

internal fun lyricSeekPositionIsApplied(
    currentPositionMs: Long,
    seekPositionMs: Long,
): Boolean = abs(currentPositionMs - seekPositionMs) <= 250L

internal const val LYRIC_SEEK_ACK_TIMEOUT_MS = 1_500L

internal fun lyricSeekRequestIsAcknowledged(
    requestKey: Int,
    positionUpdateAnchorElapsedRealtimeMs: Long,
    positionUpdateElapsedRealtimeMs: Long,
    currentPositionMs: Long,
    seekPositionMs: Long,
    discontinuityAnchor: Long,
    discontinuityRevision: Long,
): Boolean {
    if (requestKey == 0) return false
    return discontinuityRevision > discontinuityAnchor &&
        positionUpdateElapsedRealtimeMs >= positionUpdateAnchorElapsedRealtimeMs &&
        lyricSeekPositionIsApplied(currentPositionMs, seekPositionMs)
}

internal fun lyricPlaybackPositionMs(
    positionMs: Long,
    positionUpdateElapsedRealtimeMs: Long,
    nowElapsedRealtimeMs: Long,
    isPlaying: Boolean,
    playbackSpeed: Float,
): Long {
    val basePositionMs = positionMs.coerceAtLeast(0L)
    if (!isPlaying || positionUpdateElapsedRealtimeMs <= 0L) return basePositionMs
    val elapsedMs = (nowElapsedRealtimeMs - positionUpdateElapsedRealtimeMs).coerceAtLeast(0L)
    val validSpeed = playbackSpeed.takeIf { it.isFinite() && it > 0f } ?: 1f
    return (basePositionMs + elapsedMs * validSpeed)
        .roundToLong()
        .coerceAtLeast(0L)
}

internal fun stabilizedLyricPlaybackPositionMs(
    previousPositionMs: Double,
    sampledPositionMs: Long,
    frameAdvanceNanos: Long,
    playbackSpeed: Float,
): Double {
    // Drop an unobserved frame interval without rolling back a still-continuous transport.
    if (frameAdvanceNanos > 250_000_000L) return maxOf(previousPositionMs, sampledPositionMs.toDouble(), 0.0)
    val validSpeed = playbackSpeed.takeIf { it.isFinite() && it > 0f } ?: 1f
    val frameAdvancedPositionMs = previousPositionMs.coerceAtLeast(0.0) +
        frameAdvanceNanos.coerceAtLeast(0L) / 1_000_000.0 * validSpeed
    return maxOf(
        sampledPositionMs.coerceAtLeast(0L).toDouble(),
        frameAdvancedPositionMs,
    )
}

internal fun lyricSeekUsesAnimatedCentering(
    hasPositionedInitialFocus: Boolean,
    centerOffsetUnchanged: Boolean,
    isPreviewing: Boolean = false,
    active: Boolean = true,
): Boolean = hasPositionedInitialFocus && centerOffsetUnchanged && !isPreviewing && active

internal fun lyricLineRenderPositionMs(
    lineIndex: Int,
    displayedPositionMs: Long,
    outgoingSeekLineIndex: Int,
    outgoingSeekPositionMs: Long,
): Long = if (lineIndex == outgoingSeekLineIndex) {
    outgoingSeekPositionMs
} else {
    displayedPositionMs
}

internal fun lyricOutgoingSeekCanClear(
    lineIndex: Int,
    outgoingSeekLineIndex: Int,
    currentLineIndex: Int,
    settledAlpha: Float,
): Boolean = lineIndex == outgoingSeekLineIndex &&
    currentLineIndex != lineIndex &&
    settledAlpha == LYRIC_INACTIVE_TEXT_ALPHA

internal fun lyricDisplayedPositionMs(
    previewPositionMs: Long?,
    seekRequestPending: Boolean,
    seekPositionMs: Long,
    smoothPositionMs: Long,
): Long = previewPositionMs?.coerceAtLeast(0L) ?: if (seekRequestPending) {
    seekPositionMs.coerceAtLeast(0L)
} else {
    smoothPositionMs.coerceAtLeast(0L)
}

internal fun lyricScrollIsManual(
    listIsScrolling: Boolean,
    scrollInCode: Boolean,
): Boolean = listIsScrolling && !scrollInCode

internal fun lyricVerticalDragExceedsTouchSlop(
    horizontalDeltaPx: Float,
    verticalDeltaPx: Float,
    touchSlopPx: Float,
): Boolean = abs(verticalDeltaPx) > touchSlopPx &&
    abs(verticalDeltaPx) > abs(horizontalDeltaPx)

internal fun lyricProgrammaticTranslationStart(
    currentTranslationY: Float,
    measuredScrollDelta: Float?,
    targetRenderIndex: Int,
    previousRenderIndex: Int,
    offscreenTravelPx: Float,
): Float = currentTranslationY + when {
    measuredScrollDelta != null -> measuredScrollDelta
    targetRenderIndex > previousRenderIndex -> offscreenTravelPx
    targetRenderIndex < previousRenderIndex -> -offscreenTravelPx
    else -> 0f
}

internal fun lyricRetainedTravelPx(
    translationStartPx: Float,
    velocityPxPerSecond: Float,
    stiffness: Float,
): Float = abs(translationStartPx) + abs(velocityPxPerSecond) / sqrt(stiffness.coerceAtLeast(1f))

internal fun lyricRetentionIsMeasured(
    viewportHeightPx: Int,
    reservePx: Int,
    measuredHeightPx: Int,
    beforePaddingPx: Int,
    afterPaddingPx: Int,
    anchorOffsetPx: Int = 0,
    firstAnchorFromTopPx: Float = 0f,
    lastAnchorFromBottomPx: Float = 0f,
): Boolean = measuredHeightPx == viewportHeightPx + reservePx * 2 &&
    beforePaddingPx == lyricEdgePaddingPx(viewportHeightPx, reservePx, anchorOffsetPx, firstAnchorFromTopPx) &&
    afterPaddingPx == lyricEdgePaddingPx(viewportHeightPx, reservePx, -anchorOffsetPx, lastAnchorFromBottomPx)

internal fun lyricEdgePaddingPx(viewportHeightPx: Int, reservePx: Int, offsetPx: Int, itemExtentPx: Float): Int =
    (viewportHeightPx / 2f + reservePx + offsetPx - itemExtentPx).roundToInt().coerceAtLeast(0)

internal fun lyricIntroPlacementOffset(
    placedWait: Int?, targetWait: Int?, introAnchor: Float, firstBaseline: Float,
): Int = when {
    placedWait == 0 && targetWait != 0 -> (firstBaseline - introAnchor).roundToInt()
    placedWait != 0 && targetWait == 0 -> (introAnchor - firstBaseline).roundToInt()
    else -> 0
}

internal fun lyricActualPlacementTranslation(
    previousTranslationPx: Float,
    previousTargetOffsetPx: Int?,
    placedTargetOffsetPx: Int?,
    offscreenTranslationPx: Float,
): Float = if (previousTargetOffsetPx != null && placedTargetOffsetPx != null) {
    previousTranslationPx + previousTargetOffsetPx - placedTargetOffsetPx
} else {
    offscreenTranslationPx
}

internal fun lyricGlyphOutsetPx(textHeightPx: Float): Float =
    maxOf(textHeightPx * 0.72f,
        textHeightPx * 0.12f + 12f * 3f * 1.12f + LYRIC_FLOAT_MAX_OFFSET_PX)

internal fun lyricCharacterPivot(position: Offset, width: Float, height: Float): Offset =
    Offset(position.x + width / 2f, position.y + height)

internal fun lyricOffscreenTranslationDistance(
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    itemSize: Int,
): Float =
    (viewportEndOffset - viewportStartOffset).coerceAtLeast(0) / 2f +
        itemSize.coerceAtLeast(0) / 2f

internal fun lyricBlurShouldDisableForBrowsing(
    isUserBrowsingLyrics: Boolean,
    @Suppress("UNUSED_PARAMETER") isManualScrolling: Boolean,
): Boolean = isUserBrowsingLyrics

internal const val LYRIC_CENTERING_BASE_STIFFNESS = 80f
internal const val LYRIC_CENTERING_REFERENCE_INTERVAL_MS = 1_000L
internal const val LYRIC_CENTERING_MAX_STIFFNESS = 1_200f

internal fun lyricCenteringSpringStiffness(nextTimestampGapMs: Long?): Float {
    val gapMs = nextTimestampGapMs?.takeIf { it > 0L }
        ?: return LYRIC_CENTERING_BASE_STIFFNESS
    val speedRatio = (
        LYRIC_CENTERING_REFERENCE_INTERVAL_MS.toFloat() / gapMs.toFloat()
    ).coerceAtLeast(1f)
    return (
        LYRIC_CENTERING_BASE_STIFFNESS * speedRatio * speedRatio
    ).coerceAtMost(LYRIC_CENTERING_MAX_STIFFNESS)
}

@Suppress("UNUSED_PARAMETER")
internal fun lyricLineVerticalPaddingDp(
    hasTimedWords: Boolean,
    hasTranslation: Boolean,
    showLyricsTranslation: Boolean,
    lyricFontScale: Float = 1f,
): Float {
    val translationVisible = hasTranslation && showLyricsTranslation
    val spacingScale = 1f + (lyricFontScale - 1f) * 0.25f
    return (if (translationVisible) 10f else 12f) * spacingScale
}

@Composable
internal fun rememberSmoothLyricTimeProvider(
    document: LyricsDocument,
    positionMs: () -> Long,
    positionUpdateElapsedRealtimeMs: () -> Long,
    playbackIteration: Long,
    playbackSpeed: Float,
    isPlaying: Boolean,
    active: Boolean,
    positionDiscontinuityRevision: Long,
    seekRequestKey: Int,
    miniFrameDemand: MiniLyricFrameDemand? = null,
    lineMode: LyricAnimationMode? = null,
    advance: Boolean = false,
    documentHasTimedWords: Boolean = false,
    showTranslation: Boolean = false,
    playbackSample: (() -> PlaybackUiState)? = null,
): () -> Long {
    val latestPositionMs by rememberUpdatedState(positionMs)
    val latestPositionUpdateElapsedRealtimeMs by rememberUpdatedState(
        positionUpdateElapsedRealtimeMs,
    )
    val latestPlaybackSpeed by rememberUpdatedState(playbackSpeed)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestSeekRequestKey by rememberUpdatedState(seekRequestKey)
    val latestPlaybackSample by rememberUpdatedState(playbackSample)
    val clock = remember(document) {
        LyricPlaybackClock(positionMs(), playbackIteration, positionDiscontinuityRevision)
    }
    val smoothPositionMs = clock.positionMs
    val latestPlaybackIteration by rememberUpdatedState(playbackIteration)
    val latestDiscontinuityRevision by rememberUpdatedState(positionDiscontinuityRevision)

    fun currentPlaybackPositionMs(
        sample: PlaybackUiState? = latestPlaybackSample?.invoke(),
    ): Long = lyricPlaybackPositionMs(
        positionMs = sample?.positionMs ?: latestPositionMs(),
        positionUpdateElapsedRealtimeMs = sample?.positionUpdateElapsedRealtimeMs ?: latestPositionUpdateElapsedRealtimeMs(),
        nowElapsedRealtimeMs = SystemClock.elapsedRealtime(),
        isPlaying = sample?.isPlaybackPositionAdvancing ?: latestIsPlaying,
        playbackSpeed = sample?.playbackPositionSpeed ?: latestPlaybackSpeed,
    )

    LaunchedEffect(
        document,
        playbackIteration,
        playbackSpeed,
        isPlaying,
        active,
        positionDiscontinuityRevision,
    ) {
        // Collect transport samples without rebuilding the layout on each controller tick.
        snapshotFlow {
            latestPlaybackSample?.invoke() ?: PlaybackUiState(
                positionMs = latestPositionMs(),
                positionUpdateElapsedRealtimeMs = latestPositionUpdateElapsedRealtimeMs(),
                playbackIteration = latestPlaybackIteration,
                positionDiscontinuityRevision = latestDiscontinuityRevision,
                isPlaying = latestIsPlaying,
                playbackSpeed = latestPlaybackSpeed,
            )
        }.collect { sample ->
            clock.updateFromPlayback(
                sample.playbackIteration, currentPlaybackPositionMs(sample),
                active, sample.positionDiscontinuityRevision, sample.isPlaybackPositionAdvancing,
            )
        }
    }
    LaunchedEffect(document, isPlaying, active, miniFrameDemand, lineMode, advance, playbackSpeed, showTranslation,
        playbackIteration, positionDiscontinuityRevision, seekRequestKey) {
        if (!isPlaying || !active) return@LaunchedEffect
        var previousFrameTimeNanos = 0L
        var previousFrameSpeed = playbackSpeed
        suspend fun advanceFrame() {
            val frameTimeNanos = withFrameNanos { it }
            val sample = latestPlaybackSample?.invoke()
            if (!(sample?.isPlaybackPositionAdvancing ?: latestIsPlaying)) return
            val speed = sample?.playbackPositionSpeed ?: latestPlaybackSpeed
            val frameAdvanceNanos = if (previousFrameTimeNanos > 0L && speed == previousFrameSpeed) {
                (frameTimeNanos - previousFrameTimeNanos).coerceAtLeast(0L)
            } else {
                0L
            }
            previousFrameTimeNanos = frameTimeNanos
            previousFrameSpeed = speed
            val sampledPositionMs = currentPlaybackPositionMs(sample)
            val clockReset = clock.updateFromPlayback(
                sample?.playbackIteration ?: latestPlaybackIteration, sampledPositionMs, active,
                sample?.positionDiscontinuityRevision ?: latestDiscontinuityRevision, isPlaying = true,
            )
            if (!clockReset) {
                smoothPositionMs.doubleValue = stabilizedLyricPlaybackPositionMs(
                    previousPositionMs = smoothPositionMs.doubleValue,
                    sampledPositionMs = sampledPositionMs,
                    frameAdvanceNanos = frameAdvanceNanos,
                    playbackSpeed = speed,
                )
            }
        }
        if (lineMode != null) {
            var boundary = Long.MIN_VALUE
            var deadline = 0L
            while (isActive) {
                val position = smoothPositionMs.doubleValue.roundToLong()
                if (position >= boundary) {
                    boundary = document.nextPlaybackBoundary(position, advance)
                    deadline = document.lyricFrameDeadline(position, lineMode, advance, documentHasTimedWords, showTranslation)
                }
                if (deadline != 0L && latestSeekRequestKey == 0 && latestPositionUpdateElapsedRealtimeMs() > 0L) {
                    if (deadline == Long.MAX_VALUE) return@LaunchedEffect
                    val sample = latestPlaybackSample?.invoke()
                    val speed = (sample?.playbackPositionSpeed ?: latestPlaybackSpeed)
                        .takeIf { it.isFinite() && it > 0f } ?: 1f
                    val remaining = (deadline - currentPlaybackPositionMs(sample)).coerceAtLeast(0L)
                    val sleepMs = ceil(remaining.toDouble() / speed).toLong() - 32L
                    if (sleepMs > 0L) {
                        delay(sleepMs.coerceAtMost(500L))
                        previousFrameTimeNanos = 0L
                        continue
                    }
                }
                advanceFrame()
            }
        } else if (miniFrameDemand == null) {
            while (isActive) advanceFrame()
        } else {
            snapshotFlow {
                val deadline = miniFrameDemand.nextDeadline { smoothPositionMs.doubleValue.roundToLong() }
                if (deadline in 1L until Long.MAX_VALUE) {
                    Triple(deadline, latestPositionMs(), latestPositionUpdateElapsedRealtimeMs())
                } else Triple(deadline, 0L, 0L)
            }.collectLatest { (deadline) ->
                if (deadline == Long.MAX_VALUE) return@collectLatest
                if (deadline > 0L) {
                    val sample = latestPlaybackSample?.invoke()
                    val remainingMs = (deadline - currentPlaybackPositionMs(sample)).coerceAtLeast(0L)
                    val speed = (sample?.playbackPositionSpeed ?: latestPlaybackSpeed)
                        .takeIf { it.isFinite() && it > 0f } ?: 1f
                    delay(ceil(remainingMs.toDouble() / speed).toLong())
                    // The idle interval is playback time, not an animation frame interval.
                    val sampled = currentPlaybackPositionMs().toDouble()
                    if (sampled > smoothPositionMs.doubleValue) smoothPositionMs.doubleValue = sampled
                    previousFrameTimeNanos = 0L
                }
                while (isActive) advanceFrame()
            }
        }
    }

    return remember(smoothPositionMs) { { smoothPositionMs.doubleValue.roundToLong() } }
}

internal data class LyricBrowseAnchor(val index: Int, val offset: Int)

private class LyricPageLayout(
    val document: LyricsDocument,
    val normal: TextStyle,
    val translation: TextStyle,
    val romanization: TextStyle,
    language: String,
) {
    val phonetics by lazy { document.lines.map(::lyricPhonetics) }
    val hasAnnotations by lazy { phonetics.any { it.hasAnnotations } }
    val hasTimedWords by lazy { document.lines.any { it.hasWordTiming } }
    val cache = PreparedLyricLineCache(
        inlineLyricReadingStyle(romanization, normal.fontSize.value / LYRIC_PRIMARY_FONT_SIZE_SP),
        document.language ?: language,
    )
}

private val LocalLyricPage = staticCompositionLocalOf<LyricPageLayout?> { null }

@Composable
internal fun lyricTypography(
    lyricFontScale: Float,
    lyricFontWeight: Int,
    duet: Boolean = false,
): LyricTypography {
    val lyricFontFamily = rememberLyricFontFamily(lyricFontWeight)
    val normalTextStyle = MiuixTheme.textStyles.title3.copy(
        fontSize = (LYRIC_PRIMARY_FONT_SIZE_SP * lyricFontScale).sp,
        lineHeight = (LYRIC_PRIMARY_LINE_HEIGHT_SP * lyricFontScale).sp,
        fontFamily = lyricFontFamily,
        fontWeight = FontWeight(lyricFontWeight.coerceIn(1, 1000)),
        fontSynthesis = FontSynthesis.None,
        textDirection = TextDirection.Content,
        textMotion = TextMotion.Animated,
        textAlign = if (duet) TextAlign.Left else TextAlign.Start,
        lineHeightStyle = LyricLineHeightStyle,
    )
    val translationTextStyle = MiuixTheme.textStyles.body1.copy(
        fontSize = (LYRIC_TRANSLATION_FONT_SIZE_SP * lyricFontScale).sp,
        lineHeight = (LYRIC_TRANSLATION_LINE_HEIGHT_SP * lyricFontScale).sp,
        fontFamily = lyricFontFamily,
        fontWeight = FontWeight(lyricFontWeight.coerceIn(1, 1000)),
        fontSynthesis = FontSynthesis.None,
        textDirection = TextDirection.Content,
        textMotion = TextMotion.Animated,
        lineHeightStyle = LyricLineHeightStyle,
    )
    val romanizationTextStyle = translationTextStyle.copy(
        fontSize = (LYRIC_ROMANIZATION_FONT_SIZE_SP * lyricFontScale).sp,
        lineHeight = (LYRIC_ROMANIZATION_LINE_HEIGHT_SP * lyricFontScale).sp,
    )
    return LyricTypography(normalTextStyle, translationTextStyle, romanizationTextStyle)
}

internal data class LyricTypography(val primary: TextStyle, val translation: TextStyle, val romanization: TextStyle)

internal fun inlineLyricReadingStyle(style: TextStyle, scale: Float): TextStyle =
    style.copy(fontSize = (LYRIC_INLINE_READING_FONT_SIZE_SP * scale).sp)

@Composable
private fun rememberLyricPage(
    document: LyricsDocument,
    lyricFontScale: Float,
    lyricFontWeight: Int,
): LyricPageLayout {
    val shared = LocalLyricPage.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val fontResolver = LocalFontFamilyResolver.current
    val localeList = LocalLocaleList.current
    val language = LocalConfiguration.current.locales[0].toLanguageTag()
    val (normalTextStyle, translationTextStyle, romanizationTextStyle) =
        lyricTypography(lyricFontScale, lyricFontWeight, document.isDuet)
    // Retain the outgoing page's own cache across a track crossfade.
    return remember(document, normalTextStyle, romanizationTextStyle, density, layoutDirection,
        fontResolver, localeList, language) {
        shared?.takeIf { it.document === document }
            ?: LyricPageLayout(document, normalTextStyle, translationTextStyle, romanizationTextStyle, language)
    }
}

private fun lyricHorizontalPadding(width: Dp, contentWidth: Dp) =
    ((width - contentWidth) / 2f - LYRIC_ANIMATION_BLEED_DP.dp).coerceAtLeast(0.dp)

private fun lyricTextWidth(density: androidx.compose.ui.unit.Density, width: Dp, contentWidth: Dp) =
    with(density) {
        (width.roundToPx() - lyricHorizontalPadding(width, contentWidth).roundToPx() * 2 -
            LYRIC_ANIMATION_BLEED_DP.dp.roundToPx() * 2).coerceAtLeast(1).toFloat()
    }

/** Prepare the first handoff without composing an invisible list or starting a second clock. */
@Composable
internal fun rememberPlayerLyricLayout(
    document: LyricsDocument?,
    fontScale: Float,
    fontWeight: Int,
    contentWidth: Dp,
    viewportWidth: () -> Int,
    positionMs: () -> Long,
    color: Color,
    mode: LyricAnimationMode,
    advance: Boolean,
    romanization: Boolean,
    warm: Boolean,
): androidx.compose.runtime.ProvidedValue<*> {
    val page = document?.let { rememberLyricPage(it, fontScale, fontWeight) }
    if (page != null && warm) {
        val density = LocalDensity.current
        val direction = LocalLayoutDirection.current
        val resolver = LocalFontFamilyResolver.current
        val locales = LocalLocaleList.current
        val latestColor by rememberUpdatedState(color)
        LaunchedEffect(page, contentWidth, mode, advance, romanization) {
            val width = snapshotFlow { viewportWidth() }.first { it > 0 }
            val textWidth = lyricTextWidth(density, with(density) { width.toDp() }, contentWidth)
            val position = positionMs()
            withContext(Dispatchers.Default) {
                val anchor = page.document.playbackFrame(position, advance).anchorIndex
                val inline = romanization && page.hasAnnotations
                val measurer by lazy { TextMeasurer(resolver, locales, density, direction) }
                for (index in intArrayOf(anchor, anchor + 1, anchor - 1, anchor + 2)) {
                    if (!isActive) break
                    val line = page.document.lines.getOrNull(index) ?: continue
                    val words = mode.usesWordAnimation(line.hasWordTiming, page.hasTimedWords)
                    if (!words && !(inline && page.phonetics[index].hasAnnotations)) continue
                    page.cache.prepare(line, textWidth, measurer, page.normal, latestColor, density, direction,
                        words, page.phonetics[index], includeInlinePhonetics = inline, warmup = coroutineContext)
                }
            }
        }
    }
    return LocalLyricPage provides page
}

@Composable
internal fun rememberLyricAnnotations(document: LyricsDocument?): List<LyricPhonetics>? {
    val shared = LocalLyricPage.current
    return remember(document) {
        if (document == null) null else shared?.takeIf { it.document === document }?.phonetics
            ?: document.lines.map(::lyricPhonetics)
    }
}

@Composable
internal fun LyricsView(
    document: LyricsDocument,
    positionMs: () -> Long,
    positionUpdateElapsedRealtimeMs: () -> Long,
    playbackSample: (() -> PlaybackUiState)? = null,
    playbackIteration: Long,
    playbackSpeed: Float,
    previewPositionMs: () -> Long?,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    contentWidth: Dp,
    lyricFontScale: Float,
    lyricFontWeight: Int,
    lyricAnimationMode: LyricAnimationMode,
    lyricBlurEnabled: Boolean,
    lyricAdvanceEnabled: Boolean = false,
    centerLyrics: Boolean,
    centerOffsetY: Dp = 0.dp,
    showLyricsTranslation: Boolean,
    showBottomFade: Boolean,
    resumeFollowRequestKey: Int,
    seekRequestKey: Int,
    seekPositionMs: Long,
    emphasisColor: Color,
    modifier: Modifier = Modifier,
    activeLyricAlpha: Float = 1f,
    active: Boolean = true,
    playerActive: Boolean = true,
    positionDiscontinuityRevision: Long = 0L,
    showLyricsRomanization: Boolean = true,
    lyricsTranslationLanguage: LyricsTranslationLanguage = LyricsTranslationLanguage.AUTO,
    applyEdgeFade: Boolean = true,
    annotationLayout: Boolean? = null,
    annotationFrameTarget: Boolean = true,
    initialBrowseAnchor: LyricBrowseAnchor? = null,
    annotations: List<LyricPhonetics>? = null,
    onBrowseAnchorChange: (LyricBrowseAnchor?) -> Unit = {},
) {
    val appLanguageTag = LocalConfiguration.current.locales[0].toLanguageTag()
    val page = rememberLyricPage(document, lyricFontScale, lyricFontWeight)
    val suppliedPhonetics = remember(document) { annotations ?: page.phonetics }
    val documentHasTimedWords = page.hasTimedWords
    val blurEffects = remember { LruCache<Float, BlurEffect>(64) }
    val listState = rememberLazyListState(initialBrowseAnchor?.index ?: 0, initialBrowseAnchor?.offset ?: 0)
    val currentTimeProvider = rememberSmoothLyricTimeProvider(
        document = document,
        positionMs = positionMs,
        positionUpdateElapsedRealtimeMs = positionUpdateElapsedRealtimeMs,
        playbackIteration = playbackIteration,
        playbackSpeed = playbackSpeed,
        isPlaying = isPlaying,
        active = playerActive,
        lineMode = lyricAnimationMode,
        advance = lyricAdvanceEnabled,
        documentHasTimedWords = documentHasTimedWords,
        showTranslation = showLyricsTranslation,
        positionDiscontinuityRevision = positionDiscontinuityRevision,
        seekRequestKey = seekRequestKey,
        playbackSample = playbackSample,
    )
    val latestSeekRequestKey = rememberUpdatedState(seekRequestKey)
    val latestSeekPositionMs = rememberUpdatedState(seekPositionMs)
    val latestPreviewPositionMs = rememberUpdatedState(previewPositionMs)
    val lyricTimeProvider = remember(currentTimeProvider) {
        {
            lyricDisplayedPositionMs(
                previewPositionMs = latestPreviewPositionMs.value(),
                seekRequestPending = latestSeekRequestKey.value != 0,
                seekPositionMs = latestSeekPositionMs.value,
                smoothPositionMs = currentTimeProvider(),
            )
        }
    }
    // Offscreen rows need ready geometry, but do not need per-frame glyph rendering.
    val latestSample = rememberUpdatedState(positionMs)
    val offscreenRenderPositionMs = remember {
        {
            lyricDisplayedPositionMs(
                previewPositionMs = latestPreviewPositionMs.value(),
                seekRequestPending = latestSeekRequestKey.value != 0,
                seekPositionMs = latestSeekPositionMs.value,
                smoothPositionMs = latestSample.value(),
            )
        }
    }
    val density = LocalDensity.current
    val alignmentProgress = animateFloatAsState(
        targetValue = if (centerLyrics && !document.isDuet) 1f else 0f,
        animationSpec = playerTextAlignmentSpec(),
        label = "lyricsAlignment",
    )
    val viewConfiguration = LocalViewConfiguration.current
    val centerOffsetPx = with(density) { centerOffsetY.toPx() }
    val firstLineBottoms = remember(document) { mutableStateMapOf<Int, Int>() }
    val estimatedFirstLineBottom = with(density) {
        (LYRIC_PRIMARY_LINE_HEIGHT_SP * lyricFontScale).sp.toPx()
    }
    fun measuredFirstLineBottom(index: Int): Float =
        firstLineBottoms[index]?.toFloat() ?: estimatedFirstLineBottom
    val keepAliveZone = 100.dp
    val waitingState = remember(document, lyricTimeProvider) {
        derivedStateOf(structuralEqualityPolicy()) {
            document.interludeAt(lyricTimeProvider())
        }
    }
    val playbackFrame = remember(document, lyricTimeProvider, lyricAdvanceEnabled, waitingState) {
        derivedStateOf(structuralEqualityPolicy()) {
            document.lyricViewportPlaybackFrame(lyricTimeProvider(), lyricAdvanceEnabled, waitingState.value)
        }
    }
    val waiting = waitingState.value
    val waitingRowPaddingPx = with(density) {
        lyricLineVerticalPaddingDp(false, false, false, lyricFontScale).dp.roundToPx()
    }
    val waitingLineHeightPx = estimatedFirstLineBottom.roundToInt()
    val waitHeightPx = waitingLineHeightPx + 2 * waitingRowPaddingPx
    // Main text normally anchors at its first line bottom, followed by the row's bottom padding.
    val waitAnchorFromNextTop = -waitingRowPaddingPx.toFloat()
    val dotsCenterFromNextTop = lyricWaitingDotsCenterFromNextTop(waitingLineHeightPx, waitingRowPaddingPx)
    val centeredWaitingIndex = waiting?.nextIndex
    fun firstLineBottom(index: Int): Float =
        if (index == centeredWaitingIndex) waitAnchorFromNextTop else measuredFirstLineBottom(index)
    var lastRowHeightPx by remember(document) { mutableIntStateOf(0) }
    val latestWaitingIndex = rememberUpdatedState(centeredWaitingIndex)
    fun edgeAnchor(index: Int): Float =
        if (index == latestWaitingIndex.value) waitAnchorFromNextTop else measuredFirstLineBottom(index)
    fun lastAnchorFromBottom(): Float =
        if (lastRowHeightPx == 0) 0f else lastRowHeightPx - edgeAnchor(document.lines.lastIndex)
    var isUserBrowsingLyrics by remember(document) { mutableStateOf(initialBrowseAnchor != null) }
    var placedWaitingIndex by remember(document) { mutableStateOf<Int?>(null) }
    // LazyColumn changes its top padding before the next placement is captured.
    // Keep the old visual origin until rowMotion takes over in the placement frame.
    fun introOffset() = lyricIntroPlacementOffset(
        placedWaitingIndex, latestWaitingIndex.value, waitAnchorFromNextTop, measuredFirstLineBottom(0),
    )
    var lyricsOverscrollOffset by remember(document) { mutableFloatStateOf(0f) }
    fun precedingRowShift(index: Int, waitingIndex: Int?): Int =
        if (waitingIndex != null && index < waitingIndex) waitHeightPx else 0
    val focusLineIndex = playbackFrame.value.anchorIndex
    val activeLineIndices = playbackFrame.value.activeLineIndices
    var outgoingSeekPositions by remember(document, playbackIteration) { mutableStateOf(emptyMap<Int, Long>()) }
    var pendingSeekCenteringTargetIndex by remember(document) { mutableIntStateOf(-1) }
    var pendingSeekCenteringDeltaPx by remember(document) { mutableStateOf<Float?>(null) }
    val isPreviewing by remember {
        derivedStateOf { latestPreviewPositionMs.value() != null }
    }
    val rowMotion = remember(document) { LyricRowMotion() }
    val retainedItems = remember(listState) {
        derivedStateOf { listState.layoutInfo.visibleItemsInfo.associateBy { it.index } }
    }
    val translationMotion = remember(document) { LyricTranslationMotion(showLyricsTranslation) }
    val romanizationMotion = remember(document) { LyricTranslationMotion(showLyricsRomanization) }
    val hasMappedPronunciation = remember(suppliedPhonetics) { suppliedPhonetics.any { it.hasAnnotations } }
    val prepareInlinePhonetics = hasMappedPronunciation && (annotationLayout ?: showLyricsRomanization)
    var lyricTapRevision by remember(document) { mutableIntStateOf(0) }
    val seekExitProgress = remember(document, playbackIteration) { LyricSeekExitProgress() }
    val seekFrame = LyricSeekFrame(seekRequestKey, positionDiscontinuityRevision, lyricTapRevision, isPreviewing)
    val displayedOutgoingPositions = seekExitProgress.positionsFor(seekFrame, activeLineIndices, outgoingSeekPositions)
    val waitingDots = remember(document, playbackIteration) { WaitingDotsPresentation() }
    SideEffect {
        seekExitProgress.commit(seekFrame, activeLineIndices)
        outgoingSeekPositions = displayedOutgoingPositions
        waitingDots.retarget(
            LyricWaitingTarget(waiting, seekRequestKey, positionDiscontinuityRevision, lyricTapRevision, isPreviewing),
            active,
        )
    }
    LaunchedEffect(waitingDots.transition) {
        waitingDots.transition?.let { transition ->
            transition.elapsed.animateTo(
                LYRIC_CONTENT_DURATION_MS.toFloat(),
                tween(LYRIC_CONTENT_DURATION_MS, easing = LinearEasing),
            )
            if (waitingDots.transition === transition) waitingDots.transition = null
        }
    }
    var retainedTravelPx by remember(document) { mutableFloatStateOf(0f) }
    var viewportHeightPx by remember(document) { mutableIntStateOf(0) }
    var viewportWidthPx by remember(document) { mutableIntStateOf(0) }
    var lastCenteringGeometry by remember(document) { mutableStateOf<List<Any>?>(null) }
    var wasCenteringActive by remember(document) { mutableStateOf(false) }
    var lastVisualFocusRenderIndex by remember(document) { mutableIntStateOf(-1) }
    val scrollInCode = remember { mutableStateOf(false) }
    val isManualScrolling by remember {
        derivedStateOf {
            lyricScrollIsManual(
                listIsScrolling = listState.isScrollInProgress,
                scrollInCode = scrollInCode.value,
            )
        }
    }
    var hasPositionedInitialFocus by remember(document) { mutableStateOf(initialBrowseAnchor != null) }
    val latestBrowseAnchorChange = rememberUpdatedState(onBrowseAnchorChange)
    LaunchedEffect(document, listState) {
        snapshotFlow {
            if (isUserBrowsingLyrics) LyricBrowseAnchor(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            else null
        }.collect { latestBrowseAnchorChange.value(it) }
    }
    val centeringGeometry = listOf(
        centerOffsetY, viewportHeightPx, viewportWidthPx, contentWidth,
        lyricFontScale, lyricFontWeight, lyricsTranslationLanguage, appLanguageTag,
        prepareInlinePhonetics,
        density.density, density.fontScale,
    )
    val visualFocusRenderIndex = focusLineIndex
    val normalTextStyle = page.normal
    val translationTextStyle = page.translation
    val romanizationTextStyle = page.romanization
    val textMeasurer = rememberTextMeasurer()
    val layoutDirection = LocalLayoutDirection.current
    val fontResolver = LocalFontFamilyResolver.current
    val localeList = LocalLocaleList.current
    val lineCache = page.cache

    val lyricBrowsingModifier = Modifier.pointerInput(document) {
        awaitEachGesture {
            val down = awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Final,
            )
            var movement = Offset.Zero
            var browsingStarted = false
            val startIndex = listState.firstVisibleItemIndex
            val startOffset = listState.firstVisibleItemScrollOffset
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.changedToUpIgnoreConsumed()) break
                // Both positions use this event's coordinates, even when the pager moves us.
                movement += change.position - change.previousPosition
                if (!browsingStarted) {
                    if (
                        abs(movement.x) > viewConfiguration.touchSlop &&
                            abs(movement.x) >= abs(movement.y)
                    ) {
                        // Once horizontal paging wins, this gesture cannot become browsing.
                        break
                    }
                    if (lyricVerticalDragExceedsTouchSlop(
                            horizontalDeltaPx = movement.x,
                            verticalDeltaPx = movement.y,
                            touchSlopPx = viewConfiguration.touchSlop,
                        )
                    ) {
                        // A pull at a boundary moves only the elastic layer.
                        if (listState.firstVisibleItemIndex == startIndex &&
                            listState.firstVisibleItemScrollOffset == startOffset
                        ) continue
                        browsingStarted = true
                        isUserBrowsingLyrics = true
                    }
                }
            }
        }
    }
    LaunchedEffect(
        isManualScrolling,
        isUserBrowsingLyrics,
        isPlaying,
    ) {
        if (
            !isPlaying ||
                isManualScrolling ||
                !isUserBrowsingLyrics
        ) {
            return@LaunchedEffect
        }
        delay(LYRICS_MANUAL_FOLLOW_RESUME_DELAY_MS)
        if (isPlaying && !isManualScrolling && isUserBrowsingLyrics) {
            isUserBrowsingLyrics = false
        }
    }
    LaunchedEffect(playbackIteration) {
        isUserBrowsingLyrics = false
        pendingSeekCenteringTargetIndex = -1
        pendingSeekCenteringDeltaPx = null
    }
    LaunchedEffect(resumeFollowRequestKey) {
        isUserBrowsingLyrics = false
    }
    LaunchedEffect(isPreviewing) {
        if (isPreviewing) {
            isUserBrowsingLyrics = false
        }
    }
    LaunchedEffect(seekRequestKey, seekPositionMs) {
        if (seekRequestKey > 0) {
            isUserBrowsingLyrics = false
        }
    }
    LaunchedEffect(document, showLyricsTranslation) {
        if (document.lines.none { it.translation != null }) return@LaunchedEffect
        translationMotion.transitionTo(showLyricsTranslation)
    }
    LaunchedEffect(document, showLyricsRomanization, annotationFrameTarget) {
        if (hasMappedPronunciation && annotationLayout != null) {
            if (annotationFrameTarget) romanizationMotion.snapTo(showLyricsRomanization)
            else romanizationMotion.transitionTo(showLyricsRomanization, lyricContentExitSpec())
        } else romanizationMotion.transitionTo(showLyricsRomanization)
    }
    val centeringEvent = LyricCenteringEvent(
        focusIndex = visualFocusRenderIndex,
        requestedPositionMs = seekPositionMs,
        tapRevision = lyricTapRevision,
        browsing = isUserBrowsingLyrics,
        previewing = isPreviewing,
        geometry = centeringGeometry,
        active = active,
    )
    LaunchedEffect(document, centeringEvent, lyricAdvanceEnabled, centeredWaitingIndex) {
        if (viewportHeightPx == 0) return@LaunchedEffect
        if (visualFocusRenderIndex < 0) {
            hasPositionedInitialFocus = true
            return@LaunchedEffect
        }
        if (isUserBrowsingLyrics) {
            placedWaitingIndex = centeredWaitingIndex
            // Transfer the common visual displacement into native scrolling without a jump.
            val consumed = listState.dispatchRawDelta(-rowMotion.offset(lastVisualFocusRenderIndex))
            rowMotion.absorbScroll(consumed)
            retainedTravelPx = maxOf(retainedTravelPx, rowMotion.retainedTravel(LYRIC_CENTERING_BASE_STIFFNESS))
            snapshotFlow { isManualScrolling }.collectLatest { scrolling ->
                if (scrolling) {
                    rowMotion.absorbScroll(0f)
                } else {
                    // Give the gesture that enabled browsing a frame to acquire the list.
                    withFrameNanos { }
                    if (!isManualScrolling) {
                        rowMotion.settle(LYRIC_CENTERING_BASE_STIFFNESS)
                        retainedTravelPx = 0f
                    }
                }
            }
            return@LaunchedEffect
        }
        var animateCentering = false
        var centeringSpringStiffness = LYRIC_CENTERING_BASE_STIFFNESS
        var visibleRowOrder = emptyList<Int>()
        var placementCommitted = false
        try {
            scrollInCode.value = true
            listState.scroll {
                // Own native scrolling before capturing positions or awaiting retention layout.
                val layoutInfo = listState.layoutInfo
                val targetItem = layoutInfo.visibleItemsInfo.firstOrNull {
                    it.index == visualFocusRenderIndex
                }
                animateCentering = lyricSeekUsesAnimatedCentering(
                    hasPositionedInitialFocus = hasPositionedInitialFocus,
                    centerOffsetUnchanged = lastCenteringGeometry == centeringGeometry,
                    isPreviewing = isPreviewing,
                    active = active && wasCenteringActive,
                )
                val centeringLine = document.lines.getOrNull(visualFocusRenderIndex)
                val nextTimestampGapMs = waiting?.let { it.endMs - it.startMs } ?: centeringLine?.let { line ->
                    document.lines
                        .getOrNull(visualFocusRenderIndex + 1)
                        ?.startTimeMs
                        ?.minus(line.startTimeMs)
                }
                centeringSpringStiffness = lyricCenteringSpringStiffness(nextTimestampGapMs)
                val capturedSeekCenteringDelta = pendingSeekCenteringDeltaPx.takeIf {
                    pendingSeekCenteringTargetIndex == visualFocusRenderIndex
                }
                val measuredScrollDelta = capturedSeekCenteringDelta ?: targetItem?.let { visibleTarget ->
                    lyricCenterScrollDelta(
                        itemOffset = visibleTarget.offset,
                        viewportStartOffset = layoutInfo.viewportStartOffset,
                        viewportEndOffset = layoutInfo.viewportEndOffset,
                        centerOffsetPx = centerOffsetPx,
                        anchorFromItemTopPx = firstLineBottom(visualFocusRenderIndex),
                    )
                }
                val items = layoutInfo.visibleItemsInfo
                val targetSize = targetItem?.size ?: if (items.isEmpty()) {
                    with(density) { normalTextStyle.lineHeight.toDp().roundToPx() }
                } else {
                    (items.sumOf { it.size.toDouble() } / items.size).roundToInt()
                }
                val offscreenCenteringTravelPx = lyricOffscreenTranslationDistance(
                    viewportStartOffset = 0,
                    viewportEndOffset = viewportHeightPx + with(density) { (keepAliveZone * 2).roundToPx() },
                    itemSize = targetSize,
                )
                val previousRenderIndex = lastVisualFocusRenderIndex
                    .takeIf { it >= 0 }
                    ?: visualFocusRenderIndex
                val currentTranslationVelocity = rowMotion.velocity(visualFocusRenderIndex)
                lastCenteringGeometry = centeringGeometry
                val previousTranslation = rowMotion.offset(visualFocusRenderIndex)
                val requestedTranslation = if (animateCentering) {
                    val translationStart = lyricProgrammaticTranslationStart(
                        currentTranslationY = previousTranslation,
                        measuredScrollDelta = measuredScrollDelta,
                        targetRenderIndex = visualFocusRenderIndex,
                        previousRenderIndex = previousRenderIndex,
                        offscreenTravelPx = offscreenCenteringTravelPx,
                    )
                    retainedTravelPx = maxOf(
                        retainedTravelPx,
                        rowMotion.retainedTravel(centeringSpringStiffness) + abs(translationStart - previousTranslation),
                        lyricRetainedTravelPx(
                            translationStartPx = translationStart,
                            velocityPxPerSecond = currentTranslationVelocity,
                            stiffness = centeringSpringStiffness,
                        ),
                    )
                    translationStart
                } else {
                    retainedTravelPx = 0f
                    0f
                }
                val reservePx = with(density) { keepAliveZone.roundToPx() } + retainedTravelPx.roundToInt()
                // snapToItem can synchronously remeasure the child with its old constraints.
                // Wait until the outer viewport and both paddings have changed together first.
                snapshotFlow { listState.layoutInfo }.first { measured ->
                    lyricRetentionIsMeasured(
                        viewportHeightPx = viewportHeightPx,
                        reservePx = reservePx,
                        measuredHeightPx = measured.viewportSize.height,
                        beforePaddingPx = measured.beforeContentPadding,
                        afterPaddingPx = measured.afterContentPadding,
                        anchorOffsetPx = centerOffsetPx.roundToInt(),
                        firstAnchorFromTopPx = edgeAnchor(0),
                        lastAnchorFromBottomPx = lastAnchorFromBottom(),
                    )
                }
                val placement = LazyLayoutScrollScope(listState, this)
                // Capture and commit in one frame, after retention has finished remeasuring.
                // A pre-wait snapshot may describe an obsolete native scroll anchor.
                placementCommitted = withFrameNanos {
                    val currentTime = lyricTimeProvider()
                    val currentWait = document.interludeAt(currentTime)
                    val currentFrame = document.lyricViewportPlaybackFrame(currentTime, lyricAdvanceEnabled, currentWait)
                    if (currentFrame.anchorIndex != visualFocusRenderIndex ||
                        currentWait?.nextIndex != centeredWaitingIndex
                    ) {
                        return@withFrameNanos false
                    }
                    val readyLayout = listState.layoutInfo
                    val readyTarget = readyLayout.visibleItemsInfo.firstOrNull {
                        it.index == visualFocusRenderIndex
                    }
                    val previousVisualOffsets = readyLayout.visibleItemsInfo.associate { item ->
                        val shift = precedingRowShift(item.index, placedWaitingIndex)
                        item.index to (item.offset + rowMotion.offset(item.index) - shift + introOffset())
                    }
                    val viewportStart = readyLayout.viewportStartOffset + reservePx
                    visibleRowOrder = lyricVisibleRowOrder(
                        rows = readyLayout.visibleItemsInfo.map { item ->
                            LyricVisualRow(item.index, previousVisualOffsets.getValue(item.index), item.size)
                        },
                        viewportStart = viewportStart.toFloat(),
                        viewportEnd = viewportStart + viewportHeightPx.toFloat(),
                    )
                    val placementTranslation = rowMotion.offset(visualFocusRenderIndex) + introOffset()
                    val placementVelocity = rowMotion.velocity(visualFocusRenderIndex)
                    placement.snapToItem(
                        index = visualFocusRenderIndex,
                        offset = lyricTargetScrollOffset(
                            viewportStartOffset = readyLayout.viewportStartOffset,
                            viewportEndOffset = readyLayout.viewportEndOffset,
                            centerOffsetPx = centerOffsetPx,
                            anchorFromItemTopPx = firstLineBottom(visualFocusRenderIndex),
                        ),
                    )
                    listState.layoutInfo.visibleItemsInfo.firstOrNull {
                        it.index == visualFocusRenderIndex
                    }?.let { centeredItem ->
                        val centeredLayoutInfo = listState.layoutInfo
                        val correction = lyricCenterScrollDelta(
                            itemOffset = centeredItem.offset,
                            viewportStartOffset = centeredLayoutInfo.viewportStartOffset,
                            viewportEndOffset = centeredLayoutInfo.viewportEndOffset,
                            centerOffsetPx = centerOffsetPx,
                            anchorFromItemTopPx = firstLineBottom(visualFocusRenderIndex),
                        )
                        // The first snap may have used an estimate for a row that was offscreen.
                        if (abs(correction) > 0.5f) {
                            placement.snapToItem(
                                index = visualFocusRenderIndex,
                                offset = lyricTargetScrollOffset(
                                    viewportStartOffset = centeredLayoutInfo.viewportStartOffset,
                                    viewportEndOffset = centeredLayoutInfo.viewportEndOffset,
                                    centerOffsetPx = centerOffsetPx,
                                    anchorFromItemTopPx = firstLineBottom(visualFocusRenderIndex),
                                ),
                            )
                        }
                    }
                    val placedTargetOffset = listState.layoutInfo.visibleItemsInfo.firstOrNull {
                        it.index == visualFocusRenderIndex
                    }?.offset
                    rowMotion.place(
                        previousVisualOffsets = previousVisualOffsets,
                        placedOffsets = listState.layoutInfo.visibleItemsInfo.associate {
                            it.index to (it.offset - precedingRowShift(it.index, centeredWaitingIndex))
                        },
                        fallbackTranslation = lyricActualPlacementTranslation(
                            previousTranslationPx = placementTranslation,
                            previousTargetOffsetPx = readyTarget?.offset,
                            placedTargetOffsetPx = placedTargetOffset,
                            offscreenTranslationPx = requestedTranslation,
                        ),
                        fallbackVelocity = placementVelocity,
                        animate = animateCentering,
                    )
                    placedWaitingIndex = centeredWaitingIndex
                    true
                }
                if (placementCommitted) hasPositionedInitialFocus = true
            }
        } finally {
            scrollInCode.value = false
        }
        if (!placementCommitted) return@LaunchedEffect
        wasCenteringActive = active
        if (pendingSeekCenteringTargetIndex == visualFocusRenderIndex) {
            pendingSeekCenteringTargetIndex = -1
            pendingSeekCenteringDeltaPx = null
        }
        lastVisualFocusRenderIndex = visualFocusRenderIndex
        fun measuredCenteringDelta(): Float? {
            val measured = listState.layoutInfo
            val target = measured.visibleItemsInfo.firstOrNull {
                it.index == visualFocusRenderIndex
            } ?: return null
            return lyricCenterScrollDelta(
                itemOffset = target.offset,
                viewportStartOffset = measured.viewportStartOffset,
                viewportEndOffset = measured.viewportEndOffset,
                centerOffsetPx = centerOffsetPx,
                anchorFromItemTopPx = firstLineBottom(visualFocusRenderIndex),
            )
        }
        coroutineScope {
            launch {
                if (animateCentering) {
                    rowMotion.settle(
                        stiffness = centeringSpringStiffness,
                        visibleOrder = visibleRowOrder,
                        cascade = true,
                    )
                    retainedTravelPx = 0f
                }
            }
            // Follow the first line's measured position as pronunciation expands or collapses.
            // Keep observing the last measurement too, including animation scale zero.
            snapshotFlow {
                if (isUserBrowsingLyrics || isManualScrolling) null else measuredCenteringDelta()
            }.collect { delta ->
                if (delta == null || abs(delta) <= 0.5f) return@collect
                scrollInCode.value = true
                try {
                    listState.scroll {
                        measuredCenteringDelta()?.let { if (abs(it) > 0.5f) scrollBy(it) }
                    }
                } finally {
                    scrollInCode.value = false
                }
            }
        }
    }

    BoxWithConstraints(modifier = modifier.onSizeChanged {
        viewportHeightPx = it.height
        viewportWidthPx = it.width
    }) {
        val horizontalPadding = lyricHorizontalPadding(maxWidth, contentWidth)
        val textWidthPx = lyricTextWidth(density, maxWidth, contentWidth)
        LaunchedEffect(lineCache, focusLineIndex, textWidthPx, lyricAnimationMode, active, prepareInlinePhonetics) {
            if (!active || focusLineIndex < 0) return@LaunchedEffect
            // The next focus is usually already in the old viewport. Wait for the
            // placement so the warmup does not compete with the incoming rows.
            val visible = snapshotFlow {
                if (lastVisualFocusRenderIndex == focusLineIndex || isUserBrowsingLyrics) {
                    listState.layoutInfo.visibleItemsInfo
                } else emptyList()
            }
                .first { items -> items.any { it.index == focusLineIndex } }
            val first = visible.minOf { it.index }
            val last = visible.maxOf { it.index }
            withContext(Dispatchers.Default) {
                val measurer by lazy { TextMeasurer(fontResolver, localeList, density, layoutDirection) }
                val indices = intArrayOf(last + 1, last + 2, last + 3, first - 1)
                for (index in indices) {
                    if (!isActive) break
                    val line = document.lines.getOrNull(index) ?: continue
                    val wordEffects = lyricAnimationMode.usesWordAnimation(line.hasWordTiming, documentHasTimedWords)
                    val hasPhonetics = suppliedPhonetics[index].hasAnnotations
                    if (!wordEffects && !(prepareInlinePhonetics && hasPhonetics)) continue
                    lineCache.prepare(line, textWidthPx,
                        measurer, normalTextStyle, emphasisColor, density, layoutDirection, wordEffects,
                        suppliedPhonetics[index], includeInlinePhonetics = prepareInlinePhonetics,
                        warmup = coroutineContext)
                }
            }
        }
        val viewportHeight = maxHeight
        // Read retention during measurement so padding and viewport grow together before centering.
        val listContentPadding = remember(
            document, horizontalPadding, viewportHeight, density, centerOffsetPx,
            waitAnchorFromNextTop, estimatedFirstLineBottom,
        ) {
            object : PaddingValues {
                override fun calculateLeftPadding(layoutDirection: LayoutDirection) = horizontalPadding
                override fun calculateRightPadding(layoutDirection: LayoutDirection) = horizontalPadding
                override fun calculateTopPadding() = verticalPadding(centerOffsetPx.roundToInt(), edgeAnchor(0))
                override fun calculateBottomPadding() = verticalPadding(-centerOffsetPx.roundToInt(), lastAnchorFromBottom())

                private fun verticalPadding(offsetPx: Int, itemExtentPx: Float) = with(density) {
                    lyricEdgePaddingPx(
                        viewportHeight.roundToPx(),
                        keepAliveZone.roundToPx() + retainedTravelPx.roundToInt(),
                        offsetPx,
                        itemExtentPx,
                    ).toDp()
                }
            }
        }
        val glyphOutset = with(density) {
            lyricGlyphOutsetPx(normalTextStyle.lineHeight.toPx()).toDp()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .then(lyricBrowsingModifier),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (applyEdgeFade) Modifier.graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }.drawWithCache {
                        val (topFadeDp, bottomFadeDp) = lyricEdgeFadeHeights(showBottomFade)
                        val topFade = (topFadeDp.dp.toPx() / size.height.coerceAtLeast(1f))
                            .coerceAtMost(0.5f)
                        val bottomFade =
                            (bottomFadeDp.dp.toPx() / size.height.coerceAtLeast(1f))
                                .coerceAtMost(0.5f)
                        val edgeMask = if (bottomFade > 0f) {
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                topFade to Color.Black,
                                1f - bottomFade to Color.Black,
                                1f to Color.Transparent,
                            )
                        } else {
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                topFade to Color.Black,
                                1f to Color.Black,
                            )
                        }
                        onDrawWithContent {
                            drawContent()
                            drawRect(
                                brush = edgeMask,
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    } else Modifier),
            ) {
                LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                .overScrollVertical(onOffsetChanged = { lyricsOverscrollOffset = it })
                .graphicsLayer {
                    alpha = if (hasPositionedInitialFocus) 1f else 0f
                    translationY = introOffset().toFloat()
                }
                .layout { measurable, constraints ->
                        val keepAlivePx = keepAliveZone.roundToPx() + retainedTravelPx.roundToInt()
                        val extraHeightPx = keepAlivePx * 2
                        val placeable = measurable.measure(
                            constraints.copy(
                                maxHeight = constraints.maxHeight + extraHeightPx,
                            ),
                        )
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.place(0, -keepAlivePx)
                        }
                    },
                contentPadding = listContentPadding,
                overscrollEffect = null,
            ) {
                itemsIndexed(
                    items = document.lines,
                    key = { index, line ->
                        "line-${line.startTimeMs}-${line.endTimeMs}-$index"
                    },
                ) { index, line ->
                    DisposableEffect(firstLineBottoms, index) {
                        onDispose { firstLineBottoms.remove(index) }
                    }
                    val lineAlignment = document.lineAlignment(index).takeIf { document.isDuet }
                    val lineAlignmentProgress: State<Float> = if (lineAlignment == null) {
                        alignmentProgress
                    } else remember(lineAlignment) {
                        mutableFloatStateOf(if (lineAlignment == LyricAlignment.CENTER) 1f else 0f)
                    }
                    val endAligned = lineAlignment == LyricAlignment.END
                    val usesWordProgress = lyricAnimationMode.usesWordAnimation(
                        lineHasTimedWords = line.hasWordTiming,
                        documentHasTimedWords = documentHasTimedWords,
                    )
                    val hasPhonetics = suppliedPhonetics[index].hasAnnotations
                    val translation = remember(line, lyricsTranslationLanguage, appLanguageTag) {
                        line.translationFor(lyricsTranslationLanguage, appLanguageTag)
                    }
                    val translationTracks = remember(line, translation, lyricAnimationMode, showLyricsTranslation) {
                        if (showLyricsTranslation && lyricAnimationMode != LyricAnimationMode.NEVER)
                            line.timedTranslations(translation) else emptyList()
                    }
                    val prepared = if (usesWordProgress || prepareInlinePhonetics && hasPhonetics ||
                        translationTracks.isNotEmpty()) {
                        val tintable = remember(line) { line.canTintLyricRaster() }
                        val ink = if (emphasisColor.alpha == 1f && tintable) Color.Unspecified else emphasisColor
                        remember(lineCache, line, textWidthPx, usesWordProgress, prepareInlinePhonetics, ink) {
                            lineCache.prepare(line, textWidthPx, textMeasurer, normalTextStyle,
                                emphasisColor, density, layoutDirection, wordEffects = usesWordProgress,
                                annotations = suppliedPhonetics[index], includeInlinePhonetics = prepareInlinePhonetics)
                        }
                    } else null
                    val visualOutsets = remember(prepared, textWidthPx, density, endAligned) {
                        prepared?.visualOutsets(textWidthPx, density, endAligned) ?: LayerOutsets()
                    }
                    LyricRowFocus(
                        index, playbackFrame, centeredWaitingIndex, lyricBlurEnabled,
                        lyricBlurShouldDisableForBrowsing(isUserBrowsingLyrics, isManualScrolling),
                        modifierForRadius = { blurRadius -> Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                // The virtual waiting row reserves space in the regular row-motion targets.
                                val shift = precedingRowShift(index, placedWaitingIndex)
                                val motionOffset = rowMotion.offset(index) - shift
                                translationY = motionOffset
                                // A retained row can stay measured for the cascade while its
                                // entire blurred surface is outside the clipped viewport.
                                val item = if (lyricBlurEnabled) retainedItems.value[index] else null
                                alpha = if (item != null) {
                                    val layoutInfo = listState.layoutInfo
                                    val reserve = (layoutInfo.viewportSize.height - viewportHeightPx) / 2f
                                    val top = item.offset - layoutInfo.viewportStartOffset - reserve + motionOffset
                                    val blurOutset = blurRadius.value * 3f
                                    val isVisible = lyricRowIntersectsViewport(
                                        top, item.size, viewportHeightPx,
                                        maxOf(glyphOutset, visualOutsets.top).toPx() + blurOutset,
                                        maxOf(glyphOutset, visualOutsets.bottom).toPx() + blurOutset,
                                    )
                                    if (isVisible) 1f else 0f
                                } else 1f
                            }
                            .layout { measurable, constraints ->
                                val row = measurable.measure(constraints)
                                val lineBottom = row[FirstMainLyricLineBottom]
                                if (lineBottom != AlignmentLine.Unspecified) {
                                    firstLineBottoms[index] = lineBottom
                                }
                                if (index == document.lines.lastIndex) lastRowHeightPx = row.height
                                layout(row.width, row.height) { row.place(0, 0) }
                            }
                        },
                    ) { isCurrentLine, blurRadius ->
                        val preservesOutgoingSeekProgress = !isCurrentLine && index in displayedOutgoingPositions
                        val lineTimeProvider = {
                            lyricLineRenderPositionMs(
                                lineIndex = index,
                                displayedPositionMs = if (active) lyricTimeProvider() else offscreenRenderPositionMs(),
                                outgoingSeekLineIndex = if (preservesOutgoingSeekProgress) index else -1,
                                outgoingSeekPositionMs = displayedOutgoingPositions[index] ?: 0L,
                            )
                        }
                        LyricsLineItem(
                            activeOpacityLimit = activeLyricAlpha,
                            pressColor = emphasisColor,
                            isFocused = isCurrentLine,
                            usesWordProgress = usesWordProgress,
                            alignmentProgress = lineAlignmentProgress,
                            endAligned = endAligned,
                            blurRadius = blurRadius,
                            blurEffects = blurEffects,
                            glyphOutset = glyphOutset,
                            visualOutsets = visualOutsets,
                            onAlphaSettled = { settledAlpha ->
                                if (
                                    lyricOutgoingSeekCanClear(
                                        lineIndex = index,
                                        outgoingSeekLineIndex = if (index in outgoingSeekPositions) index else -1,
                                        currentLineIndex = if (isCurrentLine) index else -1,
                                        settledAlpha = settledAlpha,
                                    )
                                ) {
                                    outgoingSeekPositions = outgoingSeekPositions - index
                                }
                            },
                            onClick = {
                                val clickedItem = listState.layoutInfo.visibleItemsInfo
                                    .firstOrNull { it.index == index }
                                lyricTapRevision += 1
                                pendingSeekCenteringTargetIndex = index
                                pendingSeekCenteringDeltaPx = clickedItem?.let { visibleItem ->
                                    val layoutInfo = listState.layoutInfo
                                    lyricCenterScrollDelta(
                                        itemOffset = visibleItem.offset,
                                        viewportStartOffset = layoutInfo.viewportStartOffset,
                                        viewportEndOffset = layoutInfo.viewportEndOffset,
                                        centerOffsetPx = centerOffsetPx,
                                        anchorFromItemTopPx = measuredFirstLineBottom(index),
                                    )
                                }
                                isUserBrowsingLyrics = false
                                onSeek(line.startTimeMs)
                            },
                        ) { wordProgressActiveAlpha, translationAlpha, primaryTextAlpha ->
                            if (prepared != null) {
                                TimedLyricLine(
                                    activeOpacityLimit = activeLyricAlpha,
                                    line = line,
                                    translation = translation,
                                    prepared = prepared,
                                    translationTracks = translationTracks,
                                    usesWordProgress = usesWordProgress,
                                    primaryTextAlpha = primaryTextAlpha,
                                    usePlaybackProgress =
                                        isCurrentLine || preservesOutgoingSeekProgress,
                                    translationAlpha = translationAlpha.value,
                                    activeAlpha = wordProgressActiveAlpha,
                                    currentTimeProvider = lineTimeProvider,
                                    onLivePositionDrawn = if (active && isCurrentLine) {
                                        { time -> seekExitProgress.recordDraw(index, time) }
                                    } else null,
                                    normalTextStyle = normalTextStyle,
                                    translationTextStyle = translationTextStyle,
                                    romanizationTextStyle = romanizationTextStyle,
                                    emphasisColor = emphasisColor,
                                    alignmentProgress = lineAlignmentProgress,
                                    lineAlignment = lineAlignment,
                                    translationMotion = translationMotion,
                                    romanizationMotion = romanizationMotion,
                                )
                            } else {
                                SyncedLyricLine(
                                    primaryTextAlpha = primaryTextAlpha.value,
                                    line = line,
                                    translation = translation,
                                    translationAlpha = translationAlpha,
                                    normalTextStyle = normalTextStyle,
                                    translationTextStyle = translationTextStyle,
                                    romanizationTextStyle = romanizationTextStyle,
                                    emphasisColor = emphasisColor,
                                    alignmentProgress = lineAlignmentProgress,
                                    lineAlignment = lineAlignment,
                                    translationMotion = translationMotion,
                                    romanizationMotion = romanizationMotion,
                                )
                            }
                        }
                    }
                }
            }
                // Draw over the viewport so the dots can rise without being clipped by a list item.
                if (hasPositionedInitialFocus) {
                    Box(Modifier.matchParentSize().padding(horizontal = horizontalPadding).drawWithCache {
                        val lift = lyricAnimationMode == LyricAnimationMode.ALWAYS
                        fun DrawScope.waitingCenter(index: Int): Float? {
                            val layout = listState.layoutInfo
                            val next = layout.visibleItemsInfo.firstOrNull { it.index == index } ?: return null
                            val reserve = (layout.viewportSize.height - size.height) / 2f
                            return next.offset - layout.viewportStartOffset - reserve + rowMotion.offset(index) +
                                introOffset() + lyricsOverscrollOffset + dotsCenterFromNextTop
                        }
                        fun DrawScope.drawOutgoing() {
                            val transition = waitingDots.transition
                            val opacity = if (transition != null && transition.outgoing.isNotEmpty()) {
                                lyricWaitingExitAlpha(transition.elapsed.value)
                            } else 0f
                            val outgoing = if (opacity > 0f && transition != null) {
                                transition.outgoing.mapNotNull { frame ->
                                    // A direct handoff closes the gap in place. A skipped gap travels with its row.
                                    val index = frame.wait.nextIndex
                                    val center = if (index == focusLineIndex) frame.centerY
                                        else waitingCenter(index) ?: return@mapNotNull null
                                    frame.copy(centerY = center, visibility = frame.visibility * opacity)
                                }
                            } else emptyList()
                            waitingDots.lastOutgoing = outgoing
                            for (frame in outgoing) drawInterlude(frame, emphasisColor, activeLyricAlpha, lift)
                        }
                        if (waiting == null) return@drawWithCache onDrawBehind { drawOutgoing() }
                        val nextIndex = waiting.nextIndex
                        val nextAlignment = document.lineAlignment(nextIndex)
                        val inset = LYRIC_ANIMATION_BLEED_DP.dp.roundToPx()
                        val width = (size.width - 2 * inset).roundToInt().coerceAtLeast(1)
                        val original = document.lines[nextIndex].animationWords().joinToString("") {
                            it.text + if (it.hasTrailingSpace) " " else ""
                        }
                        val text = lyricLayoutText(original)
                        val shaped = textMeasurer.measure(text.text, normalTextStyle,
                            constraints = Constraints(maxWidth = width), overflow = TextOverflow.Visible)
                        val fontSizePx = normalTextStyle.fontSize.toPx()
                        val desiredDiameter =
                            (lyricWaitingDotSizeSp(normalTextStyle.fontSize.value) + 2f).sp.toPx()
                        val rtl = shaped.getParagraphDirection(0) == ResolvedTextDirection.Rtl
                        val endAligned = nextAlignment == LyricAlignment.END
                        val left = shaped.getLineLeft(0)
                        val right = shaped.getLineRight(0)
                        val advance = lyricWaitingDotAdvancePx(fontSizePx)
                            .coerceAtMost(width / 3f)
                            .let { if (rtl || endAligned) -it else it }
                        val firstCell = if (advance < 0f) {
                            right + advance * 0.5f
                        } else {
                            left + advance * 0.5f
                        }
                        val centers = lyricWaitingDotCenters(emptyList(), firstCell, advance)
                        val firstCenter = centers.min()
                        val lastCenter = centers.max()
                        val maxDiameter = minOf(desiredDiameter, waitHeightPx * 0.5f,
                            centers.sorted().zipWithNext { a, b -> b - a }.min())
                        onDrawBehind {
                            drawOutgoing()
                            waitingDots.lastIncoming = null
                            if (placedWaitingIndex != nextIndex) return@onDrawBehind
                            val centerY = waitingCenter(nextIndex) ?: return@onDrawBehind
                            val time = lyricTimeProvider()
                            val transition = waitingDots.transition?.takeIf { it.incoming == waiting }
                            val visibility = minOf(waiting.visibility(time), transition?.enterAlpha() ?: 1f)
                            if (visibility <= 0f) return@onDrawBehind
                            val alignment = if (document.isDuet) {
                                if (nextAlignment == LyricAlignment.CENTER) 1f else 0f
                            } else alignmentProgress.value
                            val offset = inset + playerTextAlignmentOffset(left, right, width.toFloat(), alignment, endAligned)
                            // A short line may need synthetic cells. Keep all three inside the viewport.
                            val diameter = minOf(maxDiameter, 2f * (firstCenter + offset), 2f * (size.width - lastCenter - offset))
                            if (diameter <= 0f) return@onDrawBehind
                            val frame = WaitingDotsFrame(waiting, time, centers, offset, centerY,
                                diameter, visibility, fontSizePx)
                            waitingDots.lastIncoming = frame
                            drawInterlude(frame, emphasisColor, activeLyricAlpha, lift)
                        }
                    })
                }
            }
        }
    }
}

private data class WaitingDotsFrame(
    val wait: LyricInterlude,
    val time: Long,
    val centers: List<Float>,
    val offsetX: Float,
    val centerY: Float,
    val diameter: Float,
    val visibility: Float,
    val fontSizePx: Float,
)

private class WaitingDotsSeek(
    val incoming: LyricInterlude?,
    val outgoing: List<WaitingDotsFrame>,
    private val initialAlpha: Float,
) {
    val elapsed = Animatable(0f)

    fun enterAlpha(): Float = initialAlpha + (1f - initialAlpha) * lyricWaitingEnterAlpha(elapsed.value)
}

private class WaitingDotsPresentation {
    private var target: LyricWaitingTarget? = null
    private var wasActive = false
    var transition by mutableStateOf<WaitingDotsSeek?>(null)
    var lastIncoming: WaitingDotsFrame? = null
    var lastOutgoing: List<WaitingDotsFrame> = emptyList()

    fun retarget(next: LyricWaitingTarget, active: Boolean) {
        val previous = target
        val canAnimateSeek = active && wasActive && previous != null && next.seeksFrom(previous)
        target = next
        wasActive = active
        if (active && previous?.wait == next.wait) return

        // Retain the last visible fill across seek interruptions.
        if (canAnimateSeek) {
            val visible = lastOutgoing + listOfNotNull(lastIncoming?.takeIf { it.wait == previous.wait })
            val initialAlpha = visible.firstOrNull { it.wait == next.wait }?.visibility ?: 0f
            transition = if (next.wait != null || visible.isNotEmpty()) {
                WaitingDotsSeek(next.wait, visible.filter { it.wait != next.wait }, initialAlpha)
            } else null
        } else if (!active || transition?.outgoing.isNullOrEmpty()) {
            transition = null
            lastOutgoing = emptyList()
        }
        lastIncoming = null
    }
}

private fun DrawScope.drawInterlude(
    frame: WaitingDotsFrame,
    color: Color,
    opacity: Float,
    lift: Boolean,
) {
    val (wait, time, centers, offsetX, centerY, diameter, visibility, fontSizePx) = frame
    val radius = diameter * 0.5f
    val fade = lyricWaitingRevealBounds(diameter, wait.revealProgress(time), lyricForegroundFadeWidthPx(fontSizePx))
    val activeColor = color.copy(alpha = color.alpha * opacity)
    val inactiveColor = color.copy(alpha = color.alpha * LYRIC_INACTIVE_TEXT_ALPHA)
    val transitionScale = LYRIC_CONTENT_MIN_SCALE + (1f - LYRIC_CONTENT_MIN_SCALE) * visibility
    val pivot = Offset(offsetX + (centers.min() + centers.max()) * 0.5f, centerY)
    scale(transitionScale, transitionScale, pivot) {
        for ((index, center) in centers.withIndex()) {
            val x = center + offsetX
            val start = index * diameter
            val end = (index + 1) * diameter
            val rise = if (lift) {
                lyricRevealFloatOffset(lyricGlyphRevealProgress(start, end, fade)) *
                    lyricEffectGeometryScale(fontSizePx)
            } else 0f
            val position = Offset(x, centerY + rise)
            when {
                fade.endX <= start -> drawCircle(inactiveColor, radius, position, alpha = visibility)
                fade.startX >= end -> drawCircle(activeColor, radius, position, alpha = visibility)
                else -> drawCircle(
                    brush = Brush.horizontalGradient(
                        colors = listOf(activeColor, inactiveColor),
                        startX = x - radius + (fade.startX - start),
                        endX = x - radius + (fade.endX - start),
                    ),
                    radius = radius,
                    center = position,
                    alpha = visibility,
                )
            }
        }
    }
}

private val LyricBlurSpec = tween<Float>(LYRIC_BLUR_ANIMATION_DURATION_MS)

@Composable
internal fun rememberLyricFocusBlur(enabled: Boolean, distance: Int, browsing: Boolean = false): State<Float> =
    animateFloatAsState(
        targetValue = lyricBlurRadiusTarget(enabled, distance, browsing),
        animationSpec = LyricBlurSpec,
        label = "lyricBlurRadius",
    )

internal fun LruCache<Float, BlurEffect>.lyricBlurEffect(radius: Float): BlurEffect? =
    if (radius > 0f) get(radius) ?: BlurEffect(radius, radius, TileMode.Clamp).also { put(radius, it) } else null

// A new distance retargets the layer, but only a focus change invalidates the row body.
@Composable
private fun LyricRowFocus(
    index: Int,
    playbackFrame: State<LyricPlaybackFrame>,
    waitingIndex: Int?,
    blurEnabled: Boolean,
    browsing: Boolean,
    modifierForRadius: (State<Float>) -> Modifier,
    content: @Composable (Boolean, State<Float>) -> Unit,
) {
    val frame = playbackFrame.value
    val distance = lyricRowDistanceFromFocus(index, frame, waitingIndex)
    val radius = rememberLyricFocusBlur(blurEnabled, distance, browsing)
    val modifier = remember(modifierForRadius, radius) { modifierForRadius(radius) }
    val focused = index in frame.activeLineIndices
    Column(modifier) { content(focused, radius) }
}

@Composable
internal fun rememberLyricFocusScale(isFocused: Boolean): State<Float> = animateFloatAsState(
    targetValue = if (isFocused) 1f else 0.98f,
    animationSpec = if (isFocused) {
        tween(
            durationMillis = LYRIC_FOCUS_SCALE_IN_DURATION_MS,
            easing = LinearOutSlowInEasing,
        )
    } else {
        tween(
            durationMillis = LYRIC_FOCUS_SCALE_OUT_DURATION_MS,
            easing = EaseInOut,
        )
    },
    label = "lyricFocusScale",
)

@Composable
internal fun rememberLyricFocusAlpha(
    isFocused: Boolean,
    onAlphaSettled: (Float) -> Unit = {},
): State<Float> = animateFloatAsState(
    targetValue = if (isFocused) 1f else LYRIC_INACTIVE_TEXT_ALPHA,
    animationSpec = tween(
        durationMillis = LYRIC_FOCUS_ALPHA_ANIMATION_DURATION_MS,
        easing = LinearOutSlowInEasing,
    ),
    label = "lyricFocusAlpha",
    finishedListener = onAlphaSettled,
)

@Composable
private fun LyricsLineItem(
    activeOpacityLimit: Float,
    pressColor: Color,
    isFocused: Boolean,
    usesWordProgress: Boolean,
    alignmentProgress: State<Float>,
    endAligned: Boolean,
    blurRadius: State<Float>,
    blurEffects: LruCache<Float, BlurEffect>,
    glyphOutset: Dp,
    visualOutsets: LayerOutsets,
    onAlphaSettled: (Float) -> Unit,
    onClick: () -> Unit,
    content: @Composable (
        wordProgressActiveAlpha: State<Float>,
        translationAlpha: State<Float>,
        primaryTextAlpha: State<Float>,
    ) -> Unit,
) {
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val scale by rememberLyricFocusScale(isFocused)
    val lineAlpha by rememberLyricFocusAlpha(isFocused, onAlphaSettled)
    val wordAlpha = remember(usesWordProgress) {
        derivedStateOf(structuralEqualityPolicy()) { lyricWordProgressActiveAlpha(lineAlpha, usesWordProgress) }
    }
    val translationAlpha = remember(usesWordProgress) {
        derivedStateOf(structuralEqualityPolicy()) { lyricTranslationAlpha(lyricLineLayerAlpha(lineAlpha, usesWordProgress)) }
    }
    val primaryAlpha = remember(activeOpacityLimit) {
        derivedStateOf(structuralEqualityPolicy()) {
            minOf(lineAlpha, activeOpacityLimit) / lineAlpha.coerceAtLeast(LYRIC_INACTIVE_TEXT_ALPHA)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier.matchParentSize()
                .graphicsLayer { this.alpha = 0.6f }
                .squircleClip(12.dp)
                .indication(interactionSource, remember(pressColor) { MiuixIndication(pressColor) }),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val layerAlpha = lyricLineLayerAlpha(lineAlpha, usesWordProgress)
                    scaleX = scale
                    scaleY = scale
                    this.alpha = layerAlpha
                    transformOrigin = TransformOrigin(
                        pivotFractionX = if (endAligned) 1f else alignmentProgress.value * 0.5f,
                        pivotFractionY = 1f,
                    )
                    val radius = blurRadius.value
                    // The karaoke mask is already isolated by its row saveLayer.
                    compositingStrategy = if (radius > 0f || layerAlpha < 1f) {
                        CompositingStrategy.Offscreen
                    } else {
                        CompositingStrategy.Auto
                    }
                    val blurOutset = with(density) { (radius * 3f).toDp() }
                    outsets = LayerOutsets(
                        left = maxOf(glyphOutset, visualOutsets.left) + blurOutset,
                        right = maxOf(glyphOutset, visualOutsets.right) + blurOutset,
                        top = maxOf(glyphOutset, visualOutsets.top) + blurOutset,
                        bottom = maxOf(glyphOutset, visualOutsets.bottom) + blurOutset,
                    )
                    renderEffect = blurEffects.lyricBlurEffect(radius)
                }
                .padding(horizontal = LYRIC_ANIMATION_BLEED_DP.dp),
        ) {
            content(wordAlpha, translationAlpha, primaryAlpha)
        }
    }
}

@Composable
private fun AuxiliaryLyricText(
    text: String,
    style: TextStyle,
    color: Color,
    alignmentProgress: State<Float>,
    lineAlignment: LyricAlignment?,
    motion: LyricTranslationMotion,
    lyricFontScale: Float,
    modifier: Modifier = Modifier,
    tracks: List<LyricAuxiliaryText> = emptyList(),
    currentTime: () -> Long = { 0L },
) {
    val latestTime = rememberUpdatedState(currentTime)
    var textLayout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    val timed = remember(textLayout, tracks) {
        textLayout?.takeIf { tracks.isNotEmpty() }?.let {
            PreparedPhonetic(it, Offset.Zero, tracks, IntRange.EMPTY) { 1f }
        }
    }
    Box(modifier = modifier.fillMaxWidth()) {
        Text(
            text = text,
            style = style,
            color = color,
            textAlign = if (lineAlignment == null) TextAlign.Start else TextAlign.Left,
            onTextLayout = { textLayout = it },
            modifier = Modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minHeight = 0))
                    val topPadding = (LYRIC_TRANSLATION_GAP_DP * lyricFontScale).dp.roundToPx()
                    val height = ((placeable.height + topPadding) *
                        motion.expansion.value.coerceIn(0f, 1f)).roundToInt()
                    layout(placeable.width, constraints.constrainHeight(height)) {
                        placeable.place(0, topPadding)
                    }
                }
                .animatedPlayerTextAlignment(textLayout, alignmentProgress,
                    endAligned = lineAlignment == LyricAlignment.END)
                .graphicsLayer { alpha = motion.opacity.value }
                .then(if (timed == null) Modifier else Modifier.drawWithContent {
                    drawTimedCaption(timed, color, latestTime.value(), size.width, Offset.Zero)
                })
                .then(if (motion.opacity.value == 0f) Modifier.clearAndSetSemantics { }
                    else Modifier.semantics { this.text = AnnotatedString(text) }),
        )
    }
}

@Composable
internal fun CompactLyricCacheScope(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val resolver = LocalFontFamilyResolver.current
    val locales = LocalLocaleList.current
    val cache = remember(density, direction, resolver, locales) { PreparedLyricLineCache() }
    CompositionLocalProvider(LocalCompactLyricCache provides cache, content = content)
}

private val LocalCompactLyricCache = staticCompositionLocalOf<PreparedLyricLineCache?> { null }

@Composable
internal fun PrepareNextCompactLyric(line: LyricLine?, style: TextStyle, color: Color) {
    val cache = LocalCompactLyricCache.current ?: return
    if (line == null) return
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val resolver = LocalFontFamilyResolver.current
    val locales = LocalLocaleList.current
    LaunchedEffect(cache, line, style, color) {
        withContext(Dispatchers.Default) {
            cache.prepare(compactLyricSingleLine(line), Float.MAX_VALUE,
                TextMeasurer(resolver, locales, density, direction), style, color, density, direction,
                wordEffects = false, includeInlinePhonetics = false, warmup = coroutineContext)
        }
    }
}

@Composable
internal fun CompactTimedLyricLine(
    line: LyricLine,
    style: TextStyle,
    color: Color,
    currentTimeProvider: () -> Long,
    animationMode: LyricAnimationMode,
    documentHasTimedWords: Boolean,
    modifier: Modifier = Modifier,
    activeOpacityLimit: Float = 1f,
    centered: Boolean = false,
    focused: Boolean = true,
    resetKey: Any? = null,
    textStartPadding: Dp = 0.dp,
    textBaseline: Dp? = null,
    textEndPadding: Dp = 0.dp,
    previewing: Boolean = false,
    miniFrameDemand: MiniLyricFrameDemand? = null,
    artworkFrameDemand: MiniLyricFrameDemand? = null,
    artworkFocusAlpha: State<Float>? = null,
    completed: Boolean = true,
) {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val measurer = rememberTextMeasurer()
    val cache = LocalCompactLyricCache.current ?: remember(style, density, direction) {
        PreparedLyricLineCache()
    }
    val singleLine = remember(line) { compactLyricSingleLine(line) }
    val tintable = remember(singleLine) { singleLine.canTintLyricRaster() }
    val ink = if (color.alpha == 1f && tintable) Color.Unspecified else color
    val usesWordProgress = animationMode.usesWordAnimation(line.hasWordTiming, documentHasTimedWords)
    val wordEffects = artworkFocusAlpha != null && usesWordProgress
    val prepared = remember(cache, singleLine, style, ink, wordEffects) {
        cache.prepare(singleLine, Float.MAX_VALUE, measurer, style, color, density, direction,
            wordEffects = wordEffects, includeInlinePhonetics = false)
    }
    val preparedBaseline = remember(prepared) {
        prepared.rows.firstOrNull()?.layouts?.maxOfOrNull { it.position.y + it.firstBaseline } ?: 0f
    }
    val alignment = remember { mutableFloatStateOf(0f) }
    val scroll = remember(singleLine, resetKey) { CompactLyricScroll() }
    val latestTime = rememberUpdatedState(currentTimeProvider)
    val settledGlyphTime = remember(prepared, latestTime) {
        derivedStateOf(structuralEqualityPolicy()) {
            val position = latestTime.value()
            prepared.glyphRenderWindow?.sampleLyricGlyphTime(position) ?: position
        }
    }
    val demand = miniFrameDemand ?: artworkFrameDemand
    if (demand != null) {
        DisposableEffect(demand, scroll) {
            onDispose { demand.remove(scroll) }
        }
    }
    val lineHeight = with(density) {
        maxOf(compactLyricLineHeight(style).toPx(), prepared.heightPx.toFloat()).toDp()
    }
    val effectScale = with(density) { lyricEffectGeometryScale(style.fontSize.toPx()) }
    val fadeWidth = with(density) {
        val fontSize = style.fontSize.toPx()
        if (artworkFocusAlpha == null) fontSize * 0.25f else lyricForegroundFadeWidthPx(fontSize)
    }
    val textStartPx = with(density) { textStartPadding.toPx() }
    val textEndPx = with(density) { textEndPadding.toPx() }
    val textBaselinePx = with(density) { textBaseline?.toPx() }
    val glyphOutset = if (wordEffects) with(density) { lyricGlyphOutsetPx(style.lineHeight.toPx()) } else 0f
    var durationScale by remember { mutableStateOf<MotionDurationScale?>(null) }
    LaunchedEffect(Unit) { durationScale = coroutineContext[MotionDurationScale] }
    Box(
        modifier = modifier.height(lineHeight)
            .semantics { text = AnnotatedString(line.displayText) }
            .drawWithCache {
                val row = prepared.rows.firstOrNull() ?: return@drawWithCache onDrawBehind { }
                val viewportWidth = (size.width - textStartPx).coerceAtLeast(0f)
                val scrolls = row.width > viewportWidth
                val captureViewport = miniFrameDemand != null
                val motionWindow = if (demand == null || !focused || !scrolls && !usesWordProgress) null
                    else if (usesWordProgress) prepared.glyphRenderWindow ?: Long.MIN_VALUE..Long.MAX_VALUE
                    else line.startTimeMs..maxOf(line.startTimeMs, line.endTimeMs)
                val renderingTime = derivedStateOf(structuralEqualityPolicy()) {
                    val position = latestTime.value()
                    // Suppress identical draws between words without changing clock pacing.
                    if (captureViewport && !scrolls && usesWordProgress && prepared.rows.size == 1 &&
                        motionWindow != null && position > motionWindow.first && position < motionWindow.last
                    ) row.clock.highlightSampleTime(position)
                    else motionWindow?.let { position.coerceIn(it) } ?: position
                }
                val textTop = textBaselinePx?.minus(preparedBaseline) ?: ((size.height - prepared.heightPx) / 2f)
                onDrawBehind {
                    val position = if (captureViewport) {
                        when {
                            scrolls && scroll.isSettling -> latestTime.value()
                            motionWindow != null -> renderingTime.value
                            else -> Snapshot.withoutReadObservation { latestTime.value() }
                        }
                    } else if (scrolls) latestTime.value()
                    else Snapshot.withoutReadObservation { latestTime.value() }
                    val cursor = if (!scrolls) 0f else if (!focused) {
                        row.pieces.firstOrNull()?.startX ?: 0f
                    } else if (usesWordProgress) {
                        linePixelPosition(row, position)
                    } else {
                        lyricRevealPosition(row.pieces, row.startDistance +
                            (row.endDistance - row.startDistance) *
                            lyricIntervalProgress(position, line.startTimeMs, line.endTimeMs))
                    }
                    val target = textStartPx + compactLyricScrollTarget(
                        viewportWidth, row.width, cursor, centered, textEndPx)
                    val offset = scroll.update(target, position, size.width, row.width + textEndPx,
                        smooth = !previewing && durationScale?.scaleFactor != 0f,
                        settleAtSubpixel = captureViewport)
                    if (demand != null) {
                        val actualTime = Snapshot.withoutReadObservation { latestTime.value() }
                        // Keep observing raw time while the horizontal easing catches up after the last word.
                        val deadline = when {
                            scrolls && scroll.isSettling -> 0L
                            motionWindow == null -> Long.MAX_VALUE
                            actualTime < motionWindow.first -> motionWindow.first
                            actualTime < motionWindow.last -> 0L
                            else -> Long.MAX_VALUE
                        }
                        Snapshot.withoutReadObservation { demand.update(scroll, deadline) }
                    }
                    val focusAlpha = artworkFocusAlpha?.value
                    clipRect(top = -glyphOutset, bottom = size.height + glyphOutset) {
                        translate(offset, textTop) {
                            drawLyricsLine(
                                rows = prepared.rows,
                                canvasWidth = row.width,
                                alignmentProgress = alignment,
                                endAligned = false,
                                positionMs = when {
                                    !usesWordProgress -> line.endTimeMs
                                    !focused -> if (completed) line.endTimeMs else line.startTimeMs
                                    captureViewport || scrolls -> position
                                    else -> settledGlyphTime.value
                                },
                                color = color,
                                activeAlpha = focusAlpha?.let { lyricWordProgressActiveAlpha(it, usesWordProgress) } ?: 1f,
                                activeOpacityLimit = activeOpacityLimit,
                                effectScale = effectScale,
                                fadeWidthPx = fadeWidth,
                                glyphMotionEnabled = wordEffects && durationScale?.scaleFactor != 0f,
                                inactiveAlpha = if (focusAlpha == null) 0.3f else LYRIC_INACTIVE_TEXT_ALPHA,
                                usesWordProgress = focusAlpha == null || usesWordProgress,
                                primaryTextAlpha = if (focusAlpha == null) 1f else
                                    minOf(focusAlpha, activeOpacityLimit) / focusAlpha.coerceAtLeast(LYRIC_INACTIVE_TEXT_ALPHA),
                                highlightViewport = if (captureViewport || wordEffects) Rect(
                                    -offset - 1f, -textTop - glyphOutset - 1f,
                                    size.width - offset + 1f, size.height - textTop + glyphOutset + 1f,
                                ) else null,
                            )
                        }
                    }
                }
            },
    )
}

@Composable
internal fun DesktopSyncedLyricLine(
    line: LyricLine,
    translation: String?,
    animateWords: Boolean,
    translationTracks: List<LyricAuxiliaryText>,
    typography: LyricTypography,
    color: Color,
    currentTime: () -> Long,
) {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val measurer = rememberTextMeasurer()
    val primaryStyle = typography.primary
    val scale = primaryStyle.fontSize.value / LYRIC_PRIMARY_FONT_SIZE_SP
    val phoneticStyle = inlineLyricReadingStyle(typography.romanization, scale)
    val cache = remember(phoneticStyle, density, direction) { PreparedLyricLineCache(phoneticStyle) }
    val fullyVisible = remember { mutableFloatStateOf(1f) }
    val captionMotion = remember { LyricTranslationMotion(true) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = with(density) { maxWidth.toPx() }
        val prepared = remember(line, animateWords, cache, width, measurer, primaryStyle, color) {
            cache.prepare(line, width, measurer, primaryStyle, color, density, direction,
                wordEffects = animateWords, includeInlinePhonetics = line.readings.isNotEmpty())
        }
        TimedLyricLine(
            activeOpacityLimit = 1f,
            line = line,
            translation = translation,
            prepared = prepared,
            usesWordProgress = animateWords,
            primaryTextAlpha = fullyVisible,
            usePlaybackProgress = animateWords || translationTracks.isNotEmpty(),
            translationTracks = translationTracks,
            translationAlpha = color.alpha,
            activeAlpha = fullyVisible,
            currentTimeProvider = currentTime,
            onLivePositionDrawn = null,
            normalTextStyle = primaryStyle,
            translationTextStyle = typography.translation,
            romanizationTextStyle = typography.romanization,
            emphasisColor = color,
            alignmentProgress = fullyVisible,
            lineAlignment = null,
            translationMotion = captionMotion,
            romanizationMotion = captionMotion,
        )
    }
}

@Composable
private fun TimedLyricLine(
    activeOpacityLimit: Float,
    line: LyricLine,
    translation: String?,
    prepared: PreparedLyricLine,
    translationTracks: List<LyricAuxiliaryText>,
    usesWordProgress: Boolean,
    primaryTextAlpha: State<Float>,
    usePlaybackProgress: Boolean,
    translationAlpha: Float,
    activeAlpha: State<Float>,
    currentTimeProvider: () -> Long,
    onLivePositionDrawn: ((Long) -> Unit)?,
    normalTextStyle: TextStyle,
    translationTextStyle: TextStyle,
    romanizationTextStyle: TextStyle,
    emphasisColor: Color,
    alignmentProgress: State<Float>,
    lineAlignment: LyricAlignment?,
    translationMotion: LyricTranslationMotion,
    romanizationMotion: LyricTranslationMotion,
) {
    val latestTimeProvider = rememberUpdatedState(currentTimeProvider)
    val latestLivePositionDrawn = rememberUpdatedState(onLivePositionDrawn)
    val glyphTime = remember(prepared, latestTimeProvider) {
        derivedStateOf(structuralEqualityPolicy()) {
            val position = latestTimeProvider.value()
            prepared.glyphRenderWindow?.sampleLyricGlyphTime(position) ?: position
        }
    }
    val independentlyDrawRows = usesWordProgress && prepared.rows.size > 1
    val paragraphDistance = remember(prepared, glyphTime) {
        derivedStateOf(structuralEqualityPolicy()) {
            prepared.rows.firstOrNull()?.clock?.distanceAt(glyphTime.value) ?: 0f
        }
    }
    val staticCompleted = if (usesWordProgress && !usePlaybackProgress) {
        val completed by remember(line.endTimeMs, latestTimeProvider) {
            derivedStateOf { latestTimeProvider.value() >= line.endTimeMs }
        }
        completed
    } else {
        false
    }
    val phoneticTimeProvider: () -> Long? = {
        if (!usesWordProgress) null else lyricStableRenderPositionMs(
            usePlaybackProgress, staticCompleted, if (usePlaybackProgress) latestTimeProvider.value() else 0L,
        )
    }
    val hasRomanization = remember(line, prepared.hasInlinePhonetics) {
        line.romanization != null || prepared.hasInlinePhonetics
    }
    val verticalPadding = lyricTranslationPaddingDp(
        hasTranslation = translation != null || hasRomanization,
        expansion = maxOf(
            if (translation != null) translationMotion.expansion.value else 0f,
            if (hasRomanization) romanizationMotion.expansion.value else 0f,
        ),
        lyricFontScale = normalTextStyle.fontSize.value / LYRIC_PRIMARY_FONT_SIZE_SP,
    ).dp
    val groups = remember(prepared) {
        if (prepared.hasInlinePhonetics) prepared.rows.map { listOf(it) } else listOf(prepared.rows)
    }
    val density = LocalDensity.current
    val effectScale = with(density) { lyricEffectGeometryScale(normalTextStyle.fontSize.toPx()) }
    val fadeWidth = with(density) { lyricForegroundFadeWidthPx(normalTextStyle.fontSize.toPx()) }
    var motionDurationScale by remember { mutableStateOf<MotionDurationScale?>(null) }
    LaunchedEffect(Unit) { motionDurationScale = coroutineContext[MotionDurationScale] }
    val latestActiveOpacityLimit = rememberUpdatedState(activeOpacityLimit)
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = verticalPadding),
        horizontalAlignment = Alignment.Start,
    ) {
        Column(Modifier.fillMaxWidth().semantics {
            text = AnnotatedString(buildString {
                append(line.displayText)
                if (prepared.hasInlinePhonetics && romanizationMotion.opacity.value > 0f) {
                    for (row in prepared.rows) for (caption in row.phonetics) {
                        append('\n')
                        append(caption.layout.layoutInput.text.text)
                    }
                }
            })
        }) {
            for ((index, rows) in groups.withIndex()) {
                val row = if (prepared.hasInlinePhonetics) rows.single() else null
                if (row != null) {
                    InlineLyricPhonetics(row, romanizationMotion,
                        emphasisColor.copy(alpha = translationAlpha), alignmentProgress,
                        lineAlignment == LyricAlignment.END, phoneticTimeProvider, effectScale, fadeWidth,
                        activeAlpha, motionDurationScale)
                }
                val height = row?.height ?: prepared.heightPx.toFloat()
                val primaryLineModifier = if (index == 0) {
                    Modifier.firstMainLyricLineBottom {
                        rows.firstOrNull()?.let { it.top + it.height - (row?.top ?: 0f) }
                    }
                } else {
                    Modifier
                }
                val groupModifier = Modifier.fillMaxWidth().height(with(density) { height.toDp() })
                    .then(primaryLineModifier)
                val drawRowsModifier: @Composable (List<RowRenderData>, RowRenderData?) -> Modifier =
                    { drawRows, wrappedRow ->
                        val distance = remember(wrappedRow, paragraphDistance) {
                            wrappedRow?.let { visualRow ->
                                derivedStateOf(structuralEqualityPolicy()) {
                                    lyricWrappedRowDistance(
                                        paragraphDistance.value, visualRow.startDistance, visualRow.endDistance,
                                    )
                                }
                            }
                        }
                        val motionTime = remember(wrappedRow, prepared.glyphRenderWindow, glyphTime) {
                            wrappedRow?.let { visualRow ->
                                derivedStateOf(structuralEqualityPolicy()) {
                                    val window = visualRow.glyphMotionWindow
                                    when {
                                        window == null -> 0L
                                        prepared.glyphRenderWindow == null -> glyphTime.value
                                        else -> window.sampleLyricGlyphTime(glyphTime.value)
                                    }
                                }
                            }
                        }
                        val drawTimedLyrics: CacheDrawScope.() -> DrawResult = remember(
                            drawRows, row?.top, line, emphasisColor, alignmentProgress, lineAlignment, effectScale,
                            fadeWidth, usesWordProgress, usePlaybackProgress, staticCompleted, glyphTime, distance,
                            activeAlpha, primaryTextAlpha,
                            motionTime,
                        ) {
                            {
                                onDrawBehind {
                                    if (usesWordProgress) {
                                        latestLivePositionDrawn.value?.invoke(
                                            Snapshot.withoutReadObservation { latestTimeProvider.value() },
                                        )
                                    }
                                    translate(top = -(row?.top ?: 0f)) {
                                        drawLyricsLine(
                                            rows = drawRows,
                                            canvasWidth = size.width,
                                            alignmentProgress = alignmentProgress,
                                            endAligned = lineAlignment == LyricAlignment.END,
                                            positionMs = when {
                                                !usesWordProgress -> 0L
                                                usePlaybackProgress -> motionTime?.value ?: glyphTime.value
                                                staticCompleted -> line.endTimeMs
                                                else -> line.startTimeMs
                                            },
                                            color = emphasisColor,
                                            activeAlpha = activeAlpha.value,
                                            activeOpacityLimit = latestActiveOpacityLimit.value,
                                            effectScale = effectScale,
                                            fadeWidthPx = fadeWidth,
                                            glyphMotionEnabled = motionDurationScale?.scaleFactor != 0f,
                                            usesWordProgress = usesWordProgress,
                                            primaryTextAlpha = primaryTextAlpha.value,
                                            preparedDistance = if (usePlaybackProgress) distance?.value else null,
                                        )
                                    }
                                }
                            }
                        }
                        Modifier.drawWithCache(drawTimedLyrics)
                    }
                if (independentlyDrawRows) {
                    val drawGroups = remember(rows) { rows.map { listOf(it) } }
                    Box(groupModifier) {
                        for (drawRows in drawGroups) {
                            // Record each row in paragraph coordinates so ink can cross row boundaries.
                            Box(Modifier.matchParentSize().graphicsLayer()
                                .then(drawRowsModifier(drawRows, drawRows.single())))
                        }
                    }
                } else {
                    Box(groupModifier.then(drawRowsModifier(rows, null)))
                }
            }
        }
        prepared.standaloneRomanization?.let { romanization ->
            AuxiliaryLyricText(
                text = romanization,
                style = romanizationTextStyle,
                color = emphasisColor.copy(alpha = translationAlpha),
                alignmentProgress = alignmentProgress,
                lineAlignment = lineAlignment,
                motion = romanizationMotion,
                lyricFontScale = normalTextStyle.fontSize.value / LYRIC_PRIMARY_FONT_SIZE_SP,
            )
        }
        translation?.let { translation ->
            AuxiliaryLyricText(
                text = translation,
                tracks = if (usePlaybackProgress) translationTracks else emptyList(),
                currentTime = currentTimeProvider,
                style = translationTextStyle,
                color = emphasisColor.copy(alpha = translationAlpha),
                alignmentProgress = alignmentProgress,
                lineAlignment = lineAlignment,
                motion = translationMotion,
                lyricFontScale = normalTextStyle.fontSize.value / LYRIC_PRIMARY_FONT_SIZE_SP,
            )
        }
    }
}

@Composable
private fun InlineLyricPhonetics(
    row: RowRenderData,
    motion: LyricTranslationMotion,
    color: Color,
    alignmentProgress: State<Float>,
    endAligned: Boolean,
    currentTimeProvider: () -> Long?,
    effectScale: Float,
    fadeWidth: Float,
    activeAlpha: State<Float>,
    durationScale: MotionDurationScale?,
) {
    if (row.phonetics.isEmpty()) return
    val density = LocalDensity.current
    val latestTime = rememberUpdatedState(currentTimeProvider)
    Canvas(Modifier.fillMaxWidth()
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints.copy(minHeight = 0))
            val height = (placeable.height * motion.expansion.value.coerceIn(0f, 1f)).roundToInt()
            layout(placeable.width, constraints.constrainHeight(height)) {
                placeable.place(0, 0)
            }
        }
        .height(with(density) { row.phoneticHeight.toDp() })
        .graphicsLayer {
            alpha = motion.opacity.value
            compositingStrategy = CompositingStrategy.ModulateAlpha
        },
    ) {
        val offset = playerTextAlignmentOffset(row.minX, row.maxX, size.width, alignmentProgress.value, endAligned)
        val strength = if (durationScale?.scaleFactor == 0f) 0f else lyricLineMotionStrength(activeAlpha.value)
        drawLyricPhonetics(row, color, latestTime.value(), size.width, offset, fadeWidth, effectScale, strength)
    }
}

/** Both lyric surfaces share authored pronunciation timing and reveal masks. */
private fun DrawScope.drawLyricPhonetics(
    row: RowRenderData,
    color: Color,
    time: Long?,
    viewportWidth: Float,
    offset: Float = 0f,
    fadeWidth: Float = 0f,
    effectScale: Float = 0f,
    strength: Float = 0f,
) {
    val fade = if (time != null && strength > 0f) row.revealFade(row.clock.distanceAt(time), fadeWidth) else null
    for (caption in row.phonetics) {
        // Keep a grouped reading above the highest glyph in its source range.
        var lift = 0f
        if (fade != null && time != null) {
            for (index in caption.glyphs) {
                val unit = row.layouts[index]
                val scale = unit.scaleAt(time)
                val rise = unit.glyph.floatAt(fade, scale) * effectScale
                lift = minOf(lift, lyricReadingLift(rise, unit.height, scale, strength))
            }
        }
        val position = caption.position + Offset(offset, row.phoneticHeight - caption.layout.size.height + lift)
        if (time == null) {
            drawText(caption.layout, color, topLeft = position)
        } else {
            drawTimedCaption(caption, color, time, viewportWidth, position)
        }
    }
}

private fun DrawScope.drawTimedCaption(
    caption: PreparedPhonetic,
    color: Color,
    time: Long,
    viewportWidth: Float,
    position: Offset,
) {
    // Authored timing controls the mask independently of the original glyph lift.
    var unstarted = true
    var completed = true
    val rowProgress = caption.rowProgress
    for (index in caption.revealRows.indices) {
        val revealRow = caption.revealRows[index]
        val progress = revealRow.progressAt(time)
        rowProgress[index] = progress
        unstarted = unstarted && progress <= 0f
        completed = completed && progress >= 1f
    }
    if (unstarted || completed) {
        drawText(caption.layout, if (completed) color
            else color.copy(alpha = color.alpha * LYRIC_INACTIVE_TEXT_ALPHA), topLeft = position)
        return
    }
    val path = caption.revealPath
    path.reset()
    for (index in caption.revealRows.indices) {
        val revealRow = caption.revealRows[index]
        val progress = rowProgress[index]
        if (progress >= 1f) {
            // Completed tracks retain horizontal ink overhang while other tracks sing.
            path.addRect(Rect(-viewportWidth, revealRow.top, viewportWidth * 2f, revealRow.bottom))
        } else {
            forEachLyricRevealClipRect(revealRow.pieces, progress, revealRow.top, revealRow.bottom) {
                path.addRect(it)
            }
        }
    }
    translate(position.x, position.y) {
        clipPath(path) { drawText(caption.layout, color) }
        clipPath(path, ClipOp.Difference) {
            drawText(caption.layout, color.copy(alpha = color.alpha * LYRIC_INACTIVE_TEXT_ALPHA))
        }
    }
}

@Composable
private fun SyncedLyricLine(
    primaryTextAlpha: Float,
    line: LyricLine,
    translation: String?,
    translationAlpha: State<Float>,
    normalTextStyle: TextStyle,
    translationTextStyle: TextStyle,
    romanizationTextStyle: TextStyle,
    emphasisColor: Color,
    alignmentProgress: State<Float>,
    lineAlignment: LyricAlignment?,
    translationMotion: LyricTranslationMotion,
    romanizationMotion: LyricTranslationMotion,
) {
    var textLayout by remember(line) { mutableStateOf<TextLayoutResult?>(null) }
    val romanization = remember(line) { line.romanization }
    val verticalPadding = lyricTranslationPaddingDp(
        hasTranslation = translation != null || romanization != null,
        expansion = maxOf(
            if (translation != null) translationMotion.expansion.value else 0f,
            if (romanization != null) romanizationMotion.expansion.value else 0f,
        ),
        lyricFontScale = normalTextStyle.fontSize.value / LYRIC_PRIMARY_FONT_SIZE_SP,
    ).dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = verticalPadding),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(
            text = line.displayText,
            modifier = Modifier.fillMaxWidth()
                .firstMainLyricLineBottom { textLayout?.getLineBottom(0) }
                .animatedPlayerTextAlignment(textLayout, alignmentProgress,
                    endAligned = lineAlignment == LyricAlignment.END),
            style = normalTextStyle,
            color = emphasisColor.copy(alpha = emphasisColor.alpha * primaryTextAlpha),
            textAlign = if (lineAlignment == null) TextAlign.Start else TextAlign.Left,
            onTextLayout = { textLayout = it },
        )
        romanization?.let { romanization ->
            AuxiliaryLyricText(
                text = romanization,
                style = romanizationTextStyle,
                color = emphasisColor.copy(alpha = translationAlpha.value),
                alignmentProgress = alignmentProgress,
                lineAlignment = lineAlignment,
                motion = romanizationMotion,
                lyricFontScale = normalTextStyle.fontSize.value / LYRIC_PRIMARY_FONT_SIZE_SP,
            )
        }
        translation?.let { translation ->
            AuxiliaryLyricText(
                text = translation,
                style = translationTextStyle,
                color = emphasisColor.copy(alpha = translationAlpha.value),
                alignmentProgress = alignmentProgress,
                lineAlignment = lineAlignment,
                motion = translationMotion,
                lyricFontScale = normalTextStyle.fontSize.value / LYRIC_PRIMARY_FONT_SIZE_SP,
            )
        }
    }
}

private data class Syllable(val startTimeMs: Long, val endTimeMs: Long, val content: String)

private data class LyricGlyph(
    val bounds: Rect,
    val sourceIndex: Int,
    val sourceCount: Int,
    val visible: Boolean,
    val startDistance: Float,
    val endDistance: Float,
    val glow: LyricGlyphGlow? = null,
)

private data class SyllableLayout(
    val textLayoutResult: TextLayoutResult,
    val effects: LyricWordEffects,
    val animationSource: Syllable,
    val motionSource: Syllable,
    val position: Offset,
    val sourceOrigin: Offset,
    val width: Float,
    val height: Float,
    val firstBaseline: Float,
    val glyph: LyricGlyph,
    val raster: LyricTextRaster?,
) {
    val sourceBounds = glyph.bounds.translate(sourceOrigin)
    val rasterSlice = raster?.slice(sourceBounds)
    val glyphPulse = if (glyph.visible && (effects.scale || effects.glow)) {
        PreparedLyricGlyphPulse(motionSource.startTimeMs, motionSource.endTimeMs, glyph.sourceIndex, glyph.sourceCount)
    } else null
}

private class PreparedPhonetic(
    val layout: TextLayoutResult,
    val position: Offset,
    tracks: List<LyricAuxiliaryText>,
    val glyphs: IntRange,
    sourceProgress: (Long) -> Float,
) {
    val revealPath = Path()
    val revealRows: List<PhoneticRevealRow> = run {
        val clusters = paragraphClusters(layout, layout.layoutInput.text.text)
        val advances = paragraphAdvances(clusters, layout.layoutInput.text.length)
        val clocks = buildMap<Int, LyricParagraphClock?> {
            var offset = 0
            for (track in tracks) {
                val trackOffset = offset
                val timings = lyricPhoneticTimings(track) { advances[trackOffset + it] }
                val clock = timings.takeIf { it.isNotEmpty() }?.let(::LyricParagraphClock)
                if (track.text.isNotEmpty()) {
                    for (row in layout.getLineForOffset(offset)..layout.getLineForOffset(offset + track.text.lastIndex)) {
                        put(row, clock)
                    }
                }
                offset += track.text.length + 1
            }
        }
        val totalAdvance = advances.last()
        val sourceDistance = { time: Long -> sourceProgress(time) * totalAdvance }
        clusters.groupBy { it.row }.map { (row, clusters) ->
            PhoneticRevealRow(layout.getLineTop(row), layout.getLineBottom(row),
                clusters.filter { it.endDistance > it.startDistance }.map { cluster ->
                    LyricRevealPiece(
                        if (cluster.rtl) cluster.bounds.right else cluster.bounds.left,
                        if (cluster.rtl) cluster.bounds.left else cluster.bounds.right,
                        cluster.startDistance, cluster.endDistance,
                    )
                }, clocks[row], sourceDistance)
        }
    }
    val rowProgress = FloatArray(revealRows.size)
}

private data class PhoneticRevealRow(
    val top: Float, val bottom: Float, val pieces: List<LyricRevealPiece>, val clock: LyricParagraphClock?,
    val sourceDistance: ((Long) -> Float)? = null,
) {
    fun progressAt(time: Long): Float {
        val distance = clock?.distanceAt(time) ?: sourceDistance?.invoke(time) ?: return 1f
        val start = pieces.firstOrNull()?.startDistance ?: return 1f
        val end = pieces.lastOrNull()?.endDistance ?: return 1f
        return if (end > start) ((distance - start) / (end - start)).coerceIn(0f, 1f) else 1f
    }
}

private data class RowRenderData(
    val layouts: List<SyllableLayout>,
    val minX: Float,
    val maxX: Float,
    val width: Float,
    val layerBounds: Rect,
    val top: Float,
    val height: Float,
    val startDistance: Float,
    val endDistance: Float,
    val pieces: List<LyricRevealPiece>,
    val clock: LyricParagraphClock,
    val phonetics: List<PreparedPhonetic> = emptyList(),
) {
    val phoneticHeight = phonetics.maxOfOrNull { it.position.y + it.layout.size.height } ?: 0f
    val firstGlyphStart = layouts.minOfOrNull { it.glyph.startDistance } ?: 0f
    val firstGlyphEnd = layouts.minOfOrNull { it.glyph.endDistance } ?: 0f
    val lastGlyphEnd = layouts.maxOfOrNull { it.glyph.endDistance } ?: 0f
    val glyphMotionWindow: LongRange? = run {
        var first = Long.MAX_VALUE
        var last = Long.MIN_VALUE
        for (glyph in layouts) {
            if (!glyph.effects.glow && !glyph.effects.scale) continue
            first = minOf(first, glyph.animationSource.startTimeMs, glyph.motionSource.startTimeMs)
            last = maxOf(last, glyph.animationSource.endTimeMs, glyph.motionSource.endTimeMs)
        }
        if (first <= last) lyricGlyphMotionWindow(first, last) else null
    }
    private val contiguousRevealDirection = pieces.firstOrNull()?.let { first ->
        val direction = if (first.endX > first.startX) 1f else -1f
        direction.takeIf {
            pieces.all { piece ->
                val expected = first.startX + (piece.startDistance - first.startDistance) * direction
                abs(piece.startX - expected) < 0.01f && (piece.endX - piece.startX) * direction > 0f
            }
        }
    }
    private val revealMask = if (contiguousRevealDirection == null) LyricRevealMask(pieces) else null
    private var previousFade: LyricFadeBounds? = null
    private var previousActiveAlpha = Float.NaN
    private var previousInactiveAlpha = Float.NaN
    private var previousGradient: Brush? = null

    fun gradient(activeAlpha: Float, fade: LyricFadeBounds, inactiveAlpha: Float): Brush {
        if (previousFade == fade && previousActiveAlpha == activeAlpha && previousInactiveAlpha == inactiveAlpha) {
            previousGradient?.let { return it }
        }
        return buildGradient(activeAlpha, fade, inactiveAlpha).also { brush ->
            previousFade = fade
            previousActiveAlpha = activeAlpha
            previousInactiveAlpha = inactiveAlpha
            previousGradient = brush
        }
    }

    private fun buildGradient(activeAlpha: Float, fade: LyricFadeBounds, inactiveAlpha: Float): Brush {
        contiguousRevealDirection?.let { direction ->
            val first = pieces.first()
            return Brush.horizontalGradient(
                listOf(Color.White.copy(alpha = activeAlpha), Color.White.copy(alpha = inactiveAlpha)),
                startX = first.startX + (fade.startX - first.startDistance) * direction,
                endX = first.startX + (fade.endX - first.startDistance) * direction,
            )
        }
        val mask = requireNotNull(revealMask)
        val count = mask.update(fade, activeAlpha, inactiveAlpha)
        val left = mask.coordinate(0)
        val right = mask.coordinate(count - 1)
        return Brush.horizontalGradient(
            colorStops = Array(count) { index ->
                ((mask.coordinate(index) - left) / (right - left)) to Color.White.copy(alpha = mask.opacity(index))
            },
            startX = left, endX = right,
        )
    }
}

private data class PreparedLyricLine(
    val rows: List<RowRenderData>,
    val heightPx: Int,
    val rasterBytes: Long,
    val standaloneRomanization: String? = null,
    val glyphRenderWindow: LongRange? = null,
) {
    val hasInlinePhonetics = rows.any { it.phonetics.isNotEmpty() }
}

private fun PreparedLyricLine.visualOutsets(
    widthPx: Float,
    density: androidx.compose.ui.unit.Density,
    endAligned: Boolean,
): LayerOutsets {
    var addedHeight = 0f
    val bounds = rows.fold(Rect(0f, 0f, widthPx, heightPx.toFloat())) { bounds, row ->
        val centerOffset = playerTextAlignmentOffset(row.minX, row.maxX, widthPx, 1f, endAligned)
        val before = addedHeight
        addedHeight += row.phoneticHeight
        bounds.lyricUnion(row.layerBounds.translate(Offset(0f, before)))
            .lyricUnion(row.layerBounds.translate(Offset(centerOffset, before)))
            .lyricUnion(row.layerBounds.translate(Offset(0f, addedHeight)))
            .lyricUnion(row.layerBounds.translate(Offset(centerOffset, addedHeight)))
    }
    return lyricLayerOutsets(bounds, widthPx, heightPx.toFloat(), density)
}

private data class ParagraphSource(val word: LyricWord, val start: Int, val end: Int)

private inline fun firstParagraphIndex(size: Int, startsAtOrAfter: (Int) -> Boolean): Int {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (startsAtOrAfter(mid)) high = mid else low = mid + 1
    }
    return low
}

private data class ParagraphCluster(
    val range: IntRange,
    val row: Int,
    val bounds: Rect,
    val rtl: Boolean,
    val startDistance: Float = 0f,
    val endDistance: Float = 0f,
)

private data class ParagraphCaption(
    val start: Int,
    val end: Int,
    val layout: TextLayoutResult,
    val tracks: List<LyricAuxiliaryText>,
)

/** Native shaping sees the complete sentence, never the authored timing boundaries. */
private fun paragraphClusters(
    layout: TextLayoutResult,
    text: String,
    layoutOffsets: IntArray? = null,
    graphemes: List<IntRange> = lyricGraphemeRanges(text),
): List<ParagraphCluster> {
    val result = mutableListOf<ParagraphCluster>()
    fun visualOffset(offset: Int) = layoutOffsets?.get(offset) ?: offset
    for (range in graphemes) {
        val row = layout.getLineForOffset(visualOffset(range.first))
        var left = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        for (offset in range) {
            val box = layout.getBoundingBox(visualOffset(offset))
            left = minOf(left, box.left)
            right = maxOf(right, box.right)
        }
        val visibleEnd = layout.getLineEnd(row, visibleEnd = true)
        val bounds = Rect(left, layout.getLineTop(row),
            if (visualOffset(range.first) >= visibleEnd) left else right, layout.getLineBottom(row))
        val previous = result.lastOrNull()
        val content = text.substring(range)
        val rtl = layout.getBidiRunDirection(visualOffset(range.first)) == ResolvedTextDirection.Rtl
        val joined = previous != null &&
            previous.rtl == rtl &&
            !text.substring(previous.range).any(Char::isWhitespace) && !content.any(Char::isWhitespace) &&
            lyricUsesJoinedGlyphs(content) && lyricUsesJoinedGlyphs(text.substring(previous.range))
        val overlaps = previous != null && bounds.width > 0f && previous.bounds.width > 0f &&
            minOf(previous.bounds.right, bounds.right) - maxOf(previous.bounds.left, bounds.left) > 0.5f
        if (previous != null && previous.row == row && previous.rtl == rtl &&
            (joined || overlaps || bounds.width <= 0f && !content.isBlank())) {
            result[result.lastIndex] = previous.copy(
                range = previous.range.first..range.last,
                bounds = previous.bounds.lyricUnion(bounds),
            )
        } else {
            result += ParagraphCluster(range, row, bounds, rtl)
        }
    }
    var distance = 0f
    return result.map { cluster ->
        val start = distance
        distance += cluster.bounds.width.coerceAtLeast(0f)
        cluster.copy(startDistance = start, endDistance = distance)
    }
}

private fun paragraphAdvances(clusters: List<ParagraphCluster>, textLength: Int): FloatArray =
    FloatArray(textLength + 1).also { advances ->
        for (cluster in clusters) for (offset in cluster.range.first..cluster.range.last + 1) {
            advances[offset] = cluster.startDistance + (cluster.endDistance - cluster.startDistance) *
                (offset - cluster.range.first) / (cluster.range.last + 1 - cluster.range.first)
        }
    }

/** Score safe breaks using shaped original widths and pronunciation occupancy. */
private fun prepareAnnotatedParagraphBreaks(
    text: String,
    sources: List<ParagraphSource>,
    annotations: LyricPhonetics?,
    measurer: TextMeasurer,
    style: TextStyle,
    phoneticStyle: TextStyle?,
    languageTag: String?,
    graphemes: List<IntRange>,
): (Float) -> LyricLayoutText {
    if (text.isEmpty()) return { lyricLayoutText(text) }
    val whole = measurer.measure(text, style, softWrap = false)
    val clusters = paragraphClusters(whole, text, graphemes = graphemes)
    val advances = paragraphAdvances(clusters, text.length)
    val captions = paragraphCaptions(clusters, sources, annotations, text, measurer, phoneticStyle)
    val captionRanges = captions.map { clusters[it.start].range.first..clusters[it.end].range.last }
    val separation = measurer.measure(" ", style, softWrap = false).size.width.toFloat()
    val safe = clusters.flatMap { listOf(it.range.first, it.range.last + 1) }.toSet()
    val locale = languageTag?.let(Locale::forLanguageTag) ?: Locale.getDefault()
    val originalWidths = FloatArray(captions.size) { index ->
        val range = captionRanges[index]
        advances[range.last + 1] - advances[range.first]
    }
    val extraWidths = FloatArray(captions.size) { index ->
        (captions[index].layout.size.width + separation - originalWidths[index]).coerceAtLeast(0f)
    }
    return { width ->
        val breaks = lyricAnnotationLineBreaks(text, width, locale, safe, captionRanges) { start, end ->
            var required = advances[end] - advances[start]
            for ((index, range) in captionRanges.withIndex()) {
                val from = maxOf(start, range.first)
                val to = minOf(end, range.last + 1)
                if (to <= from) continue
                val original = originalWidths[index]
                val fraction = if (original > 0f) (advances[to] - advances[from]) / original else 1f
                required += extraWidths[index] * fraction
            }
            required
        }
        lyricLayoutText(text, breaks ?: intArrayOf())
    }
}

private fun paragraphCaptions(
    clusters: List<ParagraphCluster>, sources: List<ParagraphSource>, annotations: LyricPhonetics?,
    text: String, measurer: TextMeasurer, style: TextStyle?,
    maxWidth: Int = Constraints.Infinity,
): List<ParagraphCaption> {
    if (annotations == null || style == null) return emptyList()
    data class CaptionRange(val start: Int, val end: Int, val tracks: List<LyricAuxiliaryText>)
    // A reading can span multiple timed words or only part of an untimed line.
    val count = annotations.readings.size.takeIf { it > 0 } ?: sources.size
    val ranges = (0 until count).flatMap { index ->
        val reading = annotations.readings.getOrNull(index)
        val startOffset = reading?.start ?: sources[index].start
        val endOffset = reading?.end ?: sources[index].end
        if (annotations.words.getOrNull(index) == null) return@flatMap emptyList()
        val first = firstParagraphIndex(clusters.size) { clusters[it].range.last >= startOffset }
        val end = firstParagraphIndex(clusters.size) { clusters[it].range.first >= endOffset }
        val touched = first until end
        val rows = touched.groupBy { clusters[it].row }.values.toList()
        val captions = annotations.wordAnnotationRows(index, rows.map { row ->
            text.substring(maxOf(startOffset, clusters[row.first()].range.first),
                minOf(endOffset, clusters[row.last()].range.last + 1))
        })
        rows.mapIndexedNotNull { row, indices ->
            captions[row].takeIf { tracks -> tracks.any { it.text.isNotBlank() } }?.let { tracks ->
                CaptionRange(indices.first(), indices.last(), tracks)
            }
        }
    }.sortedBy { it.start }
    val merged = mutableListOf<CaptionRange>()
    for (range in ranges) {
        val previous = merged.lastOrNull()
        if (previous != null && range.start <= previous.end) {
            merged[merged.lastIndex] = previous.copy(end = maxOf(previous.end, range.end),
                tracks = lyricMergePhoneticTracks(previous.tracks, range.tracks))
        } else merged += range
    }
    return merged.map { caption ->
        val tracks = caption.tracks
        val visibleTracks = tracks.filter { it.text.isNotBlank() }.distinctBy { it.text }
        ParagraphCaption(caption.start, caption.end,
            measurer.measure(visibleTracks.joinToString("\n") { it.text },
                style, softWrap = maxWidth != Constraints.Infinity,
                constraints = Constraints(maxWidth = maxWidth)),
            visibleTracks)
    }
}

private fun LyricLine.canTintLyricRaster(): Boolean {
    fun String.isPlainText() = all { it.isLetter() || it.isWhitespace() || it in ".,!?'，。！？、…" }
    return if (words.isEmpty()) text?.isPlainText() == true else words.all { it.text.isPlainText() }
}

/** Retain one paragraph raster and its original timing through lazy-item disposal. */
private class PreparedLyricLineCache(
    private val phoneticStyle: TextStyle? = null,
    private val languageTag: String? = null,
) {
    private data class Key(
        val line: LyricLine,
        val width: Float,
        val wordEffects: Boolean,
        val style: TextStyle,
        val color: Color,
        val includeInlinePhonetics: Boolean,
    )
    private val entries = LinkedHashMap<Key, PreparedLyricLine>(32, 0.75f, true)
    private var rasterBytes = 0L

    fun prepare(
        line: LyricLine, width: Float, measurer: TextMeasurer, style: TextStyle,
        color: Color, density: androidx.compose.ui.unit.Density, direction: LayoutDirection,
        wordEffects: Boolean = true,
        annotations: LyricPhonetics? = null,
        includeInlinePhonetics: Boolean = phoneticStyle != null,
        warmup: kotlin.coroutines.CoroutineContext? = null,
    ): PreparedLyricLine {
        // Color fonts and partially transparent ink must keep their original raster.
        val ink = if (color.alpha == 1f && line.canTintLyricRaster()) Color.Unspecified else color
        val key = Key(line, width, wordEffects, style, ink, includeInlinePhonetics)
        synchronized(entries) { entries[key]?.let { return it } }
        var sourceOffset = 0
        val words = line.animationWords()
        val sources = words.map { word ->
            val start = sourceOffset
            sourceOffset += word.text.length + if (word.hasTrailingSpace) 1 else 0
            ParagraphSource(word, start, sourceOffset)
        }
        val text = sources.joinToString("") { it.word.text + if (it.word.hasTrailingSpace) " " else "" }
        val graphemes = lyricGraphemeRanges(text)
        val phonetics = annotations ?: lyricPhonetics(line)
        val inlineAnnotations = phonetics.takeIf { includeInlinePhonetics }
        val paragraphStyle = style.copy(lineHeightStyle = LyricLineHeightStyle)
        val bounded = width < 1_000_000f
        val available = width.toInt().coerceAtLeast(1)
        lateinit var layout: TextLayoutResult
        var clusters = emptyList<ParagraphCluster>()
        var captionsByRow = emptyMap<Int, List<ParagraphCaption>>()
        var layoutText = lyricLayoutText(text)
        val separation = if (inlineAnnotations?.hasAnnotations == true) {
            measurer.measure(" ", style).size.width.toFloat()
        } else 0f
        val annotatedBreaks = if (bounded && inlineAnnotations?.hasAnnotations == true) {
            prepareAnnotatedParagraphBreaks(text, sources, inlineAnnotations, measurer, paragraphStyle,
                phoneticStyle, line.language ?: languageTag, graphemes)
        } else null
        // Pronunciation can reserve extra horizontal room, but original glyphs still come
        // from one contextual paragraph layout. Only supplied word annotations participate.
        fun measureParagraph(measureWidth: Int): Float {
            if (annotatedBreaks != null) layoutText = annotatedBreaks(measureWidth.toFloat())
            layout = measurer.measure(layoutText.text, paragraphStyle,
                softWrap = layoutText.text == text,
                constraints = if (bounded) Constraints(maxWidth = measureWidth) else Constraints(),
                overflow = TextOverflow.Visible)
            clusters = paragraphClusters(layout, text, layoutText.layoutOffsets, graphemes)
            captionsByRow = paragraphCaptions(clusters, sources, inlineAnnotations, text, measurer, phoneticStyle,
                if (bounded) available else Constraints.Infinity).groupBy { clusters[it.start].row }
            val maxWidth = (0 until layout.lineCount).maxOfOrNull { row ->
                val extra = captionsByRow[row].orEmpty().sumOf { caption ->
                    val covered = clusters.subList(caption.start, caption.end + 1)
                    val original = covered.maxOf { it.bounds.right } - covered.minOf { it.bounds.left }
                    (caption.layout.size.width + separation - original).coerceAtLeast(0f).toDouble()
                }.toFloat()
                layout.getLineRight(row) - layout.getLineLeft(row) + extra
            } ?: 0f
            return maxWidth
        }
        val initialRequiredWidth = measureParagraph(available)
        if (bounded && initialRequiredWidth > available + 0.5f) {
            // Measure indivisible glyphs in their paragraph context, not in isolation.
            val minimum = ceil(graphemes.maxOfOrNull { range ->
                val boxes = range.map { layout.getBoundingBox(layoutText.layoutOffsets[it]) }
                boxes.maxOf { it.right } - boxes.minOf { it.left }
            } ?: 1f).toInt().coerceIn(1, available)
            lyricParagraphReflowWidth(available, minimum) { candidate ->
                if (candidate == available) initialRequiredWidth else measureParagraph(candidate)
            }
        }
        val advances = paragraphAdvances(clusters, text.length)
        val clock = LyricParagraphClock(sources.map { source ->
            LyricTimedDistance(source.word.startTimeMs, source.word.endTimeMs, advances[source.start], advances[source.end])
        })
        val animationSources = sources.map { source ->
            Syllable(source.word.startTimeMs, source.word.endTimeMs,
                source.word.text + if (source.word.hasTrailingSpace) " " else "")
        }
        val sourceGraphemes = animationSources.map { lyricGraphemeRanges(it.content) }
        val sourceEffects = animationSources.mapIndexed { index, source ->
            lyricWordEffects(source.content, source.endTimeMs - source.startTimeMs,
                line.hasWordTiming && wordEffects, sourceGraphemes[index])
        }
        val effectScale = with(density) { lyricEffectGeometryScale(style.fontSize.toPx()) }
        var remainingBytes = 4L * 1024 * 1024
        if (warmup != null) {
            warmup.ensureActive()
            synchronized(entries) { entries[key]?.let { return it } }
        }
        val latinRuns = if (wordEffects && text.any { it in 'A'..'Z' || it in 'a'..'z' }) {
            LyricRunRasterizer(layout, color)
        } else null
        val paragraphRaster by lazy(LazyThreadSafetyMode.NONE) {
            prepareLyricTextRaster(layout, color, density, direction, remainingBytes)?.also {
                remainingBytes -= it.byteCount
            }
        }
        val clustersByRow = clusters.indices.groupBy { clusters[it].row }
        val rows = (0 until layout.lineCount).map { row ->
            val top = layout.getLineTop(row)
            val height = layout.getLineBottom(row) - top
            val indices = clustersByRow[row].orEmpty()
            val rowCaptions = captionsByRow[row].orEmpty()
                .sortedBy { caption -> clusters.subList(caption.start, caption.end + 1).minOf { it.bounds.left } }
            val shifts = mutableMapOf<Int, Float>()
            val captionOffsets = FloatArray(rowCaptions.size)
            var extra = 0f
            for ((captionIndex, caption) in rowCaptions.withIndex()) {
                val covered = clusters.subList(caption.start, caption.end + 1)
                val left = covered.minOf { it.bounds.left }
                val right = covered.maxOf { it.bounds.right }
                val addition = (caption.layout.size.width + separation - (right - left)).coerceAtLeast(0f)
                for (index in indices) {
                    if (clusters[index].bounds.left >= right) shifts[index] = (shifts[index] ?: 0f) + addition
                    else if (index in caption.start..caption.end) shifts[index] = (shifts[index] ?: 0f) + addition / 2f
                }
                captionOffsets[captionIndex] = left + extra + (right - left + addition - caption.layout.size.width) / 2f
                extra += addition
            }
            val nativeLeft = layout.getLineLeft(row)
            val nativeRight = layout.getLineRight(row)
            val rowWidth = nativeRight - nativeLeft + extra
            val rtl = text.isNotEmpty() && layout.getParagraphDirection(layout.getLineStart(row)) == ResolvedTextDirection.Rtl
            val baseShift = if (rtl && bounded && paragraphStyle.textAlign != TextAlign.Left)
                width - rowWidth - nativeLeft else 0f
            var previousNonPunctuationSource: Syllable? = null
            val units = indices.mapNotNull { index ->
                val cluster = clusters[index]
                val content = text.substring(cluster.range)
                if (content.isBlank()) return@mapNotNull null
                val owner = firstParagraphIndex(sources.size) { sources[it].end > cluster.range.first }
                val ownerEnd = firstParagraphIndex(sources.size) { sources[it].start > cluster.range.last }
                val owners = owner until ownerEnd
                val singleOwner = ownerEnd == owner + 1
                val source = if (singleOwner) animationSources[owner] else Syllable(
                    owners.minOf { sources[it].word.startTimeMs }, owners.maxOf { sources[it].word.endTimeMs },
                    owners.joinToString("") { animationSources[it].content })
                val motionSource = if (content.trim().all(Char::isPunctuation)) {
                    previousNonPunctuationSource ?: source
                } else {
                    previousNonPunctuationSource = source
                    source
                }
                val joined = lyricUsesJoinedGlyphs(content)
                val sourceRanges = if (singleOwner) sourceGraphemes[owner] else lyricGraphemeRanges(source.content)
                val sourceOffsetInWord = cluster.range.first - sources[owner].start
                val sourceIndex = sourceRanges.binarySearch { range ->
                    when {
                        range.last < sourceOffsetInWord -> -1
                        range.first > sourceOffsetInWord -> 1
                        else -> 0
                    }
                }.coerceAtLeast(0)
                val effects = if (singleOwner) sourceEffects[owner] else LyricWordEffects(
                    glow = owners.any { sourceEffects[it].glow },
                    scale = owners.any { sourceEffects[it].scale },
                )
                val left = cluster.bounds.left
                val right = cluster.bounds.right
                val isolated = if (latinRuns != null && !cluster.rtl && content.all {
                        it in '!'..'~' || it in '\u00c0'..'\u024f' ||
                            it in '\u0300'..'\u036f' || it in '\u2010'..'\u201f'
                    }) {
                    latinRuns.render(layoutText.layoutOffsets[cluster.range.first],
                        layoutText.layoutOffsets[cluster.range.last] + 1, row, left, remainingBytes)
                } else null
                remainingBytes -= isolated?.first?.byteCount ?: 0L
                val raster = isolated?.first ?: paragraphRaster
                val padding = raster?.padding?.toFloat() ?: lyricGlyphOutsetPx(style.fontSize.value)
                val origin = Offset(left, top) - (isolated?.second ?: Offset.Zero)
                val bounds = if (isolated != null) {
                    Rect(-origin, Size(isolated.first.image.width.toFloat(), isolated.first.image.height.toFloat()))
                } else Rect(
                    if (left <= nativeLeft) -padding else 0f,
                    if (row == 0) -padding else 0f,
                    right - left + if (right >= nativeRight) padding else 0f,
                    height + if (row == layout.lineCount - 1) padding else 0f,
                )
                val rawGlow = if (raster != null && effects.glow) {
                    warmup?.ensureActive()
                    prepareLyricGlyphGlow(raster, bounds.translate(origin),
                        wordMotion(0.5f, source.endTimeMs - source.startTimeMs).glowRadius * effectScale,
                        color, remainingBytes)
                } else null
                remainingBytes -= rawGlow?.byteCount ?: 0L
                val glow = rawGlow?.translated(-origin)
                val glyph = LyricGlyph(bounds, if (joined) 0 else sourceIndex,
                    if (joined) 1 else sourceRanges.size,
                    content.any { !it.isWhitespace() && !it.isPunctuation() },
                    cluster.startDistance, cluster.endDistance, glow)
                SyllableLayout(layout, effects, source, motionSource,
                    Offset(left + baseShift + (shifts[index] ?: 0f), top), origin, right - left,
                    height, layout.getLineBaseline(row) - top, glyph, raster)
            }
            val phonetics = rowCaptions.mapIndexed { index, caption ->
                val startDistance = clusters[caption.start].startDistance
                val endDistance = clusters[caption.end].endDistance
                val start = firstParagraphIndex(units.size) { units[it].glyph.endDistance > startDistance }
                val end = firstParagraphIndex(units.size) { units[it].glyph.startDistance >= endDistance }
                PreparedPhonetic(caption.layout, Offset(captionOffsets[index] + baseShift, 0f),
                    caption.tracks, start until end) { time ->
                    clock.progressBetween(time, startDistance, endDistance)
                }
            }
            val pieces = indices.mapNotNull { index ->
                val cluster = clusters[index]
                if (cluster.endDistance <= cluster.startDistance) return@mapNotNull null
                val shift = baseShift + (shifts[index] ?: 0f)
                LyricRevealPiece(
                    (if (cluster.rtl) cluster.bounds.right else cluster.bounds.left) + shift,
                    (if (cluster.rtl) cluster.bounds.left else cluster.bounds.right) + shift,
                    cluster.startDistance, cluster.endDistance)
            }
            val minX = nativeLeft + baseShift
            val maxX = maxOf(minX + rowWidth, phonetics.maxOfOrNull { it.position.x + it.layout.size.width } ?: minX)
            val coverage = units.fold(Rect(minX, top, maxX, top + height)) { bounds, unit ->
                val glyph = unit.glyph
                val ink = glyph.glow?.let { glyph.bounds.lyricUnion(it.bounds) } ?: glyph.bounds
                val scale = if (unit.effects.scale && glyph.visible)
                    wordMotion(0.5f, unit.animationSource.endTimeMs - unit.animationSource.startTimeMs).scale else 1f
                bounds.lyricUnion(lyricGlyphVisualBounds(ink,
                    lyricCharacterPivot(Offset.Zero, unit.width, height), scale,
                    LYRIC_FLOAT_MAX_OFFSET_PX * effectScale).translate(unit.position))
            }
            val rowStart = advances[layoutText.sourceOffsets[layout.getLineStart(row)]]
            val rowEnd = advances[layoutText.sourceOffsets[layout.getLineEnd(row)]]
            RowRenderData(units, minX, maxX, maxX - minX, coverage, top, height,
                rowStart, rowEnd, pieces, clock, phonetics)
        }
        val annotationHeight = rows.sumOf { it.phoneticHeight.toDouble() }.toFloat()
        val prepared = PreparedLyricLine(rows, ceil(layout.size.height + annotationHeight).toInt(),
            4L * 1024 * 1024 - remainingBytes, phonetics.standaloneRomanization,
            glyphRenderWindow = lyricGlyphRenderWindow(words))
        warmup?.ensureActive()
        synchronized(entries) {
            entries[key]?.let { return it }
            entries[key] = prepared
            rasterBytes += prepared.rasterBytes
            while (entries.size > 32 || rasterBytes > 12L * 1024 * 1024) {
                val iterator = entries.entries.iterator()
                rasterBytes -= iterator.next().value.rasterBytes
                iterator.remove()
            }
        }
        return prepared
    }
}

internal fun shouldUseWordAnimation(content: String, durationMs: Long): Boolean =
    lyricWordEffects(content, durationMs).scale

internal const val LYRIC_FLOAT_MAX_OFFSET_PX = 4f

private fun Char.isPunctuation(): Boolean = when (Character.getType(this)) {
    Character.CONNECTOR_PUNCTUATION.toInt(), Character.DASH_PUNCTUATION.toInt(),
    Character.START_PUNCTUATION.toInt(), Character.END_PUNCTUATION.toInt(),
    Character.INITIAL_QUOTE_PUNCTUATION.toInt(), Character.FINAL_QUOTE_PUNCTUATION.toInt(),
    Character.OTHER_PUNCTUATION.toInt() -> true
    else -> false
}

private fun DrawScope.drawLyricsLine(
    rows: List<RowRenderData>,
    canvasWidth: Float,
    alignmentProgress: State<Float>,
    endAligned: Boolean,
    positionMs: Long,
    color: Color,
    activeAlpha: Float,
    effectScale: Float,
    fadeWidthPx: Float,
    glyphMotionEnabled: Boolean,
    inactiveAlpha: Float = LYRIC_INACTIVE_TEXT_ALPHA,
    activeOpacityLimit: Float = 1f,
    usesWordProgress: Boolean = true,
    primaryTextAlpha: Float = 1f,
    preparedDistance: Float? = null,
    highlightViewport: Rect? = null,
) {
    val motionStrength = lyricLineMotionStrength(activeAlpha)
    val foregroundAlpha = minOf(activeAlpha, activeOpacityLimit)
    rows.forEach { row ->
        if (row.layouts.isEmpty()) return@forEach
        val offset = playerTextAlignmentOffset(row.minX, row.maxX, canvasWidth, alignmentProgress.value, endAligned)
        if (!usesWordProgress) {
            translate(left = offset) { drawStaticLyricRow(row.layouts, color, primaryTextAlpha) }
            return@forEach
        }
        val distance = preparedDistance ?: row.clock.distanceAt(positionMs)
        val fade = row.revealFade(distance, fadeWidthPx)
        val uniformAlpha = when {
            distance <= row.startDistance -> inactiveAlpha
            distance >= row.endDistance -> foregroundAlpha
            foregroundAlpha == inactiveAlpha -> inactiveAlpha
            else -> null
        }
        withTransform({ translate(left = offset) }) {
            if (uniformAlpha != null) {
                drawRowText(row, color, positionMs, motionStrength, effectScale, uniformAlpha,
                    fade, glyphMotionEnabled)
            } else {
                val layerBounds = if (highlightViewport == null) row.layerBounds
                    else row.layerBounds.intersect(highlightViewport.translate(Offset(-offset, 0f)))
                if (layerBounds.isEmpty) return@withTransform
                drawIntoCanvas { canvas ->
                    canvas.saveLayer(layerBounds, LyricLayerPaint)
                    drawRowText(row, color, positionMs, motionStrength, effectScale, 1f,
                        fade, glyphMotionEnabled, layerBounds.takeIf { highlightViewport != null })
                    drawRect(
                        brush = row.gradient(foregroundAlpha, fade, inactiveAlpha),
                        topLeft = row.layerBounds.topLeft,
                        size = row.layerBounds.size,
                        blendMode = BlendMode.DstIn,
                    )
                    canvas.restore()
                }
            }
        }
    }
}

internal fun DrawScope.drawLyricForeground(
    textLayoutResult: TextLayoutResult,
    color: Color,
    topLeft: Offset = Offset.Zero,
) {
    drawText(
        textLayoutResult = textLayoutResult,
        color = color,
        topLeft = topLeft,
        shadow = Shadow.None,
    )
}

internal fun lyricLineMotionStrength(activeAlpha: Float): Float =
    ((activeAlpha - LYRIC_INACTIVE_TEXT_ALPHA) / (1f - LYRIC_INACTIVE_TEXT_ALPHA)).coerceIn(0f, 1f)

internal fun WordMotion.withLineStrength(strength: Float, enabled: Boolean = true): WordMotion {
    val amount = if (enabled) strength.coerceIn(0f, 1f) else 0f
    return copy(
        scale = 1f + (scale - 1f) * amount,
        offsetYPx = offsetYPx * amount,
        glowAlpha = glowAlpha * amount,
    )
}

private fun linePixelPosition(row: RowRenderData, positionMs: Long): Float {
    return lyricRevealPosition(row.pieces, row.clock.distanceAt(positionMs))
}

private fun DrawScope.drawStaticLyricRow(
    layouts: List<SyllableLayout>, color: Color, alpha: Float, liftedOffset: Offset = Offset.Zero,
    visibleBounds: Rect? = null,
) {
    for (layout in layouts) {
        val position = layout.position - layout.sourceOrigin + liftedOffset
        if (visibleBounds != null && !visibleBounds.overlaps(layout.sourceBounds.translate(position))) continue
        drawLyricRasterOrText(layout.textLayoutResult, layout.raster, color,
            position, layout.sourceBounds, alpha, layout.rasterSlice)
    }
}

private fun RowRenderData.revealFade(distance: Float, width: Float) =
    lyricFadeBounds(startDistance, endDistance, distance, minOf(width, endDistance - startDistance).coerceAtLeast(1f))

private fun SyllableLayout.scaleAt(time: Long): Float {
    val pulse = glyphPulse ?: return 1f
    if (!effects.scale ||
        time <= animationSource.startTimeMs || time >= animationSource.endTimeMs
    ) return 1f
    return pulse.scale(pulse.valueAt(time))
}

private fun LyricGlyph.floatAt(fade: LyricFadeBounds, scale: Float): Float {
    if (fade.endX <= startDistance) return 0f
    if (fade.startX >= endDistance && scale == 1f) return -LYRIC_FLOAT_MAX_OFFSET_PX
    val center = (startDistance + endDistance) / 2f
    val radius = (endDistance - startDistance) * scale / 2f
    return lyricRevealFloatOffset(lyricGlyphRevealProgress(center - radius, center + radius, fade))
}

private fun DrawScope.drawRowText(
    row: RowRenderData,
    color: Color,
    positionMs: Long,
    motionStrength: Float,
    effectScale: Float,
    alpha: Float,
    fade: LyricFadeBounds,
    glyphMotionEnabled: Boolean,
    visibleBounds: Rect? = null,
) {
    val layouts = row.layouts
    if (!glyphMotionEnabled || motionStrength == 0f) {
        drawStaticLyricRow(layouts, color, alpha, visibleBounds = visibleBounds)
        return
    }
    val motionWindow = row.glyphMotionWindow
    if (fade.endX <= row.firstGlyphStart && fade.startX < row.firstGlyphEnd &&
        (motionWindow == null || positionMs <= motionWindow.first)
    ) {
        drawStaticLyricRow(layouts, color, alpha, visibleBounds = visibleBounds)
        return
    }
    val fullyRaisedOffset = Offset(0f, -LYRIC_FLOAT_MAX_OFFSET_PX * effectScale * motionStrength)
    if (fade.startX >= row.lastGlyphEnd && (motionWindow == null || positionMs >= motionWindow.last)) {
        drawStaticLyricRow(layouts, color, alpha, fullyRaisedOffset, visibleBounds)
        return
    }
    for (layout in layouts) {
        val glyph = layout.glyph
        val source = layout.animationSource
        val started = positionMs > source.startTimeMs
        val completed = positionMs >= source.endTimeMs
        val effectsActive = (layout.effects.scale || layout.effects.glow) && started && !completed
        val untouched = fade.endX <= glyph.startDistance
        val revealed = fade.startX >= glyph.endDistance
        if (!effectsActive && (untouched || revealed)) {
            val origin = layout.position - layout.sourceOrigin + if (revealed) fullyRaisedOffset else Offset.Zero
            if (visibleBounds == null || visibleBounds.overlaps(layout.sourceBounds.translate(origin))) {
                drawLyricRasterOrText(layout.textLayoutResult, layout.raster, color,
                    origin, layout.sourceBounds, alpha, layout.rasterSlice)
            }
            continue
        }
        val pulse = layout.glyphPulse
        val pulseValue = pulse?.valueAt(positionMs) ?: 0f
        val glyphScale = if (layout.effects.scale) pulse?.scale(pulseValue) ?: 1f else 1f
        val scaledGlyph = 1f + (glyphScale - 1f) * motionStrength
        val glowAlpha = (if (layout.effects.glow) pulse?.glowAlpha(pulseValue) ?: 0f else 0f) * motionStrength
        val position = layout.position + Offset(0f, glyph.floatAt(fade, glyphScale) * effectScale * motionStrength)
        withLyricGlyphScale(scaledGlyph, { lyricCharacterPivot(position, layout.width, layout.height) }) {
            glyph.glow?.let { glow ->
                if (glowAlpha > 0.001f) glow.draw(this, position, glowAlpha * alpha, layout.raster?.tint(color))
            }
            drawLyricRasterOrText(layout.textLayoutResult, layout.raster, color,
                position - layout.sourceOrigin, layout.sourceBounds, alpha, layout.rasterSlice)
        }
    }
}

private inline fun DrawScope.withLyricGlyphScale(
    scale: Float,
    pivot: () -> Offset,
    draw: DrawScope.() -> Unit,
) {
    if (scale == 1f) draw()
    else withTransform({ scale(scale, scale, pivot()) }, draw)
}

internal data class WordMotion(
    val scale: Float,
    val offsetYPx: Float,
    val glowRadius: Float,
    val glowAlpha: Float = 0f,
)

internal fun lyricIntervalProgress(
    positionMs: Long,
    startTimeMs: Long,
    endTimeMs: Long,
): Float {
    val durationMs = endTimeMs - startTimeMs
    if (durationMs <= 0L) return if (positionMs >= startTimeMs) 1f else 0f
    if (positionMs <= startTimeMs) return 0f
    if (positionMs >= endTimeMs) return 1f
    return ((positionMs - startTimeMs).toFloat() / durationMs).coerceIn(0f, 1f)
}

internal fun characterProgress(
    positionMs: Long,
    wordStartTimeMs: Long,
    wordEndTimeMs: Long,
    characterIndex: Int,
    characterCount: Int,
): Float {
    val duration = characterPulseDuration(wordEndTimeMs - wordStartTimeMs, characterCount)
    if (duration <= 0f) return if (positionMs >= wordStartTimeMs) 1f else 0f
    val start = characterPulseStart(wordStartTimeMs, wordEndTimeMs, characterIndex, characterCount, duration)
    return ((positionMs - start) / duration).coerceIn(0f, 1f)
}

private fun characterPulseDuration(wordDurationMs: Long, characterCount: Int): Float {
    val windowFraction = if (characterCount <= 10) 0.68f else 4f / (characterCount + 3)
    return wordDurationMs.coerceAtLeast(0L) * windowFraction
}

private fun characterPulseStart(
    wordStartTimeMs: Long, wordEndTimeMs: Long, characterIndex: Int, characterCount: Int, duration: Float,
): Float {
    val boundedCharacterCount = characterCount.coerceAtLeast(1)
    val characterRatio = if (boundedCharacterCount > 1) {
        characterIndex.coerceIn(0, boundedCharacterCount - 1).toFloat() /
            (boundedCharacterCount - 1)
    } else {
        0.5f
    }
    val latestStartTimeMs = wordEndTimeMs - duration
    return wordStartTimeMs + (latestStartTimeMs - wordStartTimeMs) * characterRatio
}

/** Prepare timing and amplitudes once; drawing only needs the current pulse value. */
internal class PreparedLyricGlyphPulse(
    private val wordStartTimeMs: Long,
    wordEndTimeMs: Long,
    characterIndex: Int,
    characterCount: Int,
) {
    private val animationDuration = characterPulseDuration(wordEndTimeMs - wordStartTimeMs, characterCount)
    private val animationStart = characterPulseStart(
        wordStartTimeMs, wordEndTimeMs, characterIndex, characterCount, animationDuration,
    )
    private val intensity = lyricPulseIntensity(wordEndTimeMs - wordStartTimeMs)
    private val scaleAmplitude = 0.06f + 0.06f * intensity
    private val glowAmplitude = 0.42f + 0.2f * intensity

    fun valueAt(positionMs: Long): Float {
        val progress = if (animationDuration <= 0f) {
            if (positionMs >= wordStartTimeMs) 1f else 0f
        } else {
            ((positionMs - animationStart) / animationDuration).coerceIn(0f, 1f)
        }
        return sin(progress * Math.PI).toFloat().let { it * it }
    }

    fun scale(pulse: Float): Float = 1f + scaleAmplitude * pulse
    fun glowAlpha(pulse: Float): Float = glowAmplitude * pulse
}

internal fun lyricCharacterFloatOffset(
    positionMs: Long,
    startTimeMs: Long,
    endTimeMs: Long,
    characterIndex: Int,
    characterCount: Int,
): Float {
    val count = characterCount.coerceAtLeast(1)
    val duration = (endTimeMs - startTimeMs).coerceAtLeast(1L).toFloat()
    val window = duration * (2f / (count + 1)).coerceAtMost(1f)
    val ratio = if (count == 1) 0f else characterIndex.coerceIn(0, count - 1).toFloat() / (count - 1)
    val start = startTimeMs + (duration - window) * ratio
    val progress = ((positionMs - start) / window).coerceIn(0f, 1f)
    val eased = (1f - cos(progress * Math.PI).toFloat()) / 2f
    return -LYRIC_FLOAT_MAX_OFFSET_PX * eased
}

internal fun characterMotion(
    positionMs: Long,
    wordStartTimeMs: Long,
    wordEndTimeMs: Long,
    characterIndex: Int,
    characterCount: Int,
): WordMotion {
    val progress = characterProgress(
        positionMs = positionMs,
        wordStartTimeMs = wordStartTimeMs,
        wordEndTimeMs = wordEndTimeMs,
        characterIndex = characterIndex,
        characterCount = characterCount,
    )
    val motion = wordMotion(progress, wordEndTimeMs - wordStartTimeMs)
    return motion.copy(
        offsetYPx = lyricCharacterFloatOffset(
            positionMs, wordStartTimeMs, wordEndTimeMs, characterIndex, characterCount,
        ),
    )
}

internal fun wordMotion(
    progress: Float,
    durationMs: Long,
): WordMotion {
    val boundedProgress = progress.coerceIn(0f, 1f)
    val intensity = lyricPulseIntensity(durationMs)
    val pulse = sin(boundedProgress * Math.PI).toFloat().let { it * it }
    return WordMotion(
        scale = 1f + (0.06f + 0.06f * intensity) * pulse,
        offsetYPx = -LYRIC_FLOAT_MAX_OFFSET_PX *
            (1f - cos(boundedProgress * Math.PI).toFloat()) / 2f,
        glowRadius = 7f + 5f * intensity,
        glowAlpha = (0.42f + 0.2f * intensity) * pulse,
    )
}

private fun lyricPulseIntensity(durationMs: Long): Float {
    val durationRatio = ((durationMs - 1_000L) / 2_000f).coerceIn(0f, 1f)
    return durationRatio * durationRatio * (3f - 2f * durationRatio)
}
