package com.melox.player

import android.media.AudioDeviceInfo
import com.melox.player.playback.OutputKind
import com.melox.player.playback.PlaybackDevice
import com.melox.player.playback.resolvePlaybackDevice
import com.melox.player.playback.refineBluetooth
import com.melox.player.widget.widgetSymbol
import com.melox.player.ui.builtInOutputKind
import com.melox.player.playback.outputKind
import androidx.compose.runtime.MonotonicFrameClock
import com.melox.player.playback.remainingExtensionSeconds
import com.melox.player.playback.nextItemIndexAfterExtendedTimer
import com.melox.player.playback.sleepTimerTick
import com.melox.player.playback.PlaybackBeatAnalyzer
import com.melox.player.playback.BeatInputFeatures
import com.melox.player.playback.TransitionBeatAnalysis
import com.melox.player.playback.TrackBeatAnalysis
import com.melox.player.playback.TrackDynamics
import com.melox.player.playback.TransitionStyle
import com.melox.player.playback.bassExchange
import com.melox.player.playback.beatAlignment
import com.melox.player.playback.correctedMixRate
import com.melox.player.playback.mixEnvelope
import com.melox.player.playback.transitionBlend
import com.melox.player.playback.remainingOverlapMs
import com.melox.player.playback.smartOverlapDurationMs
import com.melox.player.model.AppSettings
import com.melox.player.model.normalizePlaybackSpeed
import com.melox.player.ui.screen.playback.formatTimerDuration
import com.melox.player.ui.screen.playback.formatTimerExtension
import com.melox.player.ui.screen.playback.TimerNumberPickerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.math.roundToInt

class PlaybackOptionsTest {
    @Test
    fun builtInDevicePrioritizesFoldsAndKeepsPadsInSmallWindows() {
        assertEquals(OutputKind.FOLD, builtInOutputKind(true, 720, 720))
        assertEquals(OutputKind.FOLD, builtInOutputKind(true, 360, 360))
        assertEquals(OutputKind.PHONE, builtInOutputKind(false, 360, 360))
        assertEquals(OutputKind.PHONE, builtInOutputKind(false, 390, 599))
        assertEquals(OutputKind.PAD, builtInOutputKind(false, 600, 0))
        assertEquals(OutputKind.PAD, builtInOutputKind(false, 360, 800))
    }

    @Test
    fun widgetUsesSharedDeviceSymbolsAndLeavesLocalPlaybackUnbadged() {
        for (kind in listOf(OutputKind.PHONE, OutputKind.PAD, OutputKind.FOLD)) {
            assertEquals(null, kind.widgetSymbol)
        }
        for ((kind, symbol) in mapOf(
            OutputKind.HEADPHONES to "BluetoothHeadphones",
            OutputKind.BLUETOOTH to "BluetoothMediaDevice",
            OutputKind.WIRED to "Earphones",
            OutputKind.HDMI to "WiredHdmi",
            OutputKind.EXTERNAL_PHONE to "PhoneBackupRestore",
            OutputKind.OTHER to "XiaoAiMemory",
        )) {
            assertEquals(symbol, kind.icon.name)
            assertEquals(symbol, kind.widgetSymbol?.name)
        }
    }

    @Test
    fun bluetoothNamesOnlyRefineCompatibleDevices() {
        assertEquals(OutputKind.HEADPHONES, refineBluetooth(OutputKind.BLUETOOTH, "AirPods Pro"))
        assertEquals(OutputKind.HEADPHONES, refineBluetooth(OutputKind.BLUETOOTH, "WF-1000XM5"))
        assertEquals(OutputKind.SPEAKER, refineBluetooth(OutputKind.SPEAKER, "Buds"))
        assertEquals(OutputKind.HEADPHONES, refineBluetooth(OutputKind.HEADPHONES, "Soundcore"))
        assertEquals(OutputKind.BAND, refineBluetooth(OutputKind.WATCH, "Smart Band 9"))
        assertEquals(OutputKind.BLUETOOTH, refineBluetooth(OutputKind.BLUETOOTH, "Scarlet"))
    }

    @Test
    fun switchingHeadphonesFollowsTheAudioTrackWhileSystemRoutesCatchUp() {
        val old = PlaybackDevice(OutputKind.BLUETOOTH, "AirPods Pro")
        val current = PlaybackDevice(OutputKind.BLUETOOTH, "WF-1000XM5")
        val devices = listOf(
            resolvePlaybackDevice(old, null, old, old),
            resolvePlaybackDevice(current, null, old, old),
            resolvePlaybackDevice(current, null, current, old),
        )
        val first = PlaybackDevice(OutputKind.HEADPHONES, old.name)
        val second = PlaybackDevice(OutputKind.HEADPHONES, current.name)
        assertEquals(listOf(first, second, second), devices)
    }

    @Test
    fun bluetoothOutputUsesRouteNamesWithoutAnAudioTrackAndIgnoresStaleCategories() {
        val route = PlaybackDevice(OutputKind.BLUETOOTH, "AirPods Pro")
        val headphones = PlaybackDevice(OutputKind.HEADPHONES, route.name)
        assertEquals(headphones, resolvePlaybackDevice(null, null, route, route.copy(name = "Previous")))
        assertEquals(headphones, resolvePlaybackDevice(null, null, null, route))
        val speaker = PlaybackDevice(OutputKind.SPEAKER, "Kitchen")
        assertEquals(headphones, resolvePlaybackDevice(route, null, speaker, null))
        assertEquals(speaker, resolvePlaybackDevice(route.copy(name = speaker.name), null, speaker, null))
    }

    @Test
    fun playingAndPausedSwitchesIgnoreStaleRoutesForEveryExternalOutput() {
        for (kind in OutputKind.entries - setOf(OutputKind.PHONE, OutputKind.FOLD, OutputKind.PAD)) {
            val old = PlaybackDevice(kind, "First", portId = 1)
            val next = PlaybackDevice(kind, "Second", portId = 2)
            val connected = listOf(old, next)
            assertEquals(next, resolvePlaybackDevice(next, old, old, old, connected))
            assertEquals(next, resolvePlaybackDevice(null, next, old, old, connected))
            val unnamed = next.copy(name = null)
            assertEquals(unnamed, resolvePlaybackDevice(unnamed, null, old, old, listOf(old, unnamed)))
            assertEquals(unnamed, resolvePlaybackDevice(null, unnamed, old, old, listOf(old, unnamed)))
        }
    }

    @Test
    fun identicalLabelsKeepPortIdentityAndReusedPortsCannotInheritNames() {
        val first = PlaybackDevice(OutputKind.USB, "DAC", portId = 5, address = "port-a")
        val second = first.copy(portId = 6)
        val reused = first.copy(address = "port-b")
        val states = listOf(first, second, reused).map { resolvePlaybackDevice(null, it, first, null) }
        assertEquals(3, states.distinct().size)
        val unnamed = reused.copy(name = null)
        assertEquals(unnamed, resolvePlaybackDevice(null, unnamed, first, null, listOf(first)))
        assertEquals(reused, resolvePlaybackDevice(null, unnamed, first, null, listOf(first, reused)))
        val cast = PlaybackDevice(OutputKind.CAST, "Living room", routeId = "receiver-a")
        assertNotEquals(cast, resolvePlaybackDevice(null, null, cast.copy(routeId = "receiver-b"), null))
    }

    @Test
    fun pausedOutputCanReturnToLocalPlaybackWhileAnExternalDeviceIsStillConnected() {
        val headset = PlaybackDevice(OutputKind.HEADPHONES, "Buds", portId = 3)
        val phone = PlaybackDevice(OutputKind.PHONE)
        assertEquals(phone, resolvePlaybackDevice(null, phone, headset, headset, listOf(headset)))
        assertEquals(phone, resolvePlaybackDevice(null, null, phone, headset, listOf(headset)))
        assertEquals(phone, resolvePlaybackDevice(null, null, null, null, listOf(headset)))
        val usb = PlaybackDevice(OutputKind.USB, "DAC", portId = 4)
        assertEquals(usb, resolvePlaybackDevice(null, null, null, null, listOf(headset, usb)))
    }

    @Test
    fun olderAndroidUsesSelectedRoutesAndDoesNotGuessBetweenTwoConnectedDacs() {
        val first = PlaybackDevice(OutputKind.USB, "First", portId = 1)
        val next = PlaybackDevice(OutputKind.USB, "Next", portId = 2)
        val untyped = PlaybackDevice(OutputKind.OTHER, "Next", routeId = "local")
        assertEquals(next, resolvePlaybackDevice(null, null, untyped, null, listOf(first, next)))
        assertEquals(next, resolvePlaybackDevice(null, null, null, null, listOf(next)))
        assertEquals(PlaybackDevice(OutputKind.USB), resolvePlaybackDevice(null, null, null, null, listOf(first, next)))
        assertEquals(PlaybackDevice(OutputKind.PHONE), resolvePlaybackDevice(null, null, null, null))
    }

    @Test
    fun pausedBluetoothSwitchKeepsTheNewDeviceCategoryAndIdentity() {
        val old = PlaybackDevice(OutputKind.HEADPHONES, "Buds", portId = 3)
        val next = PlaybackDevice(OutputKind.SPEAKER, "Soundbar", portId = 4)
        val expected = next.copy(kind = OutputKind.SOUNDBAR)
        val legacy = PlaybackDevice(OutputKind.BLUETOOTH, next.name)
        assertEquals(expected, resolvePlaybackDevice(null, next, old, old))
        assertEquals(expected, resolvePlaybackDevice(null, null, null, legacy, listOf(old, next)))
        val watch = PlaybackDevice(OutputKind.WATCH, "Smart Band 9", portId = 5)
        assertEquals(watch.copy(kind = OutputKind.BAND), resolvePlaybackDevice(watch, null, null, null))
    }

    @Test
    fun playbackDeviceUsesOnlyReportedBluetoothCategories() {
        assertEquals(OutputKind.BLUETOOTH, outputKind(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertEquals(OutputKind.BLUETOOTH, outputKind(AudioDeviceInfo.TYPE_BLUETOOTH_SCO))
        assertEquals(OutputKind.HEADPHONES, outputKind(AudioDeviceInfo.TYPE_BLE_HEADSET))
        assertEquals(OutputKind.SPEAKER, outputKind(AudioDeviceInfo.TYPE_BLE_SPEAKER))
        assertEquals(OutputKind.PHONE, outputKind(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertEquals(OutputKind.WIRED, outputKind(AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
        assertEquals(OutputKind.USB, outputKind(AudioDeviceInfo.TYPE_USB_HEADSET))
        assertEquals(OutputKind.SOUNDBAR, outputKind(AudioDeviceInfo.TYPE_HDMI_ARC))
        assertEquals(OutputKind.CAST, outputKind(AudioDeviceInfo.TYPE_REMOTE_SUBMIX))
        assertEquals(OutputKind.OTHER, outputKind(AudioDeviceInfo.TYPE_UNKNOWN))
    }


    @Test
    fun shortIncomingClipCannotReinstateALongBeatPlan() {
        val tail = transitionAnalysis(120.0, 0.8, 148_000).copy(
            dynamics = TrackDynamics(148_000).apply { level.fill(0.9f) },
        )
        val head = transitionAnalysis(122.0, 0.8, 0).copy(
            dynamics = TrackDynamics(0).apply { level.fill(0.8f, 2, 12) },
        )
        assertNull(PlaybackBeatAnalyzer.makePlan(TransitionBeatAnalysis(tail, head), 180_000))
    }

    private fun passage(start: Long, tone: Int, voice: IntRange = IntRange.EMPTY): TrackBeatAnalysis {
        val dynamics = TrackDynamics(start)
        val spectrum = DoubleArray(1024)
        spectrum[8] = 4.0
        spectrum[tone] = 4.0
        repeat(320) { window ->
            spectrum[180] = if (window in voice) 6.0 else 0.0
            dynamics.accumulate(window * 5, spectrum)
        }
        dynamics.normalize()
        return transitionAnalysis(120.0, 0.8, start).copy(dynamics = dynamics)
    }

    @Test
    fun phraseMatchingUsesPitchAndTimingAndKeepsBassExchangeForDifferentPhrases() {
        val tail = passage(148_000, 41)
        val head = passage(0, 41)
        val different = passage(0, 55)
        val pair = TransitionBeatAnalysis(tail, head)
        val loop = requireNotNull(PlaybackBeatAnalyzer.makePlan(pair, 180_000, singleRepeat = true))
        assertEquals(TransitionStyle.MATCHED_LOOP, loop.style)
        val alternate = requireNotNull(PlaybackBeatAnalyzer.makePlan(pair.copy(incoming = different), 180_000, true))
        assertEquals(TransitionStyle.BASS_SWAP, alternate.style)
        assertTrue(alternate.beatLocked)
        assertEquals(0f, bassExchange(0.25f), 0f)
        assertEquals(1f, bassExchange(0.75f), 0f)
        assertEquals(0.5f, bassExchange(0.5f), 0.0001f)
    }

    @Test
    fun separatedPhrasesPlaceTheFirstVoiceAfterTheClosingLine() {
        val pair = TransitionBeatAnalysis(passage(148_000, 41, 260..279), passage(0, 41, 40..59))
        val plan = requireNotNull(PlaybackBeatAnalyzer.makePlan(pair, 180_000))
        assertEquals(TransitionStyle.VOCAL, plan.style)
        val openingVoice = plan.outgoingStartMs + 4_000 - plan.incomingStartMs
        assertTrue(openingVoice in 176_000L..176_500L)
        assertEquals(0L, plan.incomingStartMs)
    }

    @Test
    fun driftCorrectionIsBoundedAndChecksMoreThanTheFirstBeat() {
        val tail = transitionAnalysis(120.0, 0.8, 148_000)
        val head = transitionAnalysis(120.0, 0.8, 0)
        val pair = TransitionBeatAnalysis(tail, head)
        val drifting = head.copy(beatsMs = LongArray(60) { it * 530L })
        assertEquals(1f, beatAlignment(pair, 164_000, 0, 176_000, 1f), 0f)
        assertTrue(beatAlignment(pair.copy(incoming = drifting), 164_000, 0, 176_000, 1f) < 0.5f)
        assertEquals(1.008f, correctedMixRate(1f, 100f, 0.5f), 0.0001f)
        assertEquals(0.95f, correctedMixRate(0.95f, -100f, 0.5f), 0f)
        assertEquals(1f, correctedMixRate(1f, 100f, 1f), 0f)
        for (style in TransitionStyle.entries) {
            for (handoff in listOf(0.35f, 0.5f, 0.65f)) {
                val curve = (0..100).map { mixEnvelope(it / 100f, handoff, style) }
                assertEquals(0f, curve.first(), 0f)
                assertEquals(1f, curve.last(), 0f)
                assertTrue(curve.zipWithNext().all { (left, right) -> left <= right })
            }
        }
    }

    @Test
    fun quietOutroAllowsAnEarlierReleaseButALateAccentKeepsTheEnding() {
        val tail = TrackDynamics(148_000).apply {
            level.fill(0.8f)
            level.fill(0.12f, 230, 320)
        }
        val head = TrackDynamics(0).apply { level.fill(0.65f) }
        val pair = TransitionBeatAnalysis(
            transitionAnalysis(120.0, 0.7, 148_000).copy(dynamics = tail),
            transitionAnalysis(120.0, 0.7, 0).copy(dynamics = head),
        )
        val outro = requireNotNull(PlaybackBeatAnalyzer.makePlan(pair, 180_000))
        assertTrue(outro.outgoingStartMs <= 160_000)
        assertTrue(outro.outgoingStartMs + outro.durationMs in 172_000L..175_000L)
        tail.level[319] = 0.9f
        val accent = requireNotNull(PlaybackBeatAnalyzer.makePlan(pair, 180_000))
        assertTrue(accent.outgoingStartMs < 172_000)
        assertEquals(180_000L, accent.outgoingStartMs + accent.durationMs)
    }

    @Test
    fun busyInstrumentalTransitionUsesThePhraseEvenWithStrongBass() {
        fun instrumental(start: Long) = TrackDynamics(start).apply {
            level.fill(0.95f)
            bass.fill(0.6f)
            presence.fill(0.65f)
        }
        val pair = TransitionBeatAnalysis(
            transitionAnalysis(120.0, 0.7, 148_000).copy(dynamics = instrumental(148_000)),
            transitionAnalysis(120.0, 0.7, 0).copy(dynamics = instrumental(0)),
        )
        val plan = requireNotNull(PlaybackBeatAnalyzer.makePlan(pair, 180_000))
        assertTrue(plan.outgoingStartMs in pair.outgoing.downbeatsMs)
        assertTrue(plan.outgoingStartMs <= 170_000)
        assertEquals(180_000L, plan.outgoingStartMs + plan.durationMs)
    }

    @Test
    fun differentTemposKeepBeatCuesWithoutStretchingAndBeforeSeparation() {
        val tail = TrackDynamics(148_000).apply { level.fill(0.8f) }
        val head = TrackDynamics(0).apply { level.fill(0.8f) }
        val pair = TransitionBeatAnalysis(
            transitionAnalysis(120.0, 0.7, 148_000).copy(dynamics = tail),
            transitionAnalysis(92.0, 0.6, 320).copy(dynamics = head),
        )
        val base = requireNotNull(PlaybackBeatAnalyzer.makePlan(pair, 180_000, includeStems = false))
        assertTrue(base.outgoingStartMs + 320 in pair.outgoing.beatsMs)
        assertEquals(0L, base.incomingStartMs)
        assertEquals(1f, base.incomingStartRate, 0f)
        assertEquals(1f, base.outgoingEndRate, 0f)
        assertEquals(base, PlaybackBeatAnalyzer.makePlan(pair, 180_000))

        val missingEdges = pair.copy(outgoing = pair.outgoing.copy(dynamics = TrackDynamics(148_000)))
        val beatsOnly = requireNotNull(PlaybackBeatAnalyzer.makePlan(missingEdges, 180_000))
        assertTrue(beatsOnly.outgoingStartMs in pair.outgoing.downbeatsMs)
        assertEquals(0.6, beatsOnly.confidence, 0.0)
    }

    @Test
    fun pendingAnalysisCanFinishDuringPreloadAndLateSeeksKeepTheIntroCue() {
        fun schedule(position: Long, pending: Boolean, repeat: Boolean = false) =
            smartOverlapDurationMs(null, position, 180_000, 1f, pending, repeat)
        assertNull(schedule(178_100, pending = true))
        assertEquals(850L, schedule(179_150, pending = true))
        assertNull(schedule(179_150, pending = false, repeat = true))
        val pair = TransitionBeatAnalysis(
            transitionAnalysis(120.0, 0.7, 148_000).copy(dynamics = TrackDynamics(148_000).apply { level.fill(0.8f, 0, 280) }),
            transitionAnalysis(120.0, 0.7, 0).copy(dynamics = TrackDynamics(0).apply { level.fill(0.8f, 20, 320) }),
        )
        val plan = requireNotNull(PlaybackBeatAnalyzer.makePlan(pair, 180_000, includeStems = false))
        assertEquals(1_900L, plan.incomingStartMs)
        assertEquals(0L, plan.remainingOverlapMs(178_100, 1f))
        assertEquals(1_900L, smartOverlapDurationMs(plan, 178_100, 180_000, 1f, true, false))
        assertNull(smartOverlapDurationMs(plan, 179_900, 180_000, 1f, false, false))
    }

    @Test
    fun latePlanAfterPreloadingOrSeekingUsesOnlyTheRemainingAudio() {
        val outgoing = transitionAnalysis(120.0, 0.7, 148_000)
        val incoming = transitionAnalysis(120.0, 0.7, 0)
        val plan = requireNotNull(PlaybackBeatAnalyzer.makePlan(TransitionBeatAnalysis(outgoing, incoming), 180_000))
        assertEquals(plan.durationMs, plan.remainingOverlapMs(plan.outgoingStartMs - 5000, 1f))
        assertEquals(3500L, plan.remainingOverlapMs(176_500, 1f))
        assertEquals(1750L, plan.remainingOverlapMs(176_500, 2f))
        assertEquals(0L, plan.remainingOverlapMs(180_000, 1f))
    }

    @Test
    fun continuousAudioWithALateFirstBeatKeepsItsIntroAndGetsAMatchedFade() {
        val samples = FloatArray(32 * 22_050) { index ->
            kotlin.math.sin(index * 2 * Math.PI * 440 / 22_050).toFloat() * 0.4f
        }
        val head = TrackDynamics(0)
        val tail = TrackDynamics(148_000)
        val extractor = BeatInputFeatures()
        extractor.extract(samples, head)
        extractor.extract(samples, tail)
        val pair = TransitionBeatAnalysis(
            transitionAnalysis(120.0, 0.7, 148_000).copy(dynamics = tail),
            transitionAnalysis(118.0, 0.7, 350).copy(dynamics = head),
        )
        val plan = requireNotNull(PlaybackBeatAnalyzer.makePlan(pair, 180_000))
        assertEquals(0L, plan.incomingStartMs)
        assertTrue(plan.durationMs >= 2_000)
        assertTrue(plan.incomingStartRate > 1f)
    }

    @Test
    fun singleRepeatNeedsBothEdgesAndKeepsTheMiddleOfShortSongs() {
        val analysis = transitionAnalysis(120.0, 0.7, 0)
        val dynamics = TrackDynamics(0).apply { level.fill(0.8f, 20, 140) }
        val track = analysis.copy(dynamics = dynamics)
        val partial = TransitionBeatAnalysis(track, analysis)
        assertNull(PlaybackBeatAnalyzer.makePlan(partial, 15_000, singleRepeat = true))
        val loop = requireNotNull(PlaybackBeatAnalyzer.makePlan(
            TransitionBeatAnalysis(track, track), 15_000, singleRepeat = true,
        ))
        assertTrue(loop.incomingStartMs in 1_900L..2_100L)
        assertTrue(loop.incomingStartMs + loop.durationMs < loop.outgoingStartMs)
        assertEquals(14_150L, loop.outgoingStartMs + loop.durationMs)
    }

    @Test
    fun spectralCuesFavorLateHandoffForStrongEndingsAndLimitBassOverlap() {
        fun spectrum(startMs: Long, bin: Int): TrackDynamics {
            val magnitudes = DoubleArray(1024)
            magnitudes[bin] = 5.0
            return TrackDynamics(startMs).apply {
                repeat(1600) { frame -> accumulate(frame, magnitudes) }
                normalize()
            }
        }
        val outgoing = transitionAnalysis(120.0, 0.7, 148_000)
        val incoming = transitionAnalysis(120.0, 0.7, 0)
        fun mix(tailBin: Int, headBin: Int) = requireNotNull(PlaybackBeatAnalyzer.makePlan(
            TransitionBeatAnalysis(
                outgoing.copy(dynamics = spectrum(148_000, tailBin)),
                incoming.copy(dynamics = spectrum(0, headBin)),
            ),
            180_000,
        ))
        assertTrue(mix(90, 500).handoffFraction > 0.5f)
        assertTrue(mix(500, 90).handoffFraction < 0.5f)
        assertTrue(mix(8, 8).durationMs < mix(8, 500).durationMs)
    }

    @Test
    fun smartMixPreservesTheEndingAndShortensConflictingOverlaps() {
        val tail = TrackDynamics(148_000)
        val head = TrackDynamics(0)
        tail.level.fill(0.8f)
        head.level.fill(0.8f)
        val pair = TransitionBeatAnalysis(
            transitionAnalysis(120.0, 0.7, 148_000).copy(dynamics = tail),
            transitionAnalysis(120.0, 0.7, 0).copy(dynamics = head),
        )
        val blend = requireNotNull(PlaybackBeatAnalyzer.makePlan(pair, 180_000))
        assertTrue(blend.durationMs >= 8_000)
        assertEquals(180_000L, blend.outgoingStartMs + blend.durationMs)
        tail.bass.fill(0.7f)
        head.bass.fill(0.7f)
        tail.presence.fill(0.7f)
        head.presence.fill(0.7f)
        val dense = requireNotNull(PlaybackBeatAnalyzer.makePlan(pair, 180_000))
        assertTrue(dense.durationMs < blend.durationMs)
        assertEquals(180_000L, dense.outgoingStartMs + dense.durationMs)
        assertEquals(0.5f, transitionBlend(dense.handoffFraction, dense.handoffFraction), 0.0001f)
    }

    @Test
    fun smartMixUsesAudibleEdgesEvenWhenBeatDetectionFails() {
        val tail = TrackDynamics(148_000)
        val head = TrackDynamics(0)
        val outgoing = transitionAnalysis(100.0, 0.01, 148_000).copy(dynamics = tail)
        val incoming = transitionAnalysis(145.0, 0.01, 0).copy(dynamics = head)
        val pair = TransitionBeatAnalysis(outgoing, incoming)
        assertNull(PlaybackBeatAnalyzer.makePlan(pair, 180_000))
        tail.level.fill(0.5f, 0, 290)
        head.level.fill(0.5f, 20, 320)
        val natural = requireNotNull(PlaybackBeatAnalyzer.makePlan(pair, 180_000))
        assertEquals(1_900L, natural.incomingStartMs)
        assertEquals(177_150L, natural.outgoingStartMs + natural.durationMs)
        assertEquals(1f, natural.incomingStartRate, 0f)
        val partial = requireNotNull(PlaybackBeatAnalyzer.makePlan(pair.copy(
            outgoing = outgoing.copy(dynamics = null),
        ), 180_000))
        assertEquals(1_900L, partial.incomingStartMs)
        assertEquals(1_500L, partial.durationMs)
    }

    @Test
    fun smartTransitionShortensAndAvoidsSpeedMatchingWithWeakBeatEvidence() {
        val outgoing = transitionAnalysis(120.0, 0.6, 148_000L)
        val incoming = transitionAnalysis(116.0, 0.6, 0L)
        val stable = requireNotNull(PlaybackBeatAnalyzer.makePlan(TransitionBeatAnalysis(outgoing, incoming), 180_000L))
        val weaker = requireNotNull(PlaybackBeatAnalyzer.makePlan(
            TransitionBeatAnalysis(outgoing, incoming.copy(confidence = 0.16)),
            180_000L,
        ))
        assertTrue(stable.durationMs > weaker.durationMs)
        assertTrue(stable.incomingStartRate > 1f)
        assertEquals(1f, weaker.incomingStartRate, 0f)
        assertEquals(1f, weaker.outgoingEndRate, 0f)
        assertNull(PlaybackBeatAnalyzer.makePlan(
            TransitionBeatAnalysis(outgoing, incoming.copy(confidence = 0.05)),
            180_000L,
        ))
    }

    @Test
    fun smartTransitionKeepsBothPlaybackRatesWithinFivePercent() {
        val outgoing = transitionAnalysis(120.0, 0.6, 148_000L)
        val incoming = transitionAnalysis(126.1, 0.6, 0L)
        val plan = requireNotNull(PlaybackBeatAnalyzer.makePlan(TransitionBeatAnalysis(outgoing, incoming), 180_000L))
        assertEquals(1f, plan.outgoingEndRate, 0f)
        assertEquals(1f, plan.incomingStartRate, 0f)
    }

    private fun transitionAnalysis(bpm: Double, confidence: Double, startMs: Long): TrackBeatAnalysis {
        val beats = LongArray(60) { index -> startMs + (index * 60_000 / bpm).roundToInt() }
        return TrackBeatAnalysis(bpm, confidence, beats, beats.filterIndexed { index, _ -> index % 4 == 0 }.toLongArray())
    }

    @Test
    fun savedPlaybackOptionsUseRequestedDefaultsAndValidSpeeds() {
        val settings = AppSettings()
        assertEquals(1f, settings.playbackSpeed)
        assertEquals(true, settings.highPrecisionOutput)
        assertEquals(600, settings.sleepTimerSeconds)
        assertEquals(false, settings.autoExtendSleepTimer)
        assertEquals(true, settings.playbackPauseFade)
        assertEquals(true, settings.audioFocusEnabled)
        assertEquals(com.melox.player.model.TransientAudioFocusBehavior.DUCK, settings.transientAudioFocusBehavior)
        assertEquals(false, settings.autoPlayOnStart)
        assertEquals(false, settings.terminateOnTaskRemoved)
        assertEquals(0.95f, normalizePlaybackSpeed(0.95f))
        assertEquals(0.30f, normalizePlaybackSpeed(0.30f))
        assertEquals(2.95f, normalizePlaybackSpeed(2.95f))
        assertEquals(3f, normalizePlaybackSpeed(3f))
        assertEquals(1f, normalizePlaybackSpeed(1.37f))
    }

    @Test
    fun timerDisplaysFullRangeAndZero() {
        assertEquals("00:00:00", formatTimerDuration(0))
        assertEquals("00:10:00", formatTimerDuration(600))
        assertEquals("23:59:59", formatTimerDuration(86_399))
    }

    @Test
    fun repeatedTimerStartsKeepTicksOnTheNewDeadlinesSecondBoundaries() {
        assertEquals(10, sleepTimerTick(10_000L, 0L)?.remainingSeconds)
        assertEquals(1_000L, sleepTimerTick(10_000L, 0L)?.delayUntilNextSecondMs)
        assertEquals(9, sleepTimerTick(10_000L, 1_175L)?.remainingSeconds)
        assertEquals(825L, sleepTimerTick(10_000L, 1_175L)?.delayUntilNextSecondMs)
        assertEquals(8, sleepTimerTick(10_000L, 2_000L)?.remainingSeconds)
        assertEquals(10, sleepTimerTick(12_150L, 2_150L)?.remainingSeconds)
        assertEquals(1_000L, sleepTimerTick(12_150L, 2_150L)?.delayUntilNextSecondMs)
        assertEquals(9, sleepTimerTick(12_150L, 3_150L)?.remainingSeconds)
        assertNull(sleepTimerTick(12_150L, 12_150L))
    }

    @Test
    fun extensionUsesRealTimeAtPlaybackSpeed() {
        assertEquals(320, remainingExtensionSeconds(640_000L, 0L, 2f))
        assertEquals("+ 00:05:20", formatTimerExtension(320))
        assertEquals(0, remainingExtensionSeconds(640_000L, 640_000L, 1f))
        assertEquals(0, remainingExtensionSeconds(640_000L, 0L, 0f))
    }

    @Test
    fun extendedTimerAdvancesOnceAndWrapsQueue() {
        assertEquals(2, nextItemIndexAfterExtendedTimer(1, 1, 3))
        assertEquals(0, nextItemIndexAfterExtendedTimer(2, 2, 3))
        assertEquals(2, nextItemIndexAfterExtendedTimer(2, 1, 3))
        assertEquals(0, nextItemIndexAfterExtendedTimer(0, 0, 1))
    }

    @Test
    fun timerStartCapturesVisibleValuesBeforeScrollCommits() {
        val hours = TimerNumberPickerState(0, 0..23)
        val minutes = TimerNumberPickerState(10, 0..59)
        val seconds = TimerNumberPickerState(0, 0..59)
        minutes.beginDrag()
        minutes.dragBy(-75f, 45)
        seconds.beginDrag()
        seconds.dragBy(-30f, 45)
        val duration = hours.captureForStart() * 3600 + minutes.captureForStart() * 60 +
            seconds.captureForStart()
        assertEquals(721, duration)
        minutes.dragBy(-450f, 45)
        assertEquals(12, minutes.value)
    }

    @Test
    fun timerWheelsWrapAndCanReachZeroDuringDrag() {
        val hours = TimerNumberPickerState(23, 0..23)
        hours.dragBy(-45f, 45)
        assertEquals(0, hours.captureForStart())
        hours.unlock()
        hours.dragBy(90f, 45)
        assertEquals(22, hours.value)
        val minutes = TimerNumberPickerState(1, 0..59)
        minutes.dragBy(30f, 45)
        assertEquals(0, minutes.value)
        assertEquals(0, minutes.captureForStart())
    }

    @Test
    fun timerStartCancelsFlingAndAlignsCapturedNumber() = runBlocking(
        object : MonotonicFrameClock {
            private var timeNanos = 0L
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                yield()
                timeNanos += 16_666_667L
                return onFrame(timeNanos)
            }
        },
    ) {
        val picker = TimerNumberPickerState(10, 0..59)
        val changes = mutableListOf<Int>()
        picker.beginDrag()
        picker.dragBy(-75f, 45)
        picker.fling(this, 12f) { changes += it }
        assertEquals(listOf(13), changes)
        assertEquals(12, picker.value)
        picker.beginDrag { changes += it }
        assertEquals(listOf(13, 12), changes)
        picker.fling(this, 12f) { changes += it }
        assertEquals(listOf(13, 12, 13), changes)
        repeat(5) { yield() }
        val positionBeforeCapture = picker.position
        val targetPosition = positionBeforeCapture.roundToInt().toFloat()
        val captured = picker.captureForStart()
        picker.fling(this, 50f) { changes += it }
        assertEquals(captured, picker.value)
        assertEquals(positionBeforeCapture, picker.position, 0f)
        assertEquals(captured, picker.alignForStart())
        assertEquals(targetPosition, picker.position, 0f)
        assertEquals(listOf(13, 12, 13), changes)
        assertEquals(captured, picker.selectedValue)
        assertEquals(false, picker.isScrolling)
    }

}
