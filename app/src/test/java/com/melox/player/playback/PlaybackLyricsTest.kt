package com.melox.player.playback

import com.hchen.superlyricapi.Publisher
import com.hchen.superlyricapi.model.Lyric
import com.melox.player.data.lyrics.LyricsParser
import com.melox.player.model.AppSettings
import com.melox.player.model.LyricAuxiliaryText
import com.melox.player.model.LyricLine
import com.melox.player.model.LyricWord
import com.melox.player.model.LyricsDocument
import com.melox.player.model.LyricsFormat
import com.melox.player.model.LyricsSource
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.PlaybackQueueItem
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackLyricsTest {
    private val track = PlaybackQueueItem(
        mediaId = "external:content://test/audio/42",
        trackId = null,
        contentUri = "content://test/audio/42",
        title = "Test track",
        artist = "Test artist",
        album = "Test album",
        durationMs = 10_000,
        dateModifiedEpochSeconds = 0,
        fileSizeBytes = 0,
    )
    private val line = LyricLine(
        agent = "main",
        startTimeMs = 2_000,
        endTimeMs = 3_000,
        text = null,
        words = listOf(
            LyricWord(2_000, 2_400, "First", hasTrailingSpace = true),
            LyricWord(2_400, 3_000, "line", hasTrailingSpace = false),
        ),
        translation = null,
        translations = listOf(LyricAuxiliaryText("译文", "zh"), LyricAuxiliaryText("Translation", "en")),
        romanizations = listOf(LyricAuxiliaryText("Pronunciation")),
    )
    private val lyrics = LyricsDocument(listOf(line), LyricsFormat.TTML, LyricsSource.SIDECAR)
    private val enabled = AppSettings(lsposedLyricsEnabled = true)

    private class RecordingPublisher : Publisher {
        val events = mutableListOf<String>()
        val documents = mutableListOf<Lyric>()
        var result = Publisher.PublishResult.OK

        override fun publish(lyric: Lyric): Publisher.PublishResult {
            events += lyric.title
            documents += lyric
            return result
        }

        override fun clear(): Publisher.PublishResult {
            events += "clear"
            return Publisher.PublishResult.OK
        }
    }

    private val first = checkNotNull(lsposedLyricSong(track, lyrics, enabled, "en", 10_000))
    private val next = first.copy(track = track.copy(
        mediaId = "43", contentUri = "content://test/audio/43", title = "Next",
    ))

    @Test
    fun switchingTracksReplacesTheDocumentWithoutStoppingTheSession() = runBlocking {
        val publisher = RecordingPublisher()
        val output = SuperLyricOutput(this, publisher)
        output.update(first, loading = false, playing = true)
        output.update(null, loading = true, playing = true)
        output.update(next, loading = false, playing = true)
        output.update(first, loading = false, playing = true)
        output.update(first, loading = false, playing = false)
        output.update(first, loading = false, playing = true)
        assertEquals(listOf(track.title, "Next", track.title), publisher.events)

        output.update(null, loading = true, playing = true)
        output.update(null, loading = false, playing = true)
        output.update(null, loading = false, playing = false)
        output.close()
        assertEquals(listOf(track.title, "Next", track.title, "clear"), publisher.events)
    }

    @Test
    fun retrySurvivesSlowServiceStartupButNeverReplaysASkippedTrack() = runBlocking {
        val publisher = RecordingPublisher()
        val retries = Channel<Unit>()
        val output = SuperLyricOutput(this, publisher) { retries.receive() }
        publisher.result = Publisher.PublishResult.SERVICE_UNAVAILABLE
        output.update(first, loading = false, playing = true)
        repeat(4) {
            retries.send(Unit)
            yield()
        }
        publisher.result = Publisher.PublishResult.OK
        retries.send(Unit)
        yield()
        assertEquals(List(6) { track.title }, publisher.events)
        publisher.result = Publisher.PublishResult.REJECTED_TRACK_MISMATCH
        output.update(next, loading = false, playing = true)
        output.update(null, loading = true, playing = true)
        publisher.result = Publisher.PublishResult.OK
        output.update(first, loading = false, playing = true)
        yield()
        assertFalse(retries.trySend(Unit).isSuccess)
        output.close()
        assertEquals(listOf("Next", track.title, "clear"), publisher.events.takeLast(3))
    }

    @Test
    fun prolongedRejectionWithdrawsStaleLyricsAndResumeRetriesTheCurrentTrack() = runBlocking {
        val publisher = RecordingPublisher()
        val retries = Channel<Unit>()
        val output = SuperLyricOutput(this, publisher) { retries.receive() }
        output.update(first, loading = false, playing = true)
        publisher.result = Publisher.PublishResult.REJECTED_TRACK_MISMATCH
        output.update(next, loading = false, playing = false)
        repeat(3) {
            retries.send(Unit)
            yield()
        }
        assertEquals("clear", publisher.events.last())
        publisher.result = Publisher.PublishResult.OK
        output.update(next, loading = false, playing = true)
        assertEquals("Next", publisher.events.last())
        output.close()
        assertEquals("clear", publisher.events.last())
    }

    @Test
    fun shutdownCancelsRetriesAndWithdrawsTheLastAcceptedDocument() = runBlocking {
        val publisher = RecordingPublisher()
        val retries = Channel<Unit>()
        val output = SuperLyricOutput(this, publisher) { retries.receive() }
        output.update(first, loading = false, playing = true)
        publisher.result = Publisher.PublishResult.SERVICE_UNAVAILABLE
        output.update(next, loading = false, playing = true)
        output.close()
        yield()
        assertFalse(retries.trySend(Unit).isSuccess)
        assertEquals(listOf(track.title, "Next", "clear"), publisher.events)
    }

    @Test
    fun oversizedDocumentsDropWordTimingThenCaptionsBeforeGivingUp() = runBlocking {
        val publisher = RecordingPublisher()
        publisher.result = Publisher.PublishResult.PAYLOAD_TOO_LARGE
        val output = SuperLyricOutput(this, publisher)
        output.update(first.copy(translationLanguage = LyricsTranslationLanguage.CHINESE), false, true)
        val attempts = publisher.documents.map { it.lines.single() }
        assertEquals(listOf(2, 0, 0), attempts.map { it.words.orEmpty().size })
        assertEquals(listOf("译文", "译文", null), attempts.map { it.translation })
        assertEquals(listOf("First line"), attempts.map { it.text }.distinct())
        output.close()
    }

    @Test
    fun lyriconPreservesBackingVocalsAndSelectedTranslationTimingAcrossDuets() {
        val translated = line.copy(key = "left", translations = listOf(
            LyricAuxiliaryText("译文", "zh", listOf(
                LyricWord(2_000, 2_500, "译", false), LyricWord(2_500, 3_000, "文", false),
            )),
            LyricAuxiliaryText("Translation", "en"),
        ))
        val other = line.copy(key = "right", agent = "other")
        val backing = line.copy(
            key = "left", agent = "other", isBackground = true, startTimeMs = 2_200,
            words = listOf(LyricWord(2_200, 2_800, "Echo", false)),
        )
        val song = first.copy(
            document = lyrics.copy(lines = listOf(translated, other, backing)),
            translationLanguage = LyricsTranslationLanguage.CHINESE,
        )
        val rich = song.toLyricon().lyrics.orEmpty()
        assertEquals(2, rich.size)
        assertEquals("Echo", rich.first().secondary)
        assertEquals(2_200L, rich.first().secondaryWords?.single()?.begin)
        assertNull(rich.last().secondary)
        assertEquals(listOf("译", "文"), rich.first().translationWords?.map { it.text })
        assertNull(song.copy(translationLanguage = null).toLyricon().lyrics?.first()?.translationWords)
        val all = song.copy(translationLanguage = LyricsTranslationLanguage.ALL).toLyricon().lyrics?.first()
        assertEquals("译文\nTranslation", all?.translation)
        assertNull(all?.translationWords)
    }

    @Test
    fun unkeyedTtmlBackingVocalsFollowTheActiveLead() {
        val parsed = checkNotNull(LyricsParser.parse(
            """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
              <body><div>
                <p begin="1s" end="2s">Before</p>
                <p begin="2s" end="5s">Lead<span ttm:role="x-bg"><span begin="3s" end="4s">Echo</span></span></p>
              </div></body>
            </tt>
            """.trimIndent(),
            source = LyricsSource.SIDECAR,
            preferredFormat = LyricsFormat.TTML,
        ))
        val rich = first.copy(document = parsed).toLyricon().lyrics.orEmpty()
        assertEquals(listOf(null, "Echo"), rich.map { it.secondary })
        assertEquals(3_000L, rich.last().secondaryWords?.single()?.begin)
    }

    @Test
    fun externalLyricsRequireOptInAndAPlayableLocalLyric() {
        assertNull(lsposedLyricSong(track, lyrics, AppSettings(), "en", 10_000))
        val instrumental = lyrics.copy(metadata = mapOf("instrumental" to listOf("true")))
        assertNull(lsposedLyricSong(track, instrumental, enabled, "en", 10_000))
        val zeroLength = lyrics.copy(lines = listOf(line.copy(endTimeMs = line.startTimeMs)))
        assertNull(lsposedLyricSong(track, zeroLength, enabled, "en", 10_000))
    }

    @Test
    fun bothPublishersKeepTimingAndSelectedCaptionsWithoutExposingTheSourceUri() {
        val document = lyrics.copy(lines = listOf(line.copy(isBackground = true), line))
        val settings = enabled.copy(
            showLyricsTranslation = true,
            lyricsTranslationLanguage = LyricsTranslationLanguage.CHINESE,
            showLyricsRomanization = true,
        )
        val song = requireNotNull(lsposedLyricSong(track, document, settings, "en", 11_000))
        val superLyric = song.toSuperLyric()
        val lyricon = song.toLyricon()
        assertEquals(lyricon.id, superLyric.id)
        assertFalse(superLyric.id.contains(track.contentUri))
        assertEquals(track.title, superLyric.title)
        assertEquals(track.title, lyricon.name)
        assertEquals(11_000L, superLyric.duration)
        assertEquals(11_000L, lyricon.duration)

        val published = superLyric.lines.single()
        val rich = lyricon.lyrics.orEmpty().single()
        assertEquals("First line", published.text)
        assertEquals(published.text, rich.text)
        assertEquals(2_000L, published.start)
        assertEquals(3_000L, rich.end)
        assertEquals("First ", published.words.orEmpty().first().text)
        assertEquals(2_400L, rich.words.orEmpty().last().begin)
        assertEquals("译文", published.translation)
        assertEquals(published.translation, rich.translation)
        assertEquals("Pronunciation", published.phonetic)
        assertEquals(published.phonetic, rich.roma)
    }

    @Test
    fun externalWordTracksKeepInstantaneousPunctuationWithoutAddingTime() {
        val words = listOf(
            LyricWord(2_000, 2_400, "First", false),
            LyricWord(2_400, 2_400, ",", true),
            LyricWord(2_400, 3_000, "line", false),
            LyricWord(3_000, 3_000, "!", false),
        )
        val document = lyrics.copy(lines = listOf(line.copy(words = words)))
        val song = requireNotNull(lsposedLyricSong(track, document, enabled, "en", 10_000))
        val expected = listOf("First, ", "line!")
        assertEquals(expected, song.toSuperLyric().lines.single().words.orEmpty().map { it.text })
        val rich = song.toLyricon().lyrics.orEmpty().single().words.orEmpty()
        assertEquals(expected, rich.map { it.text })
        assertEquals(2_400L, rich.last().begin)
    }

    @Test
    fun superLyricXReceivesTheSecondVoiceOfADuet() {
        val document = lyrics.copy(lines = listOf(line.copy(agent = "v1"), line.copy(agent = "v2")))
        val song = requireNotNull(lsposedLyricSong(track, document, enabled, "en", 10_000))
        assertEquals(listOf(false, true), song.toSuperLyric().lines.map { it.isDuet })
    }

    @Test
    fun lineLyricsStayLineTimedAndRespectHiddenCaptions() {
        val document = lyrics.copy(lines = listOf(line.copy(text = "Line timed", hasWordTiming = false)))
        val settings = enabled.copy(showLyricsTranslation = false, showLyricsRomanization = false)
        val song = requireNotNull(lsposedLyricSong(track, document, settings, "en", -1))
        val published = song.toSuperLyric()
        val rich = song.toLyricon().lyrics.orEmpty().single()
        assertEquals(track.durationMs, published.duration)
        assertEquals("Line timed", rich.text)
        assertNull(published.lines.single().words)
        assertNull(rich.words)
        assertNull(published.lines.single().translation)
        assertNull(rich.roma)
    }
}
