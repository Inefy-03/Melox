package com.melox.player.playback

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

internal class TransitionStems(val startMs: Long, windows: Int) {
    val vocal = FloatArray(windows)
    val backing = FloatArray(windows)
    val bass = FloatArray(windows)
    val masks = Array(windows) { FloatArray(4) }

    fun index(positionMs: Long) = ((positionMs - startMs) / 100).toInt().coerceIn(vocal.indices)
}

internal class RepeatingBackgroundSeparator(windows: Int) {
    private val spectra = Array(windows) { FloatArray(64) }

    fun add(window: Int, magnitudes: DoubleArray) {
        val spectrum = spectra[window]
        for (bin in 3 until 512) {
            val magnitude = magnitudes[bin]
            spectrum[bin / 8] += (magnitude * magnitude).toFloat()
        }
    }

    fun separate(startMs: Long, levels: FloatArray): TransitionStems? {
        val norms = FloatArray(spectra.size)
        for ((index, spectrum) in spectra.withIndex()) {
            var power = 0f
            for (band in spectrum.indices) {
                power += spectrum[band]
                spectrum[band] = sqrt(spectrum[band])
            }
            norms[index] = sqrt(power)
        }
        val stems = TransitionStems(startMs, spectra.size)
        val neighbors = IntArray(7)
        val scores = FloatArray(neighbors.size)
        val amplitudes = FloatArray(neighbors.size)
        val totals = FloatArray(4)
        var matched = 0
        for ((index, spectrum) in spectra.withIndex()) {
            if (levels[index] < 0.025f || norms[index] <= 0f) continue
            stems.backing[index] = levels[index]
            scores.fill(0f)
            for (other in spectra.indices) {
                if (abs(index - other) < 15 || levels[other] < 0.025f || norms[other] <= 0f) continue
                val candidate = spectra[other]
                var dot = 0f
                for (band in spectrum.indices) dot += spectrum[band] * candidate[band]
                val similarity = dot / (norms[index] * norms[other])
                if (similarity <= scores.last()) continue
                var slot = scores.lastIndex
                while (slot > 0 && similarity > scores[slot - 1]) {
                    scores[slot] = scores[slot - 1]
                    neighbors[slot] = neighbors[slot - 1]
                    slot--
                }
                scores[slot] = similarity
                neighbors[slot] = other
            }
            if (scores.last() < 0.45f) continue
            matched++
            val confidence = ((scores.last() - 0.45f) / 0.25f).coerceIn(0f, 1f)
            totals.fill(0f)
            val masks = stems.masks[index]
            var vocalPower = 0f
            for (band in 2..47) {
                val amplitude = spectrum[band]
                if (amplitude <= 0f) continue
                for (slot in neighbors.indices) amplitudes[slot] = spectra[neighbors[slot]][band]
                amplitudes.sort()
                val background = minOf(amplitude, amplitudes[neighbors.size / 2])
                val residual = amplitude - background
                val mask = confidence * residual * residual / (residual * residual + 2 * background * background + 1e-10f)
                val group = when {
                    band < 6 -> 0
                    band < 12 -> 1
                    band < 24 -> 2
                    else -> 3
                }
                val power = amplitude * amplitude
                totals[group] += power
                masks[group] += power * mask
                vocalPower += power * mask
            }
            for (group in masks.indices) masks[group] /= maxOf(totals[group], 1e-10f)
            val fraction = (vocalPower / (norms[index] * norms[index])).coerceIn(0f, 1f)
            stems.vocal[index] = levels[index] * sqrt(fraction)
            stems.backing[index] = levels[index] * sqrt(1f - fraction)
            stems.bass[index] = levels[index] * sqrt(spectrum[0] * spectrum[0] + spectrum[1] * spectrum[1]) / norms[index]
        }
        return stems.takeIf { matched >= 10 }
    }
}

internal class TransitionStemMixer {
    @Volatile private var target: FloatArray? = null
    private val gains = FloatArray(5)
    private val coefficients = FloatArray(5)
    private var history = FloatArray(0)
    private var smoothing = 0f
    private var channels = 0

    fun update(stems: TransitionStems?, index: Int, vocalCut: Float, bassCut: Float) {
        if (vocalCut < 0.001f && bassCut < 0.001f) {
            clear()
            return
        }
        val mask = stems?.masks?.get(index)
        target = if (mask == null) floatArrayOf(bassCut, 0f, 0f, 0f, 0f)
        else floatArrayOf(bassCut, mask[0] * vocalCut, mask[1] * vocalCut, mask[2] * vocalCut, mask[3] * vocalCut)
    }

    fun clear() {
        target = null
    }

    fun configure(rate: Int, channelCount: Int) {
        if (rate <= 0 || channelCount <= 0) return
        channels = channelCount
        history = FloatArray(channelCount * coefficients.size)
        gains.fill(0f)
        smoothing = (1 - exp(-1.0 / (rate * 0.025))).toFloat()
        val edges = intArrayOf(172, 517, 1034, 2067, 4134)
        for (index in edges.indices) coefficients[index] = (1 - exp(-2 * PI * edges[index] / rate)).toFloat()
    }

    fun active() = target != null || gains.any { it > 0.0001f }

    fun process(sample: Float, channel: Int): Float {
        val cuts = target
        var previous = 0f
        var result = sample
        for (band in coefficients.indices) {
            if (channel == 0) gains[band] += smoothing * ((cuts?.get(band) ?: 0f) - gains[band])
            val offset = band * channels + channel
            val low = history[offset] + coefficients[band] * (sample - history[offset])
            history[offset] = low
            result -= gains[band] * (low - previous)
            previous = low
        }
        return result
    }
}
