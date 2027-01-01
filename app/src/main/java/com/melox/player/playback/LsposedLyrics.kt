package com.melox.player.playback

import android.content.Context
import android.media.session.PlaybackState
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.Player
import com.hchen.superlyricapi.Publisher
import com.hchen.superlyricapi.Publisher.PublishResult
import com.hchen.superlyricapi.SuperLyric
import com.hchen.superlyricapi.model.Line
import com.hchen.superlyricapi.model.Lyric
import com.hchen.superlyricapi.model.Word
import com.melox.player.model.AppSettings
import com.melox.player.model.LyricAlignment
import com.melox.player.model.LyricAuxiliaryText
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

    fun update(
        player: Player?,
        document: LyricsDocument?,
        loading: Boolean,
        settings: AppSettings,
        languageTag: () -> String,
    ) {
        if (!settings.lsposedLyricsEnabled) {
            if (worker.isActive) updates.trySend(Update(false, null, null, loading = false))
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
        val clock = if (song != null && player != null) LyriconClock(player) else null
        worker.start()
        updates.trySend(Update(true, song, clock, loading = loading && track != null && document == null))
    }

    fun release(): Job {
        updates.close()
        worker.cancel()
        return worker
    }

    private suspend fun publishUpdates() = coroutineScope {
        var lyricon: LyriconProvider? = null
        val output = SuperLyricOutput(this, SuperLyric.publisher())
        var previous: Update? = null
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
                if (!update.enabled) closeLyricon()
                output.update(song, update.loading, update.clock?.isPlaying == true)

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
            output.close()
            closeLyricon()
        }
    }

    private data class Update(
        val enabled: Boolean,
        val song: LsposedLyricSong?,
        val clock: LyriconClock?,
        val loading: Boolean,
    )

    private companion object {
        val publisherDispatcher = Dispatchers.IO.limitedParallelism(1)
    }
}

internal data class LyriconClock(
    val isPlaying: Boolean,
    val position: Long,
    val speed: Float,
    val capturedAt: Long,
) {
    constructor(player: Player) : this(
        player.isPlaying,
        player.currentPosition.coerceAtLeast(0L),
        player.playbackParameters.speed,
        SystemClock.elapsedRealtime(),
    )

    fun toPlaybackState(): PlaybackState = PlaybackState.Builder()
        .setState(
            if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
            position,
            if (isPlaying) speed else 0f,
            capturedAt,
        )
        .build()
}

private inline fun safely(operation: String, block: () -> Unit): Boolean {
    try {
        block()
        return true
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        Log.w("LsposedLyrics", "Unable to $operation", exception)
        return false
    }
}

/** Confined to the IPC worker. A stop frame also resets SuperLyricX's MediaSession clock. */
internal class SuperLyricOutput(
    private val scope: CoroutineScope,
    private val publisher: Publisher,
    private val waitForRetry: suspend (Long) -> Unit = { delay(it) },
) {
    private var current: LsposedLyricSong? = null
    private var published = false
    private var playing = false
    private var pending: Job? = null
    private var retryOnResume = false

    fun update(song: LsposedLyricSong?, loading: Boolean, playing: Boolean) {
        val resumed = playing && !this.playing
        this.playing = playing
        if (song == null) {
            pending?.cancel()
            pending = null
            retryOnResume = false
            current = null
            if (!loading) clear()
            return
        }
        if (song == current && !(resumed && retryOnResume)) return
        pending?.cancel()
        current = song
        retryOnResume = false
        pending = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (!safely("publish SuperLyric") { publish(song) }) clear()
        }
    }

    private suspend fun publish(song: LsposedLyricSong) {
        var lyric = song.toSuperLyric()
        var attempt = 0
        while (true) {
            when (publisher.publish(lyric)) {
                PublishResult.OK, PublishResult.UNCONFIRMED -> {
                    published = true
                    retryOnResume = false
                    return
                }
                PublishResult.PAYLOAD_TOO_LARGE -> lyric = lyric.reduced() ?: return clear()
                PublishResult.REJECTED_TRACK_MISMATCH, PublishResult.REJECTED_NOT_REGISTERED,
                PublishResult.SERVICE_UNAVAILABLE, PublishResult.REJECTED_QUOTA -> {
                    retryOnResume = true
                    // Only withdraw the previous document if the replacement keeps failing.
                    if (attempt >= FAST_RETRIES) {
                        clear()
                        if (!playing) return
                    }
                    waitForRetry(RETRY_DELAYS.getOrElse(attempt++) { 60_000L })
                }
                else -> return clear()
            }
        }
    }

    fun close() {
        pending?.cancel()
        clear()
    }

    private fun clear() {
        if (!published) return
        safely("clear SuperLyric") {
            when (publisher.clear()) {
                PublishResult.OK, PublishResult.UNCONFIRMED -> published = false
                else -> Unit
            }
        }
    }

    private fun Lyric.reduced(): Lyric? {
        val keepCaptions = lines.any { !it.words.isNullOrEmpty() }
        if (!keepCaptions && lines.none { it.translation != null || it.phonetic != null }) return null
        return Lyric(id, title, artist, album, duration, lines.map {
            Line(
                it.text, it.start, it.end, null,
                it.translation.takeIf { keepCaptions }, it.phonetic.takeIf { keepCaptions }, it.isDuet,
            )
        })
    }

    private companion object {
        const val FAST_RETRIES = 3
        val RETRY_DELAYS = longArrayOf(300L, 900L, 2_000L, 5_000L, 15_000L)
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
        val backing = backingVocals()
        val lines = lines { index, text, begin, end, words, translation, romanization ->
            val secondary = backing[index].orEmpty()
            val captions = document.lines[index].timedTranslations(translation)
            RichLyricLine(
                begin = begin,
                end = end,
                isAlignedRight = document.lineAlignment(index) == LyricAlignment.END,
                text = text,
                words = words?.map { it.toLyriconWord() },
                secondary = secondary.takeIf { it.isNotEmpty() }?.joinToString("\n") { it.text },
                secondaryWords = secondary.auxiliaryWords(),
                translation = translation,
                translationWords = captions.auxiliaryWords(),
                roma = romanization,
            )
        }
        return Song(id = id, name = title, artist = track.artist, duration = duration, lyrics = lines)
    }

    private fun backingVocals(): Map<Int, List<LyricAuxiliaryText>> {
        val lines = document.lines
        if (lines.none { it.isBackground }) return emptyMap()
        val keyed = lines.indices.filter { lines[it].key != null && lines[it].isPublishable() }
            .associateBy { lines[it].key }
        val result = mutableMapOf<Int, MutableList<LyricAuxiliaryText>>()
        for (voice in lines) {
            if (!voice.isBackground || voice.displayText.isBlank()) continue
            val lead = if (voice.key != null) {
                keyed[voice.key]
            } else {
                val active = document.playbackFrame(voice.startTimeMs).activeLineIndices
                    .filter { lines[it].isPublishable() }
                active.lastOrNull { lines[it].agent == voice.agent } ?: active.singleOrNull()
            } ?: continue
            result.getOrPut(lead) { mutableListOf() }.add(
                LyricAuxiliaryText(voice.displayText, words = if (voice.hasWordTiming) voice.words else emptyList()),
            )
        }
        return result
    }

    // Lyricon rebuilds text from words. Keep all rows as text if a single timeline cannot represent them.
    private fun List<LyricAuxiliaryText>.auxiliaryWords(): List<LyriconWord>? {
        if (isEmpty()) return null
        val result = mutableListOf<LyriconWord>()
        for (row in this) {
            val words = row.words.publishedWords() ?: return null
            if (result.isNotEmpty() && words.first().startTimeMs < result.last().end) return null
            if (words.joinToString("") { it.publishedText() }.trim() != row.text.trim()) return null
            val separator = if (result.isEmpty()) "" else "\n"
            words.forEachIndexed { index, word ->
                result += word.toLyriconWord(if (index == 0) separator else "")
            }
        }
        return result
    }

    private fun LyricWord.toLyriconWord(prefix: String = "") =
        LyriconWord(begin = startTimeMs, end = endTimeMs, text = prefix + publishedText())

    private inline fun <T : Any> lines(
        convert: (Int, String, Long, Long, List<LyricWord>?, String?, String?) -> T,
    ): List<T> = document.lines.mapIndexedNotNull { index, line ->
        if (!line.isPublishable()) return@mapIndexedNotNull null
        val words = if (line.hasWordTiming) line.words.publishedWords() else null
        convert(
            index, line.displayText, line.startTimeMs, line.endTimeMs, words,
            translationLanguage?.let { line.translationFor(it, languageTag) },
            line.romanization.takeIf { showRomanization },
        )
    }

    // External players need positive intervals. Keep instantaneous separators in the text.
    private fun List<LyricWord>.publishedWords(): List<LyricWord>? {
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
        for (word in sortedBy { it.startTimeMs }) {
            if (word.startTimeMs < 0 || word.endTimeMs < word.startTimeMs) return null
            if (word.endTimeMs == word.startTimeMs) {
                separators.append(word.publishedText())
            } else {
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
