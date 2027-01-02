package com.melox.player.ui.component.library

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSelectionTest {
    @Test
    fun edgeScrollCollapsesBarThenMovesListAndReturnsRemainderAtTop() = runBlocking {
        var height = 10f
        var content = 0f
        val bar = object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y.coerceIn(-height, 0f)
                height += delta
                return Offset(0f, delta)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                content += consumed.y
                height += available.y
                return available
            }
        }
        var position = 0f
        suspend fun step(distance: Float) = scrollTrackSelection(distance, bar) {
            val moved = it.coerceAtLeast(-position)
            position += moved
            moved
        }
        assertTrue(step(10f))
        assertEquals(0f, height, 0f)
        assertEquals(0f, position, 0f)
        assertTrue(step(6f))
        assertEquals(-6f, content, 0f)
        assertTrue(step(-10f))
        assertEquals(0f, position, 0f)
        assertEquals(0f, content, 0f)
        assertEquals(4f, height, 0f)
    }

    @Test
    fun slideFeedbackCountsOnlyChangedRowsEvenWhenCrossingTheAnchor() {
        val keys = listOf("a", "b", "c", "d", "e")
        fun changes(previous: Set<String>, next: Set<String>, from: Int, to: Int) =
            changedTrackCount(keys, previous, next, from, to)
        assertEquals(0, changes(setOf("c"), setOf("c"), 2, 2))
        assertEquals(2, changes(setOf("d"), setOf("c", "d", "e"), 2, 4))
        assertEquals(2, changes(setOf("c", "d", "e"), setOf("d"), 4, 2))
        assertEquals(2, changes(setOf("b", "c"), setOf("c", "d"), 1, 3))
    }

    @Test
    fun slidingAcrossSkippedRowsAndBackPreservesEarlierSelections() {
        val keys = listOf("a", "b", "c", "d", "e")
        val before = setOf("a", "d")
        assertEquals(keys.toSet(), trackSelectionRange(before, keys, 1, 4))
        assertEquals(setOf("a", "b", "c", "d"), trackSelectionRange(before, keys, 1, 2))
        assertEquals(setOf("a", "b", "d"), trackSelectionRange(before, keys, 1, 0))
    }

    @Test
    fun slidingFromCheckedRowClearsOnlyTheCurrentRange() {
        val keys = listOf("a", "b", "c", "d")
        val before = setOf("a", "c", "d")
        assertEquals(setOf("d"), trackSelectionRange(before, keys, 2, 0))
        assertEquals(setOf("a", "d"), trackSelectionRange(before, keys, 2, 2))
        assertEquals(setOf("a"), trackSelectionRange(before, keys, 2, 3))
    }

    @Test
    fun toggleSelectionAddsAndRemovesOneStableKey() {
        assertEquals(setOf("a", "b"), toggleTrackSelection(setOf("a"), "b"))
        assertEquals(emptySet<String>(), toggleTrackSelection(setOf("a"), "a"))
    }

    @Test
    fun toggleAllUsesOnlyTheDisplayedCollection() {
        assertEquals(
            setOf("a", "b"),
            toggleAllTrackSelection(setOf("outside"), listOf("a", "b")),
        )
        assertEquals(
            emptySet<String>(),
            toggleAllTrackSelection(setOf("a", "b", "outside"), listOf("a", "b")),
        )
    }

    @Test
    fun selectedItemsRetainDisplayedOrder() {
        assertEquals(
            listOf("third", "first"),
            selectedItemsInDisplayedOrder(
                items = listOf("third", "second", "first"),
                selectedKeys = setOf("first", "third"),
                keyOf = { it },
            ),
        )
    }
}
