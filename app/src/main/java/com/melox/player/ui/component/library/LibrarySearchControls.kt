package com.melox.player.ui.component.library

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.melox.player.R
import com.melox.player.data.library.SearchMatch
import com.melox.player.data.library.rankSearchResults
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import com.melox.player.ui.component.GlassTopBarButtonVisibility
import com.melox.player.ui.component.LocalGlassSearchPage
import com.melox.player.ui.component.publishBottomSearchAction
import com.melox.player.ui.component.registerGlassSearchSession
import com.melox.player.ui.navigation.LocalOrdinaryBackDispatcherOwner
import com.melox.player.ui.navigation.LocalPageBackEnabled
import com.melox.player.ui.navigation.LocalWindowBackDispatcherOwner
import top.yukonga.miuix.kmp.icon.MiuixIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

internal fun shouldShowLibraryEmptyState(draft: String?, resultQuery: String): Boolean =
    draft == null || (resultQuery.isNotBlank() && draft.trim() == resultQuery.trim())

internal class LibrarySearchResult<T>(
    val query: String,
    val displayed: List<T>,
    val queue: List<T>,
)

internal suspend fun <T> prepareLibrarySearch(
    items: List<T>,
    query: String,
    matchedQueue: Boolean,
    match: (T, String) -> SearchMatch,
): LibrarySearchResult<T> = withContext(Dispatchers.Default) {
    if (query.isBlank()) return@withContext LibrarySearchResult("", emptyList(), emptyList())
    val queue = if (matchedQueue) mutableListOf<T>() else null
    var index = 0
    val displayed = items.rankSearchResults(query) { item, keyword ->
        if ((index++ and 127) == 0) ensureActive()
        val rank = match(item, keyword)
        if (rank != SearchMatch.NONE) queue?.add(item)
        rank
    }
    LibrarySearchResult(query, displayed, queue ?: items)
}

@Composable
internal fun <T> rememberLibrarySearch(
    items: List<T>,
    editor: TextFieldState,
    draft: String?,
    fields: Any?,
    matchedQueue: Boolean = false,
    match: (T, String) -> SearchMatch,
): LibrarySearchResult<T> {
    if (draft == null) return remember(items) { LibrarySearchResult("", items, items) }
    val empty = remember { LibrarySearchResult<T>("", emptyList(), emptyList()) }
    var result by remember(items, editor, fields, matchedQueue) { mutableStateOf(empty) }
    LaunchedEffect(items, editor, fields, matchedQueue) {
        snapshotFlow { editor.text.toString() }.collectLatest { query ->
            if (query.isBlank()) {
                result = empty
                return@collectLatest
            }
            val prepared = prepareLibrarySearch(items, query, matchedQueue, match)
            if (editor.text.toString() == query) result = prepared
        }
    }
    return if (draft.isBlank()) empty else result
}

@Composable
internal fun publishLibraryBottomSearchAction(
    visible: Boolean,
    contentDescription: String = stringResource(R.string.music_search_hint),
    bottomActionActive: Boolean = true,
    onClick: () -> Unit,
): Boolean = publishBottomSearchAction(
    active = bottomActionActive,
    expanded = visible || LocalGlassSearchPage.current?.transitionActive == true,
    searchOpen = visible,
    label = contentDescription,
    enabled = true,
    onClick = onClick,
)

@Composable
internal fun LibrarySearchButton(
    visible: Boolean,
    contentDescription: String = stringResource(R.string.music_search_hint),
    onClick: () -> Unit,
    available: Boolean = true,
) {
    GlassTopBarButtonVisibility(available) {
        IconButton(
            onClick = onClick,
            holdDownState = visible,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                contentDescription = contentDescription,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibrarySearchBar(
    visible: Boolean,
    focused: Boolean,
    queryState: TextFieldState,
    label: String,
    onFocusedChange: (Boolean) -> Unit,
    onVisibleChange: (Boolean) -> Unit,
    backEnabled: Boolean = true,
    onBackRequest: (() -> Unit)? = null,
) {
    if (LocalGlassSearchPage.current == null) return
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val ordinaryBackOwner = LocalOrdinaryBackDispatcherOwner.current
    val searchBackOwner = LocalWindowBackDispatcherOwner.current.takeIf { onBackRequest != null }
        ?: ordinaryBackOwner
        ?: checkNotNull(LocalNavigationEventDispatcherOwner.current)
    val searchActive = backEnabled && LocalPageBackEnabled.current
    val ordinaryBackEnabled = onBackRequest == null && visible && searchActive &&
        ordinaryBackOwner != null &&
        lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    // Activity 1.13 otherwise registers BackHandler in the disabled entry dispatcher.
    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides searchBackOwner) {
        BackHandler(enabled = ordinaryBackEnabled) {
            onVisibleChange(false)
        }
    }
    registerGlassSearchSession(
        visible, searchActive, queryState, label, focused, onFocusedChange,
    ) { onVisibleChange(false) }
}

internal fun shouldClearSearchFocusAfterImeDismissed(
    searchFocused: Boolean,
    imeVisible: Boolean,
    imeWasVisible: Boolean,
): Boolean = searchFocused && imeWasVisible && !imeVisible
