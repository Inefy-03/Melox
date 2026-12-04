package com.melox.player

import com.melox.player.ui.screen.playback.playerTextAlignmentOffset
import com.melox.player.ui.screen.playback.playerMarqueeAlignmentWidth
import com.melox.player.ui.screen.playback.playerLyricsHeaderTextOffset
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerTextAlignmentTest {
    @Test
    fun duetRightAlignmentKeepsEveryWrappedInkEdgeAtTheRightBoundary() {
        for ((left, right) in listOf(0f to 80f, 0f to 180f, 120f to 200f, -5f to 90f)) {
            for (centerPreference in listOf(0f, 0.5f, 1f)) {
                val offset = playerTextAlignmentOffset(left, right, 200f, centerPreference, endAligned = true)
                assertEquals(200f, right + offset, 0f)
            }
        }
    }

    @Test
    fun wrappedLinesMoveByTheirOwnWidth() {
        assertEquals(0f, playerTextAlignmentOffset(0f, 80f, 200f, 0f))
        assertEquals(60f, playerTextAlignmentOffset(0f, 80f, 200f, 1f))
        assertEquals(30f, playerTextAlignmentOffset(0f, 80f, 200f, 0.5f))
        assertEquals(10f, playerTextAlignmentOffset(0f, 180f, 200f, 1f))
    }

    @Test
    fun rightToLeftStartPositionMovesTowardCenter() {
        assertEquals(-60f, playerTextAlignmentOffset(120f, 200f, 200f, 1f))
        assertEquals(-24f, playerTextAlignmentOffset(120f, 200f, 200f, 0.4f))
        assertEquals(-12f, playerTextAlignmentOffset(120f, 200f, 200f, 0.2f))
        assertEquals(0f, playerTextAlignmentOffset(120f, 200f, 200f, 0f))
    }

    @Test
    fun marqueeCentersShortTitlesButKeepsOverflowAtItsScrollOrigin() {
        val viewportWidth = 220f
        val shortTitleWidth = 80f
        val longTitleWidth = 300f
        assertEquals(
            70f,
            playerTextAlignmentOffset(
                0f, shortTitleWidth,
                playerMarqueeAlignmentWidth(viewportWidth, shortTitleWidth), 1f,
            ),
        )
        assertEquals(
            0f,
            playerTextAlignmentOffset(
                0f, longTitleWidth,
                playerMarqueeAlignmentWidth(viewportWidth, longTitleWidth), 1f,
            ),
        )
    }

    @Test
    fun lyricsHeaderMovesBetweenTheSameEndpointsAsItsViewportNarrows() {
        val fullWidth = 308f
        val coverInset = 68
        for ((textWidth, centerPreference, playbackStart) in listOf(
            Triple(160f, 1f, 74f),
            Triple(228f, 1f, 40f),
            Triple(285f, 1f, 11.5f),
            Triple(325f, 1f, 0f),
            Triple(160f, 0f, 0f),
        )) {
            for (step in 0..100) {
                val progress = step / 100f
                val actualInset = (coverInset * progress).roundToInt()
                val offset = playerLyricsHeaderTextOffset(
                    fullWidth - actualInset, textWidth, coverInset, progress, centerPreference,
                )
                assertEquals(
                    playbackStart + (coverInset - playbackStart) * progress,
                    actualInset + offset,
                    0.001f,
                )
            }
        }
    }

    @Test
    fun compactLandscapeTitleCentersOnThePaneWithinItsExistingViewport() {
        fun offset(lineWidth: Float, progress: Float, centerOffset: Float = 30f) =
            playerTextAlignmentOffset(
                0f, lineWidth, playerMarqueeAlignmentWidth(324f, lineWidth), progress,
                centerOffsetPx = centerOffset, edgeFadePx = 12f,
            )

        // The old header viewport starts 28 px into a 440 px pane.
        assertEquals(220f, 28f + offset(200f, 1f) + 100f, 0f)
        assertEquals(0f, offset(200f, 0f), 0f)
        assertEquals(32f, offset(200f, 1f, centerOffset = -30f), 0f)
        assertEquals(312f, offset(260f, 1f) + 260f, 0f)
        assertEquals(0f, offset(360f, 1f), 0f)
    }
}
