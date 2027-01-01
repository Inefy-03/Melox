package com.melox.player.ui

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.text.input.rememberTextFieldState
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.widget.Toast
import com.melox.player.ui.component.showToast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import android.view.WindowManager
import com.melox.player.MainActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.State
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melox.player.model.isDuetForMedia
import com.melox.player.R
import com.melox.player.ui.component.*
import com.melox.player.data.library.AlbumGroup
import com.melox.player.data.library.searchMatch
import com.melox.player.data.library.SongSearchFields
import com.melox.player.data.library.MusicSortConfig
import com.melox.player.data.library.MusicSortField
import com.melox.player.data.library.AlbumSortConfig
import com.melox.player.data.library.AlbumSortField
import com.melox.player.data.library.AlbumGridStyle
import com.melox.player.data.library.ArtistGroup
import com.melox.player.data.library.ArtistSortConfig
import com.melox.player.data.library.ArtistSortField
import com.melox.player.data.library.FolderSortConfig
import com.melox.player.data.library.INTERNAL_STORAGE_ROOT
import com.melox.player.data.library.internalStorageDirectoryTrail
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.basic.BreadcrumbItem
import com.melox.player.data.library.FolderSortField
import com.melox.player.ui.viewmodel.forPresentation
import com.melox.player.ui.viewmodel.withHiddenFolders
import com.melox.player.model.BottomBarStyle
import com.melox.player.model.normalizeCustomBackgroundDimPercent
import com.melox.player.model.BottomBarTab
import com.melox.player.model.VISIBLE_BOTTOM_BAR_TABS
import com.melox.player.model.resolveSettingsEntryPage
import com.melox.player.model.DynamicColorSource
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.model.usesDarkPlaybackBackground
import com.melox.player.model.ScanStatus
import com.melox.player.model.MusicTrack
import com.melox.player.ui.component.animation.InteractiveHighlight
import com.melox.player.ui.component.playback.playerSheetBarAlpha
import com.melox.player.ui.component.playback.playerSheetMiniContentAlpha
import com.melox.player.ui.component.GlassMenuLayer
import com.melox.player.ui.component.LocalGlassMenus
import com.melox.player.ui.component.GlassMenuEntry
import com.melox.player.ui.component.LocalBottomSheetBlurBackdrop
import com.melox.player.ui.component.LocalRootOverlayBackdropConsumers
import com.melox.player.ui.component.captureRootOverlayBackdrop
import com.melox.player.ui.component.LocalTopBarBlurSettings
import com.melox.player.ui.component.LocalCustomPageBackground
import com.melox.player.ui.component.LocalCustomBackgroundBlurRadius
import com.melox.player.ui.component.LocalCustomBackgroundDimAlpha
import com.melox.player.ui.component.LocalPageCardBlurRadius
import com.melox.player.ui.component.pageCardBlurRadius
import com.melox.player.ui.component.LocalPageCardSurfaceAlpha
import com.melox.player.ui.component.pageCardSurfaceAlpha
import com.melox.player.ui.component.LocalRootPageWallpaperFixed
import com.melox.player.ui.component.FixedPageBackgroundHost
import com.melox.player.ui.component.trackFixedWallpaperMotion
import com.melox.player.ui.component.rememberCustomPageBackground
import com.melox.player.ui.component.customWallpaperBlurRadius
import com.melox.player.ui.component.customPageBackground
import com.melox.player.ui.component.rootPageContainerColor
import com.melox.player.ui.component.TopBarBlurSettings
import com.melox.player.ui.component.rememberBlurBackdrop
import com.melox.player.ui.component.library.LibrarySearchBar
import com.melox.player.ui.component.library.rememberLibrarySearch
import com.melox.player.ui.component.library.LibrarySearchButton
import com.melox.player.ui.component.library.publishLibraryBottomSearchAction
import com.melox.player.ui.component.library.LibraryViewButton
import com.melox.player.ui.component.LocalGlassTopBackdrop
import com.melox.player.ui.component.LocalAlphabetIndexBottomPadding
import com.melox.player.ui.component.library.MusicSortButton
import com.melox.player.ui.component.library.SelectionActionsAnimatedContent
import com.melox.player.ui.component.library.SelectionNavigationIconAnimatedContent
import com.melox.player.ui.component.library.ShufflePlayButton
import com.melox.player.ui.component.library.rememberSearchTopBarScrollBehavior
import com.melox.player.ui.component.library.shouldClearSearchFocusAfterImeDismissed
import com.melox.player.ui.component.library.AddSelectedTracksActions
import com.melox.player.ui.component.library.extractArtworkColor
import com.melox.player.ui.component.library.rememberArtworkColor
import com.melox.player.ui.component.library.normalizeArtworkTargetSize
import com.melox.player.ui.component.library.prefetchArtwork
import com.melox.player.model.CoverShape
import com.melox.player.model.PlaybackColorStyle
import com.melox.player.model.withTrackMetadata
import com.melox.player.ui.component.playback.rememberPlaybackArtworkTransitions
import com.melox.player.ui.component.library.AlbumSortButton
import com.melox.player.ui.component.library.ArtistSortButton
import com.melox.player.ui.component.library.FolderSortButton
import com.melox.player.ui.component.library.handleSongListTrackClick
import com.melox.player.ui.component.playlist.PlaylistNameDialog
import com.melox.player.ui.component.playlist.PlaylistPickerOverlay
import com.melox.player.ui.component.playback.playerNavigationOffset
import com.melox.player.ui.component.playback.miniPlayerHeight
import com.melox.player.ui.component.playback.miniPlayerArtworkCornerRadius
import com.melox.player.ui.component.playback.PLAYER_FULL_ARTWORK_REQUEST_SIZE
import com.melox.player.ui.component.playback.PlayerSheetArtworkOverlay
import com.melox.player.ui.component.playback.PlayerSheetContentOverlay
import com.melox.player.ui.component.playback.PlayerSheetDragInputOverlay
import com.melox.player.ui.component.playback.PlayerSheetMiniControlsInputOverlay
import com.melox.player.ui.component.playback.sharedArtworkTargetIsOnscreen
import com.melox.player.ui.component.playback.playerSheetUsesFullPlayerStatusBar
import com.melox.player.ui.component.playback.playerSheetResidentHostTranslationY
import com.melox.player.ui.component.playback.rememberDynamicFlowBackgroundState
import com.melox.player.ui.component.playback.rememberPlaybackArtworkResource
import com.melox.player.ui.component.playback.rememberPlayerSheetTransitionState
import com.melox.player.ui.navigation.PredictiveNavDisplay
import com.melox.player.data.library.sortAlbums
import com.melox.player.data.library.sortArtists
import com.melox.player.data.library.sortFolders
import com.melox.player.ui.navigation.ImmediateNavigationTransition
import com.melox.player.ui.screen.library.LibraryOverviewScreen
import com.melox.player.ui.screen.library.LibraryTabs
import com.melox.player.ui.navigation.secondaryPageEnterMotion
import com.melox.player.ui.screen.library.MusicListScreen
import com.melox.player.ui.screen.library.AlbumDetailScreen
import com.melox.player.ui.screen.library.AlbumLibraryScreen
import com.melox.player.ui.screen.library.ArtistDetailScreen
import com.melox.player.ui.screen.library.ArtistLibraryScreen
import com.melox.player.ui.screen.library.FolderDetailScreen
import com.melox.player.ui.screen.library.FolderLibraryScreen
import com.melox.player.ui.screen.home.HomeScreen
import com.melox.player.ui.screen.home.homeInitialRecommendationCount
import com.melox.player.ui.screen.home.rememberHomeRecommendations
import com.melox.player.ui.screen.playback.FullPlayerHost
import com.melox.player.ui.screen.playback.MiniPlayerHost
import com.melox.player.ui.screen.playback.PlaybackArtworkPrefetchEffect
import com.melox.player.ui.screen.playback.QueueSheetHost
import com.melox.player.ui.screen.playback.playerLayout
import com.melox.player.ui.screen.playback.playerHidesSystemNavigation
import com.melox.player.ui.screen.playback.rememberImmersiveArtworkBackdrops
import com.melox.player.ui.screen.playlist.PlaylistDetailScreen
import com.melox.player.ui.screen.playlist.PlaylistLibraryScreen
import com.melox.player.ui.screen.settings.BackupScreen
import com.melox.player.ui.screen.settings.SettingsScreen
import com.melox.player.ui.screen.settings.ContentSettingsScreen
import com.melox.player.ui.screen.settings.WidgetSettingsScreen
import com.melox.player.ui.screen.settings.ScanMusicScreen
import com.melox.player.ui.screen.settings.ListeningStatisticsScreen
import com.melox.player.ui.screen.settings.MusicStatisticsScreen
import com.melox.player.ui.screen.settings.AboutScreen
import com.melox.player.ui.screen.settings.UpdateScreen
import com.melox.player.ui.screen.settings.UpdateReminder
import com.melox.player.ui.viewmodel.UpdateViewModel
import com.melox.player.ui.screen.settings.PlaybackBehaviorScreen
import com.melox.player.ui.screen.settings.AudioOutputScreen
import com.melox.player.ui.screen.playback.EqualizerScreen
import com.melox.player.ui.screen.settings.SponsorScreen
import com.melox.player.ui.screen.settings.ThemeSettingsScreen
import com.melox.player.ui.screen.settings.NavigationStyleSettingsScreen
import com.melox.player.ui.screen.settings.NavigationStyleSettingsBottomSpace
import com.melox.player.ui.screen.settings.PlaybackStyleSettingsScreen
import com.melox.player.ui.screen.settings.MainBackgroundScreen
import com.melox.player.ui.screen.settings.LyricsSettingsScreen
import com.melox.player.ui.screen.settings.LyricsInterfaceSettingsScreen
import com.melox.player.ui.screen.settings.BlockedFoldersScreen
import com.melox.player.ui.viewmodel.MeloxViewModel
import com.melox.player.ui.viewmodel.AppUiState
import com.melox.player.ui.theme.MeloxTheme
import com.melox.player.ui.theme.rememberPlaybackContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.melox.player.ui.theme.isInDarkTheme
import com.melox.player.ui.component.library.LocalAllowRectangularSongListArtwork
import com.melox.player.ui.component.library.LocalSongListArtworkVisible
import com.melox.player.ui.component.library.LocalTrackMutationActions
import com.melox.player.ui.component.library.TrackMutationActions
import com.melox.player.ui.component.library.rememberTrackSourceDeletionHandler
import com.melox.player.ui.screen.settings.HiddenSongsScreen
import com.melox.player.ui.component.library.LocalSongListFileNameVisible
import com.melox.player.ui.component.library.LocalSongListDurationVisible
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import top.yukonga.miuix.kmp.basic.NavigationRailDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import androidx.compose.runtime.snapshots.Snapshot
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.MiuixPopupHost
import top.yukonga.miuix.kmp.utils.overScrollHorizontal
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val LIBRARY_ALBUMS_TAB_INDEX = 0
private const val LIBRARY_ARTISTS_TAB_INDEX = 1
private const val LIBRARY_FOLDERS_TAB_INDEX = 2
private const val LIBRARY_TAB_COUNT = 3

private data class PlaylistCreateRequest(
    val tracks: List<MusicTrack>,
    val openAfterCreate: Boolean,
    val detailParentRoute: AppRoute = AppRoute.ROOT,
)

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun MeloxApp(
    viewModel: MeloxViewModel,
    updates: UpdateViewModel?,
    navigation: TaskNavigation? = null,
    appState: State<AppUiState> = viewModel.uiState.collectAsStateWithLifecycle(),
) {
    val uiState by appState
    val loadedCustomBackground by viewModel.customBackground.collectAsStateWithLifecycle()
    val compactPlaybackState = viewModel.compactPlaybackState.collectAsStateWithLifecycle()
    val compactPlayback by compactPlaybackState
    val currentTrackId by viewModel.currentTrackId.collectAsStateWithLifecycle()
    val hasCurrentItem by viewModel.hasCurrentItem.collectAsStateWithLifecycle()
    val musicPresentation by viewModel.musicPresentation.collectAsStateWithLifecycle()
    val albumPresentation by viewModel.albumPresentation.collectAsStateWithLifecycle()
    val artistPresentation by viewModel.artistPresentation.collectAsStateWithLifecycle()
    val preparedFolderPresentation by viewModel.folderPresentation.collectAsStateWithLifecycle()
    val internalStorageHierarchy by viewModel.internalStorageHierarchy.collectAsStateWithLifecycle()
    val hiddenFolderPaths by viewModel.hiddenFolderPaths.collectAsStateWithLifecycle()
    val hiddenFolderAddresses by viewModel.hiddenFolderAddresses.collectAsStateWithLifecycle()
    val hiddenTracks by viewModel.hiddenTracks.collectAsStateWithLifecycle()
    val hiddenTrackUris by viewModel.hiddenTrackUris.collectAsStateWithLifecycle()
    val folderPresentation = remember(preparedFolderPresentation, hiddenFolderPaths) {
        preparedFolderPresentation.withHiddenFolders(hiddenFolderPaths)
    }
    val playlistState by viewModel.playlistState.collectAsStateWithLifecycle()
    val settings = uiState.settings
    var librarySplitView by remember(settings.librarySplitView) { mutableStateOf(settings.librarySplitView) }
    val context = LocalContext.current
    LaunchedEffect(viewModel, context) {
        viewModel.queueActionMessages.collect { message ->
            showToast(context, message, Toast.LENGTH_SHORT)
        }
    }
    val resources = LocalResources.current
    LaunchedEffect(viewModel, context, resources) {
        viewModel.backupToasts.collect { toast ->
            val message = toast.count?.let { resources.getString(toast.message, it) }
                ?: resources.getString(toast.message)
            showToast(context, message, Toast.LENGTH_SHORT)
        }
    }
    val windowSize = adaptiveWindowSize()
    val playbackErrorText = stringResource(R.string.playback_error)
    val scanNoChangesText = stringResource(R.string.scan_no_changes)
    val hiddenFolderSaveErrorText = stringResource(R.string.hidden_folder_save_error)
    val hiddenTrackSaveErrorText = stringResource(R.string.hidden_song_save_error)
    val libraryCacheSaveErrorText = stringResource(R.string.music_cache_save_error)
    val deleteTrackSource = rememberTrackSourceDeletionHandler(viewModel::onTrackSourceDeleted)
    val playlistSaveErrorText = stringResource(R.string.playlist_save_error)
    LaunchedEffect(viewModel, playlistSaveErrorText) {
        viewModel.playlistSaveFailures.collectLatest {
            showToast(context, playlistSaveErrorText, Toast.LENGTH_SHORT)
        }
    }
    LaunchedEffect(viewModel, hiddenFolderSaveErrorText) {
        viewModel.hiddenFolderSaveFailures.collectLatest {
            showToast(context, hiddenFolderSaveErrorText, Toast.LENGTH_SHORT)
        }
    }
    LaunchedEffect(viewModel, hiddenTrackSaveErrorText) {
        viewModel.hiddenTrackSaveFailures.collectLatest {
            showToast(context, hiddenTrackSaveErrorText, Toast.LENGTH_SHORT)
        }
    }
    LaunchedEffect(viewModel, libraryCacheSaveErrorText) {
        viewModel.libraryCacheSaveFailures.collectLatest {
            showToast(context, libraryCacheSaveErrorText, Toast.LENGTH_LONG)
        }
    }
    LaunchedEffect(compactPlayback.errorMessage) {
        if (compactPlayback.errorMessage != null) {
            showToast(
                context,
                playbackErrorText,
                Toast.LENGTH_SHORT,
            )
        }
    }
    LaunchedEffect(viewModel, scanNoChangesText) {
        viewModel.scanNoChangesEvents.collectLatest {
            showToast(
                context,
                scanNoChangesText,
                Toast.LENGTH_SHORT,
            )
        }
    }
    LaunchedEffect(viewModel, context) {
        viewModel.scanCompletionEvents.collectLatest { songCount ->
            showToast(
                context,
                context.resources.getQuantityString(
                    R.plurals.scan_complete,
                    songCount,
                    songCount,
                ),
                Toast.LENGTH_SHORT,
            )
        }
    }
    LaunchedEffect(viewModel, context) {
        viewModel.folderScanFailures.collectLatest {
            showToast(context, R.string.music_scan_failed, Toast.LENGTH_SHORT)
        }
    }
    val activity = remember(context) { context.findActivity() }
    val systemDark = isSystemInDarkTheme()
    val isDark = isInDarkTheme(settings.themeMode)
    val immersiveArtwork = settings.coverShape == CoverShape.IMMERSIVE
    val adaptiveFlow = !immersiveArtwork && settings.playbackBackgroundStyle == PlaybackBackgroundStyle.DYNAMIC_FLOW &&
        settings.dynamicFlowStyle == PlaybackColorStyle.ADAPTIVE
    val squarePlayerArtwork = settings.circularArtwork || settings.coverShape == CoverShape.ROUNDED_RECT
    val dynamicFlowBackgroundState = rememberDynamicFlowBackgroundState()
    // API level alone is insufficient: liquid glass also needs RuntimeShader support at runtime.
    val liquidGlassSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        isRuntimeShaderSupported()
    val density = LocalDensity.current
    val windowWidth = with(density) { windowSize.width.toDp() }
    val windowHeight = with(density) { windowSize.height.toDp() }
    val landscape = isMiuixWideLayout(windowWidth, windowHeight)
    val phoneLandscape = isPhoneLandscape(windowWidth, windowHeight)
    val requestedBottomBarStyle = resolveBottomBarStyle(
        settings.bottomBarStyle,
        liquidGlassSupported,
    )
    val recommendationViewportWidth = if (
        shouldUseNavigationRail(
            windowWidth = windowWidth,
            windowHeight = windowHeight,
            effectiveStyle = requestedBottomBarStyle,
        )
    ) {
        windowWidth - if (windowWidth >= 1200.dp) {
            NavigationRailDefaults.ExpandedWidth
        } else {
            NavigationRailDefaults.MinWidth
        }
    } else if (landscape && requestedBottomBarStyle == BottomBarStyle.LIQUID_GLASS) {
        windowWidth - FloatingNavigationRailInset
    } else {
        windowWidth
    }
    val visibleTabs = remember(settings.bottomBarOrder, settings.bottomBarItemCount) { settings.bottomBarOrder.take(settings.bottomBarItemCount) }
    val rootPagerKey = remember(visibleTabs) { visibleTabs.map { it.name } }
    val settingsEntryPage = resolveSettingsEntryPage(settings.settingsEntryPage, visibleTabs)
    val settingsEntryVisible = settingsEntryPage != null && visibleTabs.none {
        it == BottomBarTab.HOME || it == BottomBarTab.SETTINGS
    }
    var lastRootTab by rememberSaveable {
        mutableStateOf(navigation?.initialTab(visibleTabs, settings.defaultHomePage) ?: settings.defaultHomePage)
    }
    val pagerState = key(rootPagerKey) {
        rememberPagerState(
            initialPage = visibleTabs.indexOf(lastRootTab).takeIf { it >= 0 }
                ?: visibleTabs.indexOf(settings.defaultHomePage).takeIf { it >= 0 }
                ?: 0,
            pageCount = { visibleTabs.size },
        )
    }
    var homeRecommendationGestureActive by remember { mutableStateOf(false) }
    val playerPagerState = key(pagerState) { rememberPlayerPagerState(pagerState) }
    LaunchedEffect(playerPagerState) {
        snapshotFlow { visibleTabs.getOrNull(playerPagerState.selectedPage) }.collect { tab ->
            if (tab != null) lastRootTab = tab
        }
    }
    var firstVisitedPage by remember(pagerState) { mutableIntStateOf(pagerState.currentPage) }
    var lastVisitedPage by remember(pagerState) { mutableIntStateOf(pagerState.currentPage) }
    val libraryPagerState = rememberPagerState(
        initialPage = navigation?.libraryPage?.takeIf { it in 0 until LIBRARY_TAB_COUNT } ?: 0,
        pageCount = { LIBRARY_TAB_COUNT },
    )
    val libraryPagerSelection = rememberPlayerPagerState(libraryPagerState)
    // A tab tap owns presentation until its scroll settles; swipes follow the visible page.
    val navigationPresentationPage = if (playerPagerState.isNavigating) playerPagerState.selectedPage else pagerState.currentPage
    val navigationPresentationTab = visibleTabs.getOrElse(navigationPresentationPage) {
        visibleTabs.firstOrNull() ?: BottomBarTab.SONGS
    }
    val homeRecommendations = rememberHomeRecommendations(
        tracks = uiState.tracks,
        active = visibleTabs.getOrNull(playerPagerState.selectedPage) == BottomBarTab.HOME,
        blurEnabled = settings.blurEnabled,
        initialRecommendationCount = homeInitialRecommendationCount(
            recommendationViewportWidth,
            landscape = windowWidth > windowHeight,
        ),
    )
    var musicSortFieldOrdinal by rememberSaveable {
        mutableIntStateOf(settings.musicSortFieldOrdinal)
    }
    var musicSortDescending by rememberSaveable { mutableStateOf(settings.musicSortDescending) }
    val songSearchQuery = rememberTextFieldState()
    var songSearchVisible by rememberSaveable { mutableStateOf(false) }
    var lyrics by remember { mutableStateOf(false) }
    var songSearchFocused by remember { mutableStateOf(false) }
    var selectedSongUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var songsSelectionMode by remember { mutableStateOf(false) }
    val secondarySearchQuery = List(LIBRARY_TAB_COUNT) { rememberTextFieldState() }
    val secondarySearchVisible = List(LIBRARY_TAB_COUNT) { rememberSaveable { mutableStateOf(false) } }
    val secondarySearchFocused = List(LIBRARY_TAB_COUNT) { remember { mutableStateOf(false) } }
    var albumSortFieldOrdinal by rememberSaveable {
        mutableIntStateOf(AlbumSortField.ALBUM.ordinal)
    }
    var albumSortDescending by rememberSaveable { mutableStateOf(false) }
    var albumGridStyleOrdinal by rememberSaveable {
        mutableIntStateOf(AlbumGridStyle.THREE.ordinal)
    }
    var artistSortFieldOrdinal by rememberSaveable {
        mutableIntStateOf(ArtistSortField.NAME.ordinal)
    }
    var artistSortDescending by rememberSaveable { mutableStateOf(false) }
    var folderSortFieldOrdinal by rememberSaveable {
        mutableIntStateOf(FolderSortField.NAME.ordinal)
    }
    var folderSortDescending by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    val playerTransition = rememberPlayerSheetTransitionState(
        initiallyOpen = navigation?.playerOpen == true && hasCurrentItem,
        artworkPage = navigation?.artworkPage ?: true,
    )
    val playerMounted by remember(playerTransition) {
        derivedStateOf(structuralEqualityPolicy()) { playerTransition.isMounted }
    }
    DisposableEffect(activity, playerMounted) {
        val mainActivity = activity as? MainActivity
        mainActivity?.setPlaybackPageVisible(playerMounted)
        onDispose { mainActivity?.setPlaybackPageVisible(false) }
    }
    DisposableEffect(activity, playerMounted, settings.keepPlayerScreenOn) {
        val window = activity?.window?.takeIf { playerMounted && settings.keepPlayerScreenOn }
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    val animateMiniArtwork = if (immersiveArtwork) {
        remember(playerTransition) {
            derivedStateOf(structuralEqualityPolicy()) {
                !playerTransition.isFullyExpanded || !playerTransition.targetOpen
            }
        }.value
    } else true
    val miniPlayerTop by remember(playerTransition) {
        derivedStateOf(structuralEqualityPolicy()) {
            val bounds = playerTransition.miniPlayerBounds
            bounds.top.takeUnless { bounds.isEmpty }
        }
    }
    var artworkDisplaySizePx by remember(density) {
        mutableIntStateOf(normalizeArtworkTargetSize(
            with(density) { PLAYER_FULL_ARTWORK_REQUEST_SIZE.roundToPx() },
        ))
    }
    val artworkItem = remember(compactPlayback.currentItem, uiState.tracks) {
        compactPlayback.currentItem?.let { item ->
            uiState.tracks.firstOrNull { it.id == item.trackId }?.let(item::withTrackMetadata) ?: item
        }
    }
    val keepFullPlayerPrepared = playerTransition.fullPlayerHostMounted
    var playerContentBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val sharedPlayerArtworkEnabled = compactPlayback.currentItem != null && playerTransition.sharedArtworkEnabled
    val miniPlayerContentLayer = rememberGraphicsLayer()
    val miniPlayerHighlightScope = rememberCoroutineScope()
    val miniPlayerInteractiveHighlight = remember(miniPlayerHighlightScope) {
        InteractiveHighlight(
            miniPlayerHighlightScope,
            highlightAlpha = { playerSheetBarAlpha(playerTransition.progress) },
            spotRadius = miniPlayerHeight(BottomBarStyle.LIQUID_GLASS, smallPlayerBar = false) * 1.2f,
        )
    }
    val fullPlayerBackgroundLayer = rememberGraphicsLayer()
    val fullPlayerContentLayer = rememberGraphicsLayer()
    SideEffect {
        playerTransition.updateWindowSize(windowSize)
        playerTransition.updateSharedArtworkAvailable(!immersiveArtwork)
    }
    val frameRecordingGeneration = playerTransition.currentFrameRecordingGeneration
    var miniPlayerChrome by remember { mutableStateOf<MiniPlayerChrome?>(null) }
    var currentRoute by rememberSaveable { mutableStateOf(navigation?.route ?: AppRoute.ROOT) }
    var settingsOpenedFromShortcut by rememberSaveable { mutableStateOf(navigation?.shortcut ?: false) }
    fun openSettingsFromShortcut() {
        settingsOpenedFromShortcut = true
        currentRoute = AppRoute.SETTINGS_HOME
    }
    LaunchedEffect(currentRoute) {
        if (currentRoute == AppRoute.ROOT) settingsOpenedFromShortcut = false
    }
    val initialOverlay = remember { mutableStateOf(navigation) }
    var showEqualizer by rememberSaveable(currentRoute) { mutableStateOf(initialOverlay.value?.equalizer == true) }
    var returnToPlayerFromEqualizer by rememberSaveable(currentRoute) {
        mutableStateOf(initialOverlay.value?.returnToPlayer == true)
    }
    SideEffect { initialOverlay.value = null }
    LaunchedEffect(showEqualizer) {
        if (showEqualizer) viewModel.beginEqualizerEdit() else viewModel.finishEqualizerEdit()
    }
    LaunchedEffect(currentRoute) {
        if (currentRoute == AppRoute.INTERFACE_STYLE) currentRoute = AppRoute.THEME_SETTINGS
    }
    var standaloneLibraryParent by rememberSaveable { mutableStateOf(navigation?.libraryParent ?: AppRoute.ROOT) }
    var sidebarEntryRoute by rememberSaveable { mutableStateOf<AppRoute?>(null) }
    val bottomSearchActions = remember { mutableStateMapOf<Any, BottomSearchAction>() }
    var detailSelectionActive by remember { mutableStateOf(false) }
    var detailSelectionExitRequest by remember { mutableIntStateOf(0) }
    var selectedAlbumKey by rememberSaveable { mutableStateOf(navigation?.album) }
    var selectedArtistKey by rememberSaveable { mutableStateOf(navigation?.artist) }
    var selectedFolderKey by rememberSaveable { mutableStateOf(navigation?.folder) }
    var internalStoragePath by rememberSaveable { mutableStateOf(navigation?.directory ?: INTERNAL_STORAGE_ROOT) }
    val storageLoading = if (uiState.tracks.isEmpty()) {
        uiState.scanStatus == ScanStatus.Scanning
    } else {
        !internalStorageHierarchy.hadSourceTracks
    }
    LaunchedEffect(internalStorageHierarchy, internalStoragePath, currentRoute, storageLoading) {
        if (currentRoute == AppRoute.INTERNAL_STORAGE && !storageLoading) {
            internalStoragePath = internalStorageHierarchy.closestDirectoryKey(internalStoragePath)
        }
    }
    var selectedPlaylistId by rememberSaveable { mutableStateOf(navigation?.playlist) }
    var playlistParentRoute by rememberSaveable { mutableStateOf(navigation?.playlistParent ?: AppRoute.ROOT) }
    var playlistPickerTracks by remember { mutableStateOf<List<MusicTrack>?>(null) }
    var playlistPickerOnAdded by remember { mutableStateOf<(() -> Unit)?>(null) }
    var playlistCreateRequest by remember { mutableStateOf<PlaylistCreateRequest?>(null) }
    var albumParentRoute by rememberSaveable { mutableStateOf(navigation?.albumParent ?: AppRoute.ROOT) }
    var albumParentArtistKey by rememberSaveable { mutableStateOf(navigation?.parentArtist) }
    var artistParentRoute by rememberSaveable { mutableStateOf(navigation?.artistParent ?: AppRoute.ROOT) }
    var artistParentAlbumKey by rememberSaveable { mutableStateOf(navigation?.parentAlbum) }
    val taskPositions = LocalTaskScrollPositions.current
    SideEffect {
        (activity as? MainActivity)?.captureNavigation = {
            TaskNavigation(
                tab = visibleTabs.getOrNull(playerPagerState.selectedPage)?.name ?: lastRootTab.name,
                route = currentRoute,
                shortcut = settingsOpenedFromShortcut,
                libraryPage = libraryPagerSelection.selectedPage,
                libraryParent = standaloneLibraryParent,
                album = selectedAlbumKey,
                artist = selectedArtistKey,
                folder = selectedFolderKey,
                directory = internalStoragePath,
                playlist = selectedPlaylistId,
                playlistParent = playlistParentRoute,
                albumParent = albumParentRoute,
                parentArtist = albumParentArtistKey,
                artistParent = artistParentRoute,
                parentAlbum = artistParentAlbumKey,
                equalizer = showEqualizer,
                returnToPlayer = returnToPlayerFromEqualizer,
                playerOpen = playerTransition.targetOpen,
                artworkPage = playerTransition.fullPlayerArtworkPageSelected,
                positions = taskPositions?.snapshot().orEmpty(),
            )
        }
    }
    // Playlist data is asynchronous. A missing playlist must not leave a blank destination.
    if (navigation?.playlist != null && playlistState.loaded) {
        LaunchedEffect(navigation.playlist) {
            if (selectedPlaylistId == navigation.playlist && playlistState.playlists.none { it.id == selectedPlaylistId }) {
                if (currentRoute == AppRoute.PLAYLIST_DETAIL) currentRoute = playlistParentRoute
                if (standaloneLibraryParent == AppRoute.PLAYLIST_DETAIL) standaloneLibraryParent = playlistParentRoute
            }
        }
    }
    var libraryPreferencesHydrated by remember { mutableStateOf(false) }
    val musicSortConfig = MusicSortConfig(
        field = MusicSortField.entries.getOrElse(musicSortFieldOrdinal) {
            MusicSortField.TITLE
        },
        descending = musicSortDescending,
    )
    val albumSortConfig = AlbumSortConfig(
        field = AlbumSortField.entries.getOrElse(albumSortFieldOrdinal) {
            AlbumSortField.ALBUM
        },
        descending = albumSortDescending,
        gridStyle = AlbumGridStyle.entries.getOrElse(albumGridStyleOrdinal) {
            AlbumGridStyle.THREE
        },
    )
    val artistSortConfig = ArtistSortConfig(
        field = ArtistSortField.entries.getOrElse(artistSortFieldOrdinal) {
            ArtistSortField.NAME
        },
        descending = artistSortDescending,
    )
    val folderSortConfig = FolderSortConfig(
        field = FolderSortField.entries.getOrElse(folderSortFieldOrdinal) {
            FolderSortField.NAME
        },
        descending = folderSortDescending,
    )
    val audioPermission = remember { requiredAudioPermission() }
    val homeTitle = stringResource(R.string.navigation_home)
    val musicTitle = stringResource(R.string.navigation_music)
    val libraryTitle = stringResource(R.string.navigation_library)
    val albumsTitle = stringResource(R.string.navigation_albums)
    val artistsTitle = stringResource(R.string.navigation_artists)
    val foldersTitle = stringResource(R.string.navigation_folders)
    val settingsTitle = stringResource(R.string.navigation_settings)
    val libraryTabs = remember(albumsTitle, artistsTitle, foldersTitle) {
        listOf(albumsTitle, artistsTitle, foldersTitle)
    }
    val closePlayer = { playerTransition.close() }
    val playerUsesFullPlayerStatusBar by remember(playerTransition) {
        derivedStateOf(structuralEqualityPolicy()) {
            playerSheetUsesFullPlayerStatusBar(playerTransition.progress)
        }
    }
    val playerLayoutDirection = LocalLayoutDirection.current
    val stablePlayerInsets = WindowInsets.systemBarsIgnoringVisibility
        .union(WindowInsets.displayCutout).asPaddingValues()
    val systemChromePlayerLayout = playerLayout(
        windowWidth = (windowWidth - stablePlayerInsets.calculateStartPadding(playerLayoutDirection) -
            stablePlayerInsets.calculateEndPadding(playerLayoutDirection)).coerceAtLeast(0.dp),
        windowHeight = (windowHeight - stablePlayerInsets.calculateTopPadding() -
            stablePlayerInsets.calculateBottomPadding()).coerceAtLeast(0.dp),
    )
    StatusBarVisibilityEffect(
        activity = activity,
        hidden = settings.statusBarHidden,
        navigationBarHidden = playerHidesSystemNavigation(
            layout = systemChromePlayerLayout,
            fullPlayerVisible = playerMounted && playerUsesFullPlayerStatusBar,
        ),
    )
    LaunchedEffect(uiState.settingsLoaded) {
        if (uiState.settingsLoaded && !libraryPreferencesHydrated) {
            musicSortFieldOrdinal = settings.musicSortFieldOrdinal
            musicSortDescending = settings.musicSortDescending
            albumSortFieldOrdinal = settings.albumSortFieldOrdinal
            albumSortDescending = settings.albumSortDescending
            albumGridStyleOrdinal = settings.albumGridStyleOrdinal
                .coerceIn(AlbumGridStyle.entries.indices)
            artistSortFieldOrdinal = settings.artistSortFieldOrdinal
            artistSortDescending = settings.artistSortDescending
            folderSortFieldOrdinal = settings.folderSortFieldOrdinal
            folderSortDescending = settings.folderSortDescending
            libraryPreferencesHydrated = true
        }
    }
    val songSearchFields = SongSearchFields(
        showFileName = settings.showSongListFileName,
        unknownTitle = stringResource(R.string.music_unknown_title),
    )
    LaunchedEffect(musicSortConfig, songSearchFields) {
        viewModel.updateMusicPresentation("", musicSortConfig, songSearchFields)
    }
    val unknownAlbumName = stringResource(R.string.album_unknown)
    LaunchedEffect(albumSortConfig, unknownAlbumName) {
        viewModel.updateAlbumPresentation("", albumSortConfig, unknownAlbumName)
    }
    val unknownArtistName = stringResource(R.string.artist_unknown)
    LaunchedEffect(artistSortConfig, unknownArtistName) {
        viewModel.updateArtistPresentation("", artistSortConfig, unknownArtistName)
    }
    LaunchedEffect(folderSortConfig) {
        viewModel.updateFolderPresentation(folderSortConfig)
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collectLatest { page ->
            firstVisitedPage = minOf(firstVisitedPage, page)
            lastVisitedPage = maxOf(lastVisitedPage, page)
            playerPagerState.syncPage(page)
        }
    }
    LaunchedEffect(pagerState.currentPage, currentRoute) {
        if (visibleTabs.getOrNull(pagerState.currentPage) != BottomBarTab.SONGS || currentRoute != AppRoute.ROOT) {
            selectedSongUris = emptySet()
            songsSelectionMode = false
        }
    }
    LaunchedEffect(
        currentRoute,
        selectedAlbumKey,
        selectedArtistKey,
        selectedFolderKey,
        internalStoragePath,
        selectedPlaylistId,
    ) {
        detailSelectionActive = false
    }
    val glassMenus = remember { mutableStateMapOf<Any, GlassMenuEntry>() }
    val menuNeedsBackdrop by remember {
        derivedStateOf(structuralEqualityPolicy()) { glassMenus.values.any { it.needsBackdrop() } }
    }
    val menuOwnsBack by remember {
        derivedStateOf(structuralEqualityPolicy()) { glassMenus.values.any { it.ownsBack() } }
    }
    BackHandler(
        enabled = !menuOwnsBack && songsSelectionMode && !songSearchVisible &&
            visibleTabs.getOrNull(pagerState.currentPage) == BottomBarTab.SONGS &&
            currentRoute == AppRoute.ROOT,
    ) {
        if (!menuOwnsBack) {
            selectedSongUris = emptySet()
            songsSelectionMode = false
        }
    }
    LaunchedEffect(
        playerTransition.animationRequest,
        playerTransition.canSettle,
    ) {
        if (!playerTransition.canSettle || playerTransition.isDragging) {
            return@LaunchedEffect
        }
        withFrameNanos { }
        if (!playerTransition.canSettle || playerTransition.isDragging) {
            return@LaunchedEffect
        }
        playerTransition.animateToTarget()
    }
    LaunchedEffect(hasCurrentItem) {
        if (!hasCurrentItem && playerTransition.targetOpen) {
            closePlayer()
        }
    }
    val focusManager = LocalFocusManager.current
    val softwareKeyboardController = LocalSoftwareKeyboardController.current
    val dismissLibrarySearchFocus = {
        secondarySearchFocused.forEach { it.value = false }
        focusManager.clearFocus(force = true)
        softwareKeyboardController?.hide()
    }
    LaunchedEffect(playerMounted) {
        if (playerMounted) {
            songSearchFocused = false
            secondarySearchFocused.forEach { it.value = false }
            focusManager.clearFocus(force = true)
            softwareKeyboardController?.hide()
        }
    }
    var previousRootPage by remember { mutableIntStateOf(playerPagerState.selectedPage) }
    LaunchedEffect(playerPagerState) {
        // A tab tap changes selection once; intermediate pages must not repeat IME work.
        snapshotFlow { playerPagerState.selectedPage }
            .distinctUntilChanged()
            .collectLatest { currentPage ->
                if (currentPage == previousRootPage) return@collectLatest
                songSearchFocused = false
                secondarySearchFocused.forEach { it.value = false }
                previousRootPage = currentPage
                focusManager.clearFocus(force = true)
                softwareKeyboardController?.hide()
            }
    }

    var pendingScanFolder by rememberSaveable { mutableStateOf<String?>(null) }
    val scan: (String?) -> Unit = { folder ->
        if (folder == null) viewModel.scanMusic() else viewModel.scanMusicFolder(folder)
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val folder = pendingScanFolder
        pendingScanFolder = null
        if (granted) scan(folder) else viewModel.markPermissionRequired()
    }

    val startManualScan: (String?) -> Unit = { folder ->
        if (context.hasPermission(audioPermission)) {
            scan(folder)
        } else {
            pendingScanFolder = folder
            permissionLauncher.launch(audioPermission)
        }
    }

    val refreshFolder: (String?) -> (() -> Unit)? = { path ->
        path?.takeIf { settings.songListPullToRefresh && viewModel.canScanMusicFolder(it, settings.customFolderUris) }
            ?.let { folder -> { startManualScan(folder) } }
    }

    val playbackArtworkColor = if (
        settings.dynamicColorEnabled &&
            settings.dynamicColorSource == DynamicColorSource.PLAYBACK_ARTWORK
    ) {
        compactPlayback.currentItem?.let { item ->
            rememberArtworkColor(
                contentUri = item.contentUri,
                dateModifiedEpochSeconds = item.dateModifiedEpochSeconds,
                fileSizeBytes = item.fileSizeBytes,
                foreground = true,
            )
        }
    } else {
        null
    }

    MeloxTheme(
        settings = settings,
        playbackArtworkColor = playbackArtworkColor,
    ) {
        val immersiveBackdrops = if (immersiveArtwork) {
            val style = settings.immersiveBackgroundStyle
            val forcedDark = if (style == PlaybackColorStyle.ADAPTIVE) null else style.isDark(systemDark)
            rememberImmersiveArtworkBackdrops(
                appDark = isDark,
                forcedDark = forcedDark,
                allowRectangular = settings.allowRectangularImmersiveArtwork,
            )
        } else null
        val playbackArtworkResource = if (!immersiveArtwork && playerTransition.fullPlayerHostMounted) {
            val blurred = settings.playbackBackgroundStyle == PlaybackBackgroundStyle.BLURRED_ARTWORK
            rememberPlaybackArtworkResource(
                contentUri = artworkItem?.contentUri.orEmpty(),
                dateModifiedEpochSeconds = artworkItem?.dateModifiedEpochSeconds ?: 0L,
                fileSizeBytes = artworkItem?.fileSizeBytes ?: 0L,
                requestSize = PLAYER_FULL_ARTWORK_REQUEST_SIZE,
                prioritizeBlurredBackground = blurred,
                classifyArtwork = adaptiveFlow,
            )
        } else null
        val (miniArtworkState, artworkState) = rememberPlaybackArtworkTransitions(
            item = artworkItem,
            direction = compactPlayback.trackChangeDirection,
            flipAnimationEnabled = settings.artworkFlipAnimation && !immersiveArtwork,
            fullPlayerTargetSizePx = artworkDisplaySizePx,
            fullPlayerMounted = keepFullPlayerPrepared,
            fullPlayerActive = playerMounted,
            animateMiniArtwork = animateMiniArtwork,
            immersiveBackdrops = immersiveBackdrops,
        )
        val immersivePalette = if (immersiveBackdrops != null && playerMounted) {
            val hasTrack = compactPlayback.currentItem != null
            remember(artworkState, immersiveBackdrops, hasTrack) {
                derivedStateOf {
                    val visible = if (hasTrack) artworkState.frames.maxByOrNull { it.alpha } else null
                    visible?.takeUnless { it.isPlaceholder }?.let { immersiveBackdrops[it.value]?.palette }
                        ?: immersiveBackdrops.fallback
                }
            }.value
        } else immersiveBackdrops?.fallback
        val playerBackgroundDark = immersivePalette?.dark ?: usesDarkPlaybackBackground(
            backgroundStyle = settings.playbackBackgroundStyle,
            dynamicFlowDark = settings.dynamicFlowStyle.isDark(
                systemDark = systemDark,
                appDark = isDark,
                artworkDark = playbackArtworkResource?.artworkDark.takeIf { artworkItem != null },
            ),
            appDark = isDark,
            hasItem = artworkItem != null,
        )
        val statusBarUsesDarkMode = if (playerUsesFullPlayerStatusBar) playerBackgroundDark else isDark
        val navigationBarUsesDarkMode = if (
            playerUsesFullPlayerStatusBar &&
                (immersiveArtwork || settings.playbackBackgroundStyle == PlaybackBackgroundStyle.DYNAMIC_FLOW ||
                    compactPlayback.currentItem == null)
        ) playerBackgroundDark else isDark
        PlaybackArtworkPrefetchEffect(
            playback = compactPlaybackState,
            includeBlurredArtwork = !immersiveArtwork &&
                settings.playbackBackgroundStyle == PlaybackBackgroundStyle.BLURRED_ARTWORK,
        )

        DisposableEffect(activity, navigationBarUsesDarkMode, statusBarUsesDarkMode) {
            val componentActivity = activity as? ComponentActivity
            val statusBarStyle = SystemBarStyle.auto(
                Color.TRANSPARENT,
                Color.TRANSPARENT,
            ) { statusBarUsesDarkMode }
            val navigationBarStyle = SystemBarStyle.auto(
                Color.TRANSPARENT,
                Color.TRANSPARENT,
            ) { navigationBarUsesDarkMode }
            componentActivity?.enableEdgeToEdge(
                statusBarStyle = statusBarStyle,
                navigationBarStyle = navigationBarStyle,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                activity?.window?.isNavigationBarContrastEnforced = false
            }
            onDispose {}
        }
        val rootScope = rememberCoroutineScope()
        val homeListState = rememberTaskListState("home")
        val songsListState = rememberTaskListState("songs")
        // Start the first cover requests before lazy rows mount. Visible rows share these loads.
        LaunchedEffect(viewModel) {
            if (currentRoute != AppRoute.ROOT || !settings.showSongListArtwork ||
                visibleTabs.getOrNull(pagerState.currentPage) != BottomBarTab.SONGS
            ) return@LaunchedEffect
            val songs = viewModel.musicPresentation.first { it.queueItems.isNotEmpty() }.queueItems
            if (currentRoute != AppRoute.ROOT || visibleTabs.getOrNull(pagerState.currentPage) != BottomBarTab.SONGS) {
                return@LaunchedEffect
            }
            val first = songsListState.firstVisibleItemIndex
            val pixels = with(density) { 48.dp.roundToPx() }
            for (index in first until minOf(first + 4, songs.size)) {
                val track = songs[index]
                launch {
                    prefetchArtwork(context, track.contentUri, track.dateModifiedEpochSeconds, track.fileSizeBytes, pixels)
                }
            }
        }
        val songsSearchListState = rememberLazyListState()
        val lyricSearchListState = rememberLazyListState()
        val themeSettingsListState = rememberTaskListState("theme")
        var renderedBottomBarStyle by remember {
            mutableStateOf(settings.bottomBarStyle)
        }
        LaunchedEffect(settings.bottomBarStyle, currentRoute) {
            if (
                renderedBottomBarStyle != settings.bottomBarStyle &&
                (
                    currentRoute == AppRoute.NAVIGATION_STYLE_SETTINGS ||
                        resolveBottomBarStyle(
                            renderedBottomBarStyle,
                            liquidGlassSupported,
                        ) == BottomBarStyle.NORMAL &&
                        requestedBottomBarStyle != BottomBarStyle.NORMAL ||
                        landscape &&
                            requestedBottomBarStyle == BottomBarStyle.NORMAL
                    )
            ) {
                delay(280)
            }
            renderedBottomBarStyle = settings.bottomBarStyle
        }
        val effectiveRenderedBottomBarStyle = resolveBottomBarStyle(renderedBottomBarStyle, liquidGlassSupported)
        val renderedNavigationOptions = settings.navigationOptionsFor(effectiveRenderedBottomBarStyle)
        val renderedSmallPlayerBar = !landscape && effectiveRenderedBottomBarStyle.supportsSmallPlayerBar &&
            renderedNavigationOptions.smallPlayerBar
        val miniPlayerUsesNormalChrome = usesNormalMiniPlayerChrome(
            renderedBottomBarStyle = renderedBottomBarStyle,
            liquidGlassSupported = liquidGlassSupported,
        )
        val useSmallTopAppBar = landscape
        val homeScrollBehavior = MiuixScrollBehavior()
        val songsScrollBehavior = rememberSearchTopBarScrollBehavior(songSearchVisible)
        val settingsScrollBehavior = MiuixScrollBehavior()
        val themeSettingsScrollBehavior = MiuixScrollBehavior()
        val openPlaylistPicker: (List<MusicTrack>) -> Unit = { tracks ->
            if (playlistState.loaded && tracks.isNotEmpty()) {
                playlistPickerOnAdded = null
                playlistPickerTracks = tracks
            }
        }
        val openPlaylistPickerForSelection: (List<MusicTrack>, () -> Unit) -> Unit =
            { tracks, onAdded ->
                if (playlistState.loaded && tracks.isNotEmpty()) {
                    playlistPickerOnAdded = onAdded
                    playlistPickerTracks = tracks
                }
            }
        val openPlaylist: (String, AppRoute) -> Unit = { playlistId, parentRoute ->
            selectedPlaylistId = playlistId
            playlistParentRoute = parentRoute
            currentRoute = AppRoute.PLAYLIST_DETAIL
        }
        val returnToArtistParentAlbum: (String?) -> Unit = { targetAlbumKey ->
            artistParentAlbumKey?.let { parentAlbumKey ->
                selectedAlbumKey = targetAlbumKey ?: parentAlbumKey
                artistParentRoute = AppRoute.ROOT
                artistParentAlbumKey = null
                currentRoute = AppRoute.ALBUM_DETAIL
            }
        }
        val returnToAlbumParentArtist: (String?) -> Unit = { targetArtistKey ->
            albumParentArtistKey?.let { parentArtistKey ->
                selectedArtistKey = targetArtistKey ?: parentArtistKey
                albumParentRoute = AppRoute.ROOT
                albumParentArtistKey = null
                currentRoute = AppRoute.ARTIST_DETAIL
            }
        }
        val openAlbumFromArtist: (AlbumGroup) -> Unit = { album ->
            if (
                artistParentRoute == AppRoute.ALBUM_DETAIL &&
                    artistParentAlbumKey != null
            ) {
                returnToArtistParentAlbum(album.key)
            } else {
                selectedAlbumKey = album.key
                albumParentRoute = AppRoute.ARTIST_DETAIL
                albumParentArtistKey = selectedArtistKey
                currentRoute = AppRoute.ALBUM_DETAIL
            }
        }
        val openTrackAlbum: (MusicTrack) -> Unit = { track ->
            if (currentRoute !in listOf(
                    AppRoute.ALBUMS, AppRoute.ARTISTS, AppRoute.FOLDERS,
                    AppRoute.ALBUM_DETAIL, AppRoute.ARTIST_DETAIL,
                    AppRoute.FOLDER_DETAIL, AppRoute.INTERNAL_STORAGE,
                )
            ) {
                standaloneLibraryParent = currentRoute.takeIf { it == AppRoute.PLAYLIST_DETAIL } ?: AppRoute.ROOT
            }
            uiState.albums.firstOrNull { album ->
                album.tracks.any { it.id == track.id }
            }?.let { album ->
                when {
                    currentRoute == AppRoute.ARTIST_DETAIL -> openAlbumFromArtist(album)
                    currentRoute == AppRoute.ALBUM_DETAIL && selectedAlbumKey == album.key -> Unit
                    else -> {
                        selectedAlbumKey = album.key
                        albumParentRoute = AppRoute.ROOT
                        albumParentArtistKey = null
                        currentRoute = AppRoute.ALBUM_DETAIL
                    }
                }
                if (playerTransition.targetOpen) closePlayer()
            }
        }
        val openTrackArtist: (ArtistGroup) -> Unit = { artist ->
            if (currentRoute !in listOf(
                    AppRoute.ALBUMS, AppRoute.ARTISTS, AppRoute.FOLDERS,
                    AppRoute.ALBUM_DETAIL, AppRoute.ARTIST_DETAIL,
                    AppRoute.FOLDER_DETAIL, AppRoute.INTERNAL_STORAGE,
                )
            ) {
                standaloneLibraryParent = currentRoute.takeIf { it == AppRoute.PLAYLIST_DETAIL } ?: AppRoute.ROOT
            }
            if (
                currentRoute == AppRoute.ALBUM_DETAIL &&
                    albumParentRoute == AppRoute.ARTIST_DETAIL &&
                    albumParentArtistKey != null
            ) {
                returnToAlbumParentArtist(artist.key)
            } else {
                if (currentRoute != AppRoute.ARTIST_DETAIL || selectedArtistKey != artist.key) {
                    if (currentRoute == AppRoute.ALBUM_DETAIL) {
                        artistParentRoute = AppRoute.ALBUM_DETAIL
                        artistParentAlbumKey = selectedAlbumKey
                    } else {
                        artistParentRoute = AppRoute.ROOT
                        artistParentAlbumKey = null
                        albumParentRoute = AppRoute.ROOT
                        albumParentArtistKey = null
                    }
                }
                selectedArtistKey = artist.key
                currentRoute = AppRoute.ARTIST_DETAIL
            }
            if (playerTransition.targetOpen) closePlayer()
        }
        val openCurrentPlayer: () -> Unit = {
            playerTransition.open(
                requireFreshMiniFrame = miniPlayerChrome?.let { chrome ->
                    chrome.liquidGlassActive && chrome.backdrop != null
                } == true,
            )
        }
        val onSongListTrackClick: (List<MusicTrack>, Int) -> Unit = { tracks, index ->
            tracks.getOrNull(index)?.let { track ->
                handleSongListTrackClick(
                    selectedTrack = track,
                    currentTrackContentUri = viewModel.playbackState.value.currentItem?.contentUri,
                    onOpenPlayer = openCurrentPlayer,
                    onPlayTrack = { viewModel.playTracks(tracks, index) },
                )
            }
        }
        val libraryRoutes = listOf(AppRoute.ALBUMS, AppRoute.ARTISTS, AppRoute.FOLDERS)
        val sidebarTabs = secondaryBottomBarTabs(visibleTabs)
        val sidebarRoutes = sidebarTabs.mapNotNull { it.standaloneRoute }
        val libraryContent: @Composable (PaddingValues, Int?, (() -> Unit)?) -> Unit =
            { outerPadding, standaloneSection, onBack ->
                val split = standaloneSection == null && librarySplitView
                val section = standaloneSection ?: libraryPagerSelection.selectedPage.takeIf { split }
                val overview = section == null
                val sectionRoute = standaloneSection?.let(libraryRoutes::get)
                val rootTab = when (sectionRoute) {
                    AppRoute.ALBUMS -> BottomBarTab.ALBUMS
                    AppRoute.ARTISTS -> BottomBarTab.ARTISTS
                    AppRoute.FOLDERS -> BottomBarTab.FOLDERS
                    else -> BottomBarTab.LIBRARY
                }
                val libraryPageActive = if (onBack == null) {
                    currentRoute == AppRoute.ROOT && !showEqualizer && navigationPresentationTab == rootTab
                } else currentRoute == sectionRoute
                val canSearch = section == LIBRARY_ALBUMS_TAB_INDEX || section == LIBRARY_ARTISTS_TAB_INDEX
                val librarySearchQuery = secondarySearchQuery[section ?: LIBRARY_ALBUMS_TAB_INDEX]
                var librarySearchVisible by secondarySearchVisible[section ?: LIBRARY_ALBUMS_TAB_INDEX]
                var librarySearchFocused by secondarySearchFocused[section ?: LIBRARY_ALBUMS_TAB_INDEX]
                val pageLibraryScrollBehavior = key(split) {
                    rememberSearchTopBarScrollBehavior(canSearch && librarySearchVisible)
                }
                // Keep state across category changes. Switching view modes disposes the outgoing lists.
                val scrollKey = if (onBack == null) rootTab.name else "secondary.$rootTab"
                val previewListState = if (overview) rememberTaskListState("$scrollKey.overview") else null
                val hasAlbums = split || section == LIBRARY_ALBUMS_TAB_INDEX
                val hasArtists = split || section == LIBRARY_ARTISTS_TAB_INDEX
                val pageAlbumsGridState = if (hasAlbums) rememberTaskGridState("$scrollKey.albums") else null
                val pageAlbumsSearchGridState = if (hasAlbums) rememberLazyGridState() else null
                val pageArtistsListState = if (hasArtists) rememberTaskListState("$scrollKey.artists") else null
                val pageArtistsSearchListState = if (hasArtists) rememberLazyListState() else null
                val pageFoldersListState = if (split || section == LIBRARY_FOLDERS_TAB_INDEX) {
                    rememberTaskListState("$scrollKey.folders")
                } else null
                var pendingAlbumGridReset by remember(split) { mutableStateOf<AlbumGridStyle?>(null) }
                LaunchedEffect(pageAlbumsGridState, pendingAlbumGridReset, albumSortConfig.gridStyle, libraryPageActive) {
                    val pendingGridStyle = pendingAlbumGridReset ?: return@LaunchedEffect
                    if (pageAlbumsGridState == null || !libraryPageActive ||
                        albumSortConfig.gridStyle != pendingGridStyle
                    ) {
                        return@LaunchedEffect
                    }
                    withFrameNanos { }
                    pageAlbumsGridState.scrollToItem(0)
                    pageLibraryScrollBehavior.state.heightOffset = 0f
                    pageLibraryScrollBehavior.state.contentOffset = 0f
                    pendingAlbumGridReset = null
                }
                PlayerPage(
                    title = standaloneSection?.let { libraryTabs[it] } ?: libraryTitle,
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    com.melox.player.ui.component.navigationBackIcon(),
                                    stringResource(R.string.back),
                                )
                            }
                        } else if (settingsEntryVisible && settingsEntryPage == rootTab) {
                            SettingsEntryButton(onClick = ::openSettingsFromShortcut)
                        }
                    },
                    outerPadding = outerPadding,
                    scrollBehavior = pageLibraryScrollBehavior,
                    useSmallTopAppBar = useSmallTopAppBar,
                    isRootPage = onBack == null,
                    hasAlphabetIndex = !overview,
                    // Recreate the header and body slots as one layout when switching views.
                    layoutKey = split,
                    actions = {
                        if (!overview) {
                            val sortIcon = if (split) MiuixIcons.Symbol.Sort.toImageVector()
                            else MiuixIcons.Symbol.Tune.toImageVector()
                            val searchLabel = when (section) {
                                LIBRARY_ARTISTS_TAB_INDEX -> stringResource(R.string.artist_search_hint)
                                else -> stringResource(R.string.album_search_hint)
                            }
                            val toggleSearch = {
                                librarySearchVisible = !librarySearchVisible
                                librarySearchFocused = librarySearchVisible
                            }
                            val searchInBottomBar = canSearch && publishLibraryBottomSearchAction(
                                visible = librarySearchVisible,
                                contentDescription = searchLabel,
                                bottomActionActive = libraryPageActive,
                                onClick = toggleSearch,
                            )
                            LibrarySearchButton(
                                visible = librarySearchVisible,
                                contentDescription = searchLabel,
                                onClick = toggleSearch,
                                available = canSearch && !searchInBottomBar,
                            )
                            when (section) {
                                LIBRARY_ARTISTS_TAB_INDEX -> ArtistSortButton(
                                    config = artistSortConfig,
                                    icon = sortIcon,
                                    onConfigChange = { config ->
                                        artistSortFieldOrdinal = config.field.ordinal
                                        artistSortDescending = config.descending
                                        viewModel.setArtistSortConfig(config)
                                    },
                                )

                                LIBRARY_FOLDERS_TAB_INDEX -> FolderSortButton(
                                    config = folderSortConfig,
                                    icon = sortIcon,
                                    onConfigChange = { config ->
                                        folderSortFieldOrdinal = config.field.ordinal
                                        folderSortDescending = config.descending
                                        viewModel.setFolderSortConfig(config)
                                    },
                                )

                                else -> AlbumSortButton(
                                    config = albumSortConfig,
                                    icon = sortIcon,
                                    onConfigChange = { config ->
                                        val gridStyleChanged =
                                            config.gridStyle != albumSortConfig.gridStyle
                                        albumSortFieldOrdinal = config.field.ordinal
                                        albumSortDescending = config.descending
                                        albumGridStyleOrdinal = config.gridStyle.ordinal
                                        viewModel.setAlbumSortConfig(config)
                                        if (gridStyleChanged) {
                                            pendingAlbumGridReset = config.gridStyle
                                        }
                                    },
                                )
                            }
                        }
                    },
                    trailingAction = {
                        if (standaloneSection == null) {
                            LibraryViewButton(
                                splitView = split,
                                onSplitViewChange = { enabled ->
                                    if (enabled != split) {
                                        if (canSearch && librarySearchVisible) {
                                            dismissLibrarySearchFocus()
                                            librarySearchVisible = false
                                            librarySearchFocused = false
                                        }
                                        librarySplitView = enabled
                                        viewModel.setLibrarySplitView(enabled)
                                    }
                                },
                            )
                        }
                    },
                    bottomContent = {
                        if (split || canSearch) {
                            Column {
                                if (split) {
                                    val canScrollBackward = when (libraryPagerState.currentPage) {
                                        LIBRARY_ALBUMS_TAB_INDEX -> checkNotNull(pageAlbumsGridState).canScrollBackward
                                        LIBRARY_ARTISTS_TAB_INDEX -> checkNotNull(pageArtistsListState).canScrollBackward
                                        else -> checkNotNull(pageFoldersListState).canScrollBackward
                                    }
                                    val contentUnderTopBar = canScrollBackward ||
                                        pageLibraryScrollBehavior.state.overscrollOffset < -1f
                                    LibraryTabs(
                                        tabs = libraryTabs,
                                        selectedIndex = libraryPagerSelection.selectedPage,
                                        onSelect = { target ->
                                            if (section != target) dismissLibrarySearchFocus()
                                            libraryPagerSelection.animateToPage(target)
                                        },
                                        backdrop = LocalGlassTopBackdrop.current,
                                        surfaceAlpha = if (contentUnderTopBar) 1f else 0f,
                                        modifier = Modifier.padding(bottom = 12.dp),
                                    )
                                }
                                if (canSearch) LibrarySearchBar(
                                    visible = librarySearchVisible,
                                    focused = librarySearchFocused,
                                    backEnabled = libraryPageActive,
                                    queryState = librarySearchQuery,
                                    label = stringResource(R.string.search_hint),
                                    onFocusedChange = { librarySearchFocused = it },
                                    onVisibleChange = { visible ->
                                        librarySearchVisible = visible
                                        if (!visible) {
                                            librarySearchFocused = false
                                        }
                                    },
                                )
                            }
                        }
                    },
                ) { contentPadding, _ ->
                    // The library and its prepared lists arrive through independent flows.
                    // Preserve the current library and sort order if preparation is still catching up.
                    val sortedAlbums = @Composable {
                        if (
                            albumPresentation.sourceItems === uiState.albums &&
                            albumPresentation.sortConfig == albumSortConfig &&
                            albumPresentation.query.isBlank()
                        ) {
                            albumPresentation.items
                        } else {
                            remember(uiState.albums, albumSortConfig) { sortAlbums(uiState.albums, albumSortConfig) }
                        }
                    }
                    val sortedArtists = @Composable {
                        if (
                            artistPresentation.sourceItems === uiState.artists &&
                            artistPresentation.sortConfig == artistSortConfig &&
                            artistPresentation.query.isBlank()
                        ) {
                            artistPresentation.items
                        } else {
                            remember(uiState.artists, artistSortConfig) { sortArtists(uiState.artists, artistSortConfig) }
                        }
                    }
                    val searchQuery = LocalGlassSearchQuery.current
                    if (searchQuery != null && !canSearch) return@PlayerPage
                    if (overview) {
                        LibraryOverviewScreen(
                            loading = uiState.scanStatus == ScanStatus.Scanning && uiState.tracks.isEmpty(),
                            albums = sortedAlbums(),
                            artists = sortedArtists(),
                            folders = if (
                                preparedFolderPresentation.sourceItems === uiState.folders &&
                                preparedFolderPresentation.sortConfig == folderSortConfig
                            ) {
                                preparedFolderPresentation.items
                            } else {
                                remember(uiState.folders, folderSortConfig) { sortFolders(uiState.folders, folderSortConfig) }
                            },
                            gridStyle = albumSortConfig.gridStyle,
                            listState = checkNotNull(previewListState),
                            scrollBehavior = pageLibraryScrollBehavior,
                            contentPadding = contentPadding,
                            onOpenSection = { index ->
                                currentRoute = libraryRoutes[index]
                            },
                            onAlbumClick = { album ->
                                standaloneLibraryParent = AppRoute.ROOT
                                selectedAlbumKey = album.key
                                albumParentRoute = AppRoute.ROOT
                                albumParentArtistKey = null
                                currentRoute = AppRoute.ALBUM_DETAIL
                            },
                            onArtistClick = openTrackArtist,
                            onFolderClick = { folder ->
                                standaloneLibraryParent = AppRoute.ROOT
                                selectedFolderKey = folder.key
                                currentRoute = AppRoute.FOLDER_DETAIL
                            },
                        )
                    } else {
                        val detailParent = if (onBack == null) AppRoute.ROOT else checkNotNull(sectionRoute)
                        Box(modifier = Modifier.fillMaxSize()) {
                            val renderLibrarySection: @Composable (Int) -> Unit = { libraryPage ->
                                val showIndex = searchQuery == null &&
                                    (!split || libraryPagerState.currentPage == libraryPage)
                                when (libraryPage) {
                                    LIBRARY_ALBUMS_TAB_INDEX -> {
                                        val albums = rememberLibrarySearch(
                                            if (searchQuery == null) albumPresentation.items else sortedAlbums(),
                                            librarySearchQuery, searchQuery, unknownAlbumName,
                                        ) { album, keyword -> searchMatch(album.name ?: unknownAlbumName, keyword) }
                                        AlbumLibraryScreen(
                                            displayedAlbums = albums.displayed,
                                            sectionIndexMap = albumPresentation.sectionIndexMap,
                                            query = albums.query,
                                            scanStatus = uiState.scanStatus.forPresentation(uiState.albums, albumPresentation.sourceItems),
                                            sortConfig = albumPresentation.sortConfig.copy(
                                                gridStyle = albumSortConfig.gridStyle,
                                            ),
                                            onAlbumClick = { album ->
                                                dismissLibrarySearchFocus()
                                                standaloneLibraryParent = detailParent
                                                selectedAlbumKey = album.key
                                                albumParentRoute = AppRoute.ROOT
                                                albumParentArtistKey = null
                                                currentRoute = AppRoute.ALBUM_DETAIL
                                            },
                                            scrollBehavior = pageLibraryScrollBehavior,
                                            gridState = checkNotNull(if (searchQuery != null) pageAlbumsSearchGridState else pageAlbumsGridState),
                                            contentPadding = contentPadding,
                                            showIndex = showIndex,
                                        )
                                    }

                                    LIBRARY_ARTISTS_TAB_INDEX -> {
                                        val artists = rememberLibrarySearch(
                                            if (searchQuery == null) artistPresentation.items else sortedArtists(),
                                            librarySearchQuery, searchQuery, unknownArtistName,
                                        ) { artist, keyword -> searchMatch(artist.name ?: unknownArtistName, keyword) }
                                        ArtistLibraryScreen(
                                            displayedArtists = artists.displayed,
                                            sectionIndexMap = artistPresentation.sectionIndexMap,
                                            query = artists.query,
                                            scanStatus = uiState.scanStatus.forPresentation(uiState.artists, artistPresentation.sourceItems),
                                            sortConfig = artistPresentation.sortConfig,
                                            onArtistClick = { artist ->
                                                dismissLibrarySearchFocus()
                                                standaloneLibraryParent = detailParent
                                                openTrackArtist(artist)
                                            },
                                            scrollBehavior = pageLibraryScrollBehavior,
                                            listState = checkNotNull(if (searchQuery != null) pageArtistsSearchListState else pageArtistsListState),
                                            contentPadding = contentPadding,
                                            showIndex = showIndex,
                                        )
                                    }

                                    LIBRARY_FOLDERS_TAB_INDEX -> FolderLibraryScreen(
                                        displayedFolders = folderPresentation.items,
                                        sectionIndexMap = folderPresentation.sectionIndexMap,
                                        scanStatus = uiState.scanStatus.forPresentation(uiState.folders, preparedFolderPresentation.sourceItems),
                                        sortConfig = folderPresentation.sortConfig,
                                        onFolderClick = { folder ->
                                            dismissLibrarySearchFocus()
                                            standaloneLibraryParent = detailParent
                                            selectedFolderKey = folder.key
                                            currentRoute = AppRoute.FOLDER_DETAIL
                                        },
                                        onOpenInternalStorage = {
                                            dismissLibrarySearchFocus()
                                            standaloneLibraryParent = detailParent
                                            internalStoragePath = INTERNAL_STORAGE_ROOT
                                            currentRoute = AppRoute.INTERNAL_STORAGE
                                        },
                                        onBlockFolder = { path ->
                                            viewModel.addBlockedFolderPath(path)
                                        },
                                        scrollBehavior = pageLibraryScrollBehavior,
                                        listState = checkNotNull(pageFoldersListState),
                                        contentPadding = contentPadding,
                                        showIndex = showIndex,
                                    )
                                }
                            }
                            if (split && searchQuery == null) {
                                HorizontalPager(
                                    state = libraryPagerState,
                                    modifier = Modifier.fillMaxSize(),
                                    userScrollEnabled = false,
                                    overscrollEffect = null,
                                    verticalAlignment = Alignment.Top,
                                ) { libraryPage ->
                                    renderLibrarySection(libraryPage)
                                }
                            } else {
                                renderLibrarySection(checkNotNull(section))
                            }
                        }
                    }
                }
            }
        val playlistLibrary: @Composable (Dp, (() -> Unit)?) -> Unit = { bottomPadding, onBack ->
            val parent = if (onBack == null) AppRoute.ROOT else AppRoute.PLAYLISTS
            PlaylistLibraryScreen(
                playlists = playlistState.playlists,
                libraryTracks = uiState.tracks,
                onImportPlaylist = viewModel::importPlaylist,
                loaded = playlistState.loaded,
                onMovePlaylists = viewModel::movePlaylists,
                landscape = windowWidth > windowHeight,
                bottomContentPadding = bottomPadding,
                onBack = onBack,
                showSettingsEntry = onBack == null && settingsEntryVisible && settingsEntryPage == BottomBarTab.PLAYLISTS,
                onOpenSettings = ::openSettingsFromShortcut,
                onCreatePlaylist = {
                    if (playlistState.loaded) {
                        playlistCreateRequest = PlaylistCreateRequest(
                            tracks = emptyList(), openAfterCreate = true, detailParentRoute = parent,
                        )
                    }
                },
                onPlaylistClick = { playlist -> openPlaylist(playlist.id, parent) },
            )
        }
        val settingsContent: @Composable (PaddingValues, (() -> Unit)?) -> Unit = { outerPadding, onBack ->
            PlayerPage(
                title = settingsTitle,
                outerPadding = outerPadding,
                scrollBehavior = settingsScrollBehavior,
                useSmallTopAppBar = useSmallTopAppBar,
                isRootPage = onBack == null,
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) {
                        Icon(com.melox.player.ui.component.navigationBackIcon(), stringResource(R.string.back))
                    }
                },
            ) { contentPadding, scrollBehavior ->
                SettingsScreen(
                    defaultHomePage = settings.defaultHomePage,
                    bottomBarOrder = settings.bottomBarOrder,
                    bottomBarItemCount = settings.bottomBarItemCount,
                    trackCount = uiState.tracks.size,
                    onDefaultHomePageChange = viewModel::setDefaultHomePage,
                    onOpenThemeSettings = {
                        themeSettingsListState.requestScrollToItem(0)
                        themeSettingsScrollBehavior.state.heightOffset = 0f
                        themeSettingsScrollBehavior.state.contentOffset = 0f
                        currentRoute = AppRoute.THEME_SETTINGS
                    },
                    onOpenLyricsSettings = {
                        currentRoute = AppRoute.LYRICS_SETTINGS
                    },
                    onOpenContentSettings = { currentRoute = AppRoute.CONTENT_SETTINGS },
                    onOpenWidgetSettings = { currentRoute = AppRoute.WIDGET_SETTINGS },
                    onOpenAbout = { currentRoute = AppRoute.ABOUT },
                    onOpenBackup = { currentRoute = AppRoute.BACKUP },
                    onOpenPlaybackBehavior = { currentRoute = AppRoute.PLAYBACK_BEHAVIOR },
                    onOpenAudioOutput = { currentRoute = AppRoute.AUDIO_OUTPUT },
                    onOpenScanSettings = {
                        currentRoute = AppRoute.SCAN_SETTINGS
                    },
                    onOpenStatistics = {
                        currentRoute = AppRoute.MUSIC_STATISTICS
                    },
                    onOpenListeningStatistics = {
                        currentRoute = AppRoute.LISTENING_STATISTICS
                    },
                    scrollBehavior = scrollBehavior,
                    contentPadding = contentPadding,
                )
            }
        }
        val content: @Composable (PaddingValues) -> Unit =
            { outerPadding ->
            FixedPageBackgroundHost(
                modifier = Modifier.fillMaxSize(),
                refreshSignal = {
                    pagerState.currentPage + pagerState.currentPageOffsetFraction +
                        if (librarySplitView) libraryPagerState.currentPageOffsetFraction else 0f
                },
            ) {
            // Each page owns its top bar so the title moves with the Pager, like the Miuix demo.
            val rootPageNestedScroll = if (requestedBottomBarStyle == BottomBarStyle.GLASS && (!landscape || phoneLandscape)) {
                // Let the root scrollable settle edge drags handed off by its preview rows.
                remember { object : NestedScrollConnection { } }
            } else {
                PagerDefaults.pageNestedScrollConnection(pagerState, Orientation.Horizontal)
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .overScrollHorizontal()
                    .trackFixedWallpaperMotion(),
                userScrollEnabled = !(landscape && !phoneLandscape && requestedBottomBarStyle == BottomBarStyle.GLASS) && rootPagerUserScrollEnabled(
                    selectedTab = visibleTabs.getOrElse(playerPagerState.selectedPage) {
                        visibleTabs.firstOrNull() ?: BottomBarTab.SONGS
                    },
                    homeRecommendationGestureActive = homeRecommendationGestureActive,
                ),
                verticalAlignment = Alignment.Top,
                beyondViewportPageCount = maxOf(
                    1, pagerState.currentPage - firstVisitedPage, lastVisitedPage - pagerState.currentPage,
                    kotlin.math.abs(playerPagerState.selectedPage - pagerState.currentPage),
                ),
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    snapAnimationSpec = PlayerPagerNavigationSpringSpec,
                ),
                pageNestedScrollConnection = rootPageNestedScroll,
                overscrollEffect = null,
                key = { visibleTabs[it] },
            ) { page ->
                Box(rememberRootPageConstraints(pagerState, page), propagateMinConstraints = true) {
                CompositionLocalProvider(LocalRootPageWallpaperFixed provides true) {
                when (val tab = visibleTabs[page]) {
                    BottomBarTab.HOME -> PlayerPage(
                        title = homeTitle,
                        outerPadding = outerPadding,
                        scrollBehavior = homeScrollBehavior,
                        useSmallTopAppBar = useSmallTopAppBar,
                        actions = {
                            if (BottomBarTab.SETTINGS !in visibleTabs) {
                                IconButton(onClick = ::openSettingsFromShortcut) {
                                    Icon(MiuixIcons.Symbol.Settings.toImageVector(), settingsTitle)
                                }
                            }
                        },
                    ) { contentPadding, scrollBehavior ->
                        HomeScreen(
                            tracks = uiState.tracks,
                            recommendations = homeRecommendations,
                            playlists = playlistState.playlists,
                            playlistsLoaded = playlistState.loaded,
                            scanStatus = uiState.scanStatus,
                            blurEnabled = settings.blurEnabled,
                            onOpenPlaylists = {
                                sidebarEntryRoute = null
                                currentRoute = AppRoute.PLAYLISTS
                            },
                            onOpenScanSettings = {
                                currentRoute = AppRoute.SCAN_SETTINGS
                            },
                            onCreatePlaylist = {
                                if (playlistState.loaded) {
                                    playlistCreateRequest = PlaylistCreateRequest(
                                        tracks = emptyList(),
                                        openAfterCreate = true,
                                        detailParentRoute = AppRoute.ROOT,
                                    )
                                }
                            },
                            onPlaylistClick = { playlist ->
                                openPlaylist(playlist.id, AppRoute.ROOT)
                            },
                            onRecommendationClick = { track, recommendations ->
                                handleSongListTrackClick(
                                    selectedTrack = track,
                                    currentTrackContentUri =
                                        viewModel.playbackState.value.currentItem?.contentUri,
                                    onOpenPlayer = openCurrentPlayer,
                                    onPlayTrack = {
                                        viewModel.playHomeRecommendation(track, recommendations)
                                    },
                                )
                            },
                            onRecommendationGestureActiveChanged = { active ->
                                homeRecommendationGestureActive = active
                            },
                            scrollBehavior = scrollBehavior,
                            listState = homeListState,
                            landscape = windowWidth > windowHeight,
                            contentPadding = contentPadding,
                        )
                    }

                    BottomBarTab.SONGS -> PlayerPage(
                        searchHeader = { backdrop, surfaceAlpha ->
                            SearchTabs(lyrics, backdrop, surfaceAlpha, Modifier.padding(top = 12.dp)) { lyrics = it }
                        },
                        title = if (songsSelectionMode) {
                            if (selectedSongUris.isEmpty()) {
                                stringResource(R.string.selection_choose_songs)
                            } else {
                                stringResource(
                                    R.string.selection_selected_count,
                                    selectedSongUris.size,
                                )
                            }
                        } else {
                            musicTitle
                        },
                        // Keep the measured subtitle line while selection mode changes the title.
                        // Hiding its color preserves the title baseline and list position.
                        subtitle = pluralStringResource(
                            R.plurals.short_song_count,
                            uiState.tracks.size,
                            uiState.tracks.size,
                        ),
                        subtitleVisible = !songsSelectionMode,
                        outerPadding = outerPadding,
                        scrollBehavior = songsScrollBehavior,
                        useSmallTopAppBar = useSmallTopAppBar,
                        hasAlphabetIndex = true,
                        navigationIcon = {
                            SelectionNavigationIconAnimatedContent(
                                selectionMode = songsSelectionMode,
                                onCloseSelection = {
                                    selectedSongUris = emptySet()
                                    songsSelectionMode = false
                                },
                                defaultNavigationIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (settingsEntryVisible && settingsEntryPage == BottomBarTab.SONGS) {
                                            SettingsEntryButton(onClick = ::openSettingsFromShortcut)
                                        }
                                        ShufflePlayButton(
                                            enabled = musicPresentation.items.isNotEmpty(),
                                            onClick = { viewModel.shuffleTracks(musicPresentation.items) },
                                        )
                                    }
                                },
                            )
                        },
                        actions = {
                            val toggleSearch = {
                                if (!songSearchVisible) lyrics = false
                                songSearchVisible = !songSearchVisible
                                songSearchFocused = songSearchVisible
                            }
                            val searchInBottomBar = publishLibraryBottomSearchAction(
                                visible = songSearchVisible,
                                bottomActionActive = navigationPresentationTab == BottomBarTab.SONGS,
                                onClick = toggleSearch,
                            )
                            SelectionActionsAnimatedContent(
                                selectionMode = songsSelectionMode,
                                selectionActions = {
                                    AddSelectedTracksActions(
                                        tracks = musicPresentation.items,
                                        selectedUris = selectedSongUris,
                                        onSelectionChange = { selectedSongUris = it },
                                        onAddToPlaylist = openPlaylistPickerForSelection,
                                        onAddToQueue = viewModel::insertIntoQueue,
                                        onAdded = {
                                            selectedSongUris = emptySet()
                                            songsSelectionMode = false
                                        },
                                    )
                                },
                                defaultActions = {
                                    LibrarySearchButton(
                                        visible = songSearchVisible,
                                        onClick = toggleSearch,
                                        available = !searchInBottomBar,
                                    )
                                    MusicSortButton(
                                        config = musicSortConfig,
                                        onConfigChange = { config ->
                                            musicSortFieldOrdinal = config.field.ordinal
                                            musicSortDescending = config.descending
                                            viewModel.setMusicSortConfig(config)
                                        },
                                    )
                                },
                            )
                        },
                        bottomContent = {
                            LibrarySearchBar(
                                visible = songSearchVisible,
                                focused = songSearchFocused,
                                backEnabled = visibleTabs.getOrNull(pagerState.currentPage) == BottomBarTab.SONGS,
                                queryState = songSearchQuery,
                                label = stringResource(R.string.search_hint),
                                onFocusedChange = { songSearchFocused = it },
                                onVisibleChange = { visible ->
                                    songSearchVisible = visible
                                    if (!visible) {
                                        songSearchFocused = false
                                    }
                                },
                            )
                        },
                    ) { contentPadding, scrollBehavior ->
                        val searchQuery = LocalGlassSearchQuery.current
                        val showingSearch = searchQuery != null
                        val songResults = rememberLibrarySearch(
                            musicPresentation.queueItems, songSearchQuery, searchQuery, songSearchFields,
                            match = songSearchFields::match,
                        )
                        val lyricResults = if (showingSearch) {
                            rememberLyricMatches(viewModel.lyricIndex, musicPresentation.queueItems, searchQuery.orEmpty(), settings)
                        } else null
                        val resultsPage: @Composable (LyricMatches?) -> Unit = { matches ->
                            val songs = matches?.songs ?: songResults
                            MusicListScreen(
                                showLocateAction = !showingSearch,
                                showIndex = !showingSearch,
                                showScrollBarWhenUnindexed = !showingSearch,
                                currentTrackContentUri = compactPlayback.currentItem?.contentUri,
                                miniPlayerTop = miniPlayerTop,
                                playerContentBounds = playerContentBounds,
                                onTrackClick = onSongListTrackClick,
                                displayedTracks = songs.displayed,
                                afterTrack = if (matches == null) null else { track ->
                                    val lines = matches.lines[track.contentUri].orEmpty()
                                    item(key = "lyrics:${track.contentUri}", contentType = "lyrics") {
                                        LyricMatchGroup(lines, matches.songs.query) { start ->
                                            viewModel.playLyric(track, start)
                                        }
                                    }
                                },
                                queueTracks = songs.queue,
                                sectionIndexMap = musicPresentation.queueSectionIndexMap,
                                scanStatus = uiState.scanStatus.forPresentation(uiState.tracks, musicPresentation.queueItems),
                                currentTrackId = currentTrackId,
                                query = songs.query,
                                sortConfig = musicPresentation.sortConfig,
                                onAddToQueue = viewModel::insertIntoQueue,
                                onAddToPlaylist = { track ->
                                    openPlaylistPicker(listOf(track))
                                },
                                onGoToAlbum = openTrackAlbum,
                                artistGroups = uiState.artists,
                                onGoToArtist = openTrackArtist,
                                onExternalEditReturned =
                                    viewModel::refreshTrackAfterExternalEdit,
                                showMusicTagEditor = settings.showMusicTagEditor,
                                showLyricoEditor = settings.showLyricoEditor,
                                showLunaBeatEditor = settings.showLunaBeatEditor,
                                showSaltAudioEditor = settings.showSaltAudioEditor,
                                showSaltAudioAnalyzer = settings.showSaltAudioAnalyzer,
                                scrollBehavior = scrollBehavior,
                                listState = when {
                                    matches != null -> lyricSearchListState
                                    showingSearch -> songsSearchListState
                                    else -> songsListState
                                },
                                onRefresh = if (settings.songListPullToRefresh && !showingSearch) {
                                    viewModel::scanMusic
                                } else null,
                                contentPadding = contentPadding,
                                selectionMode = songsSelectionMode,
                                selectedTrackUris = selectedSongUris,
                                onSelectionChange = { selectedSongUris = it },
                                onSelectionModeChange = { songsSelectionMode = it },
                            )
                        }
                        if (lyricResults == null) {
                            resultsPage(null)
                        } else {
                            val query = searchQuery.orEmpty()
                            val songsReady = query.isBlank() || songResults.query == query
                            val lyricsReady = query.isBlank() || lyricResults.songs.query == query.trim()
                            SearchResultsPager(
                                lyrics = lyrics,
                                songsReady = songSearchVisible && songsReady,
                                lyricsReady = songSearchVisible && lyricsReady,
                            ) { page ->
                                resultsPage(if (page == 1) lyricResults else null)
                            }
                        }
                    }

                    BottomBarTab.LIBRARY -> libraryContent(outerPadding, null, null)

                    BottomBarTab.SETTINGS -> settingsContent(outerPadding, null)
                    BottomBarTab.PLAYLISTS -> playlistLibrary(outerPadding.calculateBottomPadding(), null)
                    BottomBarTab.ALBUMS, BottomBarTab.ARTISTS, BottomBarTab.FOLDERS ->
                        libraryContent(outerPadding, libraryRoutes.indexOf(tab.standaloneRoute), null)

                }
                }
                }
            }
            }
        }

        val currentRouteContentKey = when (currentRoute) {
            AppRoute.ALBUM_DETAIL -> selectedAlbumKey
            AppRoute.ARTIST_DETAIL -> selectedArtistKey
            AppRoute.FOLDER_DETAIL -> selectedFolderKey
            AppRoute.INTERNAL_STORAGE -> INTERNAL_STORAGE_ROOT
            AppRoute.PLAYLIST_DETAIL -> selectedPlaylistId
            else -> null
        }
        val baseNavBackStack = remember(
            currentRoute,
            currentRouteContentKey,
            albumParentRoute,
            albumParentArtistKey,
            artistParentRoute,
            artistParentAlbumKey,
            playlistParentRoute,
            selectedPlaylistId,
            standaloneLibraryParent,
            settingsOpenedFromShortcut,
        ) {
            val root = AppNavDestination(AppRoute.ROOT, depth = 0)
            val playlistStack = buildList {
                add(root)
                if (playlistParentRoute == AppRoute.PLAYLISTS) {
                    add(AppNavDestination(AppRoute.PLAYLISTS, depth = size))
                }
                add(AppNavDestination(AppRoute.PLAYLIST_DETAIL, selectedPlaylistId, depth = size))
            }
            val libraryParentStack = when (standaloneLibraryParent) {
                AppRoute.ROOT -> listOf(root)
                AppRoute.PLAYLIST_DETAIL -> playlistStack
                else -> listOf(root, AppNavDestination(standaloneLibraryParent, depth = 1))
            }
            val destinations = when {
                currentRoute == AppRoute.ROOT -> listOf(root)
                currentRoute == AppRoute.INTERNAL_STORAGE -> buildList {
                    addAll(libraryParentStack)
                    add(AppNavDestination(AppRoute.INTERNAL_STORAGE, contentKey = INTERNAL_STORAGE_ROOT, depth = size))
                }
                currentRoute == AppRoute.ALBUM_DETAIL &&
                    albumParentRoute == AppRoute.ARTIST_DETAIL &&
                    albumParentArtistKey != null -> buildList {
                    addAll(libraryParentStack)
                    add(
                        AppNavDestination(
                            route = AppRoute.ARTIST_DETAIL,
                            contentKey = albumParentArtistKey,
                            depth = size,
                        ),
                    )
                    add(
                        AppNavDestination(
                            route = AppRoute.ALBUM_DETAIL,
                            contentKey = selectedAlbumKey,
                            depth = size,
                        ),
                    )
                }
                currentRoute == AppRoute.ARTIST_DETAIL &&
                    artistParentRoute == AppRoute.ALBUM_DETAIL &&
                    artistParentAlbumKey != null -> buildList {
                    addAll(libraryParentStack)
                    if (
                        albumParentRoute == AppRoute.ARTIST_DETAIL &&
                            albumParentArtistKey != null
                    ) {
                        add(
                            AppNavDestination(
                                route = AppRoute.ARTIST_DETAIL,
                                contentKey = albumParentArtistKey,
                                depth = size,
                            ),
                        )
                    }
                    add(
                        AppNavDestination(
                            route = AppRoute.ALBUM_DETAIL,
                            contentKey = artistParentAlbumKey,
                            depth = size,
                        ),
                    )
                    add(
                        AppNavDestination(
                            route = AppRoute.ARTIST_DETAIL,
                            contentKey = selectedArtistKey,
                            depth = size,
                        ),
                    )
                }
                currentRoute == AppRoute.BLOCKED_FOLDERS ||
                    currentRoute == AppRoute.HIDDEN_SONGS -> listOf(
                    root,
                    AppNavDestination(
                        route = AppRoute.SCAN_SETTINGS,
                        depth = 1,
                    ),
                    AppNavDestination(
                        route = currentRoute,
                        depth = 2,
                    ),
                )
                currentRoute == AppRoute.MAIN_BACKGROUND ||
                    currentRoute == AppRoute.NAVIGATION_STYLE_SETTINGS ||
                    currentRoute == AppRoute.PLAYBACK_STYLE_SETTINGS -> listOf(
                    root,
                    AppNavDestination(AppRoute.THEME_SETTINGS, depth = 1),
                    AppNavDestination(currentRoute, depth = 2),
                )
                currentRoute == AppRoute.LYRICS_INTERFACE -> listOf(
                    root,
                    AppNavDestination(AppRoute.LYRICS_SETTINGS, depth = 1),
                    AppNavDestination(AppRoute.LYRICS_INTERFACE, depth = 2),
                )
                currentRoute == AppRoute.SPONSOR -> listOf(
                    root,
                    AppNavDestination(AppRoute.ABOUT, depth = 1),
                    AppNavDestination(AppRoute.SPONSOR, depth = 2),
                )
                currentRoute == AppRoute.PLAYLIST_DETAIL -> playlistStack
                currentRoute in listOf(AppRoute.ALBUM_DETAIL, AppRoute.ARTIST_DETAIL, AppRoute.FOLDER_DETAIL) &&
                    standaloneLibraryParent != AppRoute.ROOT -> libraryParentStack + AppNavDestination(
                    route = currentRoute,
                    contentKey = currentRouteContentKey,
                    depth = libraryParentStack.size,
                )
                else -> listOf(
                    root,
                    AppNavDestination(
                        route = currentRoute,
                        contentKey = currentRouteContentKey,
                        depth = 1,
                    ),
                )
            }
            if (settingsOpenedFromShortcut && currentRoute != AppRoute.ROOT && currentRoute != AppRoute.SETTINGS_HOME) {
                listOf(root, AppNavDestination(AppRoute.SETTINGS_HOME, depth = 1)) +
                    destinations.drop(1).map { it.copy(depth = it.depth + 1) }
            } else destinations
        }
        val desiredNavBackStack = if (showEqualizer) {
            baseNavBackStack + AppNavDestination(AppRoute.EQUALIZER, depth = baseNavBackStack.size)
        } else baseNavBackStack
        val windowStack = rememberNavBackStack<WindowDestination>(WindowDestination.PLAYER_SCAFFOLD)
        val updateOpen = windowStack.last() == WindowDestination.UPDATE
        fun openUpdates() {
            if (updates != null && windowStack.last() != WindowDestination.UPDATE) {
                windowStack.add(WindowDestination.UPDATE)
            }
        }
        fun closeUpdates() {
            if (windowStack.last() == WindowDestination.UPDATE) windowStack.removeAt(windowStack.lastIndex)
        }
        val navBackStack = rememberNavBackStack<AppNavDestination>(
            *desiredNavBackStack.toTypedArray(),
        )
        // Reconcile before composing entries so no frame renders the new route with the old stack.
        Snapshot.withMutableSnapshot {
            synchronizeAppNavBackStack(navBackStack, desiredNavBackStack)
        }
        fun popRoute() {
            if (showEqualizer) {
                viewModel.finishEqualizerEdit()
                showEqualizer = false
                if (navBackStack.lastOrNull()?.let { (it as? AppNavDestination)?.route } == AppRoute.EQUALIZER) {
                    navBackStack.removeAt(navBackStack.lastIndex)
                }
                if (returnToPlayerFromEqualizer) openCurrentPlayer()
                returnToPlayerFromEqualizer = false
                return
            }
            val previousRoute = currentRoute
            if (currentRoute == AppRoute.INTERNAL_STORAGE) {
                val trail = internalStorageDirectoryTrail(internalStoragePath)
                val parent = trail.getOrNull(trail.lastIndex - 1)
                if (parent == null) currentRoute = standaloneLibraryParent else internalStoragePath = parent
            } else if (
                currentRoute == AppRoute.ALBUM_DETAIL &&
                albumParentRoute == AppRoute.ARTIST_DETAIL &&
                albumParentArtistKey != null
            ) {
                returnToAlbumParentArtist(null)
            } else if (
                currentRoute == AppRoute.ARTIST_DETAIL &&
                artistParentRoute == AppRoute.ALBUM_DETAIL &&
                artistParentAlbumKey != null
            ) {
                returnToArtistParentAlbum(null)
            } else if (
                currentRoute == AppRoute.BLOCKED_FOLDERS ||
                currentRoute == AppRoute.HIDDEN_SONGS
            ) {
                currentRoute = AppRoute.SCAN_SETTINGS
            } else if (currentRoute == AppRoute.LYRICS_INTERFACE) {
                currentRoute = AppRoute.LYRICS_SETTINGS
            } else if (
                currentRoute == AppRoute.MAIN_BACKGROUND ||
                currentRoute == AppRoute.NAVIGATION_STYLE_SETTINGS ||
                currentRoute == AppRoute.PLAYBACK_STYLE_SETTINGS
            ) {
                currentRoute = AppRoute.THEME_SETTINGS
            } else if (currentRoute == AppRoute.SPONSOR) {
                currentRoute = AppRoute.ABOUT
            } else if (
                currentRoute == AppRoute.PLAYLIST_DETAIL &&
                playlistParentRoute == AppRoute.PLAYLISTS
            ) {
                currentRoute = AppRoute.PLAYLISTS
            } else {
                currentRoute = when (currentRoute) {
                    AppRoute.ALBUM_DETAIL, AppRoute.ARTIST_DETAIL, AppRoute.FOLDER_DETAIL -> standaloneLibraryParent
                    AppRoute.SETTINGS_HOME -> AppRoute.ROOT
                    else -> if (settingsOpenedFromShortcut) AppRoute.SETTINGS_HOME else AppRoute.ROOT
                }
            }
            // Miuix consumes the pop synchronously before releasing predictive gesture ownership.
            if (currentRoute != previousRoute && navBackStack.size > 1) {
                navBackStack.removeAt(navBackStack.lastIndex)
            }
        }
        val navigateBack = {
            Snapshot.withMutableSnapshot {
                when {
                    showEqualizer -> popRoute()
                    detailSelectionActive -> detailSelectionExitRequest += 1
                    showQueue -> showQueue = false
                    else -> popRoute()
                }
            }
        }
        val missingLibraryDetails = if (uiState.settingsLoaded && uiState.scanStatus !is ScanStatus.Scanning) {
            remember(desiredNavBackStack, uiState.albums, uiState.artists, uiState.folders) {
                desiredNavBackStack.missingLibraryDetailCount(uiState.albums, uiState.artists, uiState.folders)
            }
        } else 0
        val hapticFeedback = LocalHapticFeedback.current
        val onNavigationTabSelected: (Int) -> Unit = { selectedTab ->
            val shouldHaptic = shouldTriggerTabSwitchHaptic(
                enabled = settings.hapticFeedbackEnabled,
                selectedPage = playerPagerState.selectedPage,
                targetPage = selectedTab,
            )
            if (shouldHaptic) hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
            val wideSidebar = landscape && !phoneLandscape && requestedBottomBarStyle == BottomBarStyle.GLASS
            if (showEqualizer) viewModel.finishEqualizerEdit()
            Snapshot.withMutableSnapshot {
                if (wideSidebar && (showEqualizer || currentRoute != AppRoute.ROOT)) {
                    sidebarEntryRoute = AppRoute.ROOT
                }
                showEqualizer = false
                returnToPlayerFromEqualizer = false
                settingsOpenedFromShortcut = false
                if (navBackStack.size > 1) navBackStack.subList(1, navBackStack.size).clear()
                currentRoute = AppRoute.ROOT
            }
            if (wideSidebar) playerPagerState.snapToPage(selectedTab)
            else playerPagerState.animateToPage(selectedTab)
        }
        var customBackgroundBlurPreview by remember(settings.customBackgroundId) {
            mutableStateOf<Int?>(null)
        }
        LaunchedEffect(settings.customBackgroundBlurPercent, customBackgroundBlurPreview) {
            if (customBackgroundBlurPreview == settings.customBackgroundBlurPercent) {
                customBackgroundBlurPreview = null
            }
        }
        val customPageBackground = rememberCustomPageBackground(
            settings, loadedCustomBackground, customBackgroundBlurPreview,
        )
        var customBackgroundDimPreview by remember(settings.customBackgroundId) { mutableStateOf<Int?>(null) }
        LaunchedEffect(settings.customBackgroundDimPercent, customBackgroundDimPreview) {
            if (customBackgroundDimPreview == settings.customBackgroundDimPercent) customBackgroundDimPreview = null
        }
        var customBackgroundCardBlurPreview by remember(settings.customBackgroundId) { mutableStateOf<Int?>(null) }
        LaunchedEffect(settings.customBackgroundCardBlurPercent, customBackgroundCardBlurPreview) {
            if (customBackgroundCardBlurPreview == settings.customBackgroundCardBlurPercent) customBackgroundCardBlurPreview = null
        }
        var customBackgroundCardOpacityPreview by remember(settings.customBackgroundId) { mutableStateOf<Int?>(null) }
        LaunchedEffect(settings.customBackgroundCardOpacityPercent, customBackgroundCardOpacityPreview) {
            if (customBackgroundCardOpacityPreview == settings.customBackgroundCardOpacityPercent) customBackgroundCardOpacityPreview = null
        }
        CompositionLocalProvider(
            LocalPlayerFeatures provides settings,
            LocalTrackMutationActions provides TrackMutationActions(
                hiddenContentUris = hiddenTrackUris,
                onHide = viewModel::hideTrack,
                onRestore = viewModel::restoreTracks,
                onDelete = deleteTrackSource,
            ),
            LocalCustomPageBackground provides customPageBackground,
            LocalCustomBackgroundBlurRadius provides customWallpaperBlurRadius(
                customBackgroundBlurPreview ?: settings.customBackgroundBlurPercent,
            ),
            LocalSongListArtworkVisible provides settings.showSongListArtwork,
            LocalAllowRectangularSongListArtwork provides settings.allowRectangularSongListArtwork,
            LocalSongListFileNameVisible provides settings.showSongListFileName,
            LocalSongListDurationVisible provides settings.showSongListDuration,
            LocalCustomBackgroundDimAlpha provides
                (normalizeCustomBackgroundDimPercent(customBackgroundDimPreview ?: settings.customBackgroundDimPercent) / 100f),
            LocalPageCardBlurRadius provides pageCardBlurRadius(
                customBackgroundCardBlurPreview ?: settings.customBackgroundCardBlurPercent,
            ),
            LocalPageCardSurfaceAlpha provides pageCardSurfaceAlpha(
                customBackgroundCardOpacityPreview ?: settings.customBackgroundCardOpacityPercent,
            ),
            LocalTopBarBlurSettings provides TopBarBlurSettings(
                blurEnabled = settings.blurEnabled,
            ),
        ) {
            val rootContainerColor = rootPageContainerColor()
            val opaqueRoot = rootContainerColor.isUnspecified
            FixedPageBackgroundHost(
                modifier = Modifier.fillMaxSize(),
                refreshSignal = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
                opaqueContent = opaqueRoot,
            ) {
            val bottomSheetBackdrop = rememberBlurBackdrop(opaqueContent = opaqueRoot)
            val overlayBackdropConsumers = remember { mutableStateMapOf<Any, Unit>() }
        val currentRouteIsRoot = !showEqualizer && currentRoute == AppRoute.ROOT
        val useBottomSearch = requestedBottomBarStyle == BottomBarStyle.GLASS &&
            (!landscape || phoneLandscape) && settings.bottomBarItemCount <= 4
        val useCurrentBottomSearch = useBottomSearch &&
            (currentRouteIsRoot || !renderedNavigationOptions.hideBottomBarOnSecondary)
            // Overlay content is composed by the root popup host.
            CompositionLocalProvider(
                LocalGlassMenus provides glassMenus,
                LocalBottomSheetBlurBackdrop provides bottomSheetBackdrop,
                LocalRootOverlayBackdropConsumers provides overlayBackdropConsumers,
            ) {
                Scaffold(
                    modifier = Modifier.customPageBackground(),
                    containerColor = rootContainerColor,
                    popupHost = {
                        GlassMenuLayer(glassMenus)
                        MiuixPopupHost()
                    },
                ) { _ ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .captureRootOverlayBackdrop(bottomSheetBackdrop) { menuNeedsBackdrop }
                        .then(if (opaqueRoot) Modifier.background(MiuixTheme.colorScheme.surface) else Modifier),
                ) {
                    if (updates != null) {
                        UpdateReminder(
                            updates,
                            visible = !updateOpen && currentRoute == AppRoute.ROOT && !showEqualizer && !playerMounted,
                            open = ::openUpdates,
                        )
                    }
                    val searchDestination = desiredNavBackStack.lastOrNull()?.entryContentKey()
                    val currentSearchAction = bottomSearchActions.values.firstOrNull {
                        useCurrentBottomSearch && it.owner == searchDestination && it.active.value
                    }
                    val searchDestinationKey = searchDestination to navigationPresentationPage.takeIf { currentRoute == AppRoute.ROOT }
                    var preparedSearchDestination by remember { mutableStateOf<Pair<String?, Int?>?>(null) }
                    val destinationHasSearch = !showEqualizer && useCurrentBottomSearch && when (currentRoute) {
                        AppRoute.ROOT -> when (navigationPresentationTab) {
                            BottomBarTab.SONGS, BottomBarTab.ALBUMS, BottomBarTab.ARTISTS -> true
                            BottomBarTab.LIBRARY -> librarySplitView &&
                                libraryPagerSelection.selectedPage != LIBRARY_FOLDERS_TAB_INDEX
                            else -> false
                        }
                        AppRoute.ALBUMS, AppRoute.ARTISTS, AppRoute.PLAYLIST_DETAIL -> true
                        AppRoute.FOLDER_DETAIL -> uiState.folders.any {
                            it.key == selectedFolderKey && it.tracks.isNotEmpty()
                        }
                        AppRoute.INTERNAL_STORAGE -> internalStorageHierarchy.directories[
                            internalStorageHierarchy.closestDirectoryKey(internalStoragePath)
                        ]?.tracks?.isNotEmpty() == true
                        else -> false
                    }
                    if (currentSearchAction != null || !destinationHasSearch) {
                        SideEffect { preparedSearchDestination = searchDestinationKey }
                    }
                    val pageNavigationHideMotion = if (currentRouteIsRoot) null
                        else secondaryPageEnterMotion(settings.navigationTransitionStyle)
                    val sidebarSelection = selectedSidebarShortcut(desiredNavBackStack, sidebarRoutes)
                    val pageScaffoldContent: @Composable () -> Unit = {
                    PlayerScaffold(
                            playerNavigationOffset = {
                                playerNavigationOffset(
                                    source = playerTransition.overlayMiniPlayerBounds,
                                    target = playerTransition.fullPlayerBounds,
                                    progress = playerTransition.progress,
                                )
                            },
                            bottomSearchAction = currentSearchAction,
                            showBottomSearch = currentSearchAction != null ||
                                (destinationHasSearch && preparedSearchDestination != searchDestinationKey),
                            searchExpanded = currentSearchAction?.expanded?.value == true,
                            searchOpen = currentSearchAction?.searchOpen?.value == true,
                            selectedTab = playerPagerState.selectedPage,
                            visibleTabs = visibleTabs,
                            onTabSelected = onNavigationTabSelected,
                            sidebarShortcutItems = rootNavigationItems(sidebarTabs),
                            selectedSidebarShortcut = sidebarSelection,
                            selectedSidebarPrimaryTab = sidebarShortcutPrimaryTab(sidebarSelection?.let { sidebarRoutes[it] })
                                ?.let(visibleTabs::indexOf)?.takeIf { it >= 0 },
                            onSidebarShortcutSelected = { index ->
                                val target = sidebarRoutes[index]
                                val librarySection = libraryRoutes.indexOf(target)
                                val libraryTab = visibleTabs.indexOf(BottomBarTab.LIBRARY)
                                if (librarySplitView && librarySection >= 0 && libraryTab >= 0) {
                                    onNavigationTabSelected(libraryTab)
                                    libraryPagerSelection.snapToPage(librarySection)
                                } else {
                                    if (showEqualizer) viewModel.finishEqualizerEdit()
                                    Snapshot.withMutableSnapshot {
                                        if (showEqualizer || currentRoute != target) {
                                            sidebarEntryRoute = target
                                        }
                                        showEqualizer = false
                                        returnToPlayerFromEqualizer = false
                                        settingsOpenedFromShortcut = false
                                        currentRoute = target
                                    }
                                }
                            },
                            navigationHideMotion = pageNavigationHideMotion,
                            showNavigation = shouldShowNavigation(
                                currentRouteIsRoot = currentRouteIsRoot,
                                hideBottomBarOnSecondary = renderedNavigationOptions.hideBottomBarOnSecondary,
                                landscape = landscape,
                                requestedBottomBarStyle = requestedBottomBarStyle,
                                renderedBottomBarStyle = effectiveRenderedBottomBarStyle,
                            ),
                            showNavigationRailOnSecondary =
                                landscape &&
                                    (requestedBottomBarStyle == BottomBarStyle.NORMAL ||
                                        requestedBottomBarStyle == BottomBarStyle.LIQUID_GLASS ||
                                        requestedBottomBarStyle == BottomBarStyle.GLASS),
                            persistedNavigationRailExpanded = settings.navigationRailExpanded,
                            onNavigationRailExpandedChange = viewModel::setNavigationRailExpanded,
                            bottomBarStyle = renderedBottomBarStyle,
                            smallPlayerBar = renderedSmallPlayerBar,
                            liquidGlassSupported = liquidGlassSupported,
                            isDark = isDark,
                            blurEnabled = settings.blurEnabled,
                            backdropRefreshKey = currentRoute,
                            backdropPagingSignal = {
                                pagerState.currentPage + pagerState.currentPageOffsetFraction +
                                    if (librarySplitView) libraryPagerState.currentPageOffsetFraction else 0f
                            },
                            miniPlayer = { chrome, modifier ->
                                MiniPlayerHost(
                                    modifier = modifier,
                                    viewModel = viewModel,
                                    compactPlayback = compactPlaybackState,
                                    artworkState = miniArtworkState,
                                    circularArtwork = settings.circularArtwork,
                                    squareArtwork = squarePlayerArtwork,
                                    showMiniPlayerLyrics = settings.showMiniPlayerLyrics,
                                    lyricAnimationMode = settings.lyricAnimationMode,
                                    lyricAdvanceEnabled = settings.lyricAdvanceEnabled,
                                    chrome = chrome,
                                    onChromeChanged = { miniPlayerChrome = it },
                                    interactiveHighlight = miniPlayerInteractiveHighlight,
                                    onOpen = { scale, offsetX ->
                                        playerTransition.open(
                                            miniPlayerScale = scale,
                                            miniPlayerOffsetX = offsetX,
                                            requireFreshMiniFrame =
                                                chrome.liquidGlassActive && chrome.backdrop != null,
                                        )
                                    },
                                    onOpenQueue = { showQueue = true },
                                    onPlayerDragStart = { scale, offsetX ->
                                        playerTransition.beginMiniPlayerDrag(
                                            miniPlayerScale = scale,
                                            miniPlayerOffsetX = offsetX,
                                            requireFreshMiniFrame =
                                                chrome.liquidGlassActive && chrome.backdrop != null,
                                        )
                                    },
                                    onPlayerDrag = playerTransition::dragMiniPlayerBy,
                                    onPlayerDragEnd = playerTransition::endMiniPlayerDrag,
                                    onPlayerDragCancel = playerTransition::cancelDrag,
                                    capturedPressScale = playerTransition.capturedMiniPlayerPressScale,
                                    capturedSwipeTranslationX = playerTransition.capturedMiniPlayerOffsetX,
                                    playerContentLayer = miniPlayerContentLayer,
                                    frameRecordingGeneration = frameRecordingGeneration,
                                    recordForTransition = playerTransition.isMounted,
                                    drawInPlace =
                                        !playerTransition.isMounted || !playerTransition.sharedLayersReady,
                                    inPlaceContentAlpha = if (immersiveArtwork) {
                                        { playerSheetMiniContentAlpha(playerTransition.progress) }
                                    } else null,
                                    surfaceVisible =
                                        !playerTransition.isMounted ||
                                            !playerTransition.sharedLayersReady,
                                    sharedArtworkVisible =
                                        !playerTransition.separateArtworkOverlayReady ||
                                            !playerTransition.isTransitionActive ||
                                            !sharedPlayerArtworkEnabled ||
                                            playerSheetArtworkIsOffscreen(playerTransition),
                                    playerSheetProgress = { playerTransition.progress },
                                    onLayerRecorded = { generation, size ->
                                        playerTransition.markMiniContentFrameRecorded(
                                            windowSize,
                                            generation,
                                            size,
                                        )
                                    },
                                    onPlayerBoundsChanged = { playerTransition.updateMiniPlayerBounds(it, windowSize) },
                                    onPlayerContentBoundsChanged =
                                        { playerTransition.updateMiniPlayerContentBounds(it, windowSize) },
                                    onPlayerControlsBoundsChanged =
                                        { playerTransition.updateMiniPlayerControlsBounds(it, windowSize) },
                                    onArtworkBoundsChanged = { playerTransition.updateMiniArtworkBounds(it, windowSize) },
                                )
                            },
                    ) { outerPadding, _ ->
                            val layoutDirection = LocalLayoutDirection.current
                            val currentOuterPadding by rememberUpdatedState(outerPadding)
                            var retainedRootBottomPadding by remember(
                                miniPlayerUsesNormalChrome,
                            ) {
                                mutableStateOf(outerPadding.calculateBottomPadding())
                            }
                            if (currentRoute == AppRoute.ROOT) {
                                SideEffect {
                                    retainedRootBottomPadding = maxOf(
                                        retainedRootBottomPadding,
                                        outerPadding.calculateBottomPadding(),
                                    )
                                }
                            }
                            val rootPadding = PaddingValues(
                                start = outerPadding.calculateStartPadding(layoutDirection),
                                top = outerPadding.calculateTopPadding(),
                                end = outerPadding.calculateEndPadding(layoutDirection),
                                bottom = retainedRootBottomPadding,
                            )
                            val currentRootPadding by rememberUpdatedState(rootPadding)
                            Box(
                                modifier = Modifier.fillMaxSize().onGloballyPositioned {
                                    playerContentBounds = it.boundsInRoot()
                                },
                            ) {
                                val indexBottomPadding = miniPlayerTop?.takeIf {
                                    hasCurrentItem && playerContentBounds.height > 0f
                                }?.let { top ->
                                    with(density) {
                                        (playerContentBounds.bottom - top).coerceIn(0f, playerContentBounds.height).toDp()
                                    }
                                } ?: outerPadding.calculateBottomPadding()
                                CompositionLocalProvider(
                                    LocalAlphabetIndexBottomPadding provides indexBottomPadding,
                                ) {
                                PredictiveNavDisplay(
                                    backStack = navBackStack,
                                    predictiveBackEnabled =
                                        settings.predictiveBackEnabled && !showQueue,
                                    backEnabled = !playerTransition.isMounted,
                                    menuOwnsBack = { menuOwnsBack },
                                    withinPageBackEnabled = currentSearchAction?.searchOpen?.value == true ||
                                        (!showEqualizer && currentRoute == AppRoute.INTERNAL_STORAGE &&
                                        internalStoragePath != INTERNAL_STORAGE_ROOT && !showQueue),
                                    transitionStyle = settings.navigationTransitionStyle,
                                    isDark = isDark,
                                    onBack = {
                                        if (currentSearchAction?.searchOpen?.value == true) currentSearchAction.onClick.value()
                                        else navigateBack()
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    entry<AppNavDestination>(
                                        contentKey = AppNavDestination::entryContentKey,
                                        transition = if (
                                            landscape && !phoneLandscape &&
                                            shouldUseImmediateSidebarNavigation(windowWidth, windowHeight, requestedBottomBarStyle) &&
                                            sidebarEntryRoute != null
                                        ) ImmediateNavigationTransition else null,
                                        swipeDismiss = when {
                                            menuOwnsBack -> NavSwipeDirection.None
                                            !showEqualizer && currentRoute == AppRoute.INTERNAL_STORAGE &&
                                                internalStoragePath != INTERNAL_STORAGE_ROOT -> NavSwipeDirection.None
                                            else -> null
                                        },
                                    ) { route ->
                                        val transitionScope = LocalNavTransitionScope.current
                                        if (missingLibraryDetails > 0 && route == desiredNavBackStack.last()) {
                                            LaunchedEffect(route, missingLibraryDetails, transitionScope) {
                                                // Let an active back gesture commit or cancel before popping.
                                                snapshotFlow {
                                                    !transitionScope.isRunning && transitionScope.relativeDepth == 0f
                                                }.first { it }
                                                Snapshot.withMutableSnapshot {
                                                    if (currentRoute == route.route && navBackStack.lastOrNull() == route) {
                                                        detailSelectionActive = false
                                                        repeat(missingLibraryDetails) { popRoute() }
                                                    }
                                                }
                                            }
                                        }
                                        LaunchedEffect(route.route, sidebarEntryRoute, transitionScope) {
                                            if (route.route != sidebarEntryRoute) return@LaunchedEffect
                                            snapshotFlow {
                                                !transitionScope.isRunning && transitionScope.relativeDepth == 0f
                                            }.first { it }
                                            // End the immediate sidebar switch; subsequent pushes and pops use the normal transition.
                                            if (sidebarEntryRoute == route.route) sidebarEntryRoute = null
                                        }
                                        CompositionLocalProvider(
                                            LocalBottomSearchOwner provides route.entryContentKey(),
                                            LocalBottomSearchActions provides bottomSearchActions.takeIf {
                                                useBottomSearch &&
                                                    (route.route == AppRoute.ROOT || !renderedNavigationOptions.hideBottomBarOnSecondary)
                                            },
                                            LocalSecondaryTopBar provides (route.route != AppRoute.ROOT),
                                        ) {
                                            if (route.route == AppRoute.ROOT) {
                                                // Replace the item provider together with its page count and keys.
                                                key(rootPagerKey) { content(currentRootPadding) }
                                            } else {
                                                val routeBottomPadding =
                                                    currentOuterPadding
                                                        .calculateBottomPadding()
                                                Box(
                                                    modifier = Modifier.fillMaxSize(),
                                                ) {
                                                    when (route.route) {
                                                    AppRoute.NAVIGATION_STYLE_SETTINGS ->
                                                        NavigationStyleSettingsBottomSpace(
                                                            usesSideRail = landscape,
                                                            sideRailLayoutBottomPadding = routeBottomPadding,
                                                            style = effectiveRenderedBottomBarStyle,
                                                            smallPlayerBar = renderedSmallPlayerBar,
                                                            tabs = visibleTabs,
                                                            selectedTab = playerPagerState.selectedPage,
                                                        ) { bottomPadding ->
                                                            NavigationStyleSettingsScreen(
                                                                settings = settings,
                                                                bottomContentPadding = bottomPadding,
                                                                listState = rememberTaskListState(route.route.name),
                                                                scrollBehavior = MiuixScrollBehavior(),
                                                                liquidGlassSupported = liquidGlassSupported,
                                                                isDark = isDark,
                                                                onBack = navigateBack,
                                                                onNavigationStyleChange = viewModel::setBottomBarStyle,
                                                                onSmallPlayerBarChange = viewModel::setSmallPlayerBar,
                                                                onHideBottomBarOnSecondaryChange =
                                                                    viewModel::setHideBottomBarOnSecondary,
                                                            )
                                                        }

                                                    AppRoute.PLAYBACK_STYLE_SETTINGS ->
                                                        PlaybackStyleSettingsScreen(
                                                            settings = settings,
                                                            currentItem = artworkItem,
                                                            bottomContentPadding = routeBottomPadding,
                                                            listState = rememberTaskListState(route.route.name),
                                                            scrollBehavior = MiuixScrollBehavior(),
                                                            onBack = navigateBack,
                                                            onPlaybackBackgroundStyleChange =
                                                                viewModel::setPlaybackBackgroundStyle,
                                                            onDynamicFlowStyleChange = viewModel::setDynamicFlowStyle,
                                                            onAllowRectangularImmersiveArtworkChange =
                                                                viewModel::setAllowRectangularImmersiveArtwork,
                                                            onImmersiveBackgroundStyleChange = viewModel::setImmersiveBackgroundStyle,
                                                            onCoverShapeChange = viewModel::setCoverShape,
                                                            onArtworkFlipAnimationChange =
                                                                viewModel::setArtworkFlipAnimation,
                                                        )

                                                    AppRoute.INTERFACE_STYLE, AppRoute.THEME_SETTINGS ->
                                                        ThemeSettingsScreen(
                                                            settings = settings,
                                                            bottomContentPadding =
                                                                routeBottomPadding,
                                                            listState = themeSettingsListState,
                                                            scrollBehavior =
                                                                themeSettingsScrollBehavior,
                                                            onBack = navigateBack,
                                                            onThemeModeChange =
                                                                viewModel::setThemeMode,
                                                            onImmersiveModeChange =
                                                                viewModel::setImmersiveMode,
                                                            onHideStatusBarChange =
                                                                viewModel::setHideStatusBar,
                                                            onPureBlackBackgroundChange =
                                                                viewModel::setPureBlackBackground,
                                                            onInterfaceScaleChange =
                                                                viewModel::setInterfaceScalePercent,
                                                            onDynamicColorChange =
                                                                viewModel::setDynamicColorEnabled,
                                                            onDynamicColorPaletteStyleChange =
                                                                viewModel::setDynamicColorPaletteStyle,
                                                            onDynamicColorSpecChange =
                                                                viewModel::setDynamicColorSpec,
                                                            onDynamicColorSourceChange =
                                                                viewModel::setDynamicColorSource,
                                                            onOpenPlaybackStyle = {
                                                                currentRoute = AppRoute.PLAYBACK_STYLE_SETTINGS
                                                            },
                                                            onSpectrumStyleChange = viewModel::setSpectrumStyle,
                                                            onProgressInfoChange = viewModel::setProgressInfo,
                                                            onBarProgressChange = viewModel::setBarProgress,
                                                            onKeepPlayerScreenOnChange = viewModel::setKeepPlayerScreenOn,
                                                            onShowSongListArtworkChange =
                                                                viewModel::setShowSongListArtwork,
                                                            onAllowRectangularSongListArtworkChange =
                                                                viewModel::setAllowRectangularSongListArtwork,
                                                            onShowSongListFileNameChange =
                                                                viewModel::setShowSongListFileName,
                                                            onShowSongListDurationChange =
                                                                viewModel::setShowSongListDuration,
                                                            onPredictiveBackChange =
                                                                viewModel::setPredictiveBackEnabled,
                                                            onNavigationTransitionStyleChange =
                                                                viewModel::setNavigationTransitionStyle,
                                                            onHapticFeedbackEnabledChange =
                                                                viewModel::setHapticFeedbackEnabled,
                                                            liquidGlassSupported = liquidGlassSupported,
                                                            onBlurChange = viewModel::setBlurEnabled,
                                                            onOpenNavigationStyle = {
                                                                currentRoute = AppRoute.NAVIGATION_STYLE_SETTINGS
                                                            },
                                                            onOpenMainBackground = {
                                                                currentRoute = AppRoute.MAIN_BACKGROUND
                                                            },
                                                        )

                                                    AppRoute.MAIN_BACKGROUND ->
                                                        MainBackgroundScreen(
                                                            settings = settings,
                                                            bottomContentPadding = routeBottomPadding,
                                                            listState = rememberTaskListState(route.route.name),
                                                            scrollBehavior = MiuixScrollBehavior(),
                                                            onBack = navigateBack,
                                                            onImageChange = viewModel::setCustomBackground,
                                                            onDeleteImage = viewModel::deleteCustomBackground,
                                                            onBackgroundEnabledChange = viewModel::setCustomBackgroundEnabled,
                                                            onDimPercentChange = {
                                                                customBackgroundDimPreview = it
                                                                viewModel.setCustomBackgroundDimPercent(it)
                                                            },
                                                            onBlurPercentChange = {
                                                                customBackgroundBlurPreview = it
                                                                viewModel.setCustomBackgroundBlurPercent(it)
                                                            },
                                                            onCardBlurPercentChange = {
                                                                customBackgroundCardBlurPreview = it
                                                                viewModel.setCustomBackgroundCardBlurPercent(it)
                                                            },
                                                            onCardOpacityPercentChange = {
                                                                customBackgroundCardOpacityPreview = it
                                                                viewModel.setCustomBackgroundCardOpacityPercent(it)
                                                            },
                                                        )

                                                    AppRoute.LYRICS_SETTINGS ->
                                                        LyricsSettingsScreen(
                                                            settings = settings,
                                                            bottomContentPadding =
                                                                routeBottomPadding,
                                                            listState = rememberTaskListState(route.route.name),
                                                            scrollBehavior = MiuixScrollBehavior(),
                                                            onBack = navigateBack,
                                                            onLyricsOrderChange = viewModel::setLyricsOrder,
                                                            onShowMiniPlayerLyricsChange =
                                                                viewModel::setShowMiniPlayerLyrics,
                                                            onShowArtworkLyricsChange =
                                                                viewModel::setShowArtworkLyrics,
                                                            onArtworkLyricTextSizeChange = viewModel::setArtworkLyricTextSize,
                                                            onShowNotificationLyricsChange = viewModel::setShowNotificationLyrics,
                                                            onLsposedLyricsEnabledChange = viewModel::setLsposedLyricsEnabled,
                                                            onShowDesktopLyricsChange =
                                                                viewModel::setShowDesktopLyrics,
                                                            onDesktopLyricsDisplayChange = viewModel::setDesktopLyricsDisplay,
                                                            onHideDesktopLyricsWhenPausedChange = viewModel::setHideDesktopLyricsWhenPaused,
                                                            onHideDesktopLyricsWithoutLyricsChange = viewModel::setHideDesktopLyricsWithoutLyrics,
                                                            onDesktopLyricsLockedChange =
                                                                viewModel::setDesktopLyricsLocked,
                                                            onOpenLyricsInterface = {
                                                                currentRoute = AppRoute.LYRICS_INTERFACE
                                                            },
                                                        )

                                                    AppRoute.CONTENT_SETTINGS ->
                                                        ContentSettingsScreen(
                                                            settings = settings,
                                                            bottomContentPadding = routeBottomPadding,
                                                            listState = rememberTaskListState(route.route.name),
                                                            scrollBehavior = MiuixScrollBehavior(),
                                                            onBack = navigateBack,
                                                            onBottomBarOrderChange = viewModel::setBottomBarOrder,
                                                            onBottomBarItemCountChange = viewModel::setBottomBarItemCount,
                                                            onSettingsEntryPageChange = viewModel::setSettingsEntryPage,
                                                            onShowMusicTagEditorChange =
                                                                viewModel::setShowMusicTagEditor,
                                                            onShowLyricoEditorChange =
                                                                viewModel::setShowLyricoEditor,
                                                            onShowLunaBeatEditorChange =
                                                                viewModel::setShowLunaBeatEditor,
                                                            onShowSaltAudioEditorChange =
                                                                viewModel::setShowSaltAudioEditor,
                                                            onShowSaltAudioAnalyzerChange =
                                                                viewModel::setShowSaltAudioAnalyzer,
                                                        )

                                                    AppRoute.WIDGET_SETTINGS -> WidgetSettingsScreen(
                                                        settings = settings,
                                                        artworkItem = artworkItem,
                                                        bottomContentPadding = routeBottomPadding,
                                                        listState = rememberTaskListState(route.route.name),
                                                        scrollBehavior = MiuixScrollBehavior(),
                                                        onBack = navigateBack,
                                                    )

                                                    AppRoute.LYRICS_INTERFACE -> {
                                                        val currentLyrics by viewModel.lyricsState.collectAsStateWithLifecycle()
                                                        LyricsInterfaceSettingsScreen(
                                                            settings = settings,
                                                            centerLyricsEnabled = !currentLyrics.isDuetForMedia(compactPlayback.currentItem?.mediaId),
                                                            bottomContentPadding =
                                                                routeBottomPadding,
                                                            listState = rememberTaskListState(route.route.name),
                                                            scrollBehavior = MiuixScrollBehavior(),
                                                            onBack = navigateBack,
                                                            onLeftAlignPlayerTitleChange =
                                                                viewModel::setLeftAlignPlayerTitle,
                                                            onCenterLyricsChange =
                                                                viewModel::setCenterLyrics,
                                                            onShowLyricsTranslationChange =
                                                                viewModel::setShowLyricsTranslation,
                                                            onShowLyricsRomanizationChange =
                                                                viewModel::setShowLyricsRomanization,
                                                            onAutoLyricsReadingChange = viewModel::setAutoLyricsReading,
                                                            onJapaneseReadingStyleChange = viewModel::setJapaneseReadingStyle,
                                                            onLyricsTranslationLanguageChange =
                                                                viewModel::setLyricsTranslationLanguage,
                                                            onLyricFontScaleChange =
                                                                viewModel::setLyricFontScale,
                                                            onLyricFontWeightChange =
                                                                viewModel::setLyricFontWeight,
                                                            onLyricBlurEnabledChange =
                                                                viewModel::setLyricBlurEnabled,
                                                            onLyricAdvanceEnabledChange =
                                                                viewModel::setLyricAdvanceEnabled,
                                                            onLyricAnimationModeChange =
                                                                viewModel::setLyricAnimationMode,
                                                            onHideControlsOnLyricsChange =
                                                                viewModel::setHideControlsOnLyrics,
                                                        )

                                                    }

                                                    AppRoute.SCAN_SETTINGS ->
                                                        ScanMusicScreen(
                                                            settings = settings,
                                                            scanStatus = uiState.scanStatus,
                                                            bottomContentPadding =
                                                                routeBottomPadding,
                                                            onBack = navigateBack,
                                                            onSongListPullToRefreshChange =
                                                                viewModel::setSongListPullToRefresh,
                                                            onRefreshOnStartChange =
                                                                viewModel::setRefreshLibraryOnStart,
                                                            onSkipShortAudioChange =
                                                                viewModel::setSkipShortAudio,
                                                            onAddCustomFolder =
                                                                viewModel::addCustomFolderUri,
                                                            onRemoveCustomFolder =
                                                                viewModel::removeCustomFolderUri,
                                                            onOpenBlockedFolders = {
                                                                currentRoute = AppRoute.BLOCKED_FOLDERS
                                                            },
                                                            onOpenHiddenSongs = {
                                                                currentRoute = AppRoute.HIDDEN_SONGS
                                                            },
                                                            onStartScan = { startManualScan(null) },
                                                            onClearMusicLibrary =
                                                                viewModel::clearMusicLibrary,
                                                        )

                                                    AppRoute.BLOCKED_FOLDERS ->
                                                        BlockedFoldersScreen(
                                                            paths = hiddenFolderPaths,
                                                            displayPaths = hiddenFolderAddresses,
                                                            bottomContentPadding = routeBottomPadding,
                                                            onBack = navigateBack,
                                                            onUnblock = viewModel::removeBlockedFolderPath,
                                                        )

                                                    AppRoute.HIDDEN_SONGS ->
                                                        HiddenSongsScreen(
                                                            tracks = hiddenTracks,
                                                            settings = settings,
                                                            bottomContentPadding = routeBottomPadding,
                                                            selectionExitRequest = detailSelectionExitRequest,
                                                            onSelectionModeChange = { active ->
                                                                if (currentRoute == AppRoute.HIDDEN_SONGS) {
                                                                    detailSelectionActive = active
                                                                }
                                                            },
                                                            onBack = navigateBack,
                                                            onRestore = viewModel::restoreTracks,
                                                            onRestoreAll = {
                                                                viewModel.restoreTracks(hiddenTrackUris)
                                                            },
                                                            onAddToQueue = viewModel::insertIntoQueue,
                                                            onAddToPlaylist = { track ->
                                                                openPlaylistPicker(listOf(track))
                                                            },
                                                            onGoToAlbum = openTrackAlbum,
                                                            artistGroups = uiState.artists,
                                                            onGoToArtist = openTrackArtist,
                                                            onExternalEditReturned = viewModel::refreshTrackAfterExternalEdit,
                                                        )

                                                    AppRoute.LISTENING_STATISTICS -> {
                                                        ListeningStatisticsScreen(
                                                            tracks = uiState.tracks,
                                                            currentUri = compactPlayback.currentItem?.contentUri,
                                                            hiddenUris = hiddenTrackUris,
                                                            showDuration = settings.showListeningDuration,
                                                            onShowDurationChange = viewModel::setShowListeningDuration,
                                                            bottomContentPadding = routeBottomPadding,
                                                            onBack = navigateBack,
                                                            onPlay = onSongListTrackClick,
                                                        )
                                                    }

                                                    AppRoute.MUSIC_STATISTICS ->
                                                        MusicStatisticsScreen(
                                                            tracks = uiState.tracks,
                                                            bottomContentPadding =
                                                                routeBottomPadding,
                                                            onBack = navigateBack,
                                                        )

                                                    AppRoute.EQUALIZER -> {
                                                        val edit by viewModel.equalizerEdit.collectAsStateWithLifecycle()
                                                        EqualizerScreen(
                                                            settings = edit?.settings ?: settings.equalizer,
                                                            onEdit = viewModel::editEqualizer,
                                                            onBack = navigateBack,
                                                            bottomContentPadding = routeBottomPadding,
                                                        )
                                                    }

                                                    AppRoute.AUDIO_OUTPUT -> {
                                                        val highPrecision by viewModel.highPrecisionOutput.collectAsStateWithLifecycle()
                                                        val pauseFade by viewModel.playbackPauseFade.collectAsStateWithLifecycle()
                                                        AudioOutputScreen(
                                                            settings = settings,
                                                            bottomContentPadding = routeBottomPadding,
                                                            listState = rememberTaskListState(route.route.name),
                                                            scrollBehavior = MiuixScrollBehavior(),
                                                            onBack = navigateBack,
                                                            playbackSpeed = compactPlayback.playbackSpeed,
                                                            audioSessionId = compactPlayback.audioSessionId,
                                                            onOpenEqualizer = {
                                                                returnToPlayerFromEqualizer = false
                                                                viewModel.beginEqualizerEdit()
                                                                showEqualizer = true
                                                            },
                                                            highPrecisionOutput = highPrecision,
                                                            playbackPauseFade = pauseFade,
                                                            onAudioFocusEnabledChange = viewModel::setAudioFocusEnabled,
                                                            onTransientAudioFocusBehaviorChange = viewModel::setTransientAudioFocusBehavior,
                                                            onReplayGainEnabledChange = viewModel::setReplayGainEnabled,
                                                            onPlaybackSpeedChange = viewModel::setPlaybackSpeed,
                                                            onHighPrecisionOutputChange = viewModel::setHighPrecisionOutput,
                                                            onPlaybackPauseFadeChange = viewModel::setPlaybackPauseFade,
                                                            trackTransitionPreferences = {
                                                                com.melox.player.ui.screen.playback.TrackTransitionPreferences(
                                                                    settings.trackTransition,
                                                                    viewModel::setTrackTransitionMode,
                                                                    viewModel::setCrossfadeSeconds,
                                                                    viewModel::setSmartTransitionOnRepeatOne,
                                                                )
                                                            },
                                                        )
                                                    }

                                                    AppRoute.PLAYBACK_BEHAVIOR -> PlaybackBehaviorScreen(
                                                        settings = settings,
                                                        bottomContentPadding = routeBottomPadding,
                                                        listState = rememberTaskListState(route.route.name),
                                                        scrollBehavior = MiuixScrollBehavior(),
                                                        onBack = navigateBack,
                                                        onAutoPlayOnStartChange = viewModel::setAutoPlayOnStart,
                                                        onPreviousTrackRestartsChange = viewModel::setPreviousTrackRestarts,
                                                        onStartPlaybackFromBeginningChange = viewModel::setStartPlaybackFromBeginning,
                                                        onTerminateOnTaskRemovedChange = viewModel::setTerminateOnTaskRemoved,
                                                        onShowNotificationPlaybackModeButtonChange =
                                                            viewModel::setShowNotificationPlaybackModeButton,
                                                        onShowNotificationCloseButtonChange =
                                                            viewModel::setShowNotificationCloseButton,
                                                    )

                                                    AppRoute.ABOUT -> {
                                                        val updateState = updates?.state?.collectAsStateWithLifecycle()?.value
                                                        AboutScreen(
                                                            bottomContentPadding = routeBottomPadding,
                                                            customBackgroundSelected = settings.customBackgroundEnabled && settings.customBackgroundId != null,
                                                            onBack = navigateBack,
                                                            onOpenSponsor = { currentRoute = AppRoute.SPONSOR },
                                                            updateAvailable = updateState?.release != null,
                                                            onOpenUpdates = ::openUpdates,
                                                        )
                                                    }

                                                    AppRoute.BACKUP -> {
                                                        val backupState by viewModel.backupState.collectAsStateWithLifecycle()
                                                        BackupScreen(
                                                            state = backupState,
                                                            bottomContentPadding = routeBottomPadding,
                                                            onBack = navigateBack,
                                                            onSetLocation = { viewModel.setBackupLocation(it) },
                                                            onCheckLocation = viewModel::refreshBackupLocation,
                                                            onAutoBackupChange = viewModel::setAutoBackupEnabled,
                                                            onBackup = { viewModel.backup() },
                                                            onPreviewRestore = { viewModel.previewRestore(it) },
                                                            onRestore = viewModel::restoreBackup,
                                                            onShareScanFolder = viewModel::grantBackupScanFolder,
                                                            onPreviewCleanup = { viewModel.previewMissingSongs() },
                                                            onCleanup = viewModel::clearMissingSongs,
                                                            onDismissDialog = viewModel::dismissBackupDialog,
                                                        )
                                                    }

                                                    AppRoute.SPONSOR -> SponsorScreen(
                                                        bottomContentPadding = routeBottomPadding,
                                                        onBack = navigateBack,
                                                    )

                                                    AppRoute.ALBUM_DETAIL -> {
                                                        val album = remember(
                                                            uiState.albums,
                                                            route.contentKey,
                                                        ) {
                                                            uiState.albums.firstOrNull {
                                                                it.key == route.contentKey
                                                            }
                                                        }
                                                        rememberLibraryDetailForExit(route.contentKey, album)?.let {
                                                            AlbumDetailScreen(
                                                                album = it,
                                                                artistGroups = uiState.artists,
                                                                currentTrackId = currentTrackId,
                                                                bottomContentPadding =
                                                                    routeBottomPadding,
                                                                onBack = navigateBack,
                                                                selectionExitRequest =
                                                                    detailSelectionExitRequest,
                                                                onSelectionModeChange = { active ->
                                                                    if (
                                                                        currentRoute ==
                                                                        AppRoute.ALBUM_DETAIL &&
                                                                        selectedAlbumKey ==
                                                                        route.contentKey
                                                                    ) {
                                                                        detailSelectionActive = active
                                                                    }
                                                                },
                                                                onTrackClick =
                                                                    onSongListTrackClick,
                                                                onAddToQueue = viewModel::insertIntoQueue,
                                                                onAddToPlaylist = { track ->
                                                                    openPlaylistPicker(listOf(track))
                                                                },
                                                                onAddAllToPlaylist =
                                                                    openPlaylistPickerForSelection,
                                                                onGoToAlbum = openTrackAlbum,
                                                                onGoToArtist = openTrackArtist,
                                                                onExternalEditReturned =
                                                                    viewModel::refreshTrackAfterExternalEdit,
                                                                showMusicTagEditor = settings.showMusicTagEditor,
                                                                showLyricoEditor = settings.showLyricoEditor,
                                                                showLunaBeatEditor = settings.showLunaBeatEditor,
                                                                showSaltAudioEditor = settings.showSaltAudioEditor,
                                                                showSaltAudioAnalyzer = settings.showSaltAudioAnalyzer,
                                                            )
                                                        }
                                                    }

                                                    AppRoute.ARTIST_DETAIL -> {
                                                        val artist = remember(
                                                            uiState.artists,
                                                            route.contentKey,
                                                        ) {
                                                            uiState.artists.firstOrNull {
                                                                it.key == route.contentKey
                                                            }
                                                        }
                                                        rememberLibraryDetailForExit(route.contentKey, artist)?.let {
                                                            ArtistDetailScreen(
                                                                artist = it,
                                                                artistGroups = uiState.artists,
                                                                currentTrackId = currentTrackId,
                                                                bottomContentPadding =
                                                                    routeBottomPadding,
                                                                albumGridStyle =
                                                                    albumSortConfig.gridStyle,
                                                                onBack = navigateBack,
                                                                selectionExitRequest =
                                                                    detailSelectionExitRequest,
                                                                onSelectionModeChange = { active ->
                                                                    if (
                                                                        currentRoute ==
                                                                        AppRoute.ARTIST_DETAIL &&
                                                                        selectedArtistKey ==
                                                                        route.contentKey
                                                                    ) {
                                                                        detailSelectionActive = active
                                                                    }
                                                                },
                                                                onAlbumClick = openAlbumFromArtist,
                                                                onTrackClick =
                                                                    onSongListTrackClick,
                                                                onAddToQueue = viewModel::insertIntoQueue,
                                                                onAddToPlaylist = { track ->
                                                                    openPlaylistPicker(listOf(track))
                                                                },
                                                                onAddAllToPlaylist =
                                                                    openPlaylistPickerForSelection,
                                                                onGoToAlbum = openTrackAlbum,
                                                                onGoToArtist = openTrackArtist,
                                                                onExternalEditReturned =
                                                                    viewModel::refreshTrackAfterExternalEdit,
                                                                showMusicTagEditor = settings.showMusicTagEditor,
                                                                showLyricoEditor = settings.showLyricoEditor,
                                                                showLunaBeatEditor = settings.showLunaBeatEditor,
                                                                showSaltAudioEditor = settings.showSaltAudioEditor,
                                                                showSaltAudioAnalyzer = settings.showSaltAudioAnalyzer,
                                                            )
                                                        }
                                                    }

                                                    AppRoute.FOLDER_DETAIL -> {
                                                        val folder = remember(
                                                            uiState.folders,
                                                            route.contentKey,
                                                        ) {
                                                            uiState.folders.firstOrNull {
                                                                it.key == route.contentKey
                                                            }
                                                        }
                                                        rememberLibraryDetailForExit(route.contentKey, folder)?.let {
                                                            FolderDetailScreen(
                                                                currentTrackContentUri = compactPlayback.currentItem?.contentUri,
                                                                miniPlayerTop = miniPlayerTop,
                                                                playerContentBounds = playerContentBounds,
                                                                onShufflePlay = viewModel::shuffleTracks,
                                                                folder = it,
                                                                onRefresh = refreshFolder(it.path),
                                                                scanStatus = uiState.scanStatus,
                                                                sortConfig = settings.folderTrackSortConfigs[it.key]
                                                                    ?: MusicSortConfig(),
                                                                onSortConfigChange = { config ->
                                                                    viewModel.setFolderTrackSortConfig(it.key, config)
                                                                },
                                                                artistGroups = uiState.artists,
                                                                currentTrackId = currentTrackId,
                                                                bottomContentPadding =
                                                                    routeBottomPadding,
                                                                onBack = navigateBack,
                                                                selectionExitRequest =
                                                                    detailSelectionExitRequest,
                                                                onSelectionModeChange = { active ->
                                                                    if (
                                                                        currentRoute ==
                                                                        AppRoute.FOLDER_DETAIL &&
                                                                        selectedFolderKey ==
                                                                        route.contentKey
                                                                    ) {
                                                                        detailSelectionActive = active
                                                                    }
                                                                },
                                                                onTrackClick =
                                                                    onSongListTrackClick,
                                                                onAddToQueue = viewModel::insertIntoQueue,
                                                                onAddToPlaylist = { track ->
                                                                    openPlaylistPicker(listOf(track))
                                                                },
                                                                onAddTracksToPlaylist =
                                                                    openPlaylistPickerForSelection,
                                                                onGoToAlbum = openTrackAlbum,
                                                                onGoToArtist = openTrackArtist,
                                                                onExternalEditReturned =
                                                                    viewModel::refreshTrackAfterExternalEdit,
                                                                showMusicTagEditor = settings.showMusicTagEditor,
                                                                showLyricoEditor = settings.showLyricoEditor,
                                                                showLunaBeatEditor = settings.showLunaBeatEditor,
                                                                showSaltAudioEditor = settings.showSaltAudioEditor,
                                                                showSaltAudioAnalyzer = settings.showSaltAudioAnalyzer,
                                                            )
                                                        }
                                                    }

                                                    AppRoute.INTERNAL_STORAGE -> {
                                                        val key = internalStoragePath
                                                        val directory = internalStorageHierarchy.directories[key]
                                                            ?: internalStorageHierarchy.directories.getValue(
                                                                internalStorageHierarchy.closestDirectoryKey(key),
                                                            )
                                                        val songSortConfig = settings.folderTrackSortConfigs[directory.key]
                                                            ?: MusicSortConfig()
                                                        val children = remember(internalStorageHierarchy, directory.key) {
                                                            internalStorageHierarchy.childDirectories(directory.key)
                                                        }
                                                        val trail = internalStorageDirectoryTrail(directory.key)
                                                        val storageTitle = stringResource(R.string.folder_internal_storage)
                                                        val breadcrumbs = remember(trail, internalStorageHierarchy, storageTitle) {
                                                            trail.map { ancestor ->
                                                                val node = internalStorageHierarchy.directories.getValue(ancestor)
                                                                BreadcrumbItem(
                                                                    path = if (ancestor == INTERNAL_STORAGE_ROOT) INTERNAL_STORAGE_ROOT else node.path.substringAfterLast('/'),
                                                                    text = if (ancestor == INTERNAL_STORAGE_ROOT) storageTitle else node.name,
                                                                )
                                                            }
                                                        }
                                                        val folder = remember(directory, storageTitle) {
                                                            directory.asFolderGroup(
                                                                if (directory.key == INTERNAL_STORAGE_ROOT) storageTitle else directory.name,
                                                            )
                                                        }
                                                        folder.let {
                                                            FolderDetailScreen(
                                                                currentTrackContentUri = compactPlayback.currentItem?.contentUri,
                                                                miniPlayerTop = miniPlayerTop,
                                                                playerContentBounds = playerContentBounds,
                                                                onShufflePlay = viewModel::shuffleTracks,
                                                                folder = it,
                                                                onRefresh = refreshFolder(it.path),
                                                                sortConfig = songSortConfig,
                                                                onSortConfigChange = { config ->
                                                                    viewModel.setFolderTrackSortConfig(it.key, config)
                                                                },
                                                                artistGroups = uiState.artists,
                                                                currentTrackId = currentTrackId,
                                                                bottomContentPadding =
                                                                    routeBottomPadding,
                                                                childFolders = remember(children) { children.map { it.asFolderGroup() } },
                                                                scanStatus = if (storageLoading) ScanStatus.Scanning else uiState.scanStatus,
                                                                childSongCounts = remember(children) { children.associate { it.key to it.songCount } },
                                                                breadcrumbItems = breadcrumbs,
                                                                titleOverride = storageTitle,
                                                                onDirectoryClick = { internalStoragePath = it },
                                                                onBreadcrumbClick = { index ->
                                                                    trail.getOrNull(index)?.let { internalStoragePath = it }
                                                                },
                                                                onBlockFolder = viewModel::addBlockedFolderPath,
                                                                onBack = navigateBack,
                                                                selectionExitRequest =
                                                                    detailSelectionExitRequest,
                                                                onSelectionModeChange = { active ->
                                                                    if (
                                                                        currentRoute ==
                                                                        AppRoute.INTERNAL_STORAGE
                                                                    ) {
                                                                        detailSelectionActive = active
                                                                    }
                                                                },
                                                                onTrackClick =
                                                                    onSongListTrackClick,
                                                                onAddToQueue = viewModel::insertIntoQueue,
                                                                onAddToPlaylist = { track ->
                                                                    openPlaylistPicker(listOf(track))
                                                                },
                                                                onAddTracksToPlaylist =
                                                                    openPlaylistPickerForSelection,
                                                                onGoToAlbum = openTrackAlbum,
                                                                onGoToArtist = openTrackArtist,
                                                                onExternalEditReturned =
                                                                    viewModel::refreshTrackAfterExternalEdit,
                                                                showMusicTagEditor = settings.showMusicTagEditor,
                                                                showLyricoEditor = settings.showLyricoEditor,
                                                                showLunaBeatEditor = settings.showLunaBeatEditor,
                                                                showSaltAudioEditor = settings.showSaltAudioEditor,
                                                                showSaltAudioAnalyzer = settings.showSaltAudioAnalyzer,
                                                            )
                                                        }
                                                    }

                                                    AppRoute.ALBUMS, AppRoute.ARTISTS, AppRoute.FOLDERS ->
                                                        libraryContent(outerPadding, libraryRoutes.indexOf(route.route), navigateBack)
                                                    AppRoute.PLAYLISTS -> playlistLibrary(routeBottomPadding, navigateBack)
                                                    AppRoute.SETTINGS_HOME -> settingsContent(outerPadding, navigateBack)

                                                    AppRoute.PLAYLIST_DETAIL -> {
                                                        val playlist = remember(
                                                            playlistState.playlists,
                                                            route.contentKey,
                                                        ) {
                                                            playlistState.playlists.firstOrNull {
                                                                it.id == route.contentKey
                                                            }
                                                        }
                                                        playlist?.let {
                                                            PlaylistDetailScreen(
                                                                currentTrackContentUri = compactPlayback.currentItem?.contentUri,
                                                                miniPlayerTop = miniPlayerTop,
                                                                playerContentBounds = playerContentBounds,
                                                                onShufflePlay = viewModel::shuffleTracks,
                                                                playlist = it,
                                                                sortConfig = settings.playlistSortConfigs[it.id]
                                                                    ?: com.melox.player.data.playlist.PlaylistSortConfig(),
                                                                onSortConfigChange = { config ->
                                                                    viewModel.setPlaylistSortConfig(it.id, config)
                                                                },
                                                                libraryTracks = uiState.tracks,
                                                                readableContentUris =
                                                                    playlistState.readableContentUris,
                                                                currentTrackId = currentTrackId,
                                                                artistGroups = uiState.artists,
                                                                bottomContentPadding =
                                                                    routeBottomPadding,
                                                                onBack = navigateBack,
                                                                selectionExitRequest =
                                                                    detailSelectionExitRequest,
                                                                onSelectionModeChange = { active ->
                                                                    if (
                                                                        currentRoute ==
                                                                        AppRoute.PLAYLIST_DETAIL &&
                                                                        selectedPlaylistId ==
                                                                        route.contentKey
                                                                    ) {
                                                                        detailSelectionActive = active
                                                                    }
                                                                },
                                                                onTrackClick = onSongListTrackClick,
                                                                onAddToQueue = viewModel::insertIntoQueue,
                                                                onAddToPlaylist = { track ->
                                                                    openPlaylistPicker(listOf(track))
                                                                },
                                                                onGoToAlbum = openTrackAlbum,
                                                                onGoToArtist = openTrackArtist,
                                                                onExternalEditReturned =
                                                                    viewModel::refreshTrackAfterExternalEdit,
                                                                showMusicTagEditor = settings.showMusicTagEditor,
                                                                showLyricoEditor = settings.showLyricoEditor,
                                                                showLunaBeatEditor = settings.showLunaBeatEditor,
                                                                showSaltAudioEditor = settings.showSaltAudioEditor,
                                                                showSaltAudioAnalyzer = settings.showSaltAudioAnalyzer,
                                                                onRename = { name ->
                                                                    viewModel.renamePlaylist(
                                                                        it.id,
                                                                        name,
                                                                    )
                                                                },
                                                                onSetCustomCover = { uri ->
                                                                    viewModel.setPlaylistCustomCover(it.id, uri)
                                                                },
                                                                onDelete = {
                                                                    currentRoute =
                                                                        playlistParentRoute
                                                                    selectedPlaylistId = null
                                                                    viewModel.deletePlaylist(it.id)
                                                                },
                                                                onRemoveEntries = { entryIds ->
                                                                    viewModel.removePlaylistEntries(
                                                                        it.id,
                                                                        entryIds,
                                                                    )
                                                                },
                                                                onMoveEntry = { orderedEntryIds ->
                                                                    viewModel.movePlaylistEntry(
                                                                        it.id,
                                                                        orderedEntryIds,
                                                                    )
                                                                },
                                                            )
                                                        }
                                                    }

                                                            AppRoute.ROOT -> Unit
                                                        }
                                                }
                                            }
                                        }
                                        }
                                    }
                                }
                                }
                        }
                    }
                    val retainedScaffoldContent = com.melox.player.ui.navigation.rememberNavigationHostContent(pageScaffoldContent)
                    // Transition the entire scaffold, including its bars, as the covered entry.
                    PredictiveNavDisplay(
                        backStack = windowStack,
                        // At depth zero the nested host owns Back, including its ordinary dispatcher.
                        predictiveBackEnabled = !updateOpen || settings.predictiveBackEnabled,
                        transitionStyle = settings.navigationTransitionStyle,
                        isDark = isDark,
                        backdropColor = androidx.compose.ui.graphics.Color.Unspecified,
                        menuOwnsBack = { updateOpen && menuOwnsBack },
                        onBack = ::closeUpdates,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        entry<WindowDestination>(
                            swipeDismiss = if (menuOwnsBack) NavSwipeDirection.None else null,
                        ) { destination ->
                            when (destination) {
                                WindowDestination.PLAYER_SCAFFOLD -> retainedScaffoldContent()
                                WindowDestination.UPDATE -> CompositionLocalProvider(LocalSecondaryTopBar provides true) {
                                    updates?.let { UpdateScreen(it, ::closeUpdates) }
                                }
                            }
                        }
                    }
                    BackHandler(enabled = playerTransition.isMounted && !menuOwnsBack) {
                        if (!menuOwnsBack) closePlayer()
                    }
                    if (keepFullPlayerPrepared) {
                        val fullPlayerRecordingActive =
                            playerTransition.sharedLayersReady &&
                            playerTransition.isTransitionActive
                        val fullPlayerHostTranslationY = playerSheetResidentHostTranslationY(
                            miniPlayerAcceptsInput = playerTransition.miniPlayerAcceptsInput,
                            windowHeight = windowSize.height,
                        ).takeUnless { fullPlayerRecordingActive } ?: 0f
                        val contentArtworkColor = if (adaptiveFlow && !playerBackgroundDark &&
                            settings.dynamicColorEnabled && settings.dynamicColorSource == DynamicColorSource.PLAYBACK_ARTWORK
                        ) {
                            val source = playbackArtworkResource?.takeIf { it.artworkDark != null }?.artwork
                            remember(source) { source?.extractArtworkColor() }
                        } else playbackArtworkColor
                        FullPlayerHost(
                            viewModel = viewModel,
                            compactPlayback = compactPlaybackState,
                            artworkState = artworkState,
                            onArtworkDisplaySizeChanged = { artworkDisplaySizePx = it },
                            coverShape = settings.coverShape,
                            allowRectangularImmersiveArtwork = settings.allowRectangularImmersiveArtwork,
                            tracks = uiState.tracks,
                            artistGroups = uiState.artists,
                            playbackBackgroundStyle =
                                settings.playbackBackgroundStyle,
                            artworkResource = playbackArtworkResource,
                            dynamicFlowBackgroundState = dynamicFlowBackgroundState,
                            playbackBackgroundDark = playerBackgroundDark,
                            adaptiveFlow = adaptiveFlow,
                            immersiveBackdrops = immersiveBackdrops,
                            dynamicColorEnabled = settings.dynamicColorEnabled,
                            playbackContentColor = immersivePalette?.foreground ?: rememberPlaybackContentColor(
                                settings = settings,
                                playbackArtworkColor = contentArtworkColor,
                                backgroundDark = playerBackgroundDark,
                                hasItem = compactPlayback.currentItem != null,
                                animateArtworkChanges = !adaptiveFlow,
                            ),
                            immersiveLightAccent = if (immersiveArtwork && settings.dynamicColorEnabled &&
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && compactPlayback.currentItem != null
                            ) {
                                rememberPlaybackContentColor(
                                    settings = settings,
                                    playbackArtworkColor = playbackArtworkColor,
                                    backgroundDark = false,
                                    hasItem = true,
                                )
                            } else null,
                            lyricFontScale = settings.lyricFontScale,
                            lyricFontWeight = settings.lyricFontWeight,
                            lyricAnimationMode = settings.lyricAnimationMode,
                            lyricBlurEnabled = settings.lyricBlurEnabled,
                            lyricAdvanceEnabled = settings.lyricAdvanceEnabled,
                            centerLyrics = settings.centerLyrics,
                            leftAlignPlayerTitle = settings.leftAlignPlayerTitle,
                            hideControlsOnLyrics = settings.hideControlsOnLyrics,
                            immersiveMode = settings.immersiveMode,
                            showLyricsTranslation = settings.showLyricsTranslation,
                            showLyricsRomanization = settings.showLyricsRomanization,
                            autoLyricsReading = settings.autoLyricsReading,
                            japaneseReadingStyle = settings.japaneseReadingStyle,
                            lyricsTranslationLanguage = settings.lyricsTranslationLanguage,
                            showArtworkLyrics = settings.showArtworkLyrics,
                            artworkLyricTextSizeSp = settings.artworkLyricTextSizeSp,
                            showMusicTagEditor = settings.showMusicTagEditor,
                            showLyricoEditor = settings.showLyricoEditor,
                            showLunaBeatEditor = settings.showLunaBeatEditor,
                            showSaltAudioEditor = settings.showSaltAudioEditor,
                            showSaltAudioAnalyzer = settings.showSaltAudioAnalyzer,
                            onDismiss = closePlayer,
                            onOpenEqualizer = {
                                returnToPlayerFromEqualizer = true
                                viewModel.beginEqualizerEdit()
                                closePlayer()
                                showEqualizer = true
                            },
                            onOpenQueue = { showQueue = true },
                            onAddToPlaylist = { track ->
                                openPlaylistPicker(listOf(track))
                            },
                            onGoToAlbum = openTrackAlbum,
                            onGoToArtist = openTrackArtist,
                            backgroundLayer = fullPlayerBackgroundLayer,
                            contentLayer = fullPlayerContentLayer,
                            frameRecordingGeneration = frameRecordingGeneration,
                            interactionEnabled = playerTransition.fullPlayerAcceptsInput &&
                                playerTransition.progress > 0f,
                            playerActive = playerTransition.isMounted,
                            blockUnderlyingInput = playerTransition.blocksUnderlyingInput,
                            lyricsPagingEnabled = playerTransition.isFullyExpanded,
                            drawInPlace = playerTransition.fullPlayerDrawsInPlace,
                            recordInPlace = playerTransition.fullPlayerFramesNeedRecording,
                            sharedArtworkVisible =
                                !playerTransition.separateArtworkOverlayReady ||
                                    !playerTransition.isTransitionActive ||
                                    !sharedPlayerArtworkEnabled ||
                                    playerSheetArtworkIsOffscreen(playerTransition),
                            initialArtworkPageSelected =
                                playerTransition.fullPlayerArtworkPageSelected,
                            onPlayerDragStart = playerTransition::beginFullPlayerDrag,
                            onPlayerDrag = playerTransition::dragBy,
                            onPlayerDragEnd = playerTransition::endDrag,
                            onPlayerDragCancel = playerTransition::cancelDrag,
                            onBackgroundLayerRecorded = { generation, size ->
                                playerTransition.markFullBackgroundFrameRecorded(
                                    windowSize,
                                    generation,
                                    size,
                                )
                            },
                            onContentLayerRecorded = { generation, size ->
                                playerTransition.markFullContentFrameRecorded(
                                    windowSize,
                                    generation,
                                    size,
                                )
                            },
                            onPlayerBoundsChanged = { bounds ->
                                playerTransition.updateFullPlayerBounds(
                                    androidx.compose.ui.geometry.Rect(
                                        left = bounds.left,
                                        top = bounds.top - fullPlayerHostTranslationY,
                                        right = bounds.right,
                                        bottom = bounds.bottom - fullPlayerHostTranslationY,
                                    ),
                                    windowSize,
                                )
                            },
                            onArtworkBoundsChanged = { bounds ->
                                playerTransition.updateFullArtworkBounds(
                                    androidx.compose.ui.geometry.Rect(
                                        left = bounds.left,
                                        top = bounds.top - fullPlayerHostTranslationY,
                                        right = bounds.right,
                                        bottom = bounds.bottom - fullPlayerHostTranslationY,
                                    ),
                                    windowSize,
                                )
                            },
                            onArtworkPageSelectedChanged =
                                playerTransition::updateFullPlayerArtworkPageSelected,
                            onLyricsArtworkBoundsChanged = { bounds ->
                                playerTransition.updateFullLyricsArtworkBounds(bounds, windowSize)
                            },
                            modifier = Modifier
                                .zIndex(
                                    if (playerTransition.fullPlayerDrawsInPlace) 1f else -1f,
                                )
                                .graphicsLayer {
                                    // Hidden recording sources must not inherit the animated input clip.
                                    translationY = fullPlayerHostTranslationY
                                },
                        )
                    }
                    PlayerSheetDragInputOverlay(
                        transition = playerTransition,
                        hasItem = true,
                        modifier = Modifier.zIndex(2f),
                        collapsedCornerRadius =
                            miniPlayerChrome?.cornerRadius ?: if (miniPlayerUsesNormalChrome) 18.dp else 32.dp,
                        liquidGlassActive =
                            miniPlayerChrome?.let { it.liquidGlassActive && it.backdrop != null } == true,
                    )
                    PlayerSheetMiniControlsInputOverlay(
                        transition = playerTransition,
                        hasItem = compactPlayback.currentItem != null,
                        normalChrome = miniPlayerUsesNormalChrome,
                        smallPlayerBar = renderedSmallPlayerBar,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onOpenQueue = { showQueue = true },
                        modifier = Modifier.zIndex(3f),
                    )
                    PlayerSheetContentOverlay(
                        playbackState = viewModel.playbackState,
                        transition = playerTransition,
                        miniPlayerContentLayer = miniPlayerContentLayer,
                        fullPlayerBackgroundLayer = fullPlayerBackgroundLayer,
                        fullPlayerContentLayer = fullPlayerContentLayer,
                        miniPlayerChrome = miniPlayerChrome,
                        miniPlayerInteractiveHighlight = miniPlayerInteractiveHighlight,
                        collapsedCornerRadius =
                            miniPlayerChrome?.cornerRadius ?: if (miniPlayerUsesNormalChrome) 18.dp else 32.dp,
                        floatingMiniPlayer = !miniPlayerUsesNormalChrome,
                        immersiveArtwork = immersiveArtwork,
                    )
                    PlayerSheetArtworkOverlay(
                        playback = compactPlayback,
                        artworkState = artworkState,
                        transition = playerTransition,
                        collapsedCornerRadius = miniPlayerChrome?.artworkCornerRadius(settings.circularArtwork)
                            ?: miniPlayerArtworkCornerRadius(
                                normalChrome = miniPlayerUsesNormalChrome,
                                smallPlayerBar = renderedSmallPlayerBar,
                                circular = settings.circularArtwork,
                            ),
                        enabled = sharedPlayerArtworkEnabled,
                        circularArtwork = settings.circularArtwork,
                        squareArtwork = squarePlayerArtwork,
                        fitImmersiveLyricsArtwork = settings.allowRectangularImmersiveArtwork,
                    )
                QueueSheetHost(
                    viewModel = viewModel,
                    playback = compactPlaybackState,
                    show = showQueue,
                    onDismiss = { showQueue = false },
                )
                PlaylistPickerOverlay(
                    tracks = playlistPickerTracks,
                    playlists = playlistState.playlists,
                    onDismiss = {
                        playlistPickerTracks = null
                        playlistPickerOnAdded = null
                    },
                    onCreateRequestDismiss = {
                        playlistPickerTracks = null
                    },
                    onCreatePlaylist = { tracks ->
                        playlistCreateRequest = PlaylistCreateRequest(
                            tracks = tracks,
                            openAfterCreate = false,
                        )
                    },
                    onPlaylistSelected = { playlistId, tracks ->
                        val playlist = playlistState.playlists.firstOrNull { candidate ->
                            candidate.id == playlistId
                        }
                        if (
                            playlist != null &&
                            viewModel.addTracksToPlaylist(playlistId, tracks)
                        ) {
                            showToast(
                                context,
                                resources.getString(R.string.playlist_added_to, playlist.name),
                                Toast.LENGTH_SHORT,
                            )
                            playlistPickerTracks = null
                            val onAdded = playlistPickerOnAdded
                            playlistPickerOnAdded = null
                            onAdded?.invoke()
                        }
                    },
                )
                val createRequest = playlistCreateRequest
                PlaylistNameDialog(
                    show = createRequest != null,
                    title = stringResource(R.string.playlist_create_title),
                    requestFocusOnShow = true,
                    onDismiss = {
                        val request = playlistCreateRequest
                        playlistCreateRequest = null
                        if (request != null && !request.openAfterCreate) {
                            playlistPickerTracks = request.tracks
                        }
                    },
                    onConfirm = createPlaylist@{ name ->
                        val request = playlistCreateRequest ?: return@createPlaylist
                        val playlistId = viewModel.createPlaylist(
                            name = name,
                            initialTracks = if (request.openAfterCreate) {
                                request.tracks
                            } else {
                                emptyList()
                            },
                        )
                        if (playlistId != null) {
                            playlistCreateRequest = null
                            if (request.openAfterCreate) {
                                openPlaylist(playlistId, request.detailParentRoute)
                            } else {
                                playlistPickerTracks = request.tracks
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

private fun playerSheetArtworkIsOffscreen(
    transition: com.melox.player.ui.component.playback.PlayerSheetTransitionState,
): Boolean = transition.separateArtworkOverlayReady &&
    !sharedArtworkTargetIsOnscreen(
        artworkBounds = transition.overlayFullArtworkBounds,
        viewportBounds = transition.fullPlayerBounds,
    )

@Composable
private fun SettingsEntryButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            MiuixIcons.Symbol.Settings.toImageVector(),
            stringResource(R.string.navigation_settings),
        )
    }
}

@SuppressLint("InlinedApi")
internal fun requiredAudioPermission(sdkInt: Int = Build.VERSION.SDK_INT): String =
    if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

private fun Context.hasPermission(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
