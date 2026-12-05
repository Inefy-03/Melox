package com.melox.player

import com.melox.player.model.*
import com.melox.player.ui.screen.playback.compactPrimaryLines
import com.melox.player.ui.screen.playback.compactPrimaryLineStarts
import com.melox.player.ui.screen.playback.compactLyricIndexAtPosition
import com.melox.player.ui.screen.playback.MiniLyricFrameDemand
import org.junit.Assert.*
import org.junit.Test

class CompactLyricAdvanceTest {
    @Test fun miniPlayerWakesAtEarlyBoundaryDuringInstrumentalGap() {
        val document = LyricsDocument(listOf(line(1_000, 4_000), line(10_000, 12_000)),
            LyricsFormat.TTML, LyricsSource.SIDECAR)
        val lines = compactPrimaryLines(document)
        val enabled = MiniLyricFrameDemand(lines, compactPrimaryLineStarts(document, true))
        val disabled = MiniLyricFrameDemand(lines, compactPrimaryLineStarts(document, false))
        assertEquals(8_000L, enabled.nextDeadline { 4_000L })
        assertEquals(10_000L, disabled.nextDeadline { 4_000L })
        assertEquals(Long.MAX_VALUE, enabled.nextDeadline { 8_000L })
        val row = Any()
        enabled.update(row, 7_000L)
        assertEquals(7_000L, enabled.nextDeadline { 6_000L })
        enabled.remove(row)
        assertEquals(8_000L, enabled.nextDeadline { 7_000L })
    }

    @Test fun compactViewsShareFullPageHandoffAndCanToggleBackWithoutReparsing() {
        val document = LyricsDocument(listOf(
            line(1_000, 4_000), line(5_000, 9_000).copy(isBackground = true),
            line(10_000, 12_000)), LyricsFormat.TTML, LyricsSource.SIDECAR)
        val lines = compactPrimaryLines(document)
        val enabled = compactPrimaryLineStarts(document, true)
        val disabled = compactPrimaryLineStarts(document, false)
        assertArrayEquals(longArrayOf(1_000, 8_000), enabled)
        assertArrayEquals(longArrayOf(1_000, 10_000), disabled)
        for ((time, index) in listOf(999L to -1, 7_999L to 0, 8_000L to 1, 9_000L to 1,
            12_000L to 1, 2_000L to 0)) {
            assertEquals(index, compactLyricIndexAtPosition(lines, time, enabled))
        }
        assertEquals(0, compactLyricIndexAtPosition(lines, 9_000, disabled))
        assertEquals(10_000L, lines[1].startTimeMs)
        assertEquals(0f, lines[1].revealProgress(9_000, true), 0f)
        assertEquals(2, document.playbackFrame(8_000, advance = true).anchorIndex)
    }

    @Test fun emptyAndUntimedCompactLyricsKeepOriginalBoundaries() {
        assertTrue(compactPrimaryLineStarts(null, true).isEmpty())
        assertEquals(-1, compactLyricIndexAtPosition(emptyList(), 5_000, LongArray(0)))
        val document = LyricsDocument(listOf(line(1_000, 4_000).copy(words = emptyList()),
            line(10_000, 12_000).copy(words = emptyList())), LyricsFormat.LRC, LyricsSource.SIDECAR)
        val starts = compactPrimaryLineStarts(document, true)
        assertArrayEquals(longArrayOf(1_000, 10_000), starts)
        assertEquals(0, compactLyricIndexAtPosition(compactPrimaryLines(document), 9_000, starts))
    }

    private fun line(start: Long, end: Long) = LyricLine("main", start, end, "word",
        listOf(LyricWord(start, end, "word", false)), null)
}
