package com.melox.player.ui.screen.playlist

import com.melox.player.ui.component.filledMusic1
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import android.net.Uri
import android.widget.Toast
import com.melox.player.ui.component.showToast
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.OverlayIconDropdownMenu
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.melox.player.ui.component.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.ui.rememberTaskListState
import com.melox.player.data.playlist.PlaylistFileFormat
import com.melox.player.data.library.ArtistGroup
import com.melox.player.data.library.musicSectionKey
import com.melox.player.data.library.SongSearchFields
import com.melox.player.data.playlist.PlaylistSortConfig
import com.melox.player.data.playlist.PlaylistSortField
import com.melox.player.data.playlist.canonicalPlaylistEntryOrder
import com.melox.player.data.playlist.resolvePlaylistPlaybackSelection
import com.melox.player.data.playlist.resolvePlaylistTracks
import com.melox.player.data.playlist.sortPlaylistTracks
import com.melox.player.model.LocalPlaylist
import com.melox.player.model.MusicTrack
import com.melox.player.model.QueueInsertion
import com.melox.player.ui.component.library.LibrarySearchBar
import com.melox.player.ui.component.library.LibrarySearchButton
import com.melox.player.ui.component.library.publishLibraryBottomSearchAction
import com.melox.player.ui.component.TopAppBar
import com.melox.player.ui.component.TopBarBackdrop
import com.melox.player.ui.component.LocalGlassSearchQuery
import com.melox.player.ui.component.library.shouldShowLibraryEmptyState
import com.melox.player.ui.component.LocalPageAlphabetIndexPadding
import com.melox.player.ui.component.library.rememberSearchTopBarScrollBehavior
import com.melox.player.ui.component.library.AlphabetSections
import com.melox.player.ui.component.library.AlphabetSideBar
import com.melox.player.ui.component.library.ShufflePlayButton
import com.melox.player.ui.component.library.MusicLocationAction
import com.melox.player.ui.component.library.MusicTrackRow
import com.melox.player.ui.component.library.PreserveSortScrollPosition
import com.melox.player.ui.component.library.ResetSearchResultScroll
import com.melox.player.ui.component.library.rememberLibrarySearch
import com.melox.player.ui.component.library.LocalSongListFileNameVisible
import com.melox.player.ui.component.library.SelectionActionsAnimatedContent
import com.melox.player.ui.component.library.SelectionNavigationIconAnimatedContent
import com.melox.player.ui.component.library.TrackActionsOverlay
import com.melox.player.ui.component.library.TrackSelectionActions
import com.melox.player.ui.component.library.UnindexedScrollBar
import com.melox.player.ui.component.library.toggleAllTrackSelection
import com.melox.player.ui.component.library.toggleTrackSelection
import com.melox.player.ui.component.library.trackSlideSelection
import com.melox.player.ui.component.playlist.PlaylistNameDialog
import com.melox.player.ui.component.playlist.PlaylistSortButton
import com.melox.player.ui.component.rememberBlurBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.blur.layerBackdrop as glassLayerBackdrop
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import com.melox.player.ui.component.PageScaffold
import top.yukonga.miuix.kmp.icon.MiuixIcons
import com.melox.player.ui.component.navigationBackIcon
import com.melox.player.ui.component.topBarIconSize
import com.melox.player.ui.component.OverlayDialog
import com.melox.player.ui.component.OverlayDialogActions
import com.melox.player.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

@Composable
fun PlaylistDetailScreen(
    playlist: LocalPlaylist,
    libraryTracks: List<MusicTrack>,
    readableContentUris: Set<String>,
    currentTrackId: Long?,
    artistGroups: List<ArtistGroup>,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    selectionExitRequest: Int,
    onSelectionModeChange: (Boolean) -> Unit,
    onTrackClick: (List<MusicTrack>, Int) -> Unit,
    onShufflePlay: (List<MusicTrack>) -> Unit,
    onAddToQueue: (List<MusicTrack>, QueueInsertion, () -> Unit) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onGoToAlbum: (MusicTrack) -> Unit,
    onGoToArtist: (ArtistGroup) -> Unit,
    onExternalEditReturned: (Long) -> Unit,
    showMusicTagEditor: Boolean,
    showLyricoEditor: Boolean,
    showLunaBeatEditor: Boolean,
    showSaltAudioEditor: Boolean,
    showSaltAudioAnalyzer: Boolean,
    onRename: (String) -> Unit,
    onSetCustomCover: suspend (Uri) -> Boolean,
    onDelete: () -> Unit,
    onRemoveEntries: (Set<String>) -> Unit,
    onMoveEntry: (List<String>) -> Boolean,
    sortConfig: PlaylistSortConfig,
    onSortConfigChange: (PlaylistSortConfig) -> Unit,
    currentTrackContentUri: String? = null,
    miniPlayerTop: Float? = null,
    playerContentBounds: Rect = Rect.Zero,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val message = if (onSetCustomCover(uri)) {
                    R.string.playlist_custom_cover_success
                } else {
                    R.string.playlist_custom_cover_failed
                }
                showToast(context, message, Toast.LENGTH_SHORT)
            }
        }
    }
    val searchDraft = remember(playlist.id) { TextFieldState() }
    var searchVisible by rememberSaveable(playlist.id) { mutableStateOf(false) }
    var searchFocused by remember(playlist.id) { mutableStateOf(false) }
    val scrollBehavior = rememberSearchTopBarScrollBehavior(searchVisible)
    val listState = rememberTaskListState("playlist.${playlist.id}")
    val density = LocalDensity.current
    val resolvedTracks = remember(playlist.entries, libraryTracks, readableContentUris) {
        resolvePlaylistTracks(playlist, libraryTracks, readableContentUris)
    }
    val unavailableDescription = stringResource(R.string.playlist_unavailable)
    val searchFields = SongSearchFields(
        showFileName = LocalSongListFileNameVisible.current,
        unknownTitle = stringResource(R.string.music_unknown_title),
    )
    val persistedDisplayedTracks = remember(resolvedTracks, sortConfig) {
        sortPlaylistTracks(resolvedTracks, sortConfig)
    }
    val exportTracks = remember(persistedDisplayedTracks) { persistedDisplayedTracks.map { it.track } }
    val exportPlaylist = rememberPlaylistExport(playlist.id, playlist.name, exportTracks)
    var selectedEntryIds by remember(playlist.id) {
        mutableStateOf<Set<String>>(emptySet())
    }
    var selectionMode by remember(playlist.id) { mutableStateOf(false) }
    var selectedTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var showRename by rememberSaveable(playlist.id) { mutableStateOf(false) }
    var showDelete by rememberSaveable(playlist.id) { mutableStateOf(false) }
    var showRemoveSelectedConfirm by rememberSaveable(playlist.id) {
        mutableStateOf(false)
    }
    var customDraftTracks by remember(playlist.id, sortConfig) {
        mutableStateOf(persistedDisplayedTracks)
    }
    var draggedEntryId by remember(playlist.id) { mutableStateOf<String?>(null) }
    var dragBaselineEntryIds by remember(playlist.id) {
        mutableStateOf<List<String>?>(null)
    }
    var reorderScrollTopPadding by remember { mutableStateOf(0.dp) }
    var reorderScrollBottomPadding by remember { mutableStateOf(0.dp) }
    val reorderEnabled =
        selectionMode && sortConfig.field == PlaylistSortField.CUSTOM && !searchVisible
    val currentOnMoveEntry by rememberUpdatedState(onMoveEntry)
    val currentCanonicalEntryIds by rememberUpdatedState(
        remember(playlist.entries) { playlist.entries.map { entry -> entry.id } },
    )
    val currentPersistedDisplayedTracks by rememberUpdatedState(persistedDisplayedTracks)
    val hapticFeedback = LocalHapticFeedback.current
    val playlistReorderState = rememberReorderableLazyListState(
        lazyListState = listState,
        scrollThresholdPadding = PaddingValues(
            top = reorderScrollTopPadding,
            bottom = reorderScrollBottomPadding,
        ),
    ) { from, to ->
        val fromIndex = customDraftTracks.indexOfFirst { item -> item.entry.id == from.key }
        val toIndex = customDraftTracks.indexOfFirst { item -> item.entry.id == to.key }
        if (fromIndex in customDraftTracks.indices && toIndex in customDraftTracks.indices) {
            customDraftTracks = customDraftTracks.toMutableList().apply {
                add(toIndex, removeAt(fromIndex))
            }
        }
    }
    val isDragging = reorderEnabled && playlistReorderState.isAnyItemDragging
    val displayedTracks = if (sortConfig.field == PlaylistSortField.CUSTOM) {
        customDraftTracks
    } else {
        persistedDisplayedTracks
    }
    val canShuffle = remember(displayedTracks) { displayedTracks.any { it.available } }
    val currentIndex = remember(displayedTracks, currentTrackContentUri) {
        if (currentTrackContentUri == null) -1 else displayedTracks.indexOfFirst { item ->
            item.available && item.track.contentUri == currentTrackContentUri
        }
    }
    val showAlphabetIndex = displayedTracks.isNotEmpty() &&
        (sortConfig.field == PlaylistSortField.TITLE ||
            sortConfig.field == PlaylistSortField.FILE_NAME)
    val locateTop = miniPlayerTop?.takeIf {
        currentIndex >= 0 && !selectionMode && playerContentBounds.width > 0f
    }
    val locateActionVisible = locateTop != null
    val locateBottomPadding = locateTop?.let {
        with(density) {
            (playerContentBounds.bottom - it).coerceAtLeast(0f).toDp()
        } + 12.dp + ButtonDefaults.MinHeight
    } ?: 0.dp
    val displayedEntryIds = remember(displayedTracks) { displayedTracks.map { item -> item.entry.id } }
    PreserveSortScrollPosition(sortConfig, "", displayedTracks.size, listState) {
        listState.requestScrollToItem(
            listState.firstVisibleItemIndex,
            listState.firstVisibleItemScrollOffset,
        )
    }
    val sectionIndexMap = remember(displayedTracks, sortConfig.field) {
        if (
            sortConfig.field == PlaylistSortField.TITLE ||
            sortConfig.field == PlaylistSortField.FILE_NAME
        ) {
            buildMap {
                displayedTracks.forEachIndexed { index, item ->
                    val section = when (sortConfig.field) {
                        PlaylistSortField.FILE_NAME -> {
                            musicSectionKey(item.track.fileName)
                        }

                        else -> item.track.titleSectionKey
                    }
                    putIfAbsent(section, index)
                }
            }
        } else {
            emptyMap()
        }
    }
    val sections = remember(sortConfig.descending) {
        if (sortConfig.descending) AlphabetSections.asReversed() else AlphabetSections
    }

    fun finishDraggedEntry(activeEntryId: String) {
        if (draggedEntryId != activeEntryId) return
        val baselineEntryIds = dragBaselineEntryIds
        val orderedEntryIds = canonicalPlaylistEntryOrder(
            displayedEntryIds = customDraftTracks.map { item -> item.entry.id },
            descending = sortConfig.descending,
        )
        val sourceUnchanged = baselineEntryIds != null &&
            baselineEntryIds == currentCanonicalEntryIds
        val positionChanged = baselineEntryIds != null && orderedEntryIds != baselineEntryIds
        val accepted = when {
            !sourceUnchanged -> false
            orderedEntryIds == baselineEntryIds -> true
            else -> currentOnMoveEntry(orderedEntryIds)
        }
        if (accepted && positionChanged) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
        }
        if (!accepted || orderedEntryIds == baselineEntryIds) {
            customDraftTracks = currentPersistedDisplayedTracks
        }
        draggedEntryId = null
        dragBaselineEntryIds = null
    }

    LaunchedEffect(persistedDisplayedTracks, sortConfig.field) {
        if (!isDragging && sortConfig.field == PlaylistSortField.CUSTOM) {
            customDraftTracks = persistedDisplayedTracks
        }
    }
    LaunchedEffect(displayedEntryIds) {
        if (selectedEntryIds.isEmpty()) return@LaunchedEffect
        val retainedSelection = selectedEntryIds intersect displayedEntryIds.toSet()
        if (retainedSelection != selectedEntryIds) {
            selectedEntryIds = retainedSelection
        }
    }
    LaunchedEffect(selectionMode) {
        onSelectionModeChange(selectionMode)
    }
    LaunchedEffect(selectionExitRequest) {
        if (selectionMode && !isDragging) {
            selectedEntryIds = emptySet()
            selectionMode = false
        }
    }
    BackHandler(enabled = selectionMode && !searchVisible) {
        if (!isDragging) {
            selectedEntryIds = emptySet()
            selectionMode = false
        }
    }

    PageScaffold(
        hasAlphabetIndex = true,
        topBar = {
            TopBarBackdrop {
                TopAppBar(
                    title = if (selectionMode) {
                        if (selectedEntryIds.isEmpty()) {
                            stringResource(R.string.selection_choose_songs)
                        } else {
                            stringResource(
                                R.string.selection_selected_count,
                                selectedEntryIds.size,
                            )
                        }
                    } else {
                        playlist.name
                    },
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        SelectionNavigationIconAnimatedContent(
                            selectionMode = selectionMode,
                            onCloseSelection = {
                                if (!isDragging) {
                                    selectedEntryIds = emptySet()
                                    selectionMode = false
                                }
                            },
                            defaultNavigationIcon = {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    IconButton(onClick = onBack) {
                                        Icon(
                                            imageVector = navigationBackIcon(),
                                            contentDescription = stringResource(R.string.back),
                                            modifier = Modifier.topBarIconSize(),
                                        )
                                    }
                                    if (canShuffle) {
                                        ShufflePlayButton(
                                            enabled = !isDragging,
                                            onClick = {
                                                onShufflePlay(
                                                    displayedTracks.filter { it.available }.map { it.track },
                                                )
                                            },
                                        )
                                    }
                                }
                            },
                        )
                    },
                    actions = {
                        val toggleSearch = {
                            searchVisible = !searchVisible
                            searchFocused = searchVisible
                        }
                        val searchInBottomBar = publishLibraryBottomSearchAction(
                            visible = searchVisible,
                            onClick = toggleSearch,
                        )
                        SelectionActionsAnimatedContent(
                            selectionMode = selectionMode,
                            selectionActions = {
                                TrackSelectionActions(
                                    allSelected = displayedEntryIds.isNotEmpty() &&
                                        selectedEntryIds.containsAll(displayedEntryIds),
                                    actionEnabled = selectedEntryIds.isNotEmpty(),
                                    enabled = !isDragging,
                                    onToggleAll = {
                                        if (!isDragging) {
                                            selectedEntryIds = toggleAllTrackSelection(
                                                selectedEntryIds,
                                                displayedEntryIds,
                                            )
                                        }
                                    },
                                    onAction = {
                                        if (selectedEntryIds.isNotEmpty()) {
                                            showRemoveSelectedConfirm = true
                                        }
                                    },
                                )
                            },
                            defaultActions = {
                                LibrarySearchButton(
                                    visible = searchVisible,
                                    onClick = toggleSearch,
                                    available = !searchInBottomBar,
                                )
                                PlaylistSortButton(
                                    config = sortConfig,
                                    onConfigChange = onSortConfigChange,
                                )
                                PlaylistActionsButton(
                                    onRename = { showRename = true },
                                    onCustomCover = {
                                        coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    onDelete = { showDelete = true },
                                    onExport = exportPlaylist,
                                )
                            },
                        )
                    },
                    bottomContent = {
                        LibrarySearchBar(
                            visible = searchVisible,
                            focused = searchFocused,
                            queryState = searchDraft,
                            label = stringResource(R.string.search_hint),
                            onFocusedChange = { searchFocused = it },
                            onVisibleChange = { visible ->
                                searchVisible = visible
                                if (!visible) {
                                    searchFocused = false
                                }
                            },
                        )
                    },
                )
            }
        },
    ) { padding ->
        val searchQuery = LocalGlassSearchQuery.current
        val selectionAllowed = searchQuery == null
        val locationVisible = selectionAllowed && locateActionVisible
        var locationContentComposed by remember { mutableStateOf(false) }
        var locationCaptureCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
        val locationBackdrop = if (locationVisible || locationContentComposed) {
            rememberBlurBackdrop(captureCoordinates = { locationCaptureCoordinates })
        } else null
        val selectingTracks = selectionAllowed && selectionMode
        val songs = rememberLibrarySearch(
            displayedTracks, searchDraft, searchQuery, searchFields, matchedQueue = true,
        ) { item, keyword -> searchFields.match(item.track, keyword) }
        val resultTracks = songs.displayed
        val playbackTracks = songs.queue
        val contentListState = if (searchQuery == null) listState else {
            val searchListState = rememberLazyListState()
            ResetSearchResultScroll(songs.query, searchListState)
            searchListState
        }
        val indexBottomPadding = maxOf(
            padding.calculateBottomPadding(),
            bottomContentPadding,
        )
        if (selectionAllowed) {
            SideEffect {
                reorderScrollTopPadding = padding.calculateTopPadding()
                reorderScrollBottomPadding = indexBottomPadding
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .then(locationBackdrop?.let {
                        Modifier.onGloballyPositioned { coordinates -> locationCaptureCoordinates = coordinates }.glassLayerBackdrop(it)
                    } ?: Modifier)
                    .trackSlideSelection(
                        scrollBehavior = scrollBehavior,
                        state = contentListState, padding = padding, items = resultTracks,
                        itemKey = { it.entry.id }, selectionKey = { it.entry.id },
                        selecting = selectingTracks, selected = selectedEntryIds,
                        onChange = if (selectionAllowed && !isDragging) ({ selectedEntryIds = it }) else null,
                    )
                    .scrollEndHaptic()
                    .overScrollVertical(scrollBehavior = scrollBehavior)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                state = contentListState,
                userScrollEnabled = !isDragging,
                contentPadding = padding.adjustPadding(
                    top = { it + 12.dp },
                    bottom = { maxOf(it, bottomContentPadding, locateBottomPadding) + 12.dp },
                ),
                overscrollEffect = null,
            ) {
                if (resultTracks.isEmpty() && shouldShowLibraryEmptyState(searchQuery, songs.query)) {
                    item(key = "empty_playlist_detail") {
                        Box(
                            modifier = Modifier.fillParentMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            PlaylistEmptyMessage(
                                icon = filledMusic1,
                                text = stringResource(
                                    if (selectionAllowed) R.string.playlist_detail_empty else R.string.no_search_results,
                                ),
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = resultTracks,
                        key = { _, item -> item.entry.id },
                    ) { _, item ->
                        val entryId = item.entry.id
                        val rowContent: @Composable (Modifier) -> Unit = { rowModifier ->
                            MusicTrackRow(
                                track = item.track,
                                isCurrent = item.available && item.track.id == currentTrackId,
                                onClick = {
                                    if (!isDragging) {
                                        if (selectingTracks) {
                                            selectedEntryIds = toggleTrackSelection(
                                                selectedEntryIds,
                                                entryId,
                                            )
                                        } else {
                                            resolvePlaylistPlaybackSelection(
                                                displayedTracks = playbackTracks,
                                                selectedEntryId = entryId,
                                            )?.let { (tracks, startIndex) ->
                                                onTrackClick(tracks, startIndex)
                                            }
                                        }
                                    }
                                },
                                onMoreClick = { selectedTrack = item.track },
                                enabled = item.available,
                                moreActionEnabled = item.available,
                                descriptionOverride = unavailableDescription.takeUnless { item.available },
                                selectionMode = selectingTracks,
                                selected = entryId in selectedEntryIds,
                                onLongClick = if (selectionAllowed) {
                                    {
                                        selectedTrack = null
                                        selectionMode = true
                                        selectedEntryIds += entryId
                                    }
                                } else null,
                                modifier = rowModifier.fillMaxWidth(),
                            )
                        }
                        if (selectionAllowed && reorderEnabled) {
                            ReorderableItem(
                                state = playlistReorderState,
                                key = entryId,
                                animateItemModifier = Modifier.animateItem(
                                    fadeInSpec = null,
                                    placementSpec = spring(),
                                    fadeOutSpec = null,
                                ),
                            ) { _ ->
                                rowContent(
                                    Modifier.longPressDraggableHandle(
                                        onDragStarted = {
                                            hapticFeedback.performHapticFeedback(
                                                HapticFeedbackType.LongPress,
                                            )
                                            draggedEntryId = entryId
                                            dragBaselineEntryIds = currentCanonicalEntryIds
                                        },
                                        onDragStopped = { finishDraggedEntry(entryId) },
                                    ),
                                )
                            }
                        } else {
                            rowContent(Modifier)
                        }
                    }
                }
            }

            if (selectionAllowed && showAlphabetIndex) {
                AlphabetSideBar(
                    contentPadding = LocalPageAlphabetIndexPadding.current,
                    sectionIndexMap = sectionIndexMap,
                    itemCount = displayedTracks.size,
                    scrollStateKey = contentListState,
                    isAtTarget = { targetIndex ->
                        contentListState.firstVisibleItemIndex == targetIndex &&
                            contentListState.firstVisibleItemScrollOffset == 0
                    },
                    scrollToItem = contentListState::scrollToItem,
                    sections = sections,
                    canScrollBackward = { contentListState.canScrollBackward },
                    scrollBehavior = scrollBehavior,
                    modifier = Modifier
                        .align(Alignment.TopEnd),
                )
            } else if (resultTracks.isNotEmpty()) {
                UnindexedScrollBar(
                    state = contentListState,
                    contentPadding = padding,
                    scrollBehavior = scrollBehavior,
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            }
            MusicLocationAction(
                visible = locationVisible,
                onContentComposed = { locationContentComposed = it },
                currentIndex = currentIndex,
                listState = contentListState,
                scrollBehavior = scrollBehavior,
                miniPlayerTop = miniPlayerTop,
                contentPadding = padding,
                backdrop = locationBackdrop,
                alphabetIndexVisible = showAlphabetIndex,
            )
        }
    }

    PlaylistNameDialog(
        show = showRename,
        title = stringResource(R.string.playlist_rename_title),
        initialName = playlist.name,
        requestFocusOnShow = true,
        onDismiss = { showRename = false },
        onConfirm = { name ->
            onRename(name)
            showRename = false
        },
    )
    TrackActionsOverlay(
        track = selectedTrack,
        onDismiss = { selectedTrack = null },
        onAddToQueue = onAddToQueue,
        onAddToPlaylist = onAddToPlaylist,
        onGoToAlbum = onGoToAlbum,
        artistGroups = artistGroups,
        onGoToArtist = onGoToArtist,
        onExternalEditReturned = onExternalEditReturned,
        showMusicTagEditor = showMusicTagEditor,
        showLyricoEditor = showLyricoEditor,
        showLunaBeatEditor = showLunaBeatEditor,
        showSaltAudioEditor = showSaltAudioEditor,
        showSaltAudioAnalyzer = showSaltAudioAnalyzer,
    )
    OverlayDialog(
        show = showRemoveSelectedConfirm,
        title = stringResource(R.string.playlist_remove_selected_title),
        summary = stringResource(
            R.string.playlist_remove_selected_message,
            selectedEntryIds.size,
        ),
        enableWindowDim = true,
        onDismissRequest = { showRemoveSelectedConfirm = false },
    ) {
        OverlayDialogActions(
            dismissText = stringResource(R.string.playlist_remove_selected_cancel),
            confirmText = stringResource(R.string.playlist_remove_selected_confirm),
            onDismiss = { showRemoveSelectedConfirm = false },
            onConfirm = {
                val entryIds = selectedEntryIds
                showRemoveSelectedConfirm = false
                if (entryIds.isNotEmpty()) {
                    onRemoveEntries(entryIds)
                    selectedEntryIds = emptySet()
                    selectionMode = false
                }
            },
            confirmRole = GlassDialogButtonRole.Destructive,
        )
    }
    OverlayDialog(
        show = showDelete,
        title = stringResource(R.string.playlist_delete_title),
        summary = stringResource(R.string.playlist_delete_message, playlist.name),
        enableWindowDim = true,
        onDismissRequest = { showDelete = false },
    ) {
        OverlayDialogActions(
            dismissText = stringResource(R.string.clear_queue_confirm_cancel),
            confirmText = stringResource(R.string.clear_queue_confirm_confirm),
            onDismiss = { showDelete = false },
            onConfirm = {
                showDelete = false
                onDelete()
            },
            confirmRole = GlassDialogButtonRole.Destructive,
        )
    }
}

@Composable
private fun RowScope.PlaylistActionsButton(
    onRename: () -> Unit,
    onCustomCover: () -> Unit,
    onDelete: () -> Unit,
    onExport: (PlaylistFileFormat) -> Unit,
) {
    OverlayIconDropdownMenu(
        entries = listOf(
            DropdownEntry(listOf(
                DropdownItem(text = stringResource(R.string.playlist_rename), onClick = onRename),
                DropdownItem(text = stringResource(R.string.playlist_custom_cover), onClick = onCustomCover),
                DropdownItem(text = stringResource(R.string.playlist_delete), onClick = onDelete),
            )),
            DropdownEntry(listOf(
                DropdownItem(
                    text = stringResource(R.string.playlist_export),
                    children = PlaylistFileFormat.entries.map { format ->
                        DropdownItem(
                            text = if (format == PlaylistFileFormat.TXT_DETAILS) {
                                stringResource(R.string.playlist_export_txt_details)
                            } else format.name,
                            onClick = { onExport(format) },
                        )
                    },
                ),
            )),
        ),
        collapseOnSelection = true,
    ) {
        Icon(MiuixIcons.Symbol.More.toImageVector(), stringResource(R.string.playlist_more_actions), Modifier.topBarIconSize())
    }
}
