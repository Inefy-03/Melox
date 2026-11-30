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
    private val promote: (ExoPlayer, ExoPlayer) -> Unit,
    private val setOutgoingGain: (Float) -> Unit,
    private val playbackVolume: () -> Float,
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

    fun configure(settings: TrackTransitionSettings) {
        if (this.settings == settings) return
        reset()
        this.settings = settings
        monitor?.cancel()
        monitor = if (settings.mode == TrackTransitionMode.DEFAULT) null else scope.launch {
            while (isActive) {
                tick()
                val player = activePlayer()
                val remaining = player?.let { it.duration - it.currentPosition }
                delay(when {
                    overlap != null -> 20L
                    player?.isPlaying != true || remaining == null || remaining > 60_000L -> 1_000L
                    remaining > 35_000L -> 250L
                    else -> 40L
                })
            }
        }
    }

    fun reset() {
        val current = overlap
        overlap = null
        standby?.let(releasePlayer)
        standby = null
        if (current != null) {
            if (current.outgoing.playbackParameters.speed == current.outgoingSpeed) {
                current.outgoing.setPlaybackSpeed(current.baseSpeed)
            }
            setOutgoingGain(1f)
        }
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
        if (activeOverlap != null && preparedTarget != null && player === activeOverlap.outgoing &&
            canTransition() && player.playWhenReady && !pausePending() &&
            player.currentMediaItemIndex == preparedTarget.incomingIndex &&
            player.currentMediaItem == preparedTarget.incoming
        ) {
            finish(activeOverlap, checkNotNull(standby))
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
        if (overlap != null) {
            advance(player, checkNotNull(standby))
            return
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
    }

    private fun startAnalysis(next: Target, duration: Long) {
        analysisAttempted = true
        val outgoingUri: Uri = next.outgoing.localConfiguration?.uri ?: return
        val incomingUri: Uri = next.incoming.localConfiguration?.uri ?: return
        analysis = scope.launch {
            try {
                val pair = analyzer.analyzePair(next.outgoing.mediaId, outgoingUri, duration, next.incoming.mediaId, incomingUri)
                plan = BeatNetAutoMixAnalyzer.makePlan(pair, duration, 8, 4, true, 5f)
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

    private fun advance(outgoing: ExoPlayer, incoming: ExoPlayer) {
        val current = checkNotNull(overlap)
        if (incoming.playerError != null || incoming.playbackState == Player.STATE_ENDED ||
            outgoing.playbackParameters.speed != current.outgoingSpeed
        ) {
            reset()
            return
        }
        incoming.playWhenReady = outgoing.isPlaying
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
        if (!pausePending() && (progress >= 1f || outgoing.duration - outgoing.currentPosition <= 50L)) {
            finish(current, incoming)
            return
        }
        val smoothed = smoothstep(progress)
        val angle = smoothed * PI / 2
        setOutgoingGain(cos(angle).toFloat())
        incoming.volume = playbackVolume() * sin(angle).toFloat()
        current.outgoingSpeed = current.baseSpeed * (1f + (current.outgoingEndRate - 1f) * smoothed)
        outgoing.setPlaybackSpeed(current.outgoingSpeed)
        incoming.setPlaybackSpeed(current.baseSpeed * (current.incomingStartRate + (1f - current.incomingStartRate) * smoothed))
    }

    private fun finish(current: Overlap, incoming: ExoPlayer) {
        if (!isReady(incoming) || incoming.currentMediaItemIndex != target?.incomingIndex ||
            incoming.currentPosition <= current.incomingStart
        ) {
            reset()
            return
        }
        standby = null
        overlap = null
        reset()
        incoming.setPlaybackSpeed(current.baseSpeed)
        promote(current.outgoing, incoming)
    }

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
