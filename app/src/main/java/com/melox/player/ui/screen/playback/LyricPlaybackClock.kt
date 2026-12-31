// SPDX-License-Identifier: Apache-2.0
package com.melox.player.ui.screen.playback

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.runtime.mutableDoubleStateOf
import com.melox.player.model.LyricAnimationMode
import com.melox.player.model.LyricsDocument
import com.melox.player.model.LyricInterlude
import com.melox.player.model.LyricPlaybackFrame
import kotlin.math.abs

internal fun LyricsDocument.lyricFrameDeadline(
    positionMs: Long,
    mode: LyricAnimationMode,
    advance: Boolean,
    hasTimedWords: Boolean,
    showTranslation: Boolean = true,
): Long {
    if (interludeAt(positionMs) != null) return 0L
    if (mode != LyricAnimationMode.NEVER) {
        val active = playbackFrame(positionMs, advance).activeLineIndices
        for (index in active.indices) {
            val line = lines[active[index]]
            if (mode.usesWordAnimation(line.hasWordTiming, hasTimedWords) ||
                showTranslation && line.translations.any { it.words.isNotEmpty() }
            ) return 0L
        }
    }
    return nextPlaybackBoundary(positionMs, advance)
}

internal fun LyricsDocument.lyricViewportPlaybackFrame(
    positionMs: Long,
    advance: Boolean,
    waiting: LyricInterlude?,
): LyricPlaybackFrame = if (waiting != null) {
    // The upcoming item supplies the waiting row's location without receiving playback focus.
    LyricPlaybackFrame(emptyList(), waiting.nextIndex, emptyList())
} else playbackFrame(positionMs, advance)

internal data class LyricSeekFrame(
    val requestKey: Int,
    val discontinuityRevision: Long,
    val tapRevision: Int,
    val previewing: Boolean,
)

/** Capture only drawn, active rows. A seek must not repaint an outgoing row at the destination. */
internal class LyricSeekExitProgress {
    private var frame: LyricSeekFrame? = null
    private var activeLines: List<Int> = emptyList()
    private val drawnPositions = mutableMapOf<Int, Long>()

    fun positionsFor(
        next: LyricSeekFrame,
        nextActiveLines: List<Int>,
        fading: Map<Int, Long>,
    ): Map<Int, Long> {
        if (next == frame && nextActiveLines == activeLines) return fading
        val retainsOutgoing = frame != null && (next != frame || next.previewing)
        val positions = if (retainsOutgoing && activeLines.any { it !in nextActiveLines }) {
            fading + drawnPositions.filterKeys { it in activeLines && it !in nextActiveLines }
        } else fading
        return if (positions.keys.any { it in nextActiveLines }) positions.filterKeys { it !in nextActiveLines }
        else positions
    }

    fun commit(next: LyricSeekFrame, nextActiveLines: List<Int>) {
        frame = next
        if (activeLines == nextActiveLines) return
        activeLines = nextActiveLines
        drawnPositions.keys.retainAll(nextActiveLines)
    }

    fun recordDraw(index: Int, positionMs: Long) {
        if (index in activeLines) drawnPositions[index] = positionMs
    }
}

internal fun lyricRowDistanceFromFocus(index: Int, frame: LyricPlaybackFrame, waitingIndex: Int?): Int {
    if (waitingIndex != null) {
        return if (index < waitingIndex) waitingIndex - index else index - waitingIndex + 1
    }
    return frame.activeLineIndices.minOfOrNull { abs(index - it) }
        ?: if (frame.anchorIndex >= 0) abs(index - frame.anchorIndex) else 0
}

/** Each media transition starts a new monotonic interval, even for the same lyric document. */
internal class LyricPlaybackClock(
    initialPositionMs: Long,
    initialIteration: Long,
    initialDiscontinuityRevision: Long = 0L,
) {
    val positionMs = mutableDoubleStateOf(initialPositionMs.coerceAtLeast(0L).toDouble())
    private var iteration = initialIteration
    private var discontinuityRevision = initialDiscontinuityRevision
    private var wasActive = false
    private var wasPlaying = false

    fun updateFromPlayback(
        playbackIteration: Long,
        sampledPositionMs: Long,
        active: Boolean,
        positionDiscontinuityRevision: Long = 0L,
        isPlaying: Boolean = true,
    ): Boolean {
        val iterationReset = resetForIteration(playbackIteration, sampledPositionMs)
        val seekReset = discontinuityRevision != positionDiscontinuityRevision
        discontinuityRevision = positionDiscontinuityRevision
        val reanchor = iterationReset || seekReset || !active || !wasActive
        wasActive = active
        if (reanchor) {
            positionMs.doubleValue = sampledPositionMs.coerceAtLeast(0L).toDouble()
        } else if (wasPlaying && !isPlaying) {
            // The final transport sample can lag the last frame already drawn on screen.
            positionMs.doubleValue = maxOf(positionMs.doubleValue, sampledPositionMs.toDouble())
        }
        wasPlaying = isPlaying
        return reanchor
    }

    fun resetForIteration(playbackIteration: Long, sampledPositionMs: Long): Boolean {
        if (iteration == playbackIteration) return false
        iteration = playbackIteration
        positionMs.doubleValue = sampledPositionMs.coerceAtLeast(0L).toDouble()
        return true
    }
}

private val waitingEnter = TargetBasedAnimation(lyricContentEnterSpec(), Float.VectorConverter, 0f, 1f)
private val waitingExit = TargetBasedAnimation(lyricContentExitSpec(), Float.VectorConverter, 1f, 0f)
private const val WAITING_LYRIC_ENTER_DELAY_MS = 350L
private const val WAITING_LYRIC_ENTER_END_MS = WAITING_LYRIC_ENTER_DELAY_MS + LYRIC_CONTENT_PHASE_MS

internal fun lyricWaitingEnterAlpha(elapsedMs: Float): Float =
    waitingEnter.getValueFromNanos((elapsedMs * 1_000_000).toLong())

internal fun lyricWaitingExitAlpha(elapsedMs: Float): Float =
    waitingExit.getValueFromNanos((elapsedMs * 1_000_000).toLong())

internal fun LyricInterlude.visibility(time: Long): Float {
    val additionalDelay = WAITING_LYRIC_ENTER_DELAY_MS - LYRIC_CONTENT_ENTER_DELAY_MS
    val enterTime = (time - startMs - additionalDelay).coerceIn(0L, LYRIC_CONTENT_DURATION_MS.toLong())
    val exitTime = (time - (endMs - LYRIC_CONTENT_PHASE_MS)).coerceIn(0L, LYRIC_CONTENT_PHASE_MS.toLong())
    return lyricWaitingEnterAlpha(enterTime.toFloat()) * lyricWaitingExitAlpha(exitTime.toFloat())
}

internal data class LyricWaitingTarget(
    val wait: LyricInterlude?,
    val seekRequestKey: Int,
    val discontinuityRevision: Long,
    val tapRevision: Int,
    val previewing: Boolean,
) {
    fun seeksFrom(previous: LyricWaitingTarget): Boolean =
        wait != previous.wait && (seekRequestKey != 0 || previewing || previous.previewing ||
            discontinuityRevision != previous.discontinuityRevision || tapRevision != previous.tapRevision)
}

internal fun LyricInterlude.revealProgress(time: Long): Float {
    val duration = endMs - startMs - WAITING_LYRIC_ENTER_END_MS - LYRIC_CONTENT_PHASE_MS
    val progress = (time - startMs - WAITING_LYRIC_ENTER_END_MS).toFloat() / duration
    return progress.coerceIn(0f, 1f)
}
