package com.melox.player.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal val equalizerFrequencies = listOf(141, 234, 469, 844, 1300, 2200, 3700, 5800, 9000, 13800)

@UnstableApi
internal class EqualizerAudioProcessor(
    private val gains: () -> List<Float>,
    private val clock: SpectrumClock?,
) : BaseAudioProcessor() {
    private var applied: List<Float>? = null
    private var filters = emptyList<PeakFilter>()
    private var preamp = 1.0
    private var targetPreamp = 1.0
    private var preampFramesRemaining = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        clock?.let { Spectrum.active?.reset(it) }
        applied = null
        filters = emptyList()
        preamp = 1.0
        targetPreamp = 1.0
        preampFramesRemaining = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        clock?.let {
            val format = inputAudioFormat
            val frames = inputBuffer.remaining() / format.bytesPerFrame
            it.advance(frames, format.sampleRate)
            if (it.isActiveDeck()) {
                Spectrum.active?.capture(it, inputBuffer, format.channelCount,
                    format.encoding == C.ENCODING_PCM_FLOAT, format.sampleRate)
            }
        }
        val current = gains()
        if (current != applied) {
            val sampleRate = inputAudioFormat.sampleRate
            val channels = inputAudioFormat.channelCount
            val previous = applied
            var filterIndex = 0
            val oldFilters = filters
            filters = equalizerFrequencies.mapIndexedNotNull { band, frequency ->
                if (frequency * 2 >= sampleRate) return@mapIndexedNotNull null
                val oldGain = previous?.get(band) ?: 0f
                val oldFilter = if (oldGain != 0f) oldFilters[filterIndex++] else null
                val gain = current[band]
                if (gain == 0f) null
                else if (gain == oldGain) oldFilter
                else PeakFilter(frequency, sampleRate, channels, gain, equalizerBandQ(band), oldFilter)
            }
            // Reserve the sum of positive gains, including overlapping band boosts.
            targetPreamp = 10.0.pow(-current.mapIndexed { band, gain ->
                if (equalizerFrequencies[band] * 2 < sampleRate) gain.coerceAtLeast(0f).toDouble() else 0.0
            }.sum() / 20.0)
            if (targetPreamp < preamp) {
                preamp = targetPreamp
                preampFramesRemaining = 0
            } else {
                preampFramesRemaining = (sampleRate / 50).coerceAtLeast(1)
            }
            applied = current
        }

        val output = replaceOutputBuffer(inputBuffer.remaining())
        if (filters.isEmpty() && preampFramesRemaining == 0 && preamp == 1.0) {
            output.put(inputBuffer)
        } else {
            val floatingPoint = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
            while (inputBuffer.hasRemaining()) {
                if (preampFramesRemaining > 0) {
                    preamp += (targetPreamp - preamp) / preampFramesRemaining
                    preampFramesRemaining--
                }
                for (channel in 0 until inputAudioFormat.channelCount) {
                    var sample = if (floatingPoint) inputBuffer.getFloat().toDouble()
                        else inputBuffer.getShort() / 32768.0
                    sample *= preamp
                    for (filter in filters) sample = filter.process(sample, channel)
                    if (floatingPoint) output.putFloat(sample.coerceIn(-1.0, 1.0).toFloat())
                    else output.putShort((sample * 32768.0).coerceIn(-32768.0, 32767.0).roundToInt().toShort())
                }
            }
        }
        output.flip()
    }
}

/** Match each band's half-gain bandwidth to its geometric neighbour boundaries. */
internal fun equalizerBandQ(band: Int): Double {
    val frequency = equalizerFrequencies[band].toDouble()
    val lower = if (band > 0) sqrt(equalizerFrequencies[band - 1] * frequency)
        else frequency / sqrt(equalizerFrequencies[1] / frequency)
    val upper = if (band < equalizerFrequencies.lastIndex) sqrt(frequency * equalizerFrequencies[band + 1])
        else frequency * sqrt(frequency / equalizerFrequencies[band - 1])
    return frequency / (upper - lower)
}

private class PeakFilter(
    frequency: Int,
    sampleRate: Int,
    channelCount: Int,
    gainDb: Float,
    q: Double,
    previous: PeakFilter?,
) {
    private val amplitude = 10.0.pow(gainDb / 40.0)
    private val omega = 2 * PI * frequency / sampleRate
    private val alpha = sin(omega) / (2 * q)
    private val a0 = 1 + alpha / amplitude
    private val b0 = (1 + alpha * amplitude) / a0
    private val b1 = -2 * cos(omega) / a0
    private val b2 = (1 - alpha * amplitude) / a0
    private val a2 = (1 - alpha / amplitude) / a0
    private val z1: DoubleArray = previous?.z1?.copyOf() ?: DoubleArray(channelCount)
    private val z2: DoubleArray = previous?.z2?.copyOf() ?: DoubleArray(channelCount)

    fun process(input: Double, channel: Int): Double {
        val output = b0 * input + z1[channel]
        z1[channel] = b1 * (input - output) + z2[channel]
        z2[channel] = b2 * input - a2 * output
        return output
    }
}
