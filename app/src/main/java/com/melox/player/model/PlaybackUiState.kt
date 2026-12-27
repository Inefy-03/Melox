package com.melox.player.model

import androidx.collection.MutableLongObjectMap
import androidx.media3.common.Player

enum class PlaybackMode {
    ORDER,
    REPEAT_ONE,
    RANDOM,
}

enum class QueueInsertion {
    AFTER_CURRENT,
    AFTER_LAST_INSERTION,
    END,
}

/** Metadata required to render and persist one item in the playback queue. */
data class PlaybackQueueItem(
    val mediaId: String,
    val trackId: Long?,
    val contentUri: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val dateModifiedEpochSeconds: Long,
    val fileSizeBytes: Long,
    val sourceOrder: Double = 0.0,
    val playbackMode: PlaybackMode = PlaybackMode.ORDER,
)

internal fun PlaybackQueueItem.withTrackMetadata(track: MusicTrack): PlaybackQueueItem {
    if (trackId != track.id) return this
    val updatedTitle = track.title ?: title
    val updatedDuration = track.durationMs.takeIf { it > 0L } ?: durationMs
    if (title == updatedTitle && artist == track.artist && album == track.album &&
        durationMs == updatedDuration && dateModifiedEpochSeconds == track.dateModifiedEpochSeconds &&
        fileSizeBytes == track.fileSizeBytes
    ) return this
    return copy(
        title = updatedTitle,
        artist = track.artist,
        album = track.album,
        durationMs = updatedDuration,
        dateModifiedEpochSeconds = track.dateModifiedEpochSeconds,
        fileSizeBytes = track.fileSizeBytes,
    )
}

internal fun PlaybackUiState.withoutPosition(): PlaybackUiState =
    if (positionMs == 0L && positionUpdateElapsedRealtimeMs == 0L && bufferedPositionMs == 0L) this
    else copy(positionMs = 0L, positionUpdateElapsedRealtimeMs = 0L, bufferedPositionMs = 0L)

internal fun PlaybackUiState.withTrackMetadata(tracks: List<MusicTrack>): PlaybackUiState {
    if (queue.isEmpty() || tracks.isEmpty()) return this
    // Only pre-index queue IDs when doing so at least halves the requested capacity.
    val filterToQueue = queue.size <= tracks.size / 2
    val tracksById = MutableLongObjectMap<MusicTrack?>(if (filterToQueue) queue.size else tracks.size)
    if (filterToQueue) {
        for (item in queue) item.trackId?.let { tracksById[it] = null }
        if (tracksById.isEmpty()) return this
        for (track in tracks) {
            if (track.id in tracksById) tracksById[track.id] = track
        }
    } else {
        for (track in tracks) tracksById[track.id] = track
    }
    var updatedQueue: MutableList<PlaybackQueueItem>? = null
    queue.forEachIndexed { index, item ->
        val id = item.trackId ?: return@forEachIndexed
        val track = tracksById[id] ?: return@forEachIndexed
        val updated = item.withTrackMetadata(track)
        if (updated !== item) {
            val edits = updatedQueue ?: queue.toMutableList().also { updatedQueue = it }
            edits[index] = updated
        }
    }
    return updatedQueue?.let { copy(queue = it) } ?: this
}

/** Reuse queue metadata when only the active song or transport state changes. */
internal class PlaybackMetadataProjection {
    private var sourceQueue: List<PlaybackQueueItem>? = null
    private var sourceTracks: List<MusicTrack>? = null
    private var projectedQueue = emptyList<PlaybackQueueItem>()

    fun project(playback: PlaybackUiState, tracks: List<MusicTrack>): PlaybackUiState {
        if (sourceQueue !== playback.queue || sourceTracks !== tracks) {
            projectedQueue = playback.withTrackMetadata(tracks).queue
            sourceQueue = playback.queue
            sourceTracks = tracks
        }
        return if (projectedQueue === playback.queue) playback
        else playback.copy(queue = projectedQueue)
    }
}

/** Immutable projection of the service-owned Media3 player. */
data class PlaybackUiState(
    val queue: List<PlaybackQueueItem> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val positionMs: Long = 0L,
    val positionUpdateElapsedRealtimeMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val floatOutputActive: Boolean = false,
    val audioSessionId: Int = 0,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val playbackMode: PlaybackMode = PlaybackMode.ORDER,
    val errorMessage: String? = null,
    val playbackIteration: Long = 0L,
    val positionDiscontinuityRevision: Long = 0L,
    val trackChangeDirection: Int = 1,
    val smartTransitionId: Long = 0L,
    // Only set when the optimistic play/pause intent differs from the transport.
    val positionAdvancingOverride: Boolean? = null,
    // The speed paired with the position sample while the speed control is optimistic.
    val positionSpeedOverride: Float? = null,
    val buffering: Boolean = false,
) {
    val isPlaybackPositionAdvancing: Boolean
        get() = positionAdvancingOverride ?: isPlaying

    val playbackPositionSpeed: Float
        get() = positionSpeedOverride ?: playbackSpeed

    val currentItem: PlaybackQueueItem?
        get() = queue.getOrNull(currentIndex)

    val shuffleEnabled: Boolean
        get() = playbackMode == PlaybackMode.RANDOM

    val repeatMode: Int
        get() = if (playbackMode == PlaybackMode.REPEAT_ONE) {
            Player.REPEAT_MODE_ONE
        } else {
            Player.REPEAT_MODE_ALL
        }
}

/** Versioned data persisted by the playback service. */
data class PlaybackSnapshot(
    val queue: List<PlaybackQueueItem>,
    val currentIndex: Int,
    val positionMs: Long,
    val playbackMode: PlaybackMode,
)
