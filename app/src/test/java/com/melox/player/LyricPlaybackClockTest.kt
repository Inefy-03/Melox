package com.melox.player

import androidx.compose.ui.unit.dp
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import com.melox.player.model.LyricLine
import com.melox.player.model.LyricReading
import com.melox.player.model.LyricAnimationMode
import com.melox.player.model.LyricInterlude
import com.melox.player.model.LyricAuxiliaryText
import com.melox.player.model.LyricWord
import com.melox.player.model.LyricRuby
import com.melox.player.data.lyrics.LyricsParser
import com.melox.player.model.LyricsDocument
import com.melox.player.model.LyricsFormat
import com.melox.player.model.LyricsSource
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.LyricsUiState
import com.melox.player.model.PlaybackUiState
import com.melox.player.ui.screen.playback.LyricPlaybackClock
import com.melox.player.ui.screen.playback.LyricSeekExitProgress
import com.melox.player.ui.screen.playback.LyricSeekFrame
import com.melox.player.ui.screen.playback.lyricFrameDeadline
import com.melox.player.ui.screen.playback.revealProgress
import com.melox.player.ui.screen.playback.LyricWaitingTarget
import com.melox.player.ui.screen.playback.lyricWaitingEnterAlpha
import com.melox.player.ui.screen.playback.lyricWaitingExitAlpha
import com.melox.player.ui.screen.playback.lyricViewportPlaybackFrame
import com.melox.player.ui.screen.playback.lyricRowDistanceFromFocus
import com.melox.player.ui.screen.playback.lyricBlurRadiusTarget
import com.melox.player.ui.screen.playback.visibility
import com.melox.player.ui.screen.playback.compactLyricsDocument
import com.melox.player.ui.screen.playback.compactPrimaryLines
import com.melox.player.ui.screen.playback.compactLyricCaptions
import com.melox.player.ui.screen.playback.compactArtworkLyricsHeight
import com.melox.player.ui.screen.playback.compactLyricSingleLine
import com.melox.player.ui.screen.playback.lyricPhonetics
import com.melox.player.ui.screen.playback.compactLyricRowCenters
import com.melox.player.ui.screen.playback.compactLyricCenterPosition
import com.melox.player.ui.screen.playback.compactLyricIndexAtPosition
import com.melox.player.ui.screen.playback.compactLyricScrollTarget
import com.melox.player.ui.screen.playback.CompactLyricScroll
import com.melox.player.ui.screen.playback.MiniLyricFrameDemand
import com.melox.player.ui.screen.playback.forMiniLyricClock
import com.melox.player.ui.screen.playback.compactArtworkLayout
import com.melox.player.ui.screen.playback.PLAYER_ARTWORK_VERTICAL_FOOTPRINT_EXPANSION
import com.melox.player.ui.screen.playback.lyricPlaybackPositionMs
import com.melox.player.ui.screen.playback.stabilizedLyricPlaybackPositionMs
import com.melox.player.ui.screen.playback.rememberRetainedLyricDocument
import com.melox.player.ui.screen.playback.lyricPagePresentation
import com.melox.player.ui.screen.playback.rememberLyricContentFrame
import com.melox.player.ui.screen.playback.rememberLyricFrameColor
import com.melox.player.ui.screen.playback.ImmersiveArtworkBackdrops
import com.melox.player.ui.screen.playback.rememberImmersiveArtworkBackdrops
import com.melox.player.ui.screen.playback.LyricContentFrame
import com.melox.player.ui.screen.playback.rememberCompactArtworkLyricsPresence
import com.melox.player.ui.screen.playback.fitPlayerArtworkSize
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LyricPlaybackClockTest {
    private fun compactLyricAuxiliaryText(
        line: LyricLine,
        showTranslation: Boolean,
        showRomanization: Boolean,
        translationLanguage: LyricsTranslationLanguage = LyricsTranslationLanguage.AUTO,
        appLanguageTag: String = "en",
    ): List<String> = compactLyricCaptions(line, showTranslation, showRomanization, translationLanguage, appLanguageTag)
        .flatMap { it.lines }

    @Test
    fun waitingDotsUseOnlyLongVocalGapsAndFollowSeeking() {
        fun timed(start: Long, end: Long) = LyricLine("main", start, end, null,
            listOf(LyricWord(start, end, "Word", false)), null)
        val doc = LyricsDocument(listOf(timed(1000, 3000), timed(8000, 9000), timed(16000, 18000)),
            LyricsFormat.TTML, LyricsSource.SIDECAR)
        assertNull(doc.interludeAt(0))
        val intro = doc.copy(lines = listOf(timed(7000, 9000)))
        assertNull(intro.interludeAt(-1))
        val openingWait = intro.interludeAt(0)!!
        assertEquals(0, openingWait.nextIndex)
        assertEquals(0L, intro.lyricFrameDeadline(0, LyricAnimationMode.NEVER, false, true))
        assertNotNull(intro.interludeAt(6999))
        assertNull(intro.interludeAt(7000))
        assertNull(intro.interludeAt(20000))
        assertNull(doc.copy(lines = listOf(timed(5000, 6000))).interludeAt(2000))
        assertNull(doc.interludeAt(6000))
        assertNull(doc.interludeAt(8999))
        val gap = doc.interludeAt(9000)!!
        assertEquals(2, gap.nextIndex)
        for (elapsed in listOf(0L, 349L, 350L, 400L, 600L, 3675L, 6820L, 7000L)) {
            assertEquals(openingWait.visibility(elapsed), gap.visibility(gap.startMs + elapsed), 0f)
            assertEquals(openingWait.revealProgress(elapsed), gap.revealProgress(gap.startMs + elapsed), 0f)
        }
        assertEquals(0f, gap.visibility(9000))
        assertEquals(0f, gap.visibility(9349))
        assertEquals(0f, gap.visibility(9350))
        assertTrue(gap.visibility(9351) in 0f..<1f && gap.visibility(9351) > 0f)
        assertTrue(gap.visibility(9599) < 1f)
        assertEquals(1f, gap.visibility(9600))
        assertEquals(0f, gap.revealProgress(9600))
        assertEquals(1f, gap.visibility(12500))
        assertEquals(0.5f, gap.revealProgress(12675))
        assertTrue(gap.visibility(15820) in 0f..<1f)
        assertEquals(1f, gap.revealProgress(15820))
        assertEquals(0f, gap.visibility(16000))
        assertNull(doc.interludeAt(16000))
        assertNull(doc.interludeAt(19000))
        assertSame(gap, doc.interludeAt(10000))
        assertEquals(0L, doc.lyricFrameDeadline(14000, LyricAnimationMode.ALWAYS, true, true))
        val overlapping = doc.copy(lines = listOf(timed(1000, 13000), timed(8000, 9000), timed(16000, 18000)))
        assertNull(overlapping.interludeAt(12000))
        assertNull(overlapping.interludeAt(14000))
        val lrc = LyricsParser.parse("[00:01.00]<00:01.00>Lead<00:02.00>\n[00:10.00]Next", LyricsSource.SIDECAR)!!
        assertEquals(2000L, lrc.interludeAt(5000)!!.startMs)
        assertEquals(0, lrc.playbackFrame(5000).anchorIndex)
    }

    @Test
    fun waitingRowTakesFocusAndBlursItsNeighborsUntilTheNextVocalBegins() {
        val document = LyricsParser.parse("""
            <tt><body><div>
              <p begin="1s" end="2s">Previous</p>
              <p begin="9s" end="10s">Next</p>
            </div></body></tt>
        """.trimIndent(), LyricsSource.SIDECAR)!!
        val previous = document.lyricViewportPlaybackFrame(1999, true, null)
        assertEquals(listOf(0), previous.activeLineIndices)
        assertEquals(0, lyricRowDistanceFromFocus(0, previous, null))
        val waiting = requireNotNull(document.interludeAt(2000))
        val gap = document.lyricViewportPlaybackFrame(2000, true, waiting)
        assertEquals(waiting.nextIndex, gap.anchorIndex)
        assertTrue(gap.activeLineIndices.isEmpty())
        assertTrue(gap.anchorLineIndices.isEmpty())
        assertEquals(1, lyricRowDistanceFromFocus(0, gap, waiting.nextIndex))
        assertEquals(1, lyricRowDistanceFromFocus(1, gap, waiting.nextIndex))
        assertEquals(3f, lyricBlurRadiusTarget(true, lyricRowDistanceFromFocus(0, gap, waiting.nextIndex), false))
        assertEquals(0f, lyricBlurRadiusTarget(false, lyricRowDistanceFromFocus(0, gap, waiting.nextIndex), false))
        val next = document.lyricViewportPlaybackFrame(9000, true, null)
        assertEquals(listOf(1), next.activeLineIndices)
        assertEquals(0, lyricRowDistanceFromFocus(1, next, null))
    }

    @Test
    fun waitingDotsOnlyRetainAnOutgoingFrameForDiscontinuousChanges() {
        val playing = LyricWaitingTarget(null, 0, 0L, 0, false)
        val waiting = playing.copy(wait = LyricInterlude(1, 1000, 8000))
        assertFalse(waiting.seeksFrom(playing))
        assertFalse(playing.seeksFrom(waiting))
        assertTrue(playing.copy(tapRevision = 1).seeksFrom(waiting))
        assertTrue(waiting.copy(seekRequestKey = 1).seeksFrom(playing))
        assertTrue(waiting.copy(discontinuityRevision = 1L).seeksFrom(playing))
        assertTrue(waiting.copy(previewing = true).seeksFrom(playing))
        assertTrue(playing.seeksFrom(waiting.copy(previewing = true)))
        assertFalse(waiting.copy(seekRequestKey = 1).seeksFrom(waiting))
        assertFalse(waiting.seeksFrom(waiting.copy(seekRequestKey = 1)))
        assertEquals(1f, lyricWaitingExitAlpha(0f))
        assertTrue(lyricWaitingExitAlpha(125f) in 0f..<1f)
        assertEquals(0f, lyricWaitingExitAlpha(250f))
        assertEquals(0f, lyricWaitingEnterAlpha(0f))
        assertTrue(lyricWaitingEnterAlpha(275f) in 0f..<1f)
        assertEquals(1f, lyricWaitingEnterAlpha(400f))
    }

    @Test
    fun fullLyricsWakeAtVocalBoundariesAndKeepFramesForOverlappingWords() {
        val lines = listOf(
            LyricLine("main", 1000, 3000, "Lead", emptyList(), null),
            LyricLine("back", 2000, 3500, null, listOf(LyricWord(2000, 3500, "Echo", false)), null),
            LyricLine("main", 8000, 9000, "End", emptyList(), null),
        )
        val document = LyricsDocument(lines, LyricsFormat.TTML, LyricsSource.EMBEDDED)
        fun deadline(position: Long, mode: LyricAnimationMode = LyricAnimationMode.CURRENT_LINE) =
            document.lyricFrameDeadline(position, mode, advance = false, hasTimedWords = true)
        assertEquals(1000L, deadline(0))
        assertEquals(2000L, deadline(1000))
        assertEquals(0L, deadline(2000))
        assertEquals(0L, deadline(3499))
        assertEquals(8000L, deadline(3500))
        assertEquals(3000L, deadline(2000, LyricAnimationMode.NEVER))
        assertEquals(0L, deadline(8000, LyricAnimationMode.EXTEND_TO_ALL))
        assertEquals(Long.MAX_VALUE, deadline(9000))
        assertEquals(2000L, deadline(1200))
    }

    @Test
    fun systemThemeChangesKeepTheImmersiveArtworkCache() = runBlocking {
        val dark = mutableStateOf(false)
        var rendered: ImmersiveArtworkBackdrops? = null
        var fallbackDark = false
        withArtworkComposition(content = {
            val backdrops = rememberImmersiveArtworkBackdrops(dark.value)
            val fallback = backdrops.fallback.dark
            SideEffect {
                rendered = backdrops
                fallbackDark = fallback
            }
        }) {
            frame(0)
            val original = requireNotNull(rendered)
            assertFalse(fallbackDark)
            dark.value = true
            frame(16)
            assertSame(original, rendered)
            assertTrue(fallbackDark)
        }
    }

    @Test
    fun immersiveLyricsKeepTheOutgoingColorAndUseTheIncomingColor() = runBlocking {
        val artworkColor = mutableStateOf(Color.White)
        val currentSong = mutableStateOf("outgoing")
        var outgoingColor = Color.Unspecified
        var incomingColor = Color.Unspecified
        withArtworkComposition(content = {
            val outgoing = rememberLyricFrameColor(Color.Gray, artworkColor.value, currentSong.value == "outgoing")
            val incoming = if (currentSong.value == "incoming") {
                rememberLyricFrameColor(Color.Gray, artworkColor.value, currentFrame = true)
            } else Color.Unspecified
            SideEffect {
                outgoingColor = outgoing
                incomingColor = incoming
            }
        }) {
            frame(0)
            currentSong.value = "loading"
            artworkColor.value = Color.Black
            frame(16)
            assertEquals(Color.White, outgoingColor)
            currentSong.value = "incoming"
            frame(32)
            assertEquals(Color.White, outgoingColor)
            assertEquals(Color.Black, incomingColor)
        }
    }

    @Test
    fun lyricEmptyStateHasItsOwnFrameAndRetainsOutgoingContentAcrossLoads() = runBlocking {
        val available = LyricsUiState.Available(
            LyricsDocument(listOf(LyricLine("main", 0, 1_000, "Lyrics", emptyList(), null)),
                LyricsFormat.LRC, LyricsSource.SIDECAR), "song")
        val input = mutableStateOf<LyricsUiState>(LyricsUiState.Loading)
        var rendered: LyricContentFrame? = null
        withArtworkComposition(content = {
            val retained = rememberRetainedLyricDocument(input.value)
            val target = rememberLyricContentFrame(lyricPagePresentation(retained), false)
            SideEffect { rendered = target }
        }) {
            frame(0)
            val initialEmpty = requireNotNull(rendered)
            input.value = LyricsUiState.Unavailable
            frame(16)
            val empty = requireNotNull(rendered)
            assertSame(initialEmpty, empty)
            assertEquals(LyricsUiState.Unavailable, empty.lyrics)
            input.value = available
            frame(32)
            val ready = requireNotNull(rendered)
            input.value = LyricsUiState.Loading
            frame(48)
            assertSame(ready, rendered)
            input.value = LyricsUiState.Unavailable
            frame(64)
            assertEquals(LyricsUiState.Unavailable, requireNotNull(rendered).lyrics)
            assertNotSame(empty, rendered)
            // An outgoing empty frame must not depend on the latest loading state.
            input.value = LyricsUiState.Loading
            frame(80)
            assertEquals(LyricsUiState.Unavailable, requireNotNull(rendered).lyrics)
            assertEquals(LyricsUiState.Unavailable, empty.lyrics)
        }
    }

    @Test
    fun lyricPageTreatsEmptyBlankAndBackgroundOnlyDocumentsAsUnavailable() {
        val line = LyricLine("main", 0, 1_000, "Lyrics", emptyList(), null)
        val available = LyricsUiState.Available(
            LyricsDocument(listOf(line), LyricsFormat.LRC, LyricsSource.SIDECAR), "song")
        assertSame(available, lyricPagePresentation(available))
        assertEquals(LyricsUiState.Unavailable, lyricPagePresentation(null))
        for (lines in listOf(emptyList(), listOf(line.copy(text = " ")),
            listOf(line.copy(isBackground = true)))) {
            assertEquals(LyricsUiState.Unavailable,
                lyricPagePresentation(available.copy(document = available.document.copy(lines = lines))))
        }
    }

    @Test
    fun artworkLyricsKeepTheResolvedLayoutDuringLoadingAndReactToConfirmedResults() = runBlocking {
        val line = LyricLine("main", 0, 1_000, "Lyrics", emptyList(), null)
        val available = LyricsUiState.Available(
            LyricsDocument(listOf(line), LyricsFormat.LRC, LyricsSource.SIDECAR), "song")
        val input = mutableStateOf<LyricsUiState>(LyricsUiState.Loading)
        var present = false
        withArtworkComposition(content = {
            val current = rememberCompactArtworkLyricsPresence(input.value)
            SideEffect { present = current }
        }) {
            frame(0)
            assertTrue(present)
            input.value = available
            frame(16)
            assertTrue(present)
            input.value = LyricsUiState.Loading
            frame(32)
            assertTrue(present)
            input.value = available.copy(mediaId = "next")
            frame(48)
            assertTrue(present)

            input.value = LyricsUiState.Unavailable
            frame(64)
            assertFalse(present)
            input.value = LyricsUiState.Loading
            frame(80)
            assertFalse(present)
            input.value = available.copy(document = available.document.copy(lines = emptyList()))
            frame(96)
            assertFalse(present)
            input.value = available.copy(document = available.document.copy(lines = listOf(
                line.copy(isBackground = true), line.copy(text = " "))))
            frame(112)
            assertFalse(present)
            input.value = LyricsUiState.Loading
            frame(128)
            assertFalse(present)
            input.value = available
            frame(144)
            assertTrue(present)
        }
    }

    @Test
    fun lyricLoadingRetainsTheOldDocumentUntilItsReplacementIsActuallyAvailable() = runBlocking {
        val first = LyricsUiState.Available(
            LyricsDocument(listOf(LyricLine("main", 0, 1_000, "First", emptyList(), null)),
                LyricsFormat.LRC, LyricsSource.SIDECAR), "first")
        val second = first.copy(mediaId = "second")
        val input = mutableStateOf<LyricsUiState>(first)
        var displayed: LyricsUiState.Available? = null
        withArtworkComposition(content = {
            val retained = rememberRetainedLyricDocument(input.value)
            SideEffect { displayed = retained }
        }) {
            frame(0)
            assertEquals(first, displayed)
            input.value = LyricsUiState.Loading
            frame(16)
            frame(500)
            assertEquals(first, displayed)
            input.value = second
            frame(516)
            assertEquals(second, displayed)
            input.value = LyricsUiState.Unavailable
            frame(532)
            assertNull(displayed)
            input.value = LyricsUiState.Loading
            frame(548)
            assertNull(displayed)
        }
    }

    @Test
    fun coalescedLyricLoadsPresentTheLatestConfirmedDocumentWithoutAnEmptyTarget() = runBlocking {
        val first = LyricsUiState.Available(LyricsDocument(emptyList(), LyricsFormat.LRC, LyricsSource.SIDECAR), "first")
        val input = mutableStateOf<LyricsUiState>(first)
        val observed = mutableListOf<String?>()
        withArtworkComposition(content = {
            val retained = rememberRetainedLyricDocument(input.value)
            SideEffect { observed += retained?.mediaId }
        }) {
            frame(0)
            input.value = LyricsUiState.Loading
            frame(16)
            input.value = first.copy(mediaId = "skipped")
            input.value = first.copy(mediaId = "latest")
            frame(32)
            assertEquals("latest", observed.last())
            assertFalse("skipped" in observed)
            assertFalse(null in observed)
        }
    }

    @Test
    fun compactLyricsFollowPrimaryVocalsAndKeepCompletedLinesThroughGaps() {
        val first = LyricLine("lead", 1_000, 2_000, "First", emptyList(), "Translation")
        val second = first.copy(startTimeMs = 5_000, endTimeMs = 6_000, text = "Second")
        val document = LyricsDocument(
            listOf(
                first,
                first.copy(startTimeMs = 1_500, text = "Backing", isBackground = true),
                first.copy(startTimeMs = 3_000, text = " "),
                second,
            ), LyricsFormat.TTML, LyricsSource.EMBEDDED,
        )
        val lines = compactPrimaryLines(document)
        assertEquals(listOf(first, second), lines)
        assertEquals(-1, compactLyricIndexAtPosition(lines, 999))
        assertEquals(0, compactLyricIndexAtPosition(lines, 1_000))
        assertEquals(0, compactLyricIndexAtPosition(lines, 4_999))
        assertEquals(1, compactLyricIndexAtPosition(lines, 5_000))
        assertEquals(1, compactLyricIndexAtPosition(lines, 9_000))
        // Backward seeks and repeat restarts select directly, without replaying intermediate lines.
        assertEquals(0, compactLyricIndexAtPosition(lines, 1_500))
        assertEquals(-1, compactLyricIndexAtPosition(lines, 0))
        assertEquals(-1, compactLyricIndexAtPosition(emptyList(), 10_000))
    }

    @Test
    fun compactLyricsRejectDocumentsFromThePreviousTrack() {
        val document = LyricsDocument(emptyList(), LyricsFormat.LRC, LyricsSource.SIDECAR)
        val state = LyricsUiState.Available(document, "first")
        assertSame(document, compactLyricsDocument(state, "first"))
        assertNull(compactLyricsDocument(state, "second"))
        assertNull(compactLyricsDocument(state, null))
        assertNull(compactLyricsDocument(LyricsUiState.Loading, "first"))
        assertNull(compactLyricsDocument(LyricsUiState.Unavailable, "first"))
    }

    @Test
    fun compactLyricsPackOnlyPresentAuxiliaryTextWithConsistentEntryGaps() {
        val primary = LyricLine("main", 0, 1_000, "Original", emptyList(), null)
        val translated = primary.copy(translation = "Translation")
        val romanized = primary.copy(romanizations = listOf(LyricAuxiliaryText("Romanization")))
        val both = romanized.copy(translation = "Translation")
        val blank = primary.copy(translation = " \n ", romanizations = listOf(LyricAuxiliaryText(" ")))
        val auxiliary = listOf(primary, translated, romanized, both, blank).map {
            compactLyricAuxiliaryText(it, showTranslation = true, showRomanization = true)
        }
        assertEquals(listOf(emptyList<String>(), listOf("Translation"), listOf("Romanization"),
            listOf("Romanization", "Translation"), emptyList<String>()), auxiliary)
        val multilingual = romanized.copy(translations = listOf(
            LyricAuxiliaryText("English", "en"), LyricAuxiliaryText("Chinese", "zh-Hans")))
        assertEquals(listOf("Romanization", "Chinese"), compactLyricAuxiliaryText(multilingual,
            true, true, com.melox.player.model.LyricsTranslationLanguage.AUTO, "zh-CN"))
        assertEquals(listOf("English"), compactLyricAuxiliaryText(multilingual,
            true, false, com.melox.player.model.LyricsTranslationLanguage.ENGLISH, "zh-CN"))
        assertEquals(listOf("Romanization", "English", "Chinese"), compactLyricAuxiliaryText(multilingual,
            true, true, com.melox.player.model.LyricsTranslationLanguage.ALL, "zh-CN"))
        assertEquals(listOf("reading one", "reading two", "Translation", "second line"), compactLyricAuxiliaryText(
            both.copy(translation = "Translation\r\nsecond line", romanizations = listOf(
                LyricAuxiliaryText("reading one"), LyricAuxiliaryText("reading two"))), true, true))
        assertEquals(listOf("Translation"), compactLyricAuxiliaryText(both, true, false))
        assertEquals(listOf("Romanization"), compactLyricAuxiliaryText(both, false, true))
        assertEquals(emptyList<String>(), compactLyricAuxiliaryText(both, false, false))

        val heights = auxiliary.map { 20f + 16f * it.size }
        val centers = compactLyricRowCenters(heights, 6f)
        assertArrayEquals(floatArrayOf(10f, 44f, 86f, 136f, 178f), centers, 0f)
        for (index in 1..heights.lastIndex) {
            val previousBottom = centers[index - 1] + heights[index - 1] / 2f
            val nextTop = centers[index] - heights[index] / 2f
            assertEquals(6f, nextTop - previousBottom, 0f)
        }
    }

    @Test
    fun compactLyricsKeepMappedPronunciationAboveAndUnmappedCaptionsBelow() {
        val document = LyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:i="http://music.apple.com/lyric-ttml-internal">
            <head><metadata><i:transliterations><i:transliteration xml:lang="ja-Latn">
            <i:text for="L10"><span begin="1s" end="2s">mai</span><span begin="2s" end="3s">a</span><span begin="3s" end="4s">ge,</span></i:text>
            </i:transliteration></i:transliterations></metadata></head>
            <body><div><p begin="1s" end="4s" i:key="L10"><span begin="1s" end="2s">舞い</span><span begin="2s" end="3s">上</span><span begin="3s" end="4s">げ、</span></p></div></body></tt>
        """.trimIndent(), LyricsSource.SIDECAR)!!
        val line = document.lines.single().copy(translation = "Translation")
        assertEquals(listOf("mai", "a", "ge,"), lyricPhonetics(compactLyricSingleLine(line)).words)
        assertEquals(listOf("Translation"), compactLyricAuxiliaryText(line, true, true))
        val mixed = line.copy(romanizations = line.romanizations + LyricAuxiliaryText("mai a ge"))
        assertEquals(listOf("mai a ge", "Translation"), compactLyricAuxiliaryText(mixed, true, true))
        assertEquals(listOf("Translation"), compactLyricAuxiliaryText(mixed, true, false))
        val untimed = line.copy(romanizations = line.romanizations.map { it.copy(words = emptyList()) })
        assertFalse(lyricPhonetics(untimed).hasAnnotations)
        assertEquals(listOf("maiage,", "Translation"), compactLyricAuxiliaryText(untimed, true, true))
        val ruby = line.copy(romanizations = emptyList(), words = listOf(
            LyricWord(1_000, 4_000, "今日", false, listOf(LyricRuby("kyou\n", 1_000, 4_000)))))
        val flattened = compactLyricSingleLine(ruby)
        assertEquals(listOf("kyou "), lyricPhonetics(flattened).words)
        assertEquals(listOf("Translation"), compactLyricAuxiliaryText(flattened, true, true))
        assertEquals(ruby.words.single().ruby.single().startTimeMs, flattened.words.single().ruby.single().startTimeMs)
    }

    @Test
    fun compactOriginalHardBreaksUseOneDisplayRowWithoutChangingWordTimes() {
        for (separator in listOf("\r\n", "\r", "\n")) {
            val words = listOf(LyricWord(1_000, 2_000, "Original${separator}second", false))
            val line = LyricLine("main", 1_000, 2_000, null, words, null)
            val single = compactLyricSingleLine(line)
            assertEquals("Original second", single.displayText)
            assertEquals(listOf(1_000L to 2_000L), single.words.map { it.startTimeMs to it.endTimeMs })
            assertEquals(words, line.words)
            assertEquals("Original second", compactLyricSingleLine(line.copy(text = line.displayText, words = emptyList())).displayText)
        }
    }

    @Test
    fun compactReadingsKeepTheirOriginalTextRangeAfterFlatteningNewlines() {
        val line = LyricLine("main", 1_000, 2_000, "君\r\n二人", emptyList(), null,
            readings = listOf(LyricReading(3, 5, "futari")))
        val flattened = compactLyricSingleLine(line)
        val reading = flattened.readings.single()
        assertEquals("二人", flattened.displayText.substring(reading.start, reading.end))
        assertFalse(flattened.displayText.contains('\n'))
    }

    @Test
    fun compactVisibleWindowPreservesVariableHeightCentersDuringFractionalScrolls() {
        val heights = listOf(20f, 52f, 36f, 68f, 20f, 44f, 84f, 36f, 20f)
        val global = compactLyricRowCenters(heights, 6f)
        for (focus in heights.indices) {
            val visible = (focus - 2).coerceAtLeast(0)..(focus + 2).coerceAtMost(heights.lastIndex)
            val local = compactLyricRowCenters(heights.slice(visible), 6f)
            for (delta in listOf(-1.5f, -0.5f, 0f, 0.5f, 1.5f)) {
                val position = (focus + delta).coerceIn(0f, heights.lastIndex.toFloat())
                for (row in visible) {
                    assertEquals(global[row] - compactLyricCenterPosition(global, 0, focus, position, false),
                        local[row - visible.first] - compactLyricCenterPosition(local, visible.first, focus,
                            position, false), 0.001f)
                }
                assertEquals(local[focus - visible.first],
                    compactLyricCenterPosition(local, visible.first, focus, position, true), 0f)
            }
        }
    }

    @Test
    fun compactLongLinesFollowTheCursorAndStopAtTextEdges() {
        assertEquals(0f, compactLyricScrollTarget(100f, 400f, 0f, false), 0f)
        assertEquals(-150f, compactLyricScrollTarget(100f, 400f, 200f, false), 0f)
        assertEquals(-300f, compactLyricScrollTarget(100f, 400f, 400f, false), 0f)
        assertEquals(20f, compactLyricScrollTarget(100f, 60f, 60f, true), 0f)
        assertEquals(0f, compactLyricScrollTarget(100f, 60f, 60f, false), 0f)
        // The scrolling end stops before the artwork viewport's horizontal fade.
        assertEquals(-306f, compactLyricScrollTarget(100f, 400f, 400f, false, 6f), 0f)
        assertEquals(-306f, compactLyricScrollTarget(100f, 400f, 400f, true, 6f), 0f)
        assertEquals(0f, compactLyricScrollTarget(100f, 400f, 0f, false, 6f), 0f)
        assertEquals(-150f, compactLyricScrollTarget(100f, 400f, 200f, false, 6f), 0f)
        assertEquals(20f, compactLyricScrollTarget(100f, 60f, 60f, true, 6f), 0f)
        assertEquals(0f, compactLyricScrollTarget(100f, 60f, 60f, false, 6f), 0f)
        val scroll = CompactLyricScroll()
        assertEquals(0f, scroll.update(0f, 1_000, 100f, 400f), 0f)
        val next = scroll.update(-100f, 1_250, 100f, 400f)
        assertEquals(-63.212f, next, 0.001f)
        repeat(3) { assertEquals(next, scroll.update(-100f, 1_250, 100f, 400f), 0f) }
        // A backward seek and a resize reanchor without scrolling across obsolete text.
        assertEquals(-200f, scroll.update(-200f, 500, 100f, 400f), 0f)
        assertEquals(-20f, scroll.update(-20f, 516, 200f, 400f), 0f)
        assertEquals(-40f, scroll.update(-40f, 532, 200f, 400f, smooth = false), 0f)
    }

    @Test
    fun pausedMiniLyricsIgnorePollingTimestampsButKeepSeeksAndTheResumeAnchor() {
        val paused = PlaybackUiState(positionMs = 230L, positionUpdateElapsedRealtimeMs = 10L)
        val nextPoll = paused.copy(positionUpdateElapsedRealtimeMs = 1_510L)
        assertEquals(paused.forMiniLyricClock(), nextPoll.forMiniLyricClock())
        val seek = nextPoll.copy(positionMs = 40L, positionDiscontinuityRevision = 1L)
        assertEquals(seek.copy(positionUpdateElapsedRealtimeMs = 0L), seek.forMiniLyricClock())
        val resumed = seek.copy(isPlaying = true, positionUpdateElapsedRealtimeMs = 1_800L)
        assertSame(resumed, resumed.forMiniLyricClock())
        val fadingOut = resumed.copy(isPlaying = false, positionAdvancingOverride = true)
        assertSame(fadingOut, fadingOut.forMiniLyricClock())
        val waitingToPlay = resumed.copy(positionAdvancingOverride = false)
        assertEquals(0L, waitingToPlay.forMiniLyricClock().positionUpdateElapsedRealtimeMs)
    }

    @Test
    fun miniLyricsSleepUntilEitherTheNextLineOrAVisibleRowNeedsFrames() {
        val lines = listOf(1_000L, 5_000L).map {
            LyricLine("main", it, it + 1_000L, "Lyrics", emptyList(), null)
        }
        val demand = MiniLyricFrameDemand(lines)
        val outgoing = Any()
        val incoming = Any()

        assertEquals(1_000L, demand.nextDeadline { 900L })
        demand.update(outgoing, 1_100L)
        assertEquals(1_100L, demand.nextDeadline { 1_000L })
        assertEquals(0L, demand.nextDeadline { 1_100L })
        demand.update(outgoing, 0L)
        demand.update(incoming, 5_100L)
        assertEquals(0L, demand.nextDeadline { error("An active row does not need a wake-up time") })
        demand.remove(outgoing)
        assertEquals(5_000L, demand.nextDeadline { 4_900L })
        assertEquals(5_100L, demand.nextDeadline { 5_000L })
        demand.update(incoming, Long.MAX_VALUE)
        assertEquals(Long.MAX_VALUE, demand.nextDeadline { 6_000L })
    }

    @Test
    fun miniLyricScrollSleepsAfterSubpixelSettling() {
        for ((target, frameTime) in listOf(-300f to 16L, -1200f to 8L, -2200f to 16L)) {
            val scroll = CompactLyricScroll()
            val textWidth = 100f - target
            scroll.update(0f, 0L, 100f, textWidth, settleAtSubpixel = true)
            assertFalse(scroll.isSettling)
            val firstFrame = scroll.update(target, frameTime, 100f, textWidth, settleAtSubpixel = true)
            assertTrue(scroll.isSettling)
            // A second draw in the same playback sample must preserve the visible position.
            assertEquals(firstFrame, scroll.update(target, frameTime, 100f, textWidth, settleAtSubpixel = true), 0f)
            val position = (2..512).fold(firstFrame) { _, frame ->
                scroll.update(target, frame * frameTime, 100f, textWidth, settleAtSubpixel = true)
            }
            assertEquals(target, position, 0f)
            assertFalse(scroll.isSettling)
        }
    }

    @Test
    fun portraitLyricsReserveSpaceBelowTheCoverBasedOnSizeAndTranslation() {
        val geometry = compactArtworkLayout(600.dp, 330.dp)
        assertEquals(64.dp, geometry.lyricsHeight)
        assertEquals(330.dp + PLAYER_ARTWORK_VERTICAL_FOOTPRINT_EXPANSION, geometry.artworkHeight)
        assertEquals(265.dp, geometry.artworkTop + geometry.artworkHeight / 2f)
        assertEquals(6.dp, geometry.lyricsTop - (geometry.artworkTop + geometry.artworkHeight + geometry.artworkTop))
        assertEquals(600.dp, geometry.lyricsTop + geometry.lyricsHeight)

        val smallText = compactArtworkLayout(600.dp, 330.dp,
            captionHeight = compactArtworkLyricsHeight(12, false).value.dp)
        val largeText = compactArtworkLayout(600.dp, 330.dp,
            captionHeight = compactArtworkLyricsHeight(24, false).value.dp)
        val translated = compactArtworkLayout(600.dp, 330.dp,
            captionHeight = compactArtworkLyricsHeight(24, true).value.dp)
        assertEquals(48.dp, smallText.lyricsHeight)
        assertEquals(96.dp, largeText.lyricsHeight)
        assertEquals(72f, compactArtworkLyricsHeight(12, true).value, 0f)
        assertEquals(160.dp, translated.lyricsHeight)
        assertTrue(translated.artworkTop < largeText.artworkTop)
        assertTrue(largeText.artworkTop < smallText.artworkTop)
    }

    @Test
    fun portraitLyricReservationFitsShortAndEmptyCoverSlots() {
        val small = compactArtworkLayout(300.dp, 330.dp,
            captionHeight = compactArtworkLyricsHeight(24, true).value.dp)
        assertEquals(214.dp, small.artworkHeight)
        assertEquals(220.dp, small.lyricsTop)
        assertEquals(80.dp, small.lyricsHeight)
        assertEquals(300.dp, small.lyricsTop + small.lyricsHeight)
        assertEquals(32.dp, compactArtworkLayout(416.dp, 330.dp).lyricsHeight)
        assertEquals(64.dp, compactArtworkLayout(417.dp, 330.dp).lyricsHeight)

        val withoutLyrics = compactArtworkLayout(300.dp, 330.dp, reserveLyrics = false)
        assertEquals(150.dp, withoutLyrics.artworkTop + withoutLyrics.artworkHeight / 2f)
        assertEquals(0.dp, withoutLyrics.lyricsHeight)
        assertEquals(fitPlayerArtworkSize(330.dp, 300.dp),
            withoutLyrics.artworkHeight - PLAYER_ARTWORK_VERTICAL_FOOTPRINT_EXPANSION)
        assertEquals(0.dp, compactArtworkLayout(46.dp, 330.dp).lyricsHeight)
        assertEquals(0.dp, compactArtworkLayout(0.dp, 330.dp).artworkHeight)
    }

    @Test
    fun hiddenPlaybackSamplesKeepTheClockReadyWithoutFrames() {
        val clock = LyricPlaybackClock(1_000, 0)
        val sample = lyricPlaybackPositionMs(60_000, 10_000, 10_500, true, 2f)
        clock.updateFromPlayback(0, sample, active = false)
        assertEquals(61_000.0, clock.positionMs.doubleValue, 0.0)

        clock.updateFromPlayback(0, sample, active = true)
        // A slightly older active sample must not replace the smooth clock after activation.
        clock.updateFromPlayback(0, 60_900, active = true)
        assertEquals(61_000.0, clock.positionMs.doubleValue, 0.0)
    }

    @Test
    fun activeSystemSeekResetsOnceAndOrdinaryBackwardSamplesStayFiltered() {
        val clock = LyricPlaybackClock(180_000, 0)
        clock.updateFromPlayback(0, 180_000, active = true)
        assertTrue(clock.updateFromPlayback(0, 30_000, active = true, positionDiscontinuityRevision = 1))
        assertEquals(30_000.0, clock.positionMs.doubleValue, 0.0)
        assertFalse(clock.updateFromPlayback(0, 29_990, active = true, positionDiscontinuityRevision = 1))
        assertEquals(30_000.0, clock.positionMs.doubleValue, 0.0)
    }

    @Test
    fun visiblePauseHoldsTheLastRenderedPositionAndStillAcceptsAnExplicitSeek() {
        val clock = LyricPlaybackClock(136_000, 0)
        clock.updateFromPlayback(0, 136_000, active = true)
        clock.positionMs.doubleValue = 136_440.0

        assertFalse(clock.updateFromPlayback(0, 136_180, active = true, isPlaying = false))
        assertEquals(136_440.0, clock.positionMs.doubleValue, 0.0)
        clock.updateFromPlayback(0, 136_470, active = true, isPlaying = false)
        assertEquals(136_440.0, clock.positionMs.doubleValue, 0.0)
        assertFalse(clock.updateFromPlayback(0, 136_400, active = true))
        assertEquals(136_440.0, clock.positionMs.doubleValue, 0.0)

        clock.updateFromPlayback(0, 136_500, active = true, isPlaying = false)
        assertEquals(136_500.0, clock.positionMs.doubleValue, 0.0)
        assertTrue(clock.updateFromPlayback(0, 136_000, active = true,
            positionDiscontinuityRevision = 1, isPlaying = false))
        assertEquals(136_000.0, clock.positionMs.doubleValue, 0.0)
    }

    @Test
    fun reopeningReanchorsEvenWithoutASeekEventOrRunningFrames() {
        val clock = LyricPlaybackClock(180_000, 0)
        clock.updateFromPlayback(0, 180_000, active = true)
        clock.updateFromPlayback(0, 180_000, active = false)
        assertTrue(clock.updateFromPlayback(0, 30_000, active = true))
        assertEquals(30_000.0, clock.positionMs.doubleValue, 0.0)
    }

    @Test
    fun hiddenSystemSeeksInBothDirectionsReplaceTheOldPosition() {
        val clock = LyricPlaybackClock(1_000, 0)
        for (target in listOf(180_000L, 30_000L)) {
            clock.updateFromPlayback(0, target, active = false)
            assertEquals(target.toDouble(), clock.positionMs.doubleValue, 0.0)
            clock.updateFromPlayback(0, target, active = true)
            val firstFrame = stabilizedLyricPlaybackPositionMs(
                clock.positionMs.doubleValue, target, 0L, 1f,
            )
            assertEquals(target.toDouble(), firstFrame, 0.0)
        }
    }

    @Test
    fun pausedHiddenSeekUsesTheControllerPositionWithoutExtrapolation() {
        val clock = LyricPlaybackClock(180_000, 0)
        val sample = lyricPlaybackPositionMs(30_000, 10_000, 30_000, false, 1f)
        clock.updateFromPlayback(0, sample, active = false)
        clock.updateFromPlayback(0, sample, active = true)
        assertEquals(30_000.0, clock.positionMs.doubleValue, 0.0)
    }

    @Test
    fun consecutiveRepeatsResetTheSameDocumentAndItsProgress() {
        val lyrics = LyricsDocument(
            listOf(
                LyricLine("", 0, 5_000, "First", emptyList(), null),
                LyricLine("", 5_000, 10_000, "Last", emptyList(), null),
            ), LyricsFormat.LRC, LyricsSource.EMBEDDED,
        )
        val clock = LyricPlaybackClock(9_900, 0)
        for (iteration in 1L..3L) {
            clock.positionMs.doubleValue = 9_900.0
            assertEquals(1, lyrics.focusLineIndex(clock.positionMs.doubleValue.toLong()))
            assertTrue(clock.resetForIteration(iteration, 20))
            assertEquals(0, lyrics.currentLineIndex(clock.positionMs.doubleValue.toLong()))
            assertTrue(lyrics.lines.first().revealProgress(20, true) < 0.01f)
            assertEquals(20.0, clock.positionMs.doubleValue, 0.0)
        }
    }

    @Test
    fun conflatedRoundTripToTheSameTrackStartsANewClockInterval() {
        val clock = LyricPlaybackClock(90_000, 10)
        // Two media transitions occurred before the UI collected the latest snapshot.
        assertTrue(clock.resetForIteration(12, 0))
        assertEquals(0.0, clock.positionMs.doubleValue, 0.0)
        assertFalse(clock.resetForIteration(12, 0))
        clock.positionMs.doubleValue = stabilizedLyricPlaybackPositionMs(
            clock.positionMs.doubleValue, 17, 16_666_667, 1f,
        )
        assertEquals(17.0, clock.positionMs.doubleValue, 0.0)
    }

    @Test
    fun ordinaryBackwardSamplesNeverResetTheClock() {
        val clock = LyricPlaybackClock(9_900, 2)
        assertFalse(clock.resetForIteration(2, 20))
        clock.positionMs.doubleValue = stabilizedLyricPlaybackPositionMs(
            clock.positionMs.doubleValue, 20, 16_666_667, 1f,
        )
        assertTrue(clock.positionMs.doubleValue > 9_900)
    }

    @Test
    fun suspendedFramesDropUnobservedTimeWithoutRollingBackTheVisibleClock() {
        assertEquals(12_000.0, stabilizedLyricPlaybackPositionMs(
            10_000.0, 12_000, 30_000_000_000L, 1f,
        ), 0.0)
        assertEquals(10_000.0, stabilizedLyricPlaybackPositionMs(
            10_000.0, 2_000, 30_000_000_000L, 1f,
        ), 0.0)
        assertEquals(32_000.0, stabilizedLyricPlaybackPositionMs(
            10_000.0, 32_000, 30_000_000_000L, 1f,
        ), 0.0)
    }

    @Test
    fun lyricPositionUsesTheSpeedThatBelongsToTheTransportSample() {
        val sample = PlaybackUiState(positionMs = 10_000, positionUpdateElapsedRealtimeMs = 1_000,
            isPlaying = true, playbackSpeed = 2f, positionSpeedOverride = 1f)
        fun position(state: PlaybackUiState, now: Long): Long = lyricPlaybackPositionMs(
            state.positionMs, state.positionUpdateElapsedRealtimeMs, now,
            state.isPlaybackPositionAdvancing, state.playbackPositionSpeed,
        )
        assertEquals(10_400L, position(sample, 1_400))
        val confirmed = sample.copy(positionMs = 10_400, positionUpdateElapsedRealtimeMs = 1_400,
            positionSpeedOverride = null)
        assertEquals(10_400L, position(confirmed, 1_400))
        assertEquals(10_600L, position(confirmed, 1_500))
    }

    @Test
    fun everySeekPathKeepsBothOutgoingVoicesAtTheirLastDrawnPosition() {
        val playing = LyricSeekFrame(0, 1, 0, false)
        val seekFrames = listOf(
            playing.copy(requestKey = 1, tapRevision = 1),
            playing.copy(requestKey = 1),
            playing.copy(discontinuityRevision = 2),
            playing.copy(previewing = true),
        )
        for (target in seekFrames) {
            val exit = LyricSeekExitProgress()
            exit.commit(playing, listOf(4, 5))
            exit.recordDraw(4, 136_440)
            exit.recordDraw(5, 136_440)
            assertEquals(emptyMap<Int, Long>(), exit.positionsFor(playing, listOf(6), emptyMap()))
            val fading = exit.positionsFor(target, listOf(6), emptyMap())
            assertEquals(mapOf(4 to 136_440L, 5 to 136_440L), fading)
            exit.commit(target, listOf(6))
            assertEquals(mapOf(5 to 136_440L), exit.positionsFor(playing, listOf(4), fading))
        }
    }

    @Test
    fun lateRepeatSampleResetsToItsRealPositionAndIsConsumedOnlyOnce() {
        val clock = LyricPlaybackClock(240_000, 0)
        assertTrue(clock.resetForIteration(1, 650))
        clock.positionMs.doubleValue = stabilizedLyricPlaybackPositionMs(
            clock.positionMs.doubleValue, 650, 16_666_667, 1f,
        )
        val advanced = clock.positionMs.doubleValue
        assertFalse(clock.resetForIteration(1, 650))
        assertEquals(advanced, clock.positionMs.doubleValue, 0.0)
        assertTrue(advanced > 650 && advanced < 700)
    }
}
