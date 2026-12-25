package com.melox.player

import com.melox.player.model.EqualizerEditSession
import com.melox.player.model.EqualizerPreset
import com.melox.player.model.EqualizerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerSettingsTest {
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
