package com.melox.player.playback

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

private const val StepMs = 100L
private const val WindowCount = 320
private val pitchClasses = IntArray(192) { bin ->
    if (bin < 12) -1 else (12 * log2(bin * BeatAnalysisPcmBuffer.SAMPLE_RATE / (2048.0 * 440))).roundToInt().mod(12)
}

internal enum class TransitionStyle { BLEND, VOCAL, BASS_SWAP, MATCHED_LOOP, RELEASE }

class TrackDynamics internal constructor(internal val startMs: Long) {
    private var separator: RepeatingBackgroundSeparator? = RepeatingBackgroundSeparator(WindowCount)
    internal val stems: TransitionStems? by lazy {
        val pending = separator
        separator = null
        pending?.separate(startMs, level)
    }
    internal val level = FloatArray(WindowCount)
    internal val bass = FloatArray(WindowCount)
    internal val presence = FloatArray(WindowCount)
    private val chroma = Array(WindowCount) { FloatArray(12) }

    internal fun accumulate(frame: Int, magnitudes: DoubleArray) {
        val window = frame / 5
        separator?.add(window, magnitudes)
        for (bin in 3 until magnitudes.size) {
            val power = (magnitudes[bin] * magnitudes[bin]).toFloat()
            level[window] += power
            if (bin <= 15) bass[window] += power
            if (bin in 23..325) presence[window] += power
            if (bin in 12 until pitchClasses.size) chroma[window][pitchClasses[bin]] += power
        }
    }

    internal fun normalize() {
        val sorted = level.sortedArray()
        val reference = maxOf(sorted[WindowCount * 9 / 10], sorted.last() * 0.04f, 0.001f)
        for (index in level.indices) {
            val pitches = chroma[index]
            val total = pitches.sum()
            if (total > 0f) for (pitch in pitches.indices) pitches[pitch] = sqrt(pitches[pitch] / total)
            level[index] = sqrt(level[index] / reference).coerceAtMost(1f)
            bass[index] = sqrt(bass[index] / reference).coerceAtMost(1f)
            presence[index] = sqrt(presence[index] / reference).coerceAtMost(1f)
        }
    }

    internal fun firstSound() = level.indexOfFirst { it > 0.025f }.takeIf { it >= 0 }?.let { startMs + it * StepMs }
    internal fun lastSound() = level.indexOfLast { it > 0.025f }.takeIf { it >= 0 }?.let { startMs + (it + 1) * StepMs }

    internal fun pitchSimilarity(index: Int, other: TrackDynamics, otherIndex: Int): Float? {
        val left = chroma[index]
        val right = other.chroma[otherIndex]
        var similarity = 0f
        var leftPeak = 0f
        var rightPeak = 0f
        for (pitch in left.indices) {
            leftPeak = maxOf(leftPeak, left[pitch])
            rightPeak = maxOf(rightPeak, right[pitch])
            similarity += left[pitch] * right[pitch]
        }
        return if (minOf(leftPeak, rightPeak) > 0.45f) similarity.coerceIn(0f, 1f) else null
    }
}

private fun LongArray.distanceTo(time: Long): Long {
    val found = binarySearch(time)
    if (found >= 0) return 0
    val after = -found - 1
    return minOf(
        if (after > 0) time - this[after - 1] else Long.MAX_VALUE,
        if (after < size) this[after] - time else Long.MAX_VALUE,
    )
}

internal fun beatAlignment(pair: TransitionBeatAnalysis, start: Long, entry: Long, end: Long, rate: Float): Float {
    val outgoing = pair.outgoing.beatsMs
    val incoming = pair.incoming.beatsMs
    val slowerOutgoing = pair.outgoing.bpm <= pair.incoming.bpm * rate
    val anchors = if (slowerOutgoing) outgoing else incoming
    var count = 0
    var aligned = 0f
    for (anchor in anchors) {
        val time = if (slowerOutgoing) anchor else start + ((anchor - entry) / rate).roundToLong()
        if (time < start) continue
        if (time >= end) break
        val error = if (slowerOutgoing) incoming.distanceTo(entry + ((time - start) * rate).roundToLong())
            else outgoing.distanceTo(time)
        aligned += (1f - error / 120f).coerceAtLeast(0f)
        count++
    }
    return if (count >= 3) aligned / count else 0f
}

internal fun planDynamicTransition(
    pair: TransitionBeatAnalysis,
    durationMs: Long,
    beatPlan: TrackTransitionMixPlan?,
    singleRepeat: Boolean,
    includeStems: Boolean,
): TrackTransitionMixPlan? {
    val tail = pair.outgoing.dynamics
    val head = pair.incoming.dynamics
    val audibleEnd = if (tail == null) durationMs else minOf(durationMs, (tail.lastSound() ?: return null) + 150)
    val opening = if (head == null) 0L else head.firstSound() ?: return null
    val entry = (opening - 100).coerceAtLeast(0L)
    val headLength = (head?.lastSound() ?: PlaybackBeatAnalyzer.WINDOW_DURATION_MS) - entry
    val playable = if (singleRepeat) audibleEnd - entry else audibleEnd
    val available = minOf(playable / 3, audibleEnd - (tail?.startMs ?: 0), headLength / 2)
    if (available < 600) return null
    val shortFade = minOf(available, 1_500L)
    val simple = TrackTransitionMixPlan(audibleEnd - shortFade, entry, shortFade, 1f, 1f, 0.0)
    if (tail == null || head == null) return simple
    val outgoing = if (includeStems) tail.stems else null
    val incoming = if (includeStems) head.stems else null
    val beatMs = if (beatPlan != null) (60_000 / pair.outgoing.bpm).roundToLong() else 500L
    val lastVoice = outgoing?.vocal?.indexOfLast { it > 0.3f } ?: -1
    val firstVoice = incoming?.vocal?.indexOfFirst { it > 0.3f } ?: -1
    val lastAccent = tail.level.indexOfLast { it > 0.35f }
    val lastForeground = maxOf(lastVoice, lastAccent)
    val release = if (lastForeground >= 0 && !singleRepeat) {
        maxOf(audibleEnd - 16 * beatMs, tail.startMs + (lastForeground + 1) * StepMs + beatMs)
    } else audibleEnd
    val preferredSpan = minOf(available, beatPlan?.durationMs ?: 8_000L)
    val voiceEnd = if (lastVoice >= 0) tail.startMs + (lastVoice + 1) * StepMs else null
    val voiceOnset = if (firstVoice >= 0) firstVoice * StepMs else null
    val entries = mutableListOf(entry)
    val firstAccent = head.level.indexOfFirst { it > 0.25f }
    val safeIntroEnd = minOf(firstAccent * StepMs, voiceOnset ?: Long.MAX_VALUE, opening + 4_000L)
    if (safeIntroEnd > opening + 400 && !singleRepeat) {
        val bar = pair.incoming.downbeatsMs.lastOrNull { it in (opening + 300)..safeIntroEnd }
        entries += bar ?: safeIntroEnd - 150
    }

    var best = simple
    var bestScore = Double.NEGATIVE_INFINITY
    fun consider(start: Long, end: Long, entrance: Long, beatBonus: Double = 0.0) {
        val span = end - start
        if (span !in 600L..available || start < tail.startMs) return
        val match = if (beatBonus > 0.0) beatPlan else null
        val exitRate = match?.outgoingEndRate ?: 1f
        val entryRate = match?.incomingStartRate ?: 1f
        val length = (span * 2.0 / (1 + exitRate)).roundToLong()
        val incomingSpan = (length * (1 + entryRate) / 2.0).roundToLong()
        if (incomingSpan > (headLength - (entrance - entry)) / 2) return
        val alignment = if (match != null) beatAlignment(pair, start, entrance, end, entryRate) else 0f
        val locked = alignment >= 0.65f && (match?.confidence ?: 0.0) >= 0.2
        val link = if (voiceEnd != null && voiceOnset != null && voiceEnd in start..end) {
            val gap = start + (voiceOnset - entrance) / entryRate.toDouble() - voiceEnd
            (1 - abs(gap - 150) / 500).coerceAtLeast(0.0)
        } else 0.0
        val steps = (span / StepMs).toInt()
        var harmonicCost = 0.0
        var matchedFrames = 0
        var bassFrames = 0
        for (step in 0 until steps) {
            val fraction = (step + 0.5) / steps
            val left = ((start - tail.startMs + fraction * span) / StepMs).toInt()
            val right = ((entrance - head.startMs + fraction * incomingSpan) / StepMs).toInt()
            if (minOf(tail.bass[left], head.bass[right]) > 0.25f) bassFrames++
            if (minOf(tail.level[left], head.level[right]) < 0.1f) continue
            val similarity = tail.pitchSimilarity(left, head, right) ?: continue
            harmonicCost += 1 - similarity
            if (similarity > 0.88f && abs(tail.level[left] - head.level[right]) < 0.2f &&
                abs(tail.bass[left] - head.bass[right]) < 0.2f) matchedFrames++
        }
        val matchedLoop = singleRepeat && span >= 4 * beatMs && matchedFrames >= steps * 0.8 && locked
        val bassSwap = locked && bassFrames >= steps * 0.25
        val structure = when {
            matchedLoop -> 1.8
            link > 0 -> 1.6 * link
            else -> 0.0
        }
        val rhythm = beatBonus * (0.7 + alignment) +
            if (locked && pair.outgoing.downbeatsMs.distanceTo(end) <= 80) 0.2 else 0.0
        for (handoff in listOf(0.5f, 0.35f, 0.65f)) {
            var penalty = 0.0
            var voiceConflict = 0.0
            for (step in 0 until steps) {
                val fraction = (step + 0.5) / steps
                val left = ((start - tail.startMs + fraction * span) / StepMs).toInt()
                val right = ((entrance - head.startMs + fraction * incomingSpan) / StepMs).toInt()
                val mix = transitionBlend(fraction.toFloat(), handoff)
                val overlap = 4 * mix * (1 - mix)
                val voices = (outgoing?.vocal?.get(left) ?: 0f) * (incoming?.vocal?.get(right) ?: 0f)
                voiceConflict += overlap * voices
                val conflict = 4.0 * voices + 2.5 * tail.presence[left] * head.presence[right] +
                    1.8 * tail.bass[left] * head.bass[right]
                val loss = (tail.presence[left] + (outgoing?.vocal?.get(left) ?: 0f)) * mix +
                    (head.presence[right] + (incoming?.vocal?.get(right) ?: 0f)) * (1 - mix)
                val level = tail.level[left] * (1 - mix) + head.level[right] * mix
                val mismatch = abs((outgoing?.backing?.get(left) ?: tail.level[left]) -
                    (incoming?.backing?.get(right) ?: head.level[right]))
                val continuity = if (singleRepeat) {
                    mismatch + abs(tail.bass[left] - head.bass[right]) + abs(tail.presence[left] - head.presence[right])
                } else mismatch * 0.3f
                penalty += overlap * (conflict + (0.35 - level).coerceAtLeast(0.0) + continuity) + loss
            }
            val density = penalty / steps
            val targetSpan = preferredSpan / (1.0 + 0.22 * density)
            val timingCost = abs(span - targetSpan) / targetSpan
            val releaseBonus = if (end < audibleEnd) 0.45 else 0.0
            val score = rhythm + structure + releaseBonus - timingCost * 1.6 - density * 0.6 -
                harmonicCost / steps - (entrance - entry) / 5000.0 -
                voiceConflict * StepMs / 1_000.0 - abs(handoff - 0.5f) * 0.2
            if (score > bestScore) {
                bestScore = score
                best = TrackTransitionMixPlan(start, entrance, length, exitRate, entryRate, match?.confidence ?: 0.0, handoff).apply {
                    beatLocked = locked
                    style = when {
                        matchedLoop -> TransitionStyle.MATCHED_LOOP
                        link > 0.2 -> TransitionStyle.VOCAL
                        bassSwap -> TransitionStyle.BASS_SWAP
                        end < audibleEnd || span <= 1_500 -> TransitionStyle.RELEASE
                        else -> TransitionStyle.BLEND
                    }
                }
            }
        }
    }
    val lastProminent = tail.presence.indexOfLast { it > 0.45f }
    val firstProminent = head.presence.indexOfFirst { it > 0.45f }
    fun evaluateEnding(end: Long, entrance: Long) {
        for (span in longArrayOf(750, 1_500, 3_000, 5_000, 8_000, preferredSpan)) consider(end - span, end, entrance)
        if (lastProminent >= 0) consider(tail.startMs + (lastProminent + 1) * StepMs, end, entrance)
        if (firstProminent >= 0) consider(end - (firstProminent * StepMs - entrance), end, entrance)
        if (voiceEnd != null) consider(voiceEnd, end, entrance)
        if (voiceOnset != null) {
            consider(end - (voiceOnset - entrance), end, entrance)
            if (voiceEnd != null) consider(voiceEnd + 150 - (voiceOnset - entrance), end, entrance)
        }
        if (beatPlan == null) return
        val cue = pair.incoming.downbeatsMs.firstOrNull { it in entrance..entrance + 1_100 }
            ?: pair.incoming.beatsMs.firstOrNull { it in entrance..entrance + 1_100 }
            ?: entrance
        val leadIn = ((cue - entrance) / beatPlan.incomingStartRate).roundToLong()
        val bonus = if (beatPlan.confidence >= 0.2) 0.65 else 0.25
        for (beat in pair.outgoing.beatsMs) {
            val start = beat - leadIn
            val strong = pair.outgoing.downbeatsMs.binarySearch(beat) >= 0
            consider(start, end, entrance, if (strong) bonus else bonus * 0.65)
        }
    }
    for (entrance in entries) {
        evaluateEnding(audibleEnd, entrance)
        if (release <= audibleEnd - 1_000) evaluateEnding(release, entrance)
    }
    return best.apply {
        outgoingStems = outgoing
        incomingStems = incoming
    }
}

internal fun transitionBlend(progress: Float, handoff: Float): Float {
    val phase = progress * (1 - handoff) / (progress * (1 - handoff) + (1 - progress) * handoff)
    return phase * phase * (3 - 2 * phase)
}
