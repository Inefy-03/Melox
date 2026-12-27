package com.melox.player

import com.melox.player.model.EqualizerEditSession
import com.melox.player.model.EqualizerPreset
import com.melox.player.model.EqualizerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.melox.player.playback.Spectrum
import com.melox.player.playback.SpectrumClock
import com.melox.player.ui.SpectrumMotion
import com.melox.player.model.SpectrumStyle
import java.nio.ByteBuffer

class EqualizerSettingsTest {
    @Test
    fun pausedSpectrumResumesFromVisibleHeightsAndSeeksWithoutJumping() {
        for (style in listOf(SpectrumStyle.BARS, SpectrumStyle.WAVE)) {
            val motion = SpectrumMotion()
            val heights = if (style == SpectrumStyle.BARS) motion.bars else motion.wave
            motion.targets.fill(1f)
            repeat(40) { motion.advance(.016f, style) }
            assertTrue(heights.first() > .9f)
            motion.beginTransition()
            motion.decay(.2f, style)
            val partial = heights.first()
            assertTrue(partial in .2f.. .26f)
            motion.beginTransition()
            motion.advance(.016f, style)
            assertTrue(heights.first() - partial < .02f)
            motion.beginTransition()
            motion.decay(.4f, style)
            motion.targets.fill(0f)
            motion.beginTransition()
            motion.advance(.016f, style)
            assertTrue(heights.all { it == 0f })
        }
    }

    @Test
    fun spectrumDetectsToneWithoutConsumingPlaybackSamples() {
        val analyzer = Spectrum()
        val clock = SpectrumClock { true }.apply { positionUs = 0L }
        val levels = FloatArray(Spectrum.Bands)
        repeat(8) { block ->
            val input = ByteBuffer.allocate(256 * 8)
            repeat(256) {
                input.putFloat(0f)
                input.putFloat(kotlin.math.sin(2 * Math.PI * it / 256).toFloat())
            }
            input.flip()
            clock.advance(256, 48_000)
            analyzer.capture(clock, input, 2, true, 48_000)
            assertEquals(0, input.position())
            assertEquals(block == 7, analyzer.analyze())
        }
        analyzer.read(levels)
        assertEquals(96, levels.size)
        assertTrue(levels.all { it in 0f..1f })
        assertTrue(levels.max() > .5f)
        assertTrue(levels.last() < .01f)
        analyzer.reset(clock)
        assertFalse(analyzer.analyze())
        val retained = levels.copyOf()
        assertEquals(null, analyzer.read(retained))
        assertTrue(levels.contentEquals(retained))
    }

    @Test
    fun wavePreservesNarrowPeaksWithoutChangingBarLevels() {
        fun levels(wave: Boolean? = null): FloatArray {
            val analyzer = Spectrum()
            val clock = SpectrumClock { true }.apply { positionUs = 0L }
            val input = ByteBuffer.allocate(2048 * 4)
            repeat(2048) { input.putFloat((.25 * kotlin.math.sin(2 * Math.PI * it / 32)).toFloat()) }
            input.flip()
            clock.advance(2048, 48_000)
            analyzer.capture(clock, input, 1, true, 48_000)
            assertTrue(if (wave == null) analyzer.analyze() else analyzer.analyze(wave))
            return FloatArray(Spectrum.Bands).also { analyzer.read(it) }
        }
        val bars = levels()
        assertTrue(bars.contentEquals(levels(wave = false)))
        assertTrue(levels(wave = true).max() > bars.max())
    }

    @Test
    fun queuedTrebleWaitsForPlaybackPosition() {
        val analyzer = Spectrum()
        val clock = SpectrumClock { true }
        val input = ByteBuffer.allocate(24_000 * 4)
        repeat(24_000) { i ->
            val hz = if (i < 12_000) 187.5 else 12_000.0
            input.putFloat(kotlin.math.sin(2 * Math.PI * i * hz / 48_000).toFloat() * .2f)
        }
        input.flip()
        clock.advance(24_000, 48_000)
        analyzer.capture(clock, input, 1, true, 48_000)
        val levels = FloatArray(Spectrum.Bands)
        clock.positionUs = 50_000L
        assertTrue(analyzer.analyze())
        analyzer.read(levels)
        assertTrue(levels.take(32).max() > .2f)
        assertTrue(levels.takeLast(16).max() < .01f)
        clock.positionUs = 350_000L
        assertTrue(analyzer.analyze())
        analyzer.read(levels)
        assertTrue(levels.takeLast(16).max() > .15f)
        assertTrue(levels.take(32).max() < .01f)
    }

    @Test
    fun selectingPresetsLeavesCustomGainsAvailable() {
        val custom = EqualizerEditSession(EqualizerSettings()).changeGain(0, -0.5f)
        val rock = custom.selectPreset(EqualizerPreset.ROCK)
        val metal = rock.selectPreset(EqualizerPreset.METAL)

        assertEquals(listOf(4f, 1f, -2f, -0.25f, 0f, -2f, 0f, -2f, 0.5f, 4f), rock.settings.gains)
        assertEquals(listOf(2f, 0f, 0f, -1.25f, -1f, -4f, 0f, 0f, 0f, 0f), metal.settings.gains)
        assertEquals(custom, metal.selectPreset(EqualizerPreset.CUSTOM))
    }

    @Test
    fun editingPresetsUsesTheirGainsAndResetClearsTheCustomCurve() {
        val custom = EqualizerEditSession(EqualizerSettings()).changeGain(0, -0.5f)
        val rock = custom.selectPreset(EqualizerPreset.ROCK)
        assertEquals(rock, rock.changeGain(0, 4f))

        val firstEdit = rock.changeGain(0, 1.5f)
        assertEquals(EqualizerPreset.CUSTOM, firstEdit.settings.preset)
        assertEquals(listOf(1.5f, 1f, -2f, -0.25f, 0f, -2f, 0f, -2f, 0.5f, 4f), firstEdit.settings.gains)
        assertTrue(firstEdit.hasPresetDraft)

        val secondEdit = firstEdit.selectPreset(EqualizerPreset.METAL).changeGain(1, 2f)
        assertTrue(secondEdit.hasPresetDraft)
        val reset = secondEdit.reset()
        assertEquals(EqualizerPreset.CUSTOM, reset.settings.preset)
        assertEquals(List(10) { 0f }, reset.settings.gains)
        assertTrue(reset.settings.enabled)
        assertFalse(reset.hasPresetDraft)
    }

    @Test
    fun resetImmediatelySelectsFlatCustomGainsFromEveryPreset() {
        val custom = EqualizerEditSession(EqualizerSettings())
            .changeGain(0, 2f)
            .changeGain(9, -1.5f)

        for (preset in EqualizerPreset.entries) {
            val reset = custom.selectPreset(preset).reset()
            assertEquals(preset.name, EqualizerSettings(), reset.settings)
            assertEquals(preset.name, List(10) { 0f }, reset.settings.playbackGains)
            assertEquals(reset, reset.selectPreset(EqualizerPreset.ROCK).selectPreset(EqualizerPreset.CUSTOM))
        }
    }

    @Test
    fun disablingEqualizerBypassesGainAndReenablingRestoresTheSelectedCurve() {
        val rock = EqualizerEditSession(EqualizerSettings()).selectPreset(EqualizerPreset.ROCK)
        val disabled = rock.setEnabled(false)

        assertTrue(rock.settings.enabled)
        assertEquals(rock.settings.gains, disabled.settings.gains)
        assertTrue(disabled.settings.playbackGains.all { it == 0f })
        assertEquals(disabled, disabled.selectPreset(EqualizerPreset.METAL))
        assertEquals(disabled, disabled.changeGain(0, -4f))
        assertEquals(disabled, disabled.reset())
        assertEquals(rock.settings.gains, disabled.setEnabled(true).settings.playbackGains)
    }
}
