package com.melox.player.data.repository

import com.melox.player.data.library.fullMusicFolderPath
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

internal class LocalMusicFolder private constructor(
    val path: String,
    val documentId: String,
    val scope: CustomFolderScope,
) {
    fun isWithin(parent: CustomFolderScope): Boolean =
        scope.volumeName.equals(parent.volumeName, ignoreCase = true) &&
            (path.equals(parent.legacyFolderPrefix, ignoreCase = true) ||
                path.startsWith("${parent.legacyFolderPrefix}/", ignoreCase = true))

    fun merge(library: List<MusicTrack>, scanned: List<MusicTrack>): List<MusicTrack> {
        val scannedUris = scanned.mapTo(HashSet(), MusicTrack::contentUri)
        return (library.filterNot { track ->
            track.contentUri in scannedUris ||
                canonicalSharedStoragePath(fullMusicFolderPath(track)).equals(path, ignoreCase = true)
        } + scanned).sortedWith(libraryOrder)
    }

    companion object {
        fun fromPath(path: String, sdkInt: Int): LocalMusicFolder? {
            val storagePath = canonicalSharedStoragePath(path) ?: return null
            if (!storagePath.startsWith("/storage/")) return null
            val segments = storagePath.removePrefix("/storage/").trimEnd('/').split('/')
            if (segments.any { it.isBlank() || it == "." || it == ".." }) return null
            val primary = segments.take(2) == listOf("emulated", "0")
            val volume = if (primary) "primary" else segments.first()
            if (!primary && volume in setOf("emulated", "self", "primary")) return null
            val relative = segments.drop(if (primary) 2 else 1).joinToString("/")
            val documentId = "$volume:$relative"
            val scope = customFolderScopeForDocumentId(documentId, sdkInt) ?: return null
            return LocalMusicFolder(scope.legacyFolderPrefix, documentId, scope)
        }
    }
}

private fun canonicalSharedStoragePath(path: String?): String? {
    val normalized = path?.trimEnd('/') ?: return null
    val alias = listOf("/sdcard", "/mnt/sdcard", "/storage/self/primary").firstOrNull {
        normalized == it || normalized.startsWith("$it/")
    }
    return if (alias == null) normalized else "/storage/emulated/0" + normalized.removePrefix(alias)
}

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
