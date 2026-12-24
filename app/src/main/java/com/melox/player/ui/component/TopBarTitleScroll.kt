package com.melox.player.ui.component

import android.view.HapticFeedbackConstants
import android.view.ViewConfiguration
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ScrollBehavior

internal class TopBarTitleScroll {
    var bottomContentHeight: Int = 0
    private var controlDown: PointerInputChange? = null

    fun noteControlDown(down: PointerInputChange) {
        controlDown = down
    }

    fun isControlDown(down: PointerInputChange): Boolean =
        controlDown?.let { it.id == down.id && it.uptimeMillis == down.uptimeMillis } == true
}

internal fun Modifier.excludeTopBarControlsFromTitleTap(titleScroll: TopBarTitleScroll?): Modifier =
    if (titleScroll == null) this else pointerInput(titleScroll) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.position.x >= 0f && down.position.x < size.width &&
                down.position.y >= 0f && down.position.y < size.height
            ) {
                titleScroll.noteControlDown(down)
            }
        }
    }

@Composable
internal fun rememberTopBarTitleScroll(): TopBarTitleScroll? {
    val indexedPage = LocalAlphabetIndexTopBarHeight.current != null
    return remember(indexedPage) { if (indexedPage) TopBarTitleScroll() else null }
}

@Composable
internal fun Modifier.doubleTapTitleToScroll(
    titleScroll: TopBarTitleScroll?,
    behavior: ScrollBehavior?,
    enabled: () -> Boolean,
): Modifier {
    val content = LocalTopBarScrollContent.current
    if (titleScroll == null || content == null || behavior == null) return this
    val searchPage = LocalGlassSearchPage.current
    val scope = rememberCoroutineScope()
    val currentEnabled by rememberUpdatedState(enabled)
    val view = LocalView.current
    return pointerInput(titleScroll, content, behavior, searchPage, view) {
        val configuration = ViewConfiguration.get(view.context)
        val doubleTapTimeout = ViewConfiguration.getDoubleTapTimeout().toLong()
        val doubleTapSlop = configuration.scaledDoubleTapSlop.toFloat()
        var previousUpTime = Long.MIN_VALUE
        var previousUpPosition = Offset.Unspecified
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            val titleBottom = size.height - titleScroll.bottomContentHeight
            val canStart = !titleScroll.isControlDown(down) && down.position.y >= 0f &&
                down.position.y < titleBottom && currentEnabled() &&
                searchPage?.transitionActive != true && searchPage?.isExpanded != true
            if (!canStart) {
                previousUpTime = Long.MIN_VALUE
                return@awaitEachGesture
            }
            // Miuix consumes plain bar taps too. Track movement and the original control slot
            // instead of interpreting consumption by the bar as a button click.
            var released: PointerInputChange? = null
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                if (event.changes.any { it.id != down.id && it.pressed }) break
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if ((change.position - down.position).getDistance() > configuration.scaledTouchSlop) break
                if (!change.pressed) {
                    released = change
                    break
                }
            }
            if (released == null || released.position.y < 0f || released.position.y >= titleBottom ||
                !currentEnabled() || searchPage?.transitionActive == true || searchPage?.isExpanded == true
            ) {
                previousUpTime = Long.MIN_VALUE
                return@awaitEachGesture
            }
            val isDoubleTap = previousUpTime != Long.MIN_VALUE &&
                released.uptimeMillis - previousUpTime in 0..doubleTapTimeout &&
                (released.position - previousUpPosition).getDistance() <= doubleTapSlop
            if (isDoubleTap) {
                previousUpTime = Long.MIN_VALUE
                scope.launch {
                    if (content.scrollToTop(behavior)) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
            } else {
                previousUpTime = released.uptimeMillis
                previousUpPosition = released.position
            }
        }
    }
}
