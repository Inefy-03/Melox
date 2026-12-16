// SPDX-License-Identifier: Apache-2.0
package com.melox.player.ui.screen.playback

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.currentCoroutineContext
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.math.sqrt

internal const val LYRIC_ROW_DAMPING_RATIO = 1.1f
internal const val LYRIC_FOCUS_SCALE_IN_DURATION_MS = 600
internal const val LYRIC_FOCUS_SCALE_OUT_DURATION_MS = 300
internal const val LYRIC_FOCUS_ALPHA_ANIMATION_DURATION_MS = 180

/** Acknowledgement changes pending state, but not this centering identity. */
internal data class LyricCenteringEvent(
    val focusIndex: Int,
    val requestedPositionMs: Long,
    val tapRevision: Int,
    val browsing: Boolean,
    val previewing: Boolean,
    val geometry: List<Any>,
    val active: Boolean = true,
)

internal data class LyricVisualRow(val index: Int, val top: Float, val height: Int)

internal fun lyricVisibleRowOrder(
    rows: List<LyricVisualRow>,
    viewportStart: Float,
    viewportEnd: Float,
): List<Int> = rows.filter { it.top + it.height > viewportStart && it.top < viewportEnd }
    .sortedWith(compareBy<LyricVisualRow> { it.top }.thenBy { it.index })
    .map { it.index }

internal fun lyricCascadeDelays(visibleOrder: List<Int>): Map<Int, Long> {
    val stepMs = minOf(50.0, 200.0 / (visibleOrder.size - 1).coerceAtLeast(1))
    return buildMap(visibleOrder.size) {
        visibleOrder.forEachIndexed { rank, index -> put(index, (rank * stepMs).roundToLong()) }
    }
}

/** Document-owned values survive lazy-item disposal; one clock samples every row. */
internal class LyricRowMotion {
    private class Row {
        val translation = mutableFloatStateOf(0f)
        var velocity = 0f
        var target = 0f

        fun place(value: Float, preservedVelocity: Float, animate: Boolean) {
            target = if (animate) target + value - translation.floatValue else 0f
            translation.floatValue = if (animate) value else 0f
            velocity = if (animate) preservedVelocity else 0f
        }

        fun springTo(stiffness: Float, destination: Float) = TargetBasedAnimation(
            animationSpec = spring<Float>(
                dampingRatio = LYRIC_ROW_DAMPING_RATIO,
                stiffness = stiffness,
                visibilityThreshold = 0.01f,
            ),
            typeConverter = Float.VectorConverter,
            initialValue = translation.floatValue,
            targetValue = destination,
            initialVelocityVector = AnimationVector1D(velocity),
        )
    }

    private class RunningRow(val row: Row, stiffness: Float, val waitNanos: Long) {
        // A stationary row needs no old trajectory while waiting for its cascade deadline.
        private var animation = if (row.target == row.translation.floatValue && row.velocity == 0f) {
            null
        } else row.springTo(stiffness, row.target)
        private var switched = false
        private val stiffness = stiffness

        fun sample(elapsedNanos: Long): Boolean {
            if (!switched && elapsedNanos >= waitNanos) {
                // Sample the old trajectory at the exact deadline, even after a slow frame.
                animation?.let {
                    row.translation.floatValue = it.getValueFromNanos(waitNanos)
                    row.velocity = it.getVelocityVectorFromNanos(waitNanos).value
                }
                row.target = 0f
                animation = row.springTo(stiffness, 0f)
                switched = true
            }
            val spring = animation ?: return false
            val playTime = if (switched) elapsedNanos - waitNanos else elapsedNanos
            row.translation.floatValue = spring.getValueFromNanos(playTime)
            row.velocity = spring.getVelocityVectorFromNanos(playTime).value
            return switched && spring.isFinishedFromNanos(playTime)
        }
    }

    private val reference = Row()
    private val rows = mutableStateMapOf<Int, Row>()

    fun offset(index: Int): Float = (rows[index] ?: reference).translation.floatValue
    fun velocity(index: Int): Float = (rows[index] ?: reference).velocity

    private inline fun forEachRow(action: (Row) -> Unit) {
        rows.values.forEach(action)
        action(reference)
    }

    fun retainedTravel(stiffness: Float): Float {
        val frequency = sqrt(stiffness.coerceAtLeast(1f))
        var farthest = 0f
        forEachRow { row ->
            // Include the old target followed during the delay and its remaining kinetic energy.
            val travel = abs(row.target) + abs(row.translation.floatValue - row.target) + abs(row.velocity) / frequency
            farthest = maxOf(farthest, travel)
        }
        return farthest
    }

    fun place(
        previousVisualOffsets: Map<Int, Float>,
        placedOffsets: Map<Int, Int>,
        fallbackTranslation: Float,
        fallbackVelocity: Float,
        animate: Boolean,
    ) {
        for ((index, offset) in placedOffsets) {
            val oldVelocity = rows[index]?.velocity ?: fallbackVelocity
            val translation = previousVisualOffsets[index]?.minus(offset) ?: fallbackTranslation
            rows.getOrPut(index) { Row() }.place(translation, oldVelocity, animate)
        }
        rows.keys.retainAll(placedOffsets.keys)
        reference.place(fallbackTranslation, fallbackVelocity, animate)
    }

    /** Positive consumed scroll moves layout upwards; compensate by the same amount. */
    fun absorbScroll(consumedPx: Float) {
        forEachRow { row ->
            row.translation.floatValue += consumedPx
            row.velocity = 0f
            row.target = row.translation.floatValue
        }
    }

    suspend fun settle(
        stiffness: Float,
        visibleOrder: List<Int> = emptyList(),
        cascade: Boolean = false,
    ) {
        // Distant seeks can dispose the old visible rows before the spring starts.
        val delays = if (cascade) lyricCascadeDelays(visibleOrder.filter { it in rows }) else emptyMap()
        val lastVisibleIndex = delays.keys.maxOrNull()
        val lastDelay = delays.values.maxOrNull() ?: 0L
        val running = ArrayList<RunningRow>(rows.size + 1)
        for ((index, row) in rows) {
            val delay = delays[index] ?: if (lastVisibleIndex != null && index > lastVisibleIndex) lastDelay else 0L
            running.add(RunningRow(row, stiffness, delay * 1_000_000L))
        }
        running.add(RunningRow(reference, stiffness, 0L))
        val context = currentCoroutineContext()
        var previousFrame = withFrameNanos { it }
        var elapsedNanos = 0L
        while (running.isNotEmpty()) {
            val scale = context[MotionDurationScale]?.scaleFactor ?: 1f
            if (scale <= 0f) break
            // Drop a row only after writing its final translation and velocity.
            for (index in running.lastIndex downTo 0) {
                if (running[index].sample(elapsedNanos)) running.removeAt(index)
            }
            if (running.isEmpty()) break
            val frame = withFrameNanos { it }
            elapsedNanos += ((frame - previousFrame).coerceAtLeast(0L) / scale).roundToLong()
            previousFrame = frame
        }
        forEachRow { it.place(0f, 0f, false) }
    }
}
