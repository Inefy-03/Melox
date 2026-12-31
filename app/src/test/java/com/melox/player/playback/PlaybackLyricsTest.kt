package com.melox.player.playback

import com.melox.player.model.AppSettings
import com.melox.player.model.LyricAuxiliaryText
import com.melox.player.model.LyricLine
import com.melox.player.model.LyricWord
import com.melox.player.model.LyricsDocument
import com.melox.player.model.LyricsFormat
import com.melox.player.model.LyricsSource
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.PlaybackQueueItem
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
