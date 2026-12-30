package com.melox.player.ui.screen.playlist

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.library.gridViewportWidth
import com.melox.player.ui.component.library.playlistGridColumnCount
import com.melox.player.ui.component.library.PlaylistGridHorizontalPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import com.melox.player.ui.component.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.model.LocalPlaylist
import com.melox.player.model.MusicTrack
import com.melox.player.ui.component.OverlayIconDropdownMenu
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import com.melox.player.ui.component.TopAppBar
import com.melox.player.ui.component.PageScaffold
import com.melox.player.ui.component.TopBarBackdrop
import com.melox.player.ui.component.playlist.PlaylistGridItem
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import com.melox.player.ui.component.navigationBackIcon
import com.melox.player.ui.component.topBarIconSize
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.melox.player.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun PlaylistLibraryScreen(
    playlists: List<LocalPlaylist>,
    loaded: Boolean,
    libraryTracks: List<MusicTrack>,
    onImportPlaylist: (String, List<MusicTrack>, LocalPlaylist?) -> Boolean,
    landscape: Boolean,
    bottomContentPadding: Dp,
    onBack: (() -> Unit)?,
    showSettingsEntry: Boolean = false,
    onOpenSettings: () -> Unit = {},
    onCreatePlaylist: () -> Unit,
    onPlaylistClick: (LocalPlaylist) -> Unit,
    onMovePlaylists: (List<String>) -> Boolean,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val layoutDirection = LocalLayoutDirection.current
    val gridState = rememberLazyGridState()
    var draftPlaylists by remember(loaded) { mutableStateOf(playlists) }
    var draggedPlaylistId by remember { mutableStateOf<String?>(null) }
    var baselineIds by remember { mutableStateOf<List<String>?>(null) }
    val currentPlaylists by rememberUpdatedState(playlists)
    val currentOnMovePlaylists by rememberUpdatedState(onMovePlaylists)
    val hapticFeedback = LocalHapticFeedback.current
    val moveEarlierLabel = stringResource(R.string.playlist_move_earlier)
    val moveLaterLabel = stringResource(R.string.playlist_move_later)

    LaunchedEffect(playlists, draggedPlaylistId) {
        if (draggedPlaylistId == null) draftPlaylists = playlists
    }

    fun finishDrag(playlistId: String) {
        if (draggedPlaylistId != playlistId) return
        val orderedIds = draftPlaylists.map(LocalPlaylist::id)
        val sourceUnchanged = baselineIds == currentPlaylists.map(LocalPlaylist::id)
        val changed = orderedIds != baselineIds
        val accepted = sourceUnchanged && (!changed || currentOnMovePlaylists(orderedIds))
        if (accepted && changed) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
        } else {
            draftPlaylists = currentPlaylists
        }
        draggedPlaylistId = null
        baselineIds = null
    }

    PageScaffold(
        topBar = {
            TopBarBackdrop {
                TopAppBar(
                    title = stringResource(R.string.home_playlists_title),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(onClick = { if (draggedPlaylistId == null) onBack() }) {
                                Icon(
                                    imageVector = navigationBackIcon(),
                                    contentDescription = stringResource(R.string.back),
                                    modifier = Modifier.topBarIconSize(),
                                )
                            }
                        } else if (showSettingsEntry) {
                            IconButton(onClick = onOpenSettings) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Settings.toImageVector(),
                                    contentDescription = stringResource(R.string.navigation_settings),
                                    modifier = Modifier.topBarIconSize(),
                                )
                            }
                        }
                    },
                    actions = {
                        val importPlaylist = rememberPlaylistImport(libraryTracks, playlists, onImportPlaylist)
                        OverlayIconDropdownMenu(
                            entry = DropdownEntry(listOf(
                                DropdownItem(
                                    text = stringResource(R.string.playlist_create_title),
                                    onClick = onCreatePlaylist,
                                ),
                                DropdownItem(
                                    text = stringResource(R.string.playlist_import),
                                    summary = stringResource(R.string.playlist_file_formats),
                                    onClick = importPlaylist,
                                ),
                            )),
                            enabled = loaded && draggedPlaylistId == null,
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.More.toImageVector(),
                                contentDescription = stringResource(R.string.playlist_more_actions),
                                modifier = Modifier.topBarIconSize(),
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val viewportWidth = maxWidth
                val columns by remember(landscape, viewportWidth, padding, layoutDirection) {
                    derivedStateOf {
                        playlistGridColumnCount(landscape, padding.gridViewportWidth(viewportWidth, layoutDirection))
                    }
                }
                val gridContentPadding = padding.adjustPadding(
                    start = { it + PlaylistGridHorizontalPadding },
                    top = { it + 12.dp },
                    end = { it + PlaylistGridHorizontalPadding },
                    bottom = { maxOf(it, bottomContentPadding) + 12.dp },
                )
                val reorderState = rememberReorderableLazyGridState(
                    lazyGridState = gridState,
                    scrollThresholdPadding = gridContentPadding,
                ) { from, to ->
                    val fromIndex = draftPlaylists.indexOfFirst { it.id == from.key }
                    val toIndex = draftPlaylists.indexOfFirst { it.id == to.key }
                    if (fromIndex in draftPlaylists.indices && toIndex in draftPlaylists.indices) {
                        draftPlaylists = draftPlaylists.toMutableList().apply {
                            add(toIndex, removeAt(fromIndex))
                        }
                    }
                }
                BackHandler(enabled = reorderState.isAnyItemDragging) {}
                LazyVerticalGrid(
                    state = gridState,
                    userScrollEnabled = !reorderState.isAnyItemDragging,
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEndHaptic()
                        .overScrollVertical(scrollBehavior = scrollBehavior)
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    contentPadding = gridContentPadding,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                    overscrollEffect = null,
                ) {
                    if (!loaded) {
                        item(
                            key = "playlist_library_loading",
                            span = { GridItemSpan(maxLineSpan) },
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                InfiniteProgressIndicator(color = MiuixTheme.colorScheme.onSurface)
                            }
                        }
                    } else if (playlists.isEmpty()) {
                        item(
                            key = "empty_playlist_library",
                            span = { GridItemSpan(maxLineSpan) },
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
                                PlaylistEmptyMessage(
                                    icon = MiuixIcons.Symbol.Item.toImageVector(),
                                    text = stringResource(R.string.playlist_empty),
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = draftPlaylists,
                            key = { _, playlist -> playlist.id },
                        ) { displayedIndex, playlist ->
                            ReorderableItem(state = reorderState, key = playlist.id) { _ ->
                                fun moveBy(offset: Int): Boolean {
                                    if (draggedPlaylistId != null) return false
                                    val source = currentPlaylists
                                    val index = source.indexOfFirst { it.id == playlist.id }
                                    val target = index + offset
                                    if (index !in source.indices || target !in source.indices) return false
                                    val ordered = source.toMutableList().apply {
                                        add(target, removeAt(index))
                                    }
                                    return currentOnMovePlaylists(ordered.map(LocalPlaylist::id))
                                }
                                PlaylistGridItem(
                                    playlist = playlist,
                                    showEmptyArtworkIcon = false,
                                    onClick = {
                                        if (draggedPlaylistId == null) onPlaylistClick(playlist)
                                    },
                                    modifier = Modifier
                                        .longPressDraggableHandle(
                                            onDragStarted = {
                                                hapticFeedback.performHapticFeedback(
                                                    HapticFeedbackType.LongPress,
                                                )
                                                draggedPlaylistId = playlist.id
                                                baselineIds = currentPlaylists.map(LocalPlaylist::id)
                                            },
                                            onDragStopped = { finishDrag(playlist.id) },
                                        )
                                        .semantics {
                                            customActions = buildList {
                                                val draft = draftPlaylists
                                                val index = if (draft.getOrNull(displayedIndex)?.id == playlist.id) {
                                                    displayedIndex
                                                } else {
                                                    draft.indexOfFirst { it.id == playlist.id }
                                                }
                                                if (index > 0) {
                                                    add(CustomAccessibilityAction(moveEarlierLabel) { moveBy(-1) })
                                                }
                                                if (index < draft.lastIndex) {
                                                    add(CustomAccessibilityAction(moveLaterLabel) { moveBy(1) })
                                                }
                                            }
                                        },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlaylistEmptyMessage(
    icon: ImageVector,
    text: String,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.disabledOnSecondaryVariant,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = text,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}
