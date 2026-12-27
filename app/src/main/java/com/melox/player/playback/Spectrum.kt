package com.melox.player.playback

import java.nio.ByteBuffer
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.*

internal class SpectrumClock(val isActiveDeck: () -> Boolean) {
    @Volatile var positionUs = Long.MIN_VALUE
    var endUs = 0L
        private set

    fun beginBuffer(timeUs: Long) {
        endUs = timeUs
    }

    fun advance(frames: Int, rate: Int) {
        endUs += frames * 1_000_000L / rate
    }
}

/** One analyzer per visible player. The audio thread never waits for analysis. */
internal class Spectrum {
    companion object {
        const val Bands = 96
        private const val Size = 2048
        private const val Capacity = 131072
        private const val LeadUs = 35_000L
        @Volatile var active: Spectrum? = null
    }

    private val lock = ReentrantLock()
    private val left = FloatArray(Capacity)
    private val right = FloatArray(Capacity)
    private var source: SpectrumClock? = null
    private var endUs = 0L
    private var lastWindow = Long.MIN_VALUE
    @Volatile private var generation = 0L
    private var rate = 0
    private var stereo = false
    private var cursor = 0
    private var available = 0

    private val window = DoubleArray(Size) { .5 - .5 * cos(2 * PI * it / (Size - 1)) }
    private val real = DoubleArray(Size)
    private val second = DoubleArray(Size)
    private val imaginary = DoubleArray(Size)
    private val power = DoubleArray(Size / 2 + 1)
    private val edges = IntArray(Bands + 1)
    private val raw = FloatArray(Bands)
    private val target = FloatArray(Bands)
    private var publishedGeneration = -1L
    private var sequence = 0L
    private var analyzedRate = 0
    private var gain = 1f

    fun reset(owner: SpectrumClock) {
        lock.withLock {
            if (source === owner) {
                generation++
                available = 0
                lastWindow = Long.MIN_VALUE
            }
        }
    }

    fun capture(owner: SpectrumClock, buffer: ByteBuffer, channels: Int, floating: Boolean, sampleRate: Int) {
        val bytes = if (floating) 4 else 2
        val stride = channels * bytes
        val count = min(Capacity, buffer.remaining() / stride)
        if (count == 0 || !lock.tryLock()) return
        try {
            val startUs = owner.endUs - count * 1_000_000L / sampleRate
            if (source !== owner || rate != sampleRate || stereo != (channels > 1) ||
                abs(startUs - endUs) > 50_000L) {
                lastWindow = Long.MIN_VALUE
                available = 0
                generation++
                source = owner
                rate = sampleRate
                stereo = channels > 1
            }
            var offset = buffer.limit() - count * stride
            repeat(count) {
                left[cursor] = if (floating) buffer.getFloat(offset) else buffer.getShort(offset) / 32768f
                if (stereo) {
                    right[cursor] = if (floating) buffer.getFloat(offset + bytes) else buffer.getShort(offset + bytes) / 32768f
                }
                offset += stride
                cursor = (cursor + 1) % Capacity
            }
            available = min(Capacity, available + count)
            endUs = owner.endUs
        } finally {
            lock.unlock()
        }
    }

    private fun transform(samples: DoubleArray, add: Boolean) {
        for (i in samples.indices) samples[i] *= window[i]
        imaginary.fill(0.0)
        fft(samples, imaginary)
        for (i in power.indices) {
            val energy = samples[i] * samples[i] + imaginary[i] * imaginary[i]
            power[i] = if (add) (power[i] + energy) * .5 else energy
        }
    }

    // Only the background worker touches the transform buffers.
    @Synchronized
    fun analyze(wave: Boolean = false): Boolean {
        val frameGeneration: Long
        val sampleRate: Int
        val twoChannels: Boolean
        lock.withLock {
            if (available < Size) return false
            val position = source?.positionUs ?: return false
            if (position == Long.MIN_VALUE) return false
            // Account for the Hann window center and the visual attack, in media time.
            val behind = ((endUs - position - LeadUs) * rate / 1_000_000L - Size / 2)
                .coerceAtLeast(0L)
            if (behind > available - Size) return false
            val windowEnd = endUs - behind * 1_000_000L / rate
            if (windowEnd == lastWindow) return false
            lastWindow = windowEnd
            val start = cursor + Capacity - behind.toInt() - Size
            frameGeneration = generation
            sampleRate = rate
            twoChannels = stereo
            for (i in 0 until Size) {
                val index = (start + i) % Capacity
                real[i] = left[index].toDouble()
                if (twoChannels) second[i] = right[index].toDouble()
            }
        }
        if (sampleRate != analyzedRate) {
            analyzedRate = sampleRate
            gain = 1f
            val high = min(14_000.0, sampleRate * .5)
            for (i in edges.indices) {
                val hz = 40.0 * (high / 40.0).pow(i.toDouble() / Bands)
                edges[i] = (hz * Size / sampleRate).roundToInt().coerceIn(1, Size / 2)
            }
        }
        transform(real, false)
        if (twoChannels) transform(second, true)
        var peak = 0f
        for (i in raw.indices) {
            val end = max(edges[i] + 1, edges[i + 1])
            var sum = 0.0
            for (bin in edges[i] until end) sum += power[bin]
            // Blend band energy and RMS so broad treble bands retain narrow transients.
            val amplitude = sqrt(sum / sqrt((end - edges[i]).toDouble())) * 4 / Size
            val hz = edges[i] * sampleRate.toDouble() / Size
            val tilt = (hz / 1000.0).coerceAtLeast(1.0).pow(.30).coerceAtMost(2.0)
            raw[i] = sqrt(amplitude * tilt).toFloat()
            peak = max(peak, raw[i])
        }
        // Bounded, slow gain avoids amplifying silence or pumping on each beat.
        val desired = (.9f / peak.coerceAtLeast(.01f)).coerceIn(.8f, 2.2f)
        gain += (desired - gain) * if (desired < gain) .15f else .015f
        synchronized(target) {
            if (generation != frameGeneration) return false
            publishedGeneration = frameGeneration
            sequence++
            val centerWeight = if (wave) .7f else .6f
            val neighborWeight = if (wave) .15f else .2f
            for (i in raw.indices) {
                val neighbors = raw[max(0, i - 1)] + raw[min(i + 1, raw.lastIndex)]
                target[i] = ((raw[i] * centerWeight + neighbors * neighborWeight) * gain).coerceIn(0f, 1f)
            }
        }
        return true
    }

    fun sequence(): Long = synchronized(target) { sequence }

    // Never publish the old window while the new playback position is still buffering.
    fun read(destination: FloatArray, after: Long = 0L): Long? = synchronized(target) {
        if (sequence <= after || publishedGeneration != generation) return null
        target.copyInto(destination)
        publishedGeneration
    }
}
