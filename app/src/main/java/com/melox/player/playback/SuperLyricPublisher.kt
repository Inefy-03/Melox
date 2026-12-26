package com.melox.player.playback

import android.util.Log
import com.hchen.superlyricapi.Publisher
import com.hchen.superlyricapi.SuperLyric
import com.hchen.superlyricapi.model.Line
import com.hchen.superlyricapi.model.Lyric
import com.hchen.superlyricapi.model.Word
import com.melox.player.model.LyricsDocument
import com.melox.player.model.PlaybackQueueItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal object SuperLyricPublisher {
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)

    suspend fun isAvailable(): Boolean = withContext(dispatcher) { SuperLyric.isAvailable() }

    suspend fun clear() = withContext(dispatcher) { SuperLyric.publisher().clear() }

    fun enqueueClear() {
        // Disabling publication or destroying the service must finish cleanup after in-flight Binder writes.
        CoroutineScope(dispatcher).launch { SuperLyric.publisher().clear() }
    }

    /** Returns whether a later transition to playing should retry publication. */
    suspend fun publish(document: LyricsDocument?, track: PlaybackQueueItem, durationMs: Long): Boolean =
        withContext(dispatcher) {
            val publisher = SuperLyric.publisher()
            val lyric = document?.toSuperLyric(track, durationMs)
            if (lyric == null) {
                publisher.clear()
                return@withContext false
            }
            var result = publisher.publish(lyric)
            // During a continuous deck switch, system metadata may lag without another play event.
            for (waitMs in longArrayOf(300, 600, 1_200)) {
                if (result != Publisher.PublishResult.REJECTED_TRACK_MISMATCH) break
                delay(waitMs)
                result = publisher.publish(lyric)
            }
            if (result != Publisher.PublishResult.OK) {
                Log.d("SuperLyricPublisher", "Publish result: $result")
            }
            result == Publisher.PublishResult.SERVICE_UNAVAILABLE ||
                result == Publisher.PublishResult.REJECTED_TRACK_MISMATCH
        }
}

private fun LyricsDocument.toSuperLyric(track: PlaybackQueueItem, durationMs: Long): Lyric? {
    if (track.title.isBlank()) return null
    // The receiver has one current line. Overlapping backing vocals would hide the lead.
    val publishedLines = lines.filterNot { it.isBackground || it.displayText.isBlank() }.map { line ->
        val words = if (line.hasWordTiming) line.words.sortedBy { it.startTimeMs }.map {
            Word(it.text + if (it.hasTrailingSpace) " " else "", it.startTimeMs, it.endTimeMs)
        } else null
        Line(line.displayText, line.startTimeMs, line.endTimeMs, words, line.translation, line.romanization)
    }
    if (publishedLines.isEmpty()) return null
    return Lyric(
        track.mediaId.ifBlank { track.contentUri },
        track.title,
        track.artist.orEmpty(),
        track.album.orEmpty(),
        durationMs,
        publishedLines,
    )
}
