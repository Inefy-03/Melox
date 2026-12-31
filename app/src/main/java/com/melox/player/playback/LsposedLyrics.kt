package com.melox.player.playback

import android.content.Context
import android.media.session.PlaybackState
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.Player
import com.hchen.superlyricapi.Publisher
import com.hchen.superlyricapi.SuperLyric
import com.hchen.superlyricapi.model.Line
import com.hchen.superlyricapi.model.Lyric
import com.hchen.superlyricapi.model.Word
import com.melox.player.model.AppSettings
import com.melox.player.model.LyricAlignment
import com.melox.player.model.LyricLine
import com.melox.player.model.LyricWord
import com.melox.player.model.LyricsDocument
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.PlaybackQueueItem
import io.github.proify.lyricon.lyric.model.RichLyricLine
import io.github.proify.lyricon.lyric.model.Song
import io.github.proify.lyricon.provider.LyriconFactory
import io.github.proify.lyricon.provider.LyriconProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.github.proify.lyricon.lyric.model.LyricWord as LyriconWord

/** Publishes from the active playback deck, with ordered IPC off the player thread. */
internal class LsposedLyrics(context: Context) {
    private val appContext = context.applicationContext
    private val updates = Channel<Update>(Channel.CONFLATED)
    private val worker = CoroutineScope(publisherDispatcher).launch(start = CoroutineStart.LAZY) {
        publishUpdates()
    }

    fun update(player: Player?, document: LyricsDocument?, settings: AppSettings, languageTag: () -> String) {
        if (!settings.lsposedLyricsEnabled) {
            if (worker.isActive) updates.trySend(Update(false, null, null, null))
            return
        }
        val track = if (player != null &&
            player.playbackState != Player.STATE_IDLE && player.playbackState != Player.STATE_ENDED
        ) {
            player.currentMediaItem?.toPlaybackQueueItem()
        } else null
        val song = if (track != null && document != null && player != null) {
            lsposedLyricSong(track, document, settings, languageTag(), player.duration)
        } else null
        val clock = if (song != null && player != null) Clock(
            isPlaying = player.isPlaying,
            position = player.currentPosition.coerceAtLeast(0L),
            speed = player.playbackParameters.speed,
            capturedAt = SystemClock.elapsedRealtime(),
        ) else null
        worker.start()
        updates.trySend(Update(true, track, song, clock))
    }

    fun release() {
        updates.close()
        worker.cancel()
    }

    private suspend fun publishUpdates() = coroutineScope {
        var lyricon: LyriconProvider? = null
        var superLyricPublished = false
        var retrySuperLyricOnPlay = false
        var publishJob: Job? = null
        var previous: Update? = null
        fun clearSuperLyric() {
            if (superLyricPublished) safely("clear SuperLyric") { SuperLyric.publisher().clear() }
            superLyricPublished = false
        }
        fun closeLyricon() {
            val provider = lyricon ?: return
            lyricon = null
            try {
                safely("clear Lyricon") {
                    provider.player.setPlaybackState(null)
                    provider.player.setSong(null)
                }
            } finally {
                safely("disconnect Lyricon") { provider.destroy() }
            }
        }
        try {
            for (update in updates) {
                val song = update.song
                val previousSong = previous?.song
                val songChanged = song != previousSong
                val resumed = update.clock?.isPlaying == true && previous?.clock?.isPlaying != true
                if (!update.enabled) closeLyricon()
                val retryOnResume = resumed && retrySuperLyricOnPlay
                if (songChanged || retryOnResume) {
                    publishJob?.cancel()
                    retrySuperLyricOnPlay = false
                }
                val track = update.track
                val previousTrack = previousSong?.track
                val removedCurrentLyrics = song == null && track != null && previousTrack != null &&
                    track.mediaId == previousTrack.mediaId && track.contentUri == previousTrack.contentUri
                // SuperLyric follows track changes through the media session.
                if (!update.enabled || removedCurrentLyrics) clearSuperLyric()

                if (song != null && (songChanged || retryOnResume)) {
                    publishJob = launch {
                        safely("publish SuperLyric") {
                            val lyric = song.toSuperLyric()
                            val publisher = SuperLyric.publisher()
                            var result = publisher.publish(lyric)
                            for (waitMs in SUPER_LYRIC_RETRY_DELAYS) {
                                if (!result.canRetry()) break
                                delay(waitMs)
                                result = publisher.publish(lyric)
                            }
                            retrySuperLyricOnPlay = result.canRetry()
                            when (result) {
                                Publisher.PublishResult.OK, Publisher.PublishResult.UNCONFIRMED -> superLyricPublished = true
                                else -> Log.d(TAG, "SuperLyric publish result: $result")
                            }
                        }
                    }
                }

                if (update.enabled) safely("update Lyricon") {
                    if (lyricon == null && song != null) {
                        val provider = LyriconFactory.createProvider(appContext)
                        lyricon = provider
                        provider.register()
                    }
                    lyricon?.player?.let { player ->
                        if (songChanged) {
                            player.setSong(song?.toLyricon())
                            player.setDisplayTranslation(song?.translationLanguage != null)
                            player.setDisplayRoma(song?.showRomanization == true)
                        }
                        if (songChanged || update.clock != previous?.clock) {
                            // The system service extrapolates from this sample, including at non-1x speed.
                            player.setPlaybackState(update.clock?.toPlaybackState())
                        }
                    }
                }
                previous = update
            }
        } finally {
            publishJob?.cancel()
            clearSuperLyric()
            closeLyricon()
        }
    }

    private fun Publisher.PublishResult.canRetry(): Boolean =
        this == Publisher.PublishResult.REJECTED_TRACK_MISMATCH || this == Publisher.PublishResult.SERVICE_UNAVAILABLE

    private data class Update(
        val enabled: Boolean,
        val track: PlaybackQueueItem?,
        val song: LsposedLyricSong?,
        val clock: Clock?,
    )

    private data class Clock(val isPlaying: Boolean, val position: Long, val speed: Float, val capturedAt: Long) {
        fun toPlaybackState(): PlaybackState = PlaybackState.Builder()
            .setState(
                if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                position,
                if (isPlaying) speed else 0f,
                capturedAt,
            )
            .build()
    }

    private inline fun safely(operation: String, block: () -> Unit) {
        try {
            block()
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.w(TAG, "Unable to $operation", exception)
        }
    }

    private companion object {
        const val TAG = "LsposedLyrics"
        val publisherDispatcher = Dispatchers.IO.limitedParallelism(1)
        val SUPER_LYRIC_RETRY_DELAYS = longArrayOf(300L, 900L, 2_000L)
    }
}

internal fun lsposedLyricSong(
    track: PlaybackQueueItem,
    document: LyricsDocument,
    settings: AppSettings,
    languageTag: String,
    playerDuration: Long,
): LsposedLyricSong? {
    if (!settings.lsposedLyricsEnabled ||
        !document.hasReadablePlaybackLyrics() ||
        document.lines.none(LyricLine::isPublishable)
    ) return null
    return LsposedLyricSong(
        track = track,
        document = document,
        duration = playerDuration.takeIf { it > 0L } ?: track.durationMs.coerceAtLeast(0L),
        translationLanguage = settings.lyricsTranslationLanguage.takeIf { settings.showLyricsTranslation },
        languageTag = languageTag,
        showRomanization = settings.showLyricsRomanization,
    )
}

internal data class LsposedLyricSong(
    val track: PlaybackQueueItem,
    val document: LyricsDocument,
    val duration: Long,
    val translationLanguage: LyricsTranslationLanguage?,
    val languageTag: String,
    val showRomanization: Boolean,
) {
    // External-open items can use the source URI as their media ID. Keep it local.
    private val id get() = track.trackId?.toString() ?: "external:${track.mediaId.hashCode()}"
    private val title get() = track.title.ifBlank { "Melox" }

    fun toSuperLyric(): Lyric {
        val lines = lines { index, text, begin, end, words, translation, romanization ->
            Line(
                text, begin, end, words?.map { Word(it.publishedText(), it.startTimeMs, it.endTimeMs) },
                translation, romanization, isDuet = document.lineAlignment(index) == LyricAlignment.END,
            )
        }
        return Lyric(id, title, track.artist.orEmpty(), track.album.orEmpty(), duration, lines)
    }

    fun toLyricon(): Song {
        val lines = lines { index, text, begin, end, words, translation, romanization ->
            RichLyricLine(
                begin = begin,
                end = end,
                isAlignedRight = document.lineAlignment(index) == LyricAlignment.END,
                text = text,
                words = words?.map { LyriconWord(begin = it.startTimeMs, end = it.endTimeMs, text = it.publishedText()) },
                translation = translation,
                roma = romanization,
            )
        }
        return Song(id = id, name = title, artist = track.artist, duration = duration, lyrics = lines)
    }

    private inline fun <T : Any> lines(
        convert: (Int, String, Long, Long, List<LyricWord>?, String?, String?) -> T,
    ): List<T> = document.lines.mapIndexedNotNull { index, line ->
        if (!line.isPublishable()) return@mapIndexedNotNull null
        val words = if (line.hasWordTiming) line.publishedWords() else null
        convert(
            index, line.displayText, line.startTimeMs, line.endTimeMs, words,
            translationLanguage?.let { line.translationFor(it, languageTag) },
            line.romanization.takeIf { showRomanization },
        )
    }

    // External players need positive intervals. Keep instantaneous separators in the text.
    private fun LyricLine.publishedWords(): List<LyricWord>? {
        val result = mutableListOf<LyricWord>()
        val separators = StringBuilder()
        fun flushSeparators() {
            if (separators.isEmpty() || result.isEmpty()) return
            val previous = result.last()
            result[result.lastIndex] = previous.copy(
                text = previous.publishedText() + separators, hasTrailingSpace = false,
            )
            separators.clear()
        }
        for (word in words.sortedBy { it.startTimeMs }) {
            if (word.endTimeMs == word.startTimeMs) {
                separators.append(word.publishedText())
            } else if (word.endTimeMs > word.startTimeMs) {
                flushSeparators()
                result += if (separators.isEmpty()) word else word.copy(text = separators.toString() + word.text)
                separators.clear()
            }
        }
        flushSeparators()
        return result.ifEmpty { null }
    }

    private fun LyricWord.publishedText(): String = if (hasTrailingSpace) "$text " else text
}

private fun LyricLine.isPublishable(): Boolean =
    !isBackground && startTimeMs >= 0 && endTimeMs > startTimeMs && displayText.isNotBlank()
