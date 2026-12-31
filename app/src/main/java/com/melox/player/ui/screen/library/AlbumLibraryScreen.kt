package com.melox.player.ui.screen.library

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.LocalGlassSearchQuery
import com.melox.player.ui.component.library.shouldShowLibraryEmptyState

import com.melox.player.ui.adaptiveWindowSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import com.melox.player.ui.component.LocalPageAlphabetIndexPadding
import com.melox.player.ui.component.library.PreserveSortScrollPosition

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import com.melox.player.ui.component.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.platform.LocalDensity
import com.melox.player.ui.isMiuixWideLayout
import com.melox.player.ui.component.library.gridViewportWidth
import com.melox.player.ui.component.library.isCompactLandscapeGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.melox.player.R
import com.melox.player.data.library.AlbumGroup
import com.melox.player.data.library.AlbumGridStyle
import com.melox.player.data.library.AlbumSortConfig
import com.melox.player.data.library.AlbumSortField
import com.melox.player.model.ScanStatus
import com.melox.player.ui.component.library.AlphabetSections
import com.melox.player.ui.component.library.AlphabetSideBar
import com.melox.player.ui.component.library.TrackArtwork
import com.melox.player.ui.component.library.responsiveGridColumnCount
import com.melox.player.ui.component.PageCard as Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import com.melox.player.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.melox.player.ui.component.library.UnindexedScrollBar

@Composable
fun AlbumLibraryScreen(
    displayedAlbums: List<AlbumGroup>,
    sectionIndexMap: Map<String, Int>,
    query: String,
    scanStatus: ScanStatus,
    sortConfig: AlbumSortConfig,
    onAlbumClick: (AlbumGroup) -> Unit,
    scrollBehavior: ScrollBehavior,
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    showIndex: Boolean = true,
) {
    PreserveSortScrollPosition(
        sortKey = sortConfig.field to sortConfig.descending,
        query = query,
        itemCount = displayedAlbums.size,
        scrollState = gridState,
        layoutKey = sortConfig.gridStyle,
    ) {
        gridState.requestScrollToItem(
            gridState.firstVisibleItemIndex,
            gridState.firstVisibleItemScrollOffset,
        )
    }
    val supportsIndex = sortConfig.field == AlbumSortField.ALBUM ||
        sortConfig.field == AlbumSortField.ALBUM_ARTIST
    val sections = remember(sortConfig.descending) {
        if (sortConfig.descending) AlphabetSections.asReversed() else AlphabetSections
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val gridContentPadding = contentPadding.adjustPadding(
            start = { it + AlbumGridHorizontalPadding },
            top = { it + 12.dp },
            end = { it + AlbumGridHorizontalPadding },
            bottom = { it + 12.dp },
        )
        val searchDraft = LocalGlassSearchQuery.current
        val showPlaceholder = displayedAlbums.isEmpty() && shouldShowLibraryEmptyState(searchDraft, query)
        val loading = showPlaceholder && scanStatus == ScanStatus.Scanning
        LazyVerticalGrid(
            columns = GridCells.Fixed(
                albumGridColumns(sortConfig.gridStyle, maxWidth, contentPadding),
            ),
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(scrollBehavior = scrollBehavior)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            state = gridState,
            contentPadding = gridContentPadding,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null,
        ) {
            if (showPlaceholder && !loading) {
                item(
                    key = "empty_album",
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "empty",
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(
                                (
                                    maxHeight -
                                        gridContentPadding.calculateTopPadding() -
                                        gridContentPadding.calculateBottomPadding()
                                    ).coerceAtLeast(1.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        MusicLibraryEmptyState(
                            query = query,
                            emptyMessageRes = R.string.album_empty,
                            icon = MiuixIcons.Symbol.Album.toImageVector(),
                        )
                    }
                }
            } else {
                items(
                    items = displayedAlbums,
                    key = AlbumGroup::key,
                    contentType = { sortConfig.gridStyle },
                ) { album ->
                    AlbumGridItem(
                        album = album,
                        gridStyle = sortConfig.gridStyle,
                        onClick = { onAlbumClick(album) },
                    )
                }
            }
        }

        if (loading) LibraryLoadingIndicator()
        val showAlphabetIndex = showIndex && displayedAlbums.isNotEmpty() && supportsIndex && query.isBlank()
        if (showAlphabetIndex) {
            AlphabetSideBar(
                contentPadding = LocalPageAlphabetIndexPadding.current,
                sectionIndexMap = sectionIndexMap,
                itemCount = displayedAlbums.size,
                scrollStateKey = gridState,
                isAtTarget = { targetIndex ->
                    gridState.firstVisibleItemIndex == targetIndex &&
                        gridState.firstVisibleItemScrollOffset == 0
                },
                scrollToItem = gridState::scrollToItem,
                sections = sections,
                canScrollBackward = { gridState.canScrollBackward },
                scrollBehavior = scrollBehavior,
                modifier = Modifier
                    .align(Alignment.TopEnd),
            )
        } else if ((showIndex || searchDraft != null) && displayedAlbums.isNotEmpty()) {
            UnindexedScrollBar(
                state = gridState,
                contentPadding = gridContentPadding,
                scrollBehavior = scrollBehavior,
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    }
}

internal val AlbumGridHorizontalPadding = 16.dp

@Composable
internal fun albumGridColumns(
    gridStyle: AlbumGridStyle,
    maxWidth: Dp,
    contentPadding: PaddingValues,
): Int {
    val window = adaptiveWindowSize()
    val density = LocalDensity.current
    val width = with(density) { window.width.toDp() }
    val height = with(density) { window.height.toDp() }
    val direction = LocalLayoutDirection.current
    val columns by remember(gridStyle, maxWidth, width, height, direction, contentPadding) {
        derivedStateOf {
            albumGridColumnCount(
                gridStyle = gridStyle,
                landscape = width > height || isMiuixWideLayout(width, height),
                navigationRailExpanded = false,
                availableWidth = contentPadding.gridViewportWidth(maxWidth, direction),
                spaciousCells = width > height,
                horizontalPadding = AlbumGridHorizontalPadding * 2,
                compactLandscape = isCompactLandscapeGrid(width, height),
            )
        }
    }
    return columns
}

internal fun albumGridColumnCount(
    gridStyle: AlbumGridStyle,
    landscape: Boolean,
    navigationRailExpanded: Boolean,
    availableWidth: Dp,
    spaciousCells: Boolean = false,
    horizontalPadding: Dp = 40.dp,
    compactLandscape: Boolean = false,
): Int {
    if (!landscape) return gridStyle.columns

    val maximumColumns = when {
        gridStyle == AlbumGridStyle.THREE -> 6
        else -> 5
    }
    val minimumCellWidth = when (gridStyle) {
        AlbumGridStyle.TWO_SMALL -> when {
            !spaciousCells -> 140.dp
            compactLandscape -> 160.dp
            else -> 200.dp
        }
        AlbumGridStyle.THREE -> if (spaciousCells && !compactLandscape) 160.dp else 120.dp
    }
    return responsiveGridColumnCount(
        availableWidth = availableWidth,
        horizontalPadding = horizontalPadding,
        minimumCellWidth = minimumCellWidth,
        minimumColumns = gridStyle.columns,
        maximumColumns = maximumColumns,
    )
}

@Composable
internal fun AlbumGridItem(
    album: AlbumGroup,
    gridStyle: AlbumGridStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cover = album.coverTrack
    when (gridStyle) {
        AlbumGridStyle.TWO_SMALL -> Card(
            modifier = modifier.fillMaxWidth(),
            cornerRadius = 16.dp,
            insideMargin = PaddingValues(
                start = 6.dp,
                top = 6.dp,
                end = 12.dp,
                bottom = 6.dp,
            ),
            pressFeedbackType = PressFeedbackType.Sink,
            onClick = onClick,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackArtwork(
                    contentUri = cover?.contentUri.orEmpty(),
                    dateModifiedEpochSeconds = cover?.dateModifiedEpochSeconds ?: 0L,
                    fileSizeBytes = cover?.fileSizeBytes ?: 0L,
                    size = 54.dp,
                    cornerRadius = 10.dp,
                    showLoadingBackground = true,
                )
                AlbumGridLabels(
                    album = album,
                    gridStyle = gridStyle,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        AlbumGridStyle.THREE -> Card(
            modifier = modifier.fillMaxWidth(),
            cornerRadius = 0.dp,
            insideMargin = PaddingValues(0.dp),
            colors = CardDefaults.defaultColors(
                color = Color.Transparent,
                contentColor = MiuixTheme.colorScheme.onSurface,
            ),
            pressFeedbackType = PressFeedbackType.Sink,
            onClick = onClick,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    TrackArtwork(
                        contentUri = cover?.contentUri.orEmpty(),
                        dateModifiedEpochSeconds = cover?.dateModifiedEpochSeconds ?: 0L,
                        fileSizeBytes = cover?.fileSizeBytes ?: 0L,
                        size = maxWidth,
                        cornerRadius = 18.dp,
                        showLoadingBackground = true,
                    )
                }
                AlbumGridLabels(
                    album = album,
                    gridStyle = gridStyle,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun AlbumGridLabels(
    album: AlbumGroup,
    gridStyle: AlbumGridStyle,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = album.name ?: stringResource(R.string.album_unknown),
            modifier = if (gridStyle == AlbumGridStyle.THREE) {
                Modifier.padding(horizontal = 6.dp)
            } else {
                Modifier
            },
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = album.year?.takeIf { it > 0 }?.let { year ->
                pluralStringResource(
                    R.plurals.album_grid_song_count_with_year,
                    album.tracks.size,
                    album.tracks.size,
                    year,
                )
            } ?: pluralStringResource(
                R.plurals.album_grid_song_count,
                album.tracks.size,
                album.tracks.size,
            ),
            modifier = if (gridStyle == AlbumGridStyle.THREE) {
                Modifier.padding(start = 6.dp, top = 2.dp)
            } else {
                Modifier.padding(top = 2.dp)
            },
            style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
