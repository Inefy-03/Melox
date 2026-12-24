package com.melox.player.playback

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.melox.player.model.TrackTransitionMode
import com.melox.player.model.TrackTransitionSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal fun TrackTransitionMixPlan.remainingOverlapMs(positionMs: Long, speed: Float): Long {
    val elapsed = (positionMs - outgoingStartMs).coerceAtLeast(0)
    val remaining = durationMs - elapsed * 2.0 / (1.0 + outgoingEndRate)
    return (remaining / speed).toLong().coerceAtLeast(0L)
}

internal fun mixEnvelope(progress: Float, handoff: Float, style: TransitionStyle): Float {
    val blend = transitionBlend(progress, handoff)
    return when (style) {
        TransitionStyle.VOCAL -> transitionBlend(blend, 0.5f)
        TransitionStyle.RELEASE -> (blend + progress) * 0.5f
        else -> blend
    }
}

internal fun bassExchange(blend: Float): Float =
    transitionBlend(((blend - 0.3f) / 0.4f).coerceIn(0f, 1f), 0.5f)

internal fun correctedMixRate(rate: Float, driftMs: Float, progress: Float): Float {
    if (abs(driftMs) < 20f || abs(driftMs) > 180f) return rate
    val correction = (driftMs / 4_000f).coerceIn(-0.008f, 0.008f)
    return (rate + correction * 4 * progress * (1 - progress)).coerceIn(0.95f, 1.05f)
}

internal fun smartOverlapDurationMs(
    plan: TrackTransitionMixPlan?,
    positionMs: Long,
    durationMs: Long,
    speed: Float,
    analysisPending: Boolean,
    singleRepeat: Boolean,
): Long? {
    val available = ((durationMs - positionMs) / speed).toLong()
    if (available < 250L) return null
    if (plan == null) {
        if (singleRepeat || analysisPending && available > 900L) return null
        return minOf(2_000L, durationMs / 3, available)
    }
    val overlap = plan.remainingOverlapMs(positionMs, speed)
    if (overlap >= 250L) return overlap
    if (singleRepeat) return null
    return minOf((plan.durationMs / speed).toLong(), available)
}

@OptIn(UnstableApi::class)
internal class TrackTransitionController(
    context: Context,
    private val scope: CoroutineScope,
    private val activePlayer: () -> ExoPlayer?,
    private val canTransition: () -> Boolean,
    private val pausePending: () -> Boolean,
    private val createStandby: (MediaItem) -> ExoPlayer,
    private val releasePlayer: (ExoPlayer) -> Unit,
    private val stemMixer: (ExoPlayer) -> TransitionStemMixer?,
    private val promote: (ExoPlayer, ExoPlayer, Float) -> Unit,
    private val setActiveGain: (Float) -> Unit,
    private val playbackVolume: () -> Float,
    private val publishSmartTransition: (Long) -> Unit,
) {
    private data class Target(
        val outgoingIndex: Int,
        val incomingIndex: Int,
        val outgoing: MediaItem,
        val incoming: MediaItem,
        val repeatMode: Int,
    )

    private data class Overlap(
        val outgoing: ExoPlayer,
        val outgoingStart: Long,
        val incomingStart: Long,
        val duration: Long,
        val baseSpeed: Float,
        val outgoingEndRate: Float,
        val incomingStartRate: Float,
        var outgoingSpeed: Float = baseSpeed,
        var incomingSpeed: Float = baseSpeed * incomingStartRate,
        var promoted: Boolean = false,
        var progress: Float = 0f,
        var gain: Float = 1f,
        var stalledSince: Long = 0L,
    )

    private val analyzer = PlaybackBeatAnalyzer(context.applicationContext)
    private var settings = TrackTransitionSettings()
    private var target: Target? = null
    private var standby: ExoPlayer? = null
    private var overlap: Overlap? = null
    private var analysis: Job? = null
    private var analysisAttempted = false
    private var plan: TrackTransitionMixPlan? = null
    private var monitor: Job? = null
    private var smartTransitionSequence = 0L
    private var retryAt = 0L
    private var preparingSince = 0L
    private var recovery: Job? = null
    private var recoverySpeed = 1f

    fun configure(settings: TrackTransitionSettings) {
        if (this.settings == settings) return
        if (this.settings.copy(smartTransitionOnRepeatOne = settings.smartTransitionOnRepeatOne) == settings &&
            activePlayer()?.repeatMode != Player.REPEAT_MODE_ONE
        ) {
            this.settings = settings
            return
        }
        reset()
        this.settings = settings
        restartMonitor()
    }

    fun onPlaybackIntentChanged(playWhenReady: Boolean) {
        val current = overlap
        if (playWhenReady) {
            if (current != null) restartMonitor()
        } else if (current != null) {
            val secondary = if (current.promoted) current.outgoing else standby
            secondary?.pause()
        } else {
            reset()
        }
    }

    private fun restartMonitor() {
        monitor?.cancel()
        monitor = if (settings.mode == TrackTransitionMode.DEFAULT) null else scope.launch {
            while (isActive) {
                tick()
                val player = activePlayer()
                val remaining = player?.let { it.duration - it.currentPosition }
                delay(when {
                    player?.playWhenReady != true -> 1_000L
                    overlap != null -> 20L
                    !player.isPlaying || remaining == null || remaining > 60_000L -> 1_000L
                    remaining > 35_000L -> 250L
                    else -> 40L
                })
            }
        }
    }

    fun onSeek() {
        if (overlap != null || recovery != null) {
            reset()
            return
        }
        standby?.let(releasePlayer)
        standby = null
        retryAt = 0L
        if (analysis?.isActive != true && plan == null) analysisAttempted = false
    }

    fun reset() {
        recovery?.let { job ->
            job.cancel()
            recovery = null
            setActiveGain(1f)
            activePlayer()?.setPlaybackSpeed(recoverySpeed)
        }
        retryAt = 0L
        val current = overlap
        overlap = null
        val incoming = standby
        standby = null
        if (current != null) {
            stemMixer(current.outgoing)?.clear()
            incoming?.let { stemMixer(it)?.clear() }
            if (current.promoted && incoming != null) {
                releasePlayer(current.outgoing)
                if (incoming.playbackParameters.speed == current.incomingSpeed) {
                    incoming.setPlaybackSpeed(current.baseSpeed)
                }
            } else if (current.outgoing.playbackParameters.speed == current.outgoingSpeed) {
                current.outgoing.setPlaybackSpeed(current.baseSpeed)
            }
            setActiveGain(1f)
            publishSmartTransition(0L)
        }
        if (current?.promoted != true) incoming?.let(releasePlayer)
        target = null
        analysis?.cancel()
        analysis = null
        analysisAttempted = false
        plan = null
    }

    fun release() {
        monitor?.cancel()
        reset()
        analyzer.close()
    }

    private fun standbyFailed(incoming: ExoPlayer) {
        val current = overlap
        if (current?.promoted == true) {
            reset()
            return
        }
        standby = null
        overlap = null
        releasePlayer(incoming)
        retryAt = if (retryAt == 0L) SystemClock.elapsedRealtime() + 750L else Long.MAX_VALUE
        if (current == null) return
        publishSmartTransition(0L)
        val deck = current.outgoing
        stemMixer(deck)?.clear()
        val item = deck.currentMediaItem
        val speed = deck.playbackParameters.speed
        recoverySpeed = current.baseSpeed
        recovery = scope.launch {
            val started = SystemClock.elapsedRealtime()
            while (activePlayer() === deck && deck.currentMediaItem == item) {
                val fraction = transitionBlend(((SystemClock.elapsedRealtime() - started) / 200f).coerceAtMost(1f), 0.5f)
                setActiveGain(current.gain + (1 - current.gain) * fraction)
                if (speed != current.baseSpeed) deck.setPlaybackSpeed(speed + (current.baseSpeed - speed) * fraction)
                if (fraction >= 1f) break
                delay(20)
            }
            if (activePlayer() === deck && deck.currentMediaItem != item) {
                setActiveGain(1f)
                deck.setPlaybackSpeed(current.baseSpeed)
            }
            recovery = null
        }
    }

    private fun tick() {
        val player = activePlayer() ?: return
        val activeOverlap = overlap
        val preparedTarget = target
        if (activeOverlap != null && preparedTarget != null) {
            val incoming = checkNotNull(standby)
            if (!canTransition() || player.playbackState == Player.STATE_IDLE || player.playerError != null ||
                player.repeatMode != preparedTarget.repeatMode ||
                (preparedTarget.repeatMode == Player.REPEAT_MODE_ONE &&
                    activeOverlap.outgoing.currentPosition < activeOverlap.outgoingStart)
            ) {
                reset()
            } else if (incoming.currentMediaItemIndex != preparedTarget.incomingIndex ||
                incoming.currentMediaItem != preparedTarget.incoming || incoming.playerError != null ||
                incoming.playbackState == Player.STATE_ENDED
            ) {
                standbyFailed(incoming)
            } else if (!player.playWhenReady) {
                activeOverlap.stalledSince = 0L
                return
            } else if (activeOverlap.outgoing.currentMediaItemIndex != preparedTarget.outgoingIndex) {
                if (!activeOverlap.promoted && !pausePending() &&
                    player.currentMediaItemIndex == preparedTarget.incomingIndex &&
                    isReady(incoming) && incoming.currentPosition > activeOverlap.incomingStart
                ) handoff(activeOverlap, incoming, 1f)
                reset()
            } else {
                advance(activeOverlap, incoming)
            }
            return
        }
        val duration = player.duration
        val singleRepeat = player.repeatMode == Player.REPEAT_MODE_ONE
        val nextIndex = if (singleRepeat) player.currentMediaItemIndex else player.nextMediaItemIndex
        val item = player.currentMediaItem
        if (!canTransition() || !player.playWhenReady || duration <= 0 || duration == C.TIME_UNSET ||
            nextIndex !in 0 until player.mediaItemCount ||
            (singleRepeat && (settings.mode != TrackTransitionMode.SMART || !settings.smartTransitionOnRepeatOne)) ||
            (!singleRepeat && nextIndex == player.currentMediaItemIndex) ||
            item == null || player.playerError != null
        ) {
            if (target != null) reset()
            return
        }
        val nextItem = player.getMediaItemAt(nextIndex)
        val next = Target(player.currentMediaItemIndex, nextIndex, item, nextItem, player.repeatMode)
        if (target != next) {
            reset()
            target = next
        }
        if (!player.isPlaying || pausePending()) return
        if (recovery != null || SystemClock.elapsedRealtime() < retryAt) return
        val position = player.currentPosition
        val remaining = duration - position
        val speed = player.playbackParameters.speed
        val fixedDuration = if (settings.mode == TrackTransitionMode.SMART) minOf(2_000L, duration / 3)
            else settings.crossfadeSeconds * 1_000L
        val fixedStart = (duration - (fixedDuration * speed).toLong()).coerceAtLeast(0L)
        if (settings.mode == TrackTransitionMode.SMART && !analysisAttempted && remaining > 500L * speed) {
            startAnalysis(next, duration)
        }
        if (singleRepeat && plan == null) return
        val selected = plan
        val start = selected?.outgoingStartMs ?: fixedStart
        if (standby == null && position >= start - 5_000L * speed) {
            preparingSince = SystemClock.elapsedRealtime()
            standby = createStandby(nextItem).apply {
                volume = 0f
                repeatMode = player.repeatMode
                trackSelectionParameters = player.trackSelectionParameters
                setMediaItems(List(player.mediaItemCount, player::getMediaItemAt), nextIndex, selected?.incomingStartMs ?: 0L)
                setPlaybackSpeed(speed * (selected?.incomingStartRate ?: 1f))
                prepare()
            }
        }
        val incoming = standby ?: return
        val ready = isReady(incoming)
        if (ready) preparingSince = 0L
        else if (preparingSince == 0L) preparingSince = SystemClock.elapsedRealtime()
        if (incoming.playerError != null || incoming.playbackState == Player.STATE_ENDED ||
            (!ready && retryAt == 0L && SystemClock.elapsedRealtime() - preparingSince >= 3_000L) ||
            (ready && (incoming.currentMediaItem != nextItem || incoming.currentMediaItemIndex != nextIndex ||
                abs(incoming.currentPosition - (selected?.incomingStartMs ?: 0L)) > 1_000L))
        ) {
            standbyFailed(incoming)
            return
        }
        if (position < start || !ready || remaining <= 100L) return
        val timedOut = selected == null && analysis?.isActive == true
        val outgoingRate = selected?.outgoingEndRate ?: 1f
        val plannedDuration = if (settings.mode == TrackTransitionMode.SMART) {
            smartOverlapDurationMs(selected, position, duration, speed, timedOut, singleRepeat) ?: return
        } else fixedDuration
        val incomingRemaining = incoming.duration - incoming.currentPosition
        if (incoming.duration != C.TIME_UNSET && incomingRemaining <= 100L) return
        val incomingRate = selected?.incomingStartRate ?: 1f
        val incomingLimit = when {
            incoming.duration == C.TIME_UNSET -> plannedDuration
            settings.mode == TrackTransitionMode.SMART -> (incomingRemaining / (speed * (1 + incomingRate))).toLong()
            else -> (incomingRemaining / speed).toLong()
        }
        if (settings.mode == TrackTransitionMode.SMART && incomingLimit < 600L) return
        analysis?.cancel()
        overlap = Overlap(
            player, position, incoming.currentPosition,
            minOf(
                plannedDuration,
                (remaining * 2 / (speed * (1 + outgoingRate))).toLong(),
                incomingLimit,
            ).coerceAtLeast(1L),
            speed, outgoingRate, incomingRate,
        )
        incoming.play()
        if (settings.mode == TrackTransitionMode.SMART && plan != null) {
            Log.d("TrackTransition", "Mixing ${plan?.style}, remaining=$remaining ms, overlap=$plannedDuration ms")
            publishSmartTransition(++smartTransitionSequence)
        } else if (settings.mode == TrackTransitionMode.SMART) {
            val reason = if (timedOut) "analysis pending" else "no usable analysis"
            Log.w("TrackTransition", "Using fixed fade: $reason, remaining=$remaining ms")
        }
    }

    private fun startAnalysis(next: Target, duration: Long) {
        analysisAttempted = true
        val outgoingUri: Uri = next.outgoing.localConfiguration?.uri ?: return
        val incomingUri: Uri = next.incoming.localConfiguration?.uri ?: return
        analysis = scope.launch {
            try {
                val singleRepeat = next.repeatMode == Player.REPEAT_MODE_ONE
                val pair = analyzer.analyzePair(next.outgoing.mediaId, outgoingUri, duration, next.incoming.mediaId, incomingUri)
                val result = withContext(Dispatchers.Default) {
                    PlaybackBeatAnalyzer.makePlan(pair, duration, singleRepeat, includeStems = false)
                }
                if (target != next || overlap != null) return@launch
                if (result == null) {
                    Log.w("TrackTransition", "No suitable transition for analyzed windows")
                    return@launch
                }
                plan = result
                standby?.let { incoming ->
                    if (result.incomingStartMs != 0L) incoming.seekTo(result.incomingStartMs)
                    incoming.setPlaybackSpeed((activePlayer()?.playbackParameters?.speed ?: 1f) * result.incomingStartRate)
                }
                Log.d("TrackTransition", "Base overlap ${result.durationMs} ms, beat confidence=${result.confidence}")
                if (pair.outgoing.dynamics == null || pair.incoming.dynamics == null) return@launch
                val refined = withContext(Dispatchers.Default) {
                    PlaybackBeatAnalyzer.makePlan(pair, duration, singleRepeat)
                } ?: return@launch
                if (target != next || overlap != null || refined.outgoingStems == null || refined.incomingStems == null) return@launch
                plan = if (standby == null) refined else result.apply {
                    outgoingStems = refined.outgoingStems
                    incomingStems = refined.incomingStems
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("TrackTransition", if (plan == null) "Beat analysis failed" else "Keeping base transition", error)
            } catch (error: LinkageError) {
                Log.w("TrackTransition", "BeatNet is unavailable", error)
            } catch (error: OutOfMemoryError) {
                Log.w("TrackTransition", "Beat analysis ran out of memory", error)
            }
        }
    }

    private fun advance(current: Overlap, incoming: ExoPlayer) {
        val outgoing = current.outgoing
        if (outgoing.playbackParameters.speed != current.outgoingSpeed ||
            incoming.playbackParameters.speed != current.incomingSpeed
        ) {
            reset()
            return
        }
        if (current.promoted) {
            outgoing.playWhenReady = incoming.isPlaying && !outgoing.isAtTrackEnd()
        } else {
            incoming.playWhenReady = outgoing.isPlaying
            if (outgoing.isPlaying && !incoming.isPlaying) {
                val now = SystemClock.elapsedRealtime()
                if (current.stalledSince == 0L) current.stalledSince = now
                if (now - current.stalledSince > 750L) {
                    standbyFailed(incoming)
                    return
                }
            } else current.stalledSince = 0L
        }
        val outgoingProgress = transitionProgress(
            outgoing.currentPosition - current.outgoingStart,
            current.duration, current.baseSpeed, 1f, current.outgoingEndRate,
        )
        val incomingProgress = transitionProgress(
            incoming.currentPosition - current.incomingStart,
            current.duration, current.baseSpeed, current.incomingStartRate, 1f,
        )
        val progress = maxOf(current.progress, minOf(outgoingProgress, incomingProgress))
        current.progress = progress
        val smoothed = transitionBlend(progress, 0.5f)
        val handoff = plan?.handoffFraction ?: 0.5f
        val style = plan?.style ?: TransitionStyle.BLEND
        val blend = mixEnvelope(progress, handoff, style)
        val angle = blend * PI / 2
        val outgoingGain = if (style == TransitionStyle.MATCHED_LOOP) 1 - blend else cos(angle).toFloat()
        val incomingGain = if (style == TransitionStyle.MATCHED_LOOP) blend else sin(angle).toFloat()
        current.gain = outgoingGain
        val reachedEnd = progress >= 1f || outgoing.isAtTrackEnd() || outgoing.playerError != null ||
            outgoing.duration - outgoing.currentPosition <= 50L
        if (!current.promoted && !pausePending() &&
            (progress >= handoff || reachedEnd) && isReady(incoming) &&
            incoming.currentPosition > current.incomingStart
        ) {
            handoff(current, incoming, incomingGain)
        }
        if (reachedEnd) {
            reset()
            return
        }
        val tail = plan?.outgoingStems
        val head = plan?.incomingStems
        val swap = style == TransitionStyle.BASS_SWAP
        if (swap || tail != null && head != null) {
            val left = tail?.index(outgoing.currentPosition) ?: 0
            val right = head?.index(incoming.currentPosition) ?: 0
            val overlapGain = 4f * blend * (1f - blend)
            val vocalCut = minOf(tail?.vocal?.get(left) ?: 0f, head?.vocal?.get(right) ?: 0f) * overlapGain * 0.48f
            val bassCut = if (swap) 0.68f else minOf(tail?.bass?.get(left) ?: 0f, head?.bass?.get(right) ?: 0f) * overlapGain * 0.36f
            val bassBlend = if (swap) bassExchange(blend) else blend
            stemMixer(outgoing)?.update(tail, left, vocalCut * blend, bassCut * bassBlend)
            stemMixer(incoming)?.update(head, right, vocalCut * (1 - blend), bassCut * (1 - bassBlend))
        }
        if (current.promoted) {
            outgoing.volume = playbackVolume() * outgoingGain
            setActiveGain(incomingGain)
        } else {
            setActiveGain(outgoingGain)
            incoming.volume = playbackVolume() * incomingGain
        }
        current.outgoingSpeed = current.baseSpeed * (1f + (current.outgoingEndRate - 1f) * smoothed)
        val rate = current.incomingStartRate + (1f - current.incomingStartRate) * smoothed
        current.incomingSpeed = current.baseSpeed * if (plan?.beatLocked == true) {
            correctedMixRate(rate, (outgoingProgress - incomingProgress) * current.duration, progress)
        } else rate
        if (outgoing.playbackParameters.speed != current.outgoingSpeed) outgoing.setPlaybackSpeed(current.outgoingSpeed)
        if (incoming.playbackParameters.speed != current.incomingSpeed) incoming.setPlaybackSpeed(current.incomingSpeed)
    }

    private fun handoff(current: Overlap, incoming: ExoPlayer, incomingGain: Float) {
        current.promoted = true
        current.outgoing.setPauseAtEndOfMediaItems(true)
        promote(current.outgoing, incoming, incomingGain)
    }

    private fun ExoPlayer.isAtTrackEnd() = playbackState == Player.STATE_ENDED ||
        (!playWhenReady && duration > 0 && duration - currentPosition <= 50L)

    private fun isReady(player: ExoPlayer) =
        player.playbackState == Player.STATE_READY && player.playerError == null
}

private fun transitionProgress(
    positionDelta: Long,
    duration: Long,
    baseSpeed: Float,
    startRate: Float,
    endRate: Float,
): Float {
    val consumed = (positionDelta / (duration * baseSpeed)).coerceAtLeast(0f)
    if (startRate == endRate) return (consumed / startRate).coerceAtMost(1f)
    if (consumed >= (startRate + endRate) / 2f) return 1f
    var low = 0f
    var high = 1f
    repeat(12) {
        val midpoint = (low + high) / 2f
        val integrated = startRate * midpoint +
            (endRate - startRate) * midpoint * midpoint * midpoint * (1f - midpoint / 2f)
        if (integrated < consumed) low = midpoint else high = midpoint
    }
    return (low + high) / 2f
}
