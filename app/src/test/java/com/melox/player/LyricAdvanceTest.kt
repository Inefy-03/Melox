package com.melox.player

import com.melox.player.data.lyrics.LyricsParser
import com.melox.player.model.*
import org.junit.Assert.*
import org.junit.Test

class LyricAdvanceTest {
    private fun line(start: Long, end: Long, lastStart: Long = start, lastEnd: Long = end,
        agent: String = "main", background: Boolean = false) =
        LyricLine(agent, start, end, null,
            listOf(LyricWord(lastStart, lastEnd, "word", false)), null, isBackground = background)

    private fun doc(vararg lines: LyricLine, format: LyricsFormat = LyricsFormat.TTML) =
        LyricsDocument(lines.toList(), format, LyricsSource.SIDECAR)

    private fun assertHandoff(document: LyricsDocument, at: Long) {
        assertEquals(0, document.playbackFrame(at - 1, advance = true).anchorIndex)
        assertEquals(1, document.playbackFrame(at, advance = true).anchorIndex)
        assertEquals(listOf(1), document.playbackFrame(at, advance = true).anchorLineIndices)
        assertTrue(1 in document.playbackFrame(at, advance = true).activeLineIndices)
    }

    @Test fun longGapPreviewsTwoSecondsBeforeSingingWithoutChangingWordsOrSeekTime() {
        val next = line(10_000, 12_000)
        val document = doc(line(1_000, 4_000), next)
        assertHandoff(document, 8_000)
        assertEquals(10_000L, document.lines[1].startTimeMs)
        assertEquals(0f, next.revealProgress(9_000, true), 0f)
        assertEquals(0.5f, next.revealProgress(11_000, true), 0f)
        assertEquals(0, document.playbackFrame(9_000).anchorIndex)
        assertEquals(0, document.playbackFrame(9_000, advance = false).anchorIndex)
        assertEquals(1, document.playbackFrame(11_000, advance = true).anchorIndex)
        assertEquals(0, document.playbackFrame(7_999, advance = true).anchorIndex)
    }

    @Test fun middleGapUsesPreviousLastWordEndIncludingBoundaryValues() {
        for (start in listOf(4_120L, 5_264L, 6_000L)) {
            assertHandoff(doc(line(1_000, 4_100, lastEnd = 4_000), line(start, 9_000)), 4_000)
        }
    }

    @Test fun tightGapRespectsSixHundredMillisecondsAndLastWordStartPlusFifty() {
        assertHandoff(doc(line(1_000, 5_000, 3_000, 5_000), line(5_100, 7_000)), 4_500)
        assertHandoff(doc(line(1_000, 5_000, 4_900, 5_000), line(5_100, 7_000)), 4_950)
    }

    @Test fun advanceKeepsPreviousWordRunningDuringEarlyHandoff() {
        val first = line(1_000, 5_000, 3_000, 5_000)
        val document = doc(first, line(5_100, 7_000))
        assertEquals(listOf(0, 1), document.playbackFrame(4_500, advance = true).activeLineIndices)
        assertEquals(0.75f, first.revealProgress(4_500, true), 0f)
        assertEquals(listOf(1), document.playbackFrame(5_000, advance = true).activeLineIndices)
    }

    @Test fun untimedLyricsAndFirstLineDoNotAdvance() {
        val document = doc(line(1_000, 3_000).copy(words = emptyList()),
            line(8_000, 9_000).copy(words = emptyList()), format = LyricsFormat.LRC)
        for (time in listOf(0L, 999, 1_000, 3_000, 6_000, 8_000, 9_000)) {
            assertEquals(document.playbackFrame(time), document.playbackFrame(time, advance = true))
        }
        assertTrue(doc(line(1_000, 3_000)).playbackFrame(999, advance = true).activeLineIndices.isEmpty())
    }

    @Test fun plainAndUntimedRubyLinesDoNotAdvanceEitherAdjacentBoundary() {
        val document = requireNotNull(LyricsParser.parse(
            """
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:tts="http://www.w3.org/ns/ttml#styling">
                <body><div>
                    <p begin="1s" end="3s"><span begin="1s" end="3s">First</span></p>
                    <p begin="8s" end="9s"><span tts:ruby="container"><span tts:ruby="base">空</span><span tts:ruby="text">そら</span></span></p>
                    <p begin="13s" end="15s"><span begin="13s" end="15s">Second</span></p>
                    <p begin="20s" end="21s">Plain</p>
                    <p begin="25s" end="26s"><span begin="25s" end="26s">Third</span></p>
                    <p begin="30s" end="31s"><span begin="30s" end="31s">Fourth</span></p>
                </div></body>
            </tt>
            """.trimIndent(),
            LyricsSource.SIDECAR,
        ))
        val rubyLine = document.lines[1]
        val plainLine = document.lines[3]
        assertTrue(rubyLine.words.isNotEmpty())
        assertFalse(rubyLine.hasWordTiming)
        assertTrue(LyricAnimationMode.ALWAYS.usesWordAnimation(plainLine.hasWordTiming, true))
        assertTrue(plainLine.animationWords().isNotEmpty())
        assertEquals(
            listOf(1_000L, 8_000L, 13_000L, 20_000L, 25_000L, 28_000L),
            document.lines.indices.map { document.displayStartTimeMs(it, advance = true) },
        )
    }

    @Test fun enhancedLrcKeepsOrdinaryFocusBeyondTheAdvancedHandoff() {
        val document = requireNotNull(LyricsParser.parse(
            """
            [00:01.000]<00:01.000>First
            [00:05.000]<00:05.000>Second
            [00:10.000]Plain
            [00:11.000]
            [00:15.000]<00:15.000>Third
            """.trimIndent(),
            LyricsSource.SIDECAR,
        ))
        assertEquals(4_400L, document.displayStartTimeMs(1, advance = true))
        assertEquals(1, document.playbackFrame(4_500, advance = true).anchorIndex)
        assertEquals(0, document.playbackFrame(4_500).anchorIndex)
        assertEquals(10_000L, document.displayStartTimeMs(2, advance = true))
        assertEquals(15_000L, document.displayStartTimeMs(3, advance = true))
        assertEquals(document.playbackFrame(12_000), document.playbackFrame(12_000, advance = true))
    }

    @Test fun backgroundDoesNotBecomeThePrecedingPrimaryLine() {
        val document = doc(line(1_000, 4_000), line(5_000, 9_000, background = true), line(10_000, 12_000))
        val frame = document.playbackFrame(8_000, advance = true)
        assertEquals(2, frame.anchorIndex)
        assertEquals(listOf(2), frame.anchorLineIndices)
        assertEquals(listOf(1, 2), frame.activeLineIndices)
    }

    @Test fun simultaneousDuetAndOverlappingVocalsKeepExistingFocus() {
        val document = doc(line(1_000, 9_000, agent = "a"),
            line(1_000, 4_000, agent = "b"), line(5_000, 7_000, agent = "b"))
        for (time in listOf(0L, 999, 1_000, 3_000, 4_000, 4_999, 5_000, 7_000)) {
            assertEquals(document.playbackFrame(time), document.playbackFrame(time, advance = true))
        }
    }
    @Test fun simultaneousRowsInOneVoiceStayTogether() {
        val document = doc(line(1_000, 4_000), line(10_000, 12_000), line(10_000, 13_000))
        assertEquals(0, document.playbackFrame(8_000, advance = true).anchorIndex)
        assertEquals(listOf(1, 2), document.playbackFrame(10_000, advance = true).activeLineIndices)
    }

    @Test fun fiftyMillisecondGuardAndMalformedWordsNeverDelayOrReorderLines() {
        val dense = doc(line(1_000, 1_100), line(1_050, 2_000))
        assertEquals(1_050L, dense.displayStartTimeMs(1, advance = true))
        val broken = doc(line(1_000, 5_000, 6_000, 7_000), line(5_100, 8_000))
        assertEquals(5_100L, broken.displayStartTimeMs(1, advance = true))
        val invalidDuration = doc(line(1_000, 5_000, 4_900, 4_800), line(5_100, 8_000))
        assertEquals(5_100L, invalidDuration.displayStartTimeMs(1, advance = true))
    }

    @Test fun previousAdjustedStartIsUsedByTheDenseLineGuard() {
        val document = doc(line(1_000, 4_000, 3_000, 4_000),
            line(4_100, 4_200, 4_000, 4_200), line(4_140, 5_000))
        assertEquals(3_500L, document.displayStartTimeMs(1, advance = true))
        // Original starts are only 40ms apart; the previous display start is 3500ms.
        // Use the already adjusted 3500ms for the 50ms guard, then the last-word bound of 4050ms.
        assertEquals(4_050L, document.displayStartTimeMs(2, advance = true))
    }

    @Test fun realSongTimingExamplesFollowTheHostRulesAndKeepOriginalEndpoints() {
        val document = doc(line(3_132, 8_384, 4_431, 5_024),
            line(8_384, 18_480, 14_800, 16_163),
            line(18_480, 28_304, 26_272, 27_040),
            line(28_304, 38_318, 36_379, 37_339), line(38_318, 48_165))
        assertEquals(listOf(3_132L, 6_384L, 16_480L, 27_040L, 37_339L),
            document.lines.indices.map { document.displayStartTimeMs(it, advance = true) })
        assertEquals(listOf(8_384L, 18_480L, 28_304L, 38_318L, 48_165L),
            document.lines.map { it.endTimeMs })
    }

    @Test fun completedPreviousLineLosesEmphasisAtEarlyHandoffDespiteExtendedParagraphEnd() {
        val document = doc(line(1_000, 10_000, 3_000, 4_000), line(10_000, 12_000))
        assertEquals(listOf(0), document.playbackFrame(7_999, advance = true).activeLineIndices)
        assertEquals(listOf(1), document.playbackFrame(8_000, advance = true).activeLineIndices)
        assertEquals(10_000L, document.lines[0].endTimeMs)
        assertEquals(listOf(0), document.playbackFrame(8_000).activeLineIndices)
    }

}
