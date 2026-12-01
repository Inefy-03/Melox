package com.melox.player.playback

import android.content.Context
import android.net.Uri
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(UnstableApi::class)
internal class TrackTransitionController(
    context: Context,
    private val scope: CoroutineScope,
    private val activePlayer: () -> ExoPlayer?,
    private val canTransition: () -> Boolean,
    private val pausePending: () -> Boolean,
    private val createStandby: (MediaItem) -> ExoPlayer,
    private val releasePlayer: (ExoPlayer) -> Unit,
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
    )

    private val analyzer = BeatNetAutoMixAnalyzer(context.applicationContext)
    private var settings = TrackTransitionSettings()
    private var target: Target? = null
    private var standby: ExoPlayer? = null
    private var overlap: Overlap? = null
    private var analysis: Job? = null
    private var analysisAttempted = false
    private var plan: SmartAutoMixPlan? = null
    private var monitor: Job? = null
    private var smartTransitionSequence = 0L

    fun configure(settings: TrackTransitionSettings) {
        if (this.settings == settings) return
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

    fun reset() {
        val current = overlap
        overlap = null
        val incoming = standby
        standby = null
        if (current != null) {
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

    private fun tick() {
        val player = activePlayer() ?: return
        val activeOverlap = overlap
        val preparedTarget = target
        if (activeOverlap != null && preparedTarget != null) {
            val incoming = checkNotNull(standby)
            if (!canTransition() || player.playbackState == Player.STATE_IDLE || player.playerError != null ||
                player.repeatMode == Player.REPEAT_MODE_ONE ||
                incoming.currentMediaItemIndex != preparedTarget.incomingIndex
            ) {
                reset()
            } else if (!player.playWhenReady) {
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
        val nextIndex = player.nextMediaItemIndex
        val item = player.currentMediaItem
        if (!canTransition() || !player.playWhenReady || duration <= 0 || duration == C.TIME_UNSET ||
            nextIndex !in 0 until player.mediaItemCount || nextIndex == player.currentMediaItemIndex ||
            player.repeatMode == Player.REPEAT_MODE_ONE || item == null || player.playerError != null
        ) {
            if (target != null) reset()
            return
        }
        val nextItem = player.getMediaItemAt(nextIndex)
        val next = Target(player.currentMediaItemIndex, nextIndex, item, nextItem)
        if (target != next) {
            reset()
            target = next
        }
        if (!player.isPlaying || pausePending()) return
        val remaining = duration - player.currentPosition
        val speed = player.playbackParameters.speed
        val fixedDuration = if (settings.mode == TrackTransitionMode.SMART) 8_000L
            else settings.crossfadeSeconds * 1_000L
        val fixedStart = (duration - (fixedDuration * speed).toLong()).coerceAtLeast(0L)
        if (settings.mode == TrackTransitionMode.SMART && remaining <= 60_000L && !analysisAttempted &&
            player.currentPosition < fixedStart - 5_000L * speed
        ) {
            startAnalysis(next, duration)
        }
        val start = plan?.outgoingStartMs ?: fixedStart
        if (standby == null && player.currentPosition >= start - 5_000L * speed) {
            analysis?.cancel()
            analysisAttempted = true
            standby = createStandby(nextItem).apply {
                volume = 0f
                repeatMode = player.repeatMode
                trackSelectionParameters = player.trackSelectionParameters
                setMediaItems(List(player.mediaItemCount, player::getMediaItemAt), nextIndex, plan?.incomingStartMs ?: 0L)
                setPlaybackSpeed(speed * (plan?.incomingStartRate ?: 1f))
                prepare()
            }
        }
        val incoming = standby ?: return
        if (player.currentPosition < start || !isReady(incoming) || remaining <= 100L) return
        val plannedDuration = plan?.durationMs?.let { (it / speed).toLong() } ?: fixedDuration
        val incomingRemaining = incoming.duration - incoming.currentPosition
        if (incomingRemaining <= 100L) return
        val incomingRate = plan?.incomingStartRate ?: 1f
        overlap = Overlap(
            player, player.currentPosition, incoming.currentPosition,
            minOf(
                plannedDuration,
                (remaining / speed).toLong(),
                (incomingRemaining / (speed * maxOf(incomingRate, 1f))).toLong(),
            ).coerceAtLeast(1L),
            speed, plan?.outgoingEndRate ?: 1f, incomingRate,
        )
        incoming.play()
        if (settings.mode == TrackTransitionMode.SMART && plan != null) {
            publishSmartTransition(++smartTransitionSequence)
        }
    }

    private fun startAnalysis(next: Target, duration: Long) {
        analysisAttempted = true
        val outgoingUri: Uri = next.outgoing.localConfiguration?.uri ?: return
        val incomingUri: Uri = next.incoming.localConfiguration?.uri ?: return
        analysis = scope.launch {
            try {
                val pair = analyzer.analyzePair(next.outgoing.mediaId, outgoingUri, duration, next.incoming.mediaId, incomingUri)
                plan = BeatNetAutoMixAnalyzer.makePlan(pair, duration)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("TrackTransition", "Beat analysis failed", error)
            } catch (error: LinkageError) {
                Log.w("TrackTransition", "BeatNet is unavailable", error)
            } catch (error: OutOfMemoryError) {
                Log.w("TrackTransition", "Beat analysis ran out of memory", error)
            }
        }
    }

    private fun advance(current: Overlap, incoming: ExoPlayer) {
        val outgoing = current.outgoing
        if (incoming.playerError != null || incoming.playbackState == Player.STATE_ENDED ||
            outgoing.playbackParameters.speed != current.outgoingSpeed ||
            incoming.playbackParameters.speed != current.incomingSpeed
        ) {
            reset()
            return
        }
        if (current.promoted) {
            outgoing.playWhenReady = incoming.isPlaying && !outgoing.isAtTrackEnd()
        } else {
            incoming.playWhenReady = outgoing.isPlaying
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
        val smoothed = smoothstep(progress)
        val angle = smoothed * PI / 2
        val outgoingGain = cos(angle).toFloat()
        val incomingGain = sin(angle).toFloat()
        val reachedEnd = progress >= 1f || outgoing.isAtTrackEnd() || outgoing.playerError != null ||
            outgoing.duration - outgoing.currentPosition <= 50L
        if (!current.promoted && !pausePending() &&
            (progress >= 0.5f || reachedEnd) && isReady(incoming) &&
            incoming.currentPosition > current.incomingStart
        ) {
            handoff(current, incoming, incomingGain)
        }
        if (reachedEnd) {
            reset()
            return
        }
        if (current.promoted) {
            outgoing.volume = playbackVolume() * outgoingGain
            setActiveGain(incomingGain)
        } else {
            setActiveGain(outgoingGain)
            incoming.volume = playbackVolume() * incomingGain
        }
        current.outgoingSpeed = current.baseSpeed * (1f + (current.outgoingEndRate - 1f) * smoothed)
        current.incomingSpeed = current.baseSpeed * (current.incomingStartRate + (1f - current.incomingStartRate) * smoothed)
        outgoing.setPlaybackSpeed(current.outgoingSpeed)
        incoming.setPlaybackSpeed(current.incomingSpeed)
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

private fun smoothstep(progress: Float) = progress * progress * (3f - 2f * progress)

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
