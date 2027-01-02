package com.melox.player.ui.component.library

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.IconButtonDefaults
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import kotlin.math.abs

internal val TrackActionEndPadding = 14.dp

internal fun trackSelectionRange(
    before: Set<String>,
    keys: List<String>,
    anchor: Int,
    end: Int,
): Set<String> {
    val range = keys.subList(minOf(anchor, end), maxOf(anchor, end) + 1)
    return if (keys[anchor] in before) before - range.toHashSet() else before + range
}

internal fun changedTrackCount(
    keys: List<String>,
    previous: Set<String>,
    next: Set<String>,
    from: Int,
    to: Int,
): Int = (minOf(from, to)..maxOf(from, to)).count { index ->
    (keys[index] in previous) != (keys[index] in next)
}

// LazyListState.scrollBy bypasses nested scroll. Only involve the top bar here,
// since dragging a selection to the first row must not start pull-to-refresh.
internal suspend fun scrollTrackSelection(
    distance: Float,
    bar: NestedScrollConnection,
    scrollBy: suspend (Float) -> Float,
): Boolean {
    val source = NestedScrollSource.UserInput
    val requested = Offset(0f, -distance)
    val pre = bar.onPreScroll(requested, source)
    val remaining = requested - pre
    val consumed = if (remaining.y == 0f) Offset.Zero else Offset(0f, -scrollBy(-remaining.y))
    val post = bar.onPostScroll(consumed, remaining - consumed, source)
    return pre.y != 0f || consumed.y != 0f || post.y != 0f
}

@Composable
internal fun <T> Modifier.trackSlideSelection(
    state: LazyListState,
    scrollBehavior: ScrollBehavior,
    padding: PaddingValues,
    items: List<T>,
    itemKey: (T) -> Any,
    selectionKey: (T) -> String,
    selecting: Boolean,
    selected: Set<String>,
    onChange: ((Set<String>) -> Unit)?,
): Modifier {
    if (onChange == null || items.isEmpty()) return this
    val bar by rememberUpdatedState(scrollBehavior.nestedScrollConnection)
    val haptics by rememberUpdatedState(LocalHapticFeedback.current)
    val direction = LocalLayoutDirection.current
    val inset = padding.calculateEndPadding(direction) + TrackActionEndPadding
    val active by rememberUpdatedState(selecting)
    val selection by rememberUpdatedState(selected)
    val update by rememberUpdatedState(onChange)
    // Lazy list indices also include folder rows and disc headers.
    val indices by remember(items) { lazy { items.indices.associateBy { itemKey(items[it]) } } }
    val keys by remember(items) { lazy { items.map(selectionKey) } }
    return pointerInput(state, items, direction, inset) {
        coroutineScope {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val startedInSelection = active
                val x = if (direction == LayoutDirection.Ltr) size.width - down.position.x else down.position.x
                if (startedInSelection && x !in inset.toPx()..(inset + IconButtonDefaults.MinWidth).toPx()) {
                    return@awaitEachGesture
                }
                fun rowAt(y: Float): Any? {
                    val layout = state.layoutInfo
                    val offset = y + layout.viewportStartOffset
                    return layout.visibleItemsInfo.firstOrNull {
                        offset >= it.offset && offset < it.offset + it.size
                    }?.key
                }
                val first = rowAt(down.position.y) ?: return@awaitEachGesture
                // Keep the pre-long-press snapshot so the newly checked row starts an add gesture.
                val before = selection
                var previous = before
                var anchor = -1
                var last = -1
                var scroll: Job? = null
                var speed = 0f
                var y = down.position.y
                fun extend() {
                    val end = indices[rowAt(y)] ?: return
                    if (last == end) return
                    val next = trackSelectionRange(before, keys, anchor, end)
                    val count = changedTrackCount(keys, previous, next, if (last < 0) anchor else last, end)
                    last = end
                    previous = next
                    if (count == 0) return
                    update(next)
                    repeat(count) { haptics.trackSelectionTick() }
                }
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        if (!change.pressed) {
                            if (anchor >= 0) change.consume()
                            break
                        }
                        if (anchor < 0) {
                            val delta = change.position - down.position
                            if (abs(delta.y) <= viewConfiguration.touchSlop) {
                                if (abs(delta.x) > viewConfiguration.touchSlop && !active) break
                                continue
                            }
                            if (!active || (startedInSelection && abs(delta.x) > abs(delta.y))) break
                            anchor = indices[first] ?: break
                            if (!startedInSelection) previous = selection
                        }
                        if (!active) break
                        change.consume()
                        val layout = state.layoutInfo
                        val top = layout.beforeContentPadding.toFloat()
                        val bottom = size.height - layout.afterContentPadding.toFloat()
                        if (bottom <= top) break
                        y = change.position.y.coerceIn(top, bottom - 1f)
                        extend()
                        val edge = minOf(40.dp.toPx(), (bottom - top) / 2)
                        speed = when {
                            y < top + edge -> (y - top - edge) / edge
                            y > bottom - edge -> (y - bottom + edge) / edge
                            else -> 0f
                        } * 800.dp.toPx()
                        if (speed == 0f) {
                            scroll?.cancel()
                        } else if (scroll?.isActive != true) {
                            scroll = launch {
                                var previous = withFrameNanos { it }
                                while (active && speed != 0f) {
                                    val now = withFrameNanos { it }
                                    val distance = speed * (now - previous) / 1_000_000_000f
                                    previous = now
                                    if (!scrollTrackSelection(distance, bar) { state.scrollBy(it) }) break
                                    extend()
                                }
                            }
                        }
                    }
                } finally {
                    scroll?.cancel()
                }
            }
        }
    }
}
