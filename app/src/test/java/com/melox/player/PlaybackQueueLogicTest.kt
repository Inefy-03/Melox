package com.melox.player

import androidx.compose.runtime.mutableStateListOf

import com.melox.player.data.playback.PlaybackSnapshotCodec
import com.melox.player.data.playback.retainReadableItems
import com.melox.player.data.playback.toStartupPlaybackPreview
import com.melox.player.model.PlaybackMode
import com.melox.player.model.PlaybackQueueItem
import com.melox.player.model.PlaybackSnapshot
import com.melox.player.model.PlaybackUiState
import com.melox.player.model.QueueInsertion
import com.melox.player.model.withTrackMetadata
import com.melox.player.playback.displayedPlaybackMode
import com.melox.player.playback.hasSameQueueSlots
import com.melox.player.playback.isValidQueueIndex
import com.melox.player.playback.isValidQueueMove
import com.melox.player.playback.nextPlaybackMode
import com.melox.player.playback.nextQueueInsertionIndex
import com.melox.player.playback.playbackQueueReplacement
import com.melox.player.playback.reconcileValidatedPlaybackSnapshot
import com.melox.player.playback.reorderQueueForPlaybackMode
import com.melox.player.playback.QueueInsertionAnchor
import com.melox.player.playback.queueInsertionIndex
import com.melox.player.playback.queueInsertionSourceOrders
import com.melox.player.playback.toInitialPlaybackState
import com.melox.player.ui.screen.playback.displayedQueueIndex
import com.melox.player.ui.screen.playback.indexOfSlot
import com.melox.player.ui.screen.playback.moveQueueListItem
import com.melox.player.ui.screen.playback.previewQueueMove
import com.melox.player.ui.screen.playback.queueMoveTargetAfterCurrent
import com.melox.player.ui.screen.playback.queueOffscreenExitAlpha
import com.melox.player.ui.screen.playback.queueOffscreenExitTranslation
import com.melox.player.ui.screen.playback.queuePlayNextPeerTranslation
import com.melox.player.ui.screen.playback.queueShowsPlayNextAction
import com.melox.player.ui.screen.playback.queueSlotKey
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.CheckedOutputStream
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackQueueLogicTest {
    @Test
    fun refreshedLibraryMetadataUpdatesPlaybackUiWithoutChangingQueueIdentity() {
        val queueItem = playbackQueueItem("track-7").copy(
            trackId = 7L,
            title = "Old title",
            artist = "Old artist",
            album = "Old album",
            durationMs = 1_000L,
            dateModifiedEpochSeconds = 10L,
            fileSizeBytes = 20L,
        )
        val refreshedTrack = musicTrack(
            id = 7L,
            title = "New title",
            dateAddedEpochSeconds = 1L,
            fileName = "new.flac",
            fileSizeBytes = 40L,
            durationMs = 2_000L,
            dateModifiedEpochSeconds = 30L,
        ).copy(
            artist = "New artist",
            album = "New album",
        )

        val updated = PlaybackUiState(
            queue = listOf(queueItem),
            currentIndex = 0,
            positionMs = 500L,
            isPlaying = true,
        ).withTrackMetadata(listOf(refreshedTrack))

        assertEquals(queueItem.mediaId, updated.currentItem?.mediaId)
        assertEquals(queueItem.contentUri, updated.currentItem?.contentUri)
        assertEquals("New title", updated.currentItem?.title)
        assertEquals("New artist", updated.currentItem?.artist)
        assertEquals("New album", updated.currentItem?.album)
        assertEquals(2_000L, updated.currentItem?.durationMs)
        assertEquals(30L, updated.currentItem?.dateModifiedEpochSeconds)
        assertEquals(40L, updated.currentItem?.fileSizeBytes)
        assertEquals(500L, updated.positionMs)
        assertTrue(updated.isPlaying)
    }

    @Test
    fun playbackSnapshotRoundTripsQueueAndTransportState() {
        val firstItem = PlaybackQueueItem(
            mediaId = "7",
            trackId = 7L,
            contentUri = "content://media/audio/7",
            title = "Track",
            artist = "Artist",
            album = "Album",
            durationMs = 123_000L,
            dateModifiedEpochSeconds = 456L,
            fileSizeBytes = 789L,
            sourceOrder = 2.0,
            playbackMode = PlaybackMode.RANDOM,
        )
        val secondItem = firstItem.copy(
            mediaId = "8",
            trackId = 8L,
            contentUri = "content://media/audio/8",
            title = "Track 2",
            sourceOrder = 3.0,
        )
        val snapshot = PlaybackSnapshot(
            queue = listOf(firstItem, secondItem),
            currentIndex = 1,
            positionMs = 12_000L,
            playbackMode = PlaybackMode.RANDOM,
        )
        val encoded = ByteArrayOutputStream().also { output ->
            PlaybackSnapshotCodec.write(output, snapshot)
        }.toByteArray()

        assertEquals(
            snapshot,
            PlaybackSnapshotCodec.read(ByteArrayInputStream(encoded)),
        )
        assertThrows(IOException::class.java) {
            PlaybackSnapshotCodec.read(
                ByteArrayInputStream(encoded.copyOf(encoded.size - 3)),
            )
        }

        val invalidPlaybackMode = encoded.copyOf().also { bytes ->
            val modeOffset = bytes.size - Long.SIZE_BYTES - Int.SIZE_BYTES
            bytes[modeOffset] = 0
            bytes[modeOffset + 1] = 0
            bytes[modeOffset + 2] = 0
            bytes[modeOffset + 3] = 99
        }
        assertThrows(IOException::class.java) {
            PlaybackSnapshotCodec.read(ByteArrayInputStream(invalidPlaybackMode))
        }
    }

    @Test
    fun playbackRestorePrunesUnreadableItemsWithoutLosingCurrentPosition() {
        val queue = listOf(
            playbackQueueItem("missing-before"),
            playbackQueueItem("current"),
            playbackQueueItem("after"),
        )
        val snapshot = PlaybackSnapshot(
            queue = queue,
            currentIndex = 1,
            positionMs = 12_345L,
            playbackMode = PlaybackMode.ORDER,
        )

        val retainedCurrent = snapshot.retainReadableItems { it.mediaId != "missing-before" }
        assertEquals(listOf("current", "after"), retainedCurrent?.queue?.map { it.mediaId })
        assertEquals(0, retainedCurrent?.currentIndex)
        assertEquals(12_345L, retainedCurrent?.positionMs)

        val missingCurrent = snapshot.retainReadableItems { it.mediaId == "after" }
        assertEquals(0, missingCurrent?.currentIndex)
        assertEquals(0L, missingCurrent?.positionMs)

        assertNull(snapshot.retainReadableItems { false })
    }

    @Test
    fun playbackSnapshotReadsVersionOneShuffleAsRandomQueue() {
        val item = playbackQueueItem("legacy")
        val restored = PlaybackSnapshotCodec.read(
            ByteArrayInputStream(
                encodeVersionOnePlaybackSnapshot(
                    item = item,
                    shuffleEnabled = true,
                    repeatMode = 2,
                ),
            ),
        )

        assertEquals(PlaybackMode.RANDOM, restored.playbackMode)
        assertEquals(PlaybackMode.RANDOM, restored.queue.single().playbackMode)
        assertEquals(0.0, restored.queue.single().sourceOrder, 0.0)
    }

    @Test
    fun playbackModesCycleAndRandomizeQueueOnce() {
        assertEquals(PlaybackMode.REPEAT_ONE, nextPlaybackMode(PlaybackMode.ORDER))
        assertEquals(PlaybackMode.RANDOM, nextPlaybackMode(PlaybackMode.REPEAT_ONE))
        assertEquals(PlaybackMode.ORDER, nextPlaybackMode(PlaybackMode.RANDOM))

        val sourceQueue = listOf("a", "b", "c", "d").mapIndexed { index, mediaId ->
            playbackQueueItem(mediaId).copy(sourceOrder = index.toDouble())
        }
        val randomized = reorderQueueForPlaybackMode(
            queue = sourceQueue,
            currentIndex = 1,
            targetMode = PlaybackMode.RANDOM,
            random = Random(17),
        )
        assertEquals("b", randomized.queue.first().mediaId)
        assertEquals(0, randomized.currentIndex)
        assertEquals(listOf("b") + listOf("a", "c", "d").shuffled(Random(17)), randomized.queue.map { it.mediaId })
        assertEquals(sourceQueue.map { it.mediaId }.toSet(), randomized.queue.map { it.mediaId }.toSet())
        assertEquals(
            setOf(PlaybackMode.RANDOM),
            randomized.queue.map { it.playbackMode }.toSet(),
        )

        val restored = reorderQueueForPlaybackMode(
            queue = randomized.queue,
            currentIndex = randomized.currentIndex,
            targetMode = PlaybackMode.ORDER,
        )
        assertEquals(listOf("a", "b", "c", "d"), restored.queue.map { it.mediaId })
        assertEquals(1, restored.currentIndex)
        val ordered = reorderQueueForPlaybackMode(sourceQueue, 1, PlaybackMode.ORDER)
        sourceQueue.forEachIndexed { index, item -> assertSame(item, ordered.queue[index]) }
    }

    @Test
    fun pendingPlaybackModeKeepsTheNewIconUntilThePlayerConfirmsIt() {
        assertEquals(
            PlaybackMode.RANDOM,
            displayedPlaybackMode(
                playerMode = PlaybackMode.REPEAT_ONE,
                pendingMode = PlaybackMode.RANDOM,
            ),
        )
        assertEquals(
            PlaybackMode.ORDER,
            displayedPlaybackMode(
                playerMode = PlaybackMode.ORDER,
                pendingMode = null,
            ),
        )
    }

    @Test
    fun randomToOrderReplacementKeepsCurrentSlotOutsideTwoBulkSpans() {
        val sourceQueue = List(100_000) { index ->
            playbackQueueItem(index.toString()).copy(sourceOrder = index.toDouble())
        }
        val randomized = reorderQueueForPlaybackMode(
            queue = sourceQueue,
            currentIndex = 75_000,
            targetMode = PlaybackMode.RANDOM,
            random = Random(17),
        )
        val restored = reorderQueueForPlaybackMode(
            queue = randomized.queue,
            currentIndex = randomized.currentIndex,
            targetMode = PlaybackMode.ORDER,
        )
        val replacement = playbackQueueReplacement(
            targetQueue = restored.queue,
            currentIndex = randomized.currentIndex,
            targetCurrentIndex = restored.currentIndex,
        )

        assertEquals(75_000, replacement.beforeCurrent.size)
        assertEquals(24_999, replacement.afterCurrent.size)
        assertTrue(replacement.replaceAfterCurrentFirst)
        assertEquals("74999", replacement.beforeCurrent.last().mediaId)
        assertEquals("75001", replacement.afterCurrent.first().mediaId)
        assertFalse(
            (replacement.beforeCurrent + replacement.afterCurrent)
                .any { item ->
                    item.mediaId == restored.queue[restored.currentIndex].mediaId &&
                        item.contentUri == restored.queue[restored.currentIndex].contentUri &&
                        item.sourceOrder == restored.queue[restored.currentIndex].sourceOrder
                },
        )
    }

    @Test
    fun queueReplacementExcludesOnlyTheCurrentRepeatedSlot() {
        val targetQueue = listOf(
            playbackQueueItem("repeat").copy(sourceOrder = 0.0),
            playbackQueueItem("repeat").copy(sourceOrder = 1.0),
            playbackQueueItem("other").copy(sourceOrder = 2.0),
        )

        val replacement = playbackQueueReplacement(
            targetQueue = targetQueue,
            currentIndex = 2,
            targetCurrentIndex = 1,
        )

        assertEquals(listOf(0.0), replacement.beforeCurrent.map(PlaybackQueueItem::sourceOrder))
        assertEquals(listOf(2.0), replacement.afterCurrent.map(PlaybackQueueItem::sourceOrder))
        assertFalse(replacement.replaceAfterCurrentFirst)
    }

    @Test
    fun randomModeKeepsCurrentItemAndModeMetadata() {
        val sourceQueue = listOf("a", "b").mapIndexed { index, mediaId ->
            playbackQueueItem(mediaId).copy(sourceOrder = index.toDouble())
        }

        val randomized = reorderQueueForPlaybackMode(
            queue = sourceQueue,
            currentIndex = 0,
            targetMode = PlaybackMode.RANDOM,
            random = Random(1),
        )

        assertEquals("a", randomized.queue.first().mediaId)
        assertEquals(setOf(PlaybackMode.RANDOM), randomized.queue.map { it.playbackMode }.toSet())
    }

    @Test
    fun randomModeRetainsRepeatedQueueSlots() {
        val sourceQueue = listOf(
            playbackQueueItem("repeat").copy(sourceOrder = 0.0),
            playbackQueueItem("repeat").copy(sourceOrder = 1.0),
            playbackQueueItem("other").copy(sourceOrder = 2.0),
        )

        val randomized = reorderQueueForPlaybackMode(
            queue = sourceQueue,
            currentIndex = 1,
            targetMode = PlaybackMode.RANDOM,
            random = Random(1),
        )

        assertEquals(sourceQueue.size, randomized.queue.size)
        assertEquals(1.0, randomized.queue.first().sourceOrder, 0.0)
        assertEquals(0, randomized.currentIndex)
        assertEquals(
            sourceQueue.map(PlaybackQueueItem::sourceOrder).sorted(),
            randomized.queue.map(PlaybackQueueItem::sourceOrder).sorted(),
        )
    }

    @Test
    fun miniPlaybackSnapshotSeedsLastCurrentItemBeforeServiceConnection() {
        val queue = List(24) { index -> playbackQueueItem(index.toString()) }
        val item = queue[12].copy(
            durationMs = 123_000L,
            playbackMode = PlaybackMode.RANDOM,
        )
        val snapshotQueue = queue.toMutableList().also { items -> items[12] = item }

        val preview = PlaybackSnapshot(
            queue = snapshotQueue,
            currentIndex = 12,
            positionMs = 4_000L,
            playbackMode = PlaybackMode.RANDOM,
        ).toStartupPlaybackPreview(maxItemCount = 10)

        requireNotNull(preview)
        val state = preview.toInitialPlaybackState()

        assertEquals(item, state.currentItem)
        assertEquals(10, state.queue.size)
        assertEquals(0, state.currentIndex)
        assertEquals(4_000L, state.positionMs)
        assertEquals(PlaybackMode.RANDOM, state.playbackMode)
        assertFalse(state.isPlaying)
    }

    @Test
    fun startupPlaybackPreviewUsesTheLastFullWindowNearQueueEnd() {
        val queue = List(24) { index -> playbackQueueItem(index.toString()) }

        val preview = PlaybackSnapshot(
            queue = queue,
            currentIndex = 22,
            positionMs = 0L,
            playbackMode = PlaybackMode.ORDER,
        ).toStartupPlaybackPreview(maxItemCount = 10)

        requireNotNull(preview)
        assertEquals(queue.subList(14, 24), preview.queue)
        assertEquals(8, preview.currentIndex)
    }

    @Test
    fun stagedPlaybackValidationPreservesTheActiveQueueSlotAndPosition() {
        val first = playbackQueueItem("duplicate").copy(sourceOrder = 0.0)
        val second = playbackQueueItem("duplicate").copy(sourceOrder = 1.0)
        val third = playbackQueueItem("third").copy(sourceOrder = 2.0)
        val restored = PlaybackSnapshot(
            queue = listOf(first, second, third),
            currentIndex = 0,
            positionMs = 1_000L,
            playbackMode = PlaybackMode.ORDER,
        )
        val validated = restored.copy(queue = listOf(second, third))

        val reconciled = reconcileValidatedPlaybackSnapshot(
            restoredSnapshot = restored,
            validatedSnapshot = validated,
            currentQueue = restored.queue,
            currentIndex = 1,
            positionMs = 8_000L,
            playbackMode = PlaybackMode.REPEAT_ONE,
        )

        requireNotNull(reconciled)
        assertEquals(
            listOf(second, third).map { item ->
                item.copy(playbackMode = PlaybackMode.REPEAT_ONE)
            },
            reconciled.queue,
        )
        assertEquals(0, reconciled.currentIndex)
        assertEquals(8_000L, reconciled.positionMs)
        assertEquals(PlaybackMode.REPEAT_ONE, reconciled.playbackMode)
    }

    @Test
    fun stagedPlaybackValidationDoesNotReplaceAUserMutatedQueue() {
        val restored = PlaybackSnapshot(
            queue = listOf(playbackQueueItem("one"), playbackQueueItem("two")),
            currentIndex = 0,
            positionMs = 0L,
            playbackMode = PlaybackMode.ORDER,
        )

        assertNull(
            reconcileValidatedPlaybackSnapshot(
                restoredSnapshot = restored,
                validatedSnapshot = restored,
                currentQueue = restored.queue.dropLast(1),
                currentIndex = 0,
                positionMs = 0L,
                playbackMode = PlaybackMode.ORDER,
            ),
        )
        assertTrue(hasSameQueueSlots(restored.queue, restored.queue))
        assertFalse(hasSameQueueSlots(restored.queue, restored.queue.reversed()))
    }

    @Test
    fun queueOperationIndicesAreDeterministicAndBoundsChecked() {
        assertEquals(0, nextQueueInsertionIndex(currentIndex = 0, itemCount = 0))
        assertEquals(1, nextQueueInsertionIndex(currentIndex = 0, itemCount = 3))
        assertEquals(3, nextQueueInsertionIndex(currentIndex = 2, itemCount = 3))
        assertEquals(0, nextQueueInsertionIndex(currentIndex = -1, itemCount = 3))

        assertEquals(true, isValidQueueIndex(index = 0, itemCount = 1))
        assertEquals(true, isValidQueueIndex(index = 2, itemCount = 3))
        assertFalse(isValidQueueIndex(index = -1, itemCount = 3))
        assertFalse(isValidQueueIndex(index = 3, itemCount = 3))
        assertFalse(isValidQueueIndex(index = 0, itemCount = 0))

        assertEquals(true, isValidQueueMove(fromIndex = 0, toIndex = 2, itemCount = 3))
        assertFalse(isValidQueueMove(fromIndex = 1, toIndex = 1, itemCount = 3))
        assertFalse(isValidQueueMove(fromIndex = -1, toIndex = 1, itemCount = 3))
        assertFalse(isValidQueueMove(fromIndex = 1, toIndex = 3, itemCount = 3))
    }

    @Test
    fun queueDraftMoveAndPlayNextTargetPreserveSlotIdentity() {
        val first = playbackQueueItem("repeat").copy(sourceOrder = 0.0)
        val current = playbackQueueItem("repeat").copy(sourceOrder = 2.0)
        val queue = mutableStateListOf(
            first, playbackQueueItem("b"), current, playbackQueueItem("d"), playbackQueueItem("e"),
        )
        val original = queue.toList()
        val currentKey = current.queueSlotKey()

        queue.moveQueueListItem(fromIndex = 0, toIndex = 2)
        assertEquals(
            listOf("b", "repeat", "repeat", "d", "e"),
            queue.map(PlaybackQueueItem::mediaId),
        )
        assertEquals(1, queue.indexOfSlot(currentKey, indexHint = 2))
        assertEquals(2, queue.indexOfSlot(first.queueSlotKey(), indexHint = 2))
        assertEquals(
            2,
            queueMoveTargetAfterCurrent(itemIndex = 0, currentIndex = 2, itemCount = 5),
        )
        assertEquals(
            3,
            queueMoveTargetAfterCurrent(itemIndex = 4, currentIndex = 2, itemCount = 5),
        )
        assertNull(
            queueMoveTargetAfterCurrent(itemIndex = 2, currentIndex = 2, itemCount = 5),
        )
        queue.moveQueueListItem(fromIndex = 1, toIndex = 4)
        assertEquals(4, queue.indexOfSlot(current.copy(title = "Updated title").queueSlotKey()))
        assertEquals(current, original[2])
    }

    @Test
    fun queueDropUsesFinalSlotAfterMultipleMovesAndRemoval() {
        val dragged = playbackQueueItem("repeat").copy(sourceOrder = 0.0)
        val other = playbackQueueItem("repeat").copy(sourceOrder = 2.0)
        val middle = playbackQueueItem("middle")
        val draft = mutableStateListOf(dragged, middle, other, playbackQueueItem("last"))
        val playback = draft.toMutableList()
        val key = dragged.queueSlotKey()
        val fromIndex = playback.indexOfSlot(key)

        draft.moveQueueListItem(fromIndex, 1)
        draft.moveQueueListItem(draft.indexOfSlot(key, indexHint = 0), 3)
        val toIndex = draft.indexOfSlot(key)
        playback.add(toIndex, playback.removeAt(fromIndex))
        assertEquals(draft.toList(), playback)
        playback.removeAt(1)
        assertEquals(listOf(middle, playbackQueueItem("last"), dragged), playback)
    }

    @Test
    fun queuePreviewsMatchMovesAcrossCurrentAndRepeatedSlots() {
        val queue = List(12) { playbackQueueItem("repeat").copy(sourceOrder = it.toDouble()) }
        for (from in queue.indices) {
            var draft = queue
            var previous = from
            for (to in queue.indices + queue.indices.reversed()) {
                draft = draft.previewQueueMove(previous, to)
                val expected = queue.toMutableList().apply { add(to, removeAt(from)) }
                assertEquals(expected, draft)
                for (current in queue.indices) {
                    assertEquals(expected.indexOf(queue[current]), draft.displayedQueueIndex(queue, current))
                }
                assertEquals(to, draft.indexOfSlot(queue[from].queueSlotKey(), previous))
                previous = to
            }
        }
        val pending = queue.previewQueueMove(1, 8).previewQueueMove(5, 3)
        val expected = queue.toMutableList().apply {
            add(8, removeAt(1))
            add(3, removeAt(5))
        }
        assertEquals(expected, pending)
        assertEquals(-1, pending.displayedQueueIndex(queue, -1))
        assertEquals(8, pending.displayedQueueIndex(queue.map { it.copy(title = "Updated") }, 1))
    }

    @Test
    fun movingTheLastOfFiftyThousandSlotsDoesNotWalkTheQueue() {
        var reads = 0
        val queue = object : AbstractList<PlaybackQueueItem>() {
            override val size = 50_000
            override fun get(index: Int): PlaybackQueueItem {
                reads++
                return playbackQueueItem("repeat").copy(sourceOrder = index.toDouble())
            }
        }
        val key = queue.last().queueSlotKey()
        val draft = queue.previewQueueMove(queue.lastIndex, 10).previewQueueMove(10, 25)
        assertEquals(25, draft.indexOfSlot(key, queue.lastIndex))
        assertEquals(25, draft.displayedQueueIndex(queue, queue.lastIndex))
        assertEquals(40_001, draft.displayedQueueIndex(queue, 40_000))
        assertTrue("Unexpected source reads: $reads", reads <= 5)

        val neighbor = queue[40_000].queueSlotKey()
        reads = 0
        assertEquals(40_001, draft.indexOfSlot(neighbor, indexHint = 40_000))
        assertTrue("Unexpected reads for a stale layout index: $reads", reads <= 4)
    }

    @Test
    fun queuePlayNextActionSkipsCurrentAndImmediateNextItems() {
        assertFalse(queueShowsPlayNextAction(itemIndex = 2, currentIndex = 2, itemCount = 5))
        assertFalse(queueShowsPlayNextAction(itemIndex = 3, currentIndex = 2, itemCount = 5))
        assertTrue(queueShowsPlayNextAction(itemIndex = 1, currentIndex = 2, itemCount = 5))
        assertTrue(queueShowsPlayNextAction(itemIndex = 4, currentIndex = 2, itemCount = 5))
        assertFalse(queueShowsPlayNextAction(itemIndex = 0, currentIndex = -1, itemCount = 5))
    }

    @Test
    fun queueOffscreenPlayNextAnimationUsesTheRequestedViewportEdge() {
        assertEquals(
            -308f,
            queueOffscreenExitTranslation(
                itemIndex = 4,
                currentIndex = 1,
                itemOffsetPx = 240,
                itemSizePx = 68,
                viewportStartPx = 0,
                viewportEndPx = 600,
            ),
            0f,
        )
        assertEquals(
            480f,
            queueOffscreenExitTranslation(
                itemIndex = 1,
                currentIndex = 4,
                itemOffsetPx = 120,
                itemSizePx = 68,
                viewportStartPx = 0,
                viewportEndPx = 600,
            ),
            0f,
        )
    }

    @Test
    fun queueOffscreenPlayNextFadesOnlyAcrossTheViewportBoundary() {
        assertEquals(
            1f,
            queueOffscreenExitAlpha(
                itemIndex = 4,
                currentIndex = 1,
                itemOffsetPx = 240,
                itemSizePx = 68,
                translationY = -240f,
                viewportStartPx = 0,
                viewportEndPx = 600,
            ),
            0f,
        )
        assertEquals(
            0.5f,
            queueOffscreenExitAlpha(
                itemIndex = 4,
                currentIndex = 1,
                itemOffsetPx = 240,
                itemSizePx = 68,
                translationY = -274f,
                viewportStartPx = 0,
                viewportEndPx = 600,
            ),
            0f,
        )
        assertEquals(
            0f,
            queueOffscreenExitAlpha(
                itemIndex = 1,
                currentIndex = 4,
                itemOffsetPx = 120,
                itemSizePx = 68,
                translationY = 480f,
                viewportStartPx = 0,
                viewportEndPx = 600,
            ),
            0f,
        )
    }

    @Test
    fun queueOffscreenPlayNextMovesCrossedRowsOutOfTheGap() {
        assertEquals(
            34f,
            queuePlayNextPeerTranslation(
                itemIndex = 3,
                movingIndex = 5,
                currentIndex = 1,
                rowHeightPx = 68f,
                progress = 0.5f,
            ),
            0f,
        )
        assertEquals(
            -68f,
            queuePlayNextPeerTranslation(
                itemIndex = 2,
                movingIndex = 1,
                currentIndex = 4,
                rowHeightPx = 68f,
                progress = 1f,
            ),
            0f,
        )
        assertEquals(
            0f,
            queuePlayNextPeerTranslation(
                itemIndex = 5,
                movingIndex = 5,
                currentIndex = 1,
                rowHeightPx = 68f,
                progress = 1f,
            ),
            0f,
        )
    }

    @Test
    fun queueInsertionPreservesBatchOrderAcrossPlaybackModes() {
        val queue = listOf(
            playbackQueueItem("a").copy(sourceOrder = 0.0),
            playbackQueueItem("b").copy(sourceOrder = 3.0),
            playbackQueueItem("c").copy(sourceOrder = 6.0),
        )

        assertEquals(listOf(1.0, 2.0), queueInsertionSourceOrders(queue, 1, 2, PlaybackMode.ORDER))
        assertEquals(listOf(7.0, 8.0), queueInsertionSourceOrders(queue, 1, 2, PlaybackMode.RANDOM))
        assertEquals(listOf(7.0, 8.0), queueInsertionSourceOrders(queue, 3, 2, PlaybackMode.ORDER))
        assertEquals(listOf(0.0, 1.0), queueInsertionSourceOrders(emptyList(), 0, 2, PlaybackMode.ORDER))
        val reordered = listOf(queue[0], queue[2], queue[1])
        assertEquals(listOf(1.0, 2.0), queueInsertionSourceOrders(reordered, 1, 2, PlaybackMode.ORDER))
    }

    @Test
    fun insertionAnchorContinuesAfterTheBatchOnlyForTheCurrentSong() {
        val current = playbackQueueItem("current").copy(sourceOrder = 0.0)
        val duplicate = playbackQueueItem("inserted").copy(sourceOrder = 0.25)
        val tail = duplicate.copy(sourceOrder = 0.5)
        val next = playbackQueueItem("next").copy(sourceOrder = 1.0)
        val queue = listOf(current, duplicate, tail, next)
        val anchor = QueueInsertionAnchor(current, tail)

        val afterLast = QueueInsertion.AFTER_LAST_INSERTION
        assertEquals(1, queueInsertionIndex(queue, 0, QueueInsertion.AFTER_CURRENT, anchor))
        assertEquals(1, queueInsertionIndex(queue, 0, afterLast, null))
        assertEquals(3, queueInsertionIndex(queue, 0, afterLast, anchor))
        assertEquals(4, queueInsertionIndex(queue, 0, QueueInsertion.END, anchor))
        assertEquals(4, queueInsertionIndex(listOf(next) + queue, 1, afterLast, anchor))
        assertEquals(2, queueInsertionIndex(queue, 1, afterLast, anchor))
        assertEquals(1, queueInsertionIndex(queue - tail, 0, afterLast, anchor))
        assertEquals(2, queueInsertionIndex(listOf(tail, current, next), 1, afterLast, anchor))
        assertEquals(0, queueInsertionIndex(emptyList(), -1, afterLast, anchor))
    }
}

private fun encodeVersionOnePlaybackSnapshot(
    item: PlaybackQueueItem,
    shuffleEnabled: Boolean,
    repeatMode: Int,
): ByteArray {
    val encoded = ByteArrayOutputStream()
    val checksum = CRC32()
    val output = DataOutputStream(
        CheckedOutputStream(BufferedOutputStream(encoded), checksum),
    )
    output.writeInt(0x4D454C50)
    output.writeInt(1)
    output.writeInt(1)
    output.writeSizedString(item.mediaId)
    output.writeNullableLong(item.trackId)
    output.writeSizedString(item.contentUri)
    output.writeSizedString(item.title)
    output.writeNullableString(item.artist)
    output.writeNullableString(item.album)
    output.writeLong(item.durationMs)
    output.writeLong(item.dateModifiedEpochSeconds)
    output.writeLong(item.fileSizeBytes)
    output.writeInt(0)
    output.writeLong(12_000L)
    output.writeBoolean(shuffleEnabled)
    output.writeInt(repeatMode)
    output.writeLong(checksum.value)
    output.flush()
    return encoded.toByteArray()
}

private fun DataOutputStream.writeNullableLong(value: Long?) {
    writeBoolean(value != null)
    if (value != null) writeLong(value)
}
