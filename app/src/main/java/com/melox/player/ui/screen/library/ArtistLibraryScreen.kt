package com.melox.player.ui.screen.library

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.LocalGlassSearchQuery
import com.melox.player.ui.component.library.shouldShowLibraryEmptyState

import com.melox.player.ui.component.LocalPageAlphabetIndexPadding
import com.melox.player.ui.component.library.PreserveSortScrollPosition

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import com.melox.player.ui.component.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.melox.player.R
import com.melox.player.data.library.ArtistGroup
import com.melox.player.data.library.ArtistSortConfig
import com.melox.player.data.library.ArtistSortField
import com.melox.player.model.ScanStatus
import com.melox.player.ui.component.library.AlphabetSections
import com.melox.player.ui.component.library.AlphabetSideBar
import com.melox.player.ui.component.library.ArtistListItem
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.melox.player.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.melox.player.ui.component.library.UnindexedScrollBar

@Composable
fun ArtistLibraryScreen(
    displayedArtists: List<ArtistGroup>,
    sectionIndexMap: Map<String, Int>,
    query: String,
    scanStatus: ScanStatus,
    sortConfig: ArtistSortConfig,
    onArtistClick: (ArtistGroup) -> Unit,
    scrollBehavior: ScrollBehavior,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    showIndex: Boolean = true,
) {
    PreserveSortScrollPosition(
        sortKey = sortConfig,
        query = query,
        itemCount = displayedArtists.size,
        scrollState = listState,
    ) {
        listState.requestScrollToItem(
            listState.firstVisibleItemIndex,
            listState.firstVisibleItemScrollOffset,
        )
    }
    val sections = remember(sortConfig.descending) {
        if (sortConfig.descending) AlphabetSections.asReversed() else AlphabetSections
    }

    Box(modifier = modifier.fillMaxSize()) {
        val searchDraft = LocalGlassSearchQuery.current
        val showPlaceholder = displayedArtists.isEmpty() && shouldShowLibraryEmptyState(searchDraft, query)
        val loading = showPlaceholder && scanStatus == ScanStatus.Scanning
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(scrollBehavior = scrollBehavior)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            state = listState,
            contentPadding = contentPadding.adjustPadding(
                top = { it + 12.dp },
                bottom = { it + 12.dp },
            ),
            overscrollEffect = null,
        ) {
            if (showPlaceholder && !loading) {
                item(key = "empty_artist", contentType = "empty") {
                    Box(
                        modifier = Modifier.fillParentMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        MusicLibraryEmptyState(
                            query = query,
                            emptyMessageRes = R.string.artist_empty,
                            icon = MiuixIcons.Symbol.ContactsFill.toImageVector(),
                        )
                    }
                }
            } else {
                items(
                    items = displayedArtists,
                    key = ArtistGroup::key,
                    contentType = { "artist" },
                ) { artist ->
                    ArtistListItem(
                        artist = artist,
                        onClick = { onArtistClick(artist) },
                        artworkTextSpacing = 12.dp,
                    )
                }
            }
        }

        if (loading) LibraryLoadingIndicator()
        val showAlphabetIndex =
            showIndex &&
            displayedArtists.isNotEmpty() &&
            sortConfig.field == ArtistSortField.NAME &&
            query.isBlank()
        if (showAlphabetIndex) {
            AlphabetSideBar(
                contentPadding = LocalPageAlphabetIndexPadding.current,
                sectionIndexMap = sectionIndexMap,
                itemCount = displayedArtists.size,
                scrollStateKey = listState,
                isAtTarget = { targetIndex ->
                    listState.firstVisibleItemIndex == targetIndex &&
                        listState.firstVisibleItemScrollOffset == 0
                },
                scrollToItem = listState::scrollToItem,
                sections = sections,
                canScrollBackward = { listState.canScrollBackward },
                scrollBehavior = scrollBehavior,
                modifier = Modifier
                    .align(Alignment.TopEnd),
            )
        } else if ((showIndex || searchDraft != null) && displayedArtists.isNotEmpty()) {
            UnindexedScrollBar(
                state = listState,
                contentPadding = contentPadding,
                scrollBehavior = scrollBehavior,
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    }
}
