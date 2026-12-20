package com.melox.player.data.repository

import com.melox.player.data.library.hasReusableAudioProperties
import com.melox.player.model.MusicTrack
import java.io.IOException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitAll

internal const val MIN_AUDIO_DURATION_MS = 60_000L

internal suspend fun List<MusicTrack>.discoverDocumentTracks(
    skipShortAudio: Boolean,
    read: (MusicTrack) -> MusicTrack,
): List<MusicTrack> = if (skipShortAudio) {
    val measured = readPendingTracks(read)?.asList() ?: this
    measured.filter { it.durationMs >= MIN_AUDIO_DURATION_MS }
} else this

internal val libraryOrder = compareBy<MusicTrack>(MusicTrack::titleSortKey).thenBy(MusicTrack::contentUri)

/** The published preview stays immutable. At most two readers share the caller's IO dispatcher. */
private const val DETAIL_BATCH_SIZE = 64

private suspend fun List<MusicTrack>.readPendingTracks(
    read: (MusicTrack) -> MusicTrack,
    onBatch: suspend (List<MusicTrack>) -> Unit = {},
): Array<MusicTrack>? {
    val first = indexOfFirst { !it.audioPropertiesScanned }
    if (first < 0) return null
    val result = toTypedArray()
    val pending = (first until size).filter { !result[it].audioPropertiesScanned }
    for (wave in pending.chunked(DETAIL_BATCH_SIZE * 2)) {
        val updates = coroutineScope {
            wave.chunked(DETAIL_BATCH_SIZE).map { chunk ->
                async {
                    chunk.map { index ->
                        ensureActive()
                        index to read(result[index])
                    }
                }
            }.awaitAll().flatten()
        }
        for ((index, track) in updates) {
            result[index] = track
        }
        onBatch(result.asList().sortedWith(libraryOrder))
    }
    return result
}

internal suspend fun List<MusicTrack>.enrichSortedTracks(
    read: (MusicTrack) -> MusicTrack,
    onBatch: suspend (List<MusicTrack>) -> Unit = {},
): List<MusicTrack> {
    val result = readPendingTracks(read, onBatch) ?: return this
    for (index in 1 until size) {
        if (libraryOrder.compare(result[index - 1], result[index]) > 0) {
            result.sortWith(libraryOrder)
            break
        }
    }
    return result.asList()
}

/** A missing cursor is a failed scan, not a successful empty source. */
internal fun <T : Any> readScanSource(source: String, read: () -> T?): T =
    read() ?: throw IOException("Unable to read music source: $source")

internal fun MusicTrack.hasReusableDocumentProperties(
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    displayName: String?,
): Boolean = fileName == displayName && dateModifiedEpochSeconds > 0L && fileSizeBytes > 0L &&
    hasReusableAudioProperties(
        id = stableDocumentTrackId(contentUri),
        contentUri = contentUri,
        dateModifiedEpochSeconds = dateModifiedEpochSeconds,
        fileSizeBytes = fileSizeBytes,
    )
