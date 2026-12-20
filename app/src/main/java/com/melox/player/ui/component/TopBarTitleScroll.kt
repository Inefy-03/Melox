package com.melox.player.ui.component

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import android.view.ViewConfiguration

internal class TopBarTitleScroll {
    var bottomContentHeight: Int = 0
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
            val down = awaitFirstDown(requireUnconsumed = false)
            var up: PointerInputChange? = null
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    up = change
                    break
                }
            }
            val released = up ?: return@awaitEachGesture
            val titleBottom = size.height - titleScroll.bottomContentHeight
            val inTitle = released.position.y >= 0f && released.position.y < titleBottom
            val validTap = inTitle && currentEnabled() &&
                searchPage?.transitionActive != true && searchPage?.isExpanded != true &&
                (released.position - down.position).getDistance() <= configuration.scaledTouchSlop
            if (!validTap) {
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
