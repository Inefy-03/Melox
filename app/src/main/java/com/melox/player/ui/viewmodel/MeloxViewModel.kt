package com.melox.player.ui.viewmodel

import android.Manifest
import android.app.Application
import com.melox.player.R
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.melox.player.model.CoverShape
import com.melox.player.model.JapaneseReadingStyle
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.LyricAnimationMode
import com.melox.player.data.library.AlbumGroup
import com.melox.player.data.library.AlbumSortConfig
import com.melox.player.data.library.ArtistGroup
import com.melox.player.data.library.ArtistSortConfig
import com.melox.player.data.library.FolderGroup
import com.melox.player.data.library.InternalStorageHierarchy
import com.melox.player.data.library.buildInternalStorageHierarchy
import com.melox.player.data.library.FolderSortConfig
import com.melox.player.data.library.SongSearchFields
import com.melox.player.data.library.MusicSortConfig
import com.melox.player.data.library.MusicSortField
import com.melox.player.data.library.hiddenFolderDisplayPaths
import com.melox.player.data.library.normalizeHiddenFolderPath
import com.melox.player.data.library.normalizedHiddenFolderPaths
import com.melox.player.data.library.visibleMusicTracks
import com.melox.player.data.repository.MusicRepository
import com.melox.player.data.repository.LocalMusicFolder
import com.melox.player.data.repository.customFolderScope
import com.melox.player.data.repository.CustomBackgroundRepository
import com.melox.player.data.repository.LyricsRequest
import com.melox.player.MeloxApplication
import com.melox.player.data.backup.BackupLocation
import com.melox.player.data.backup.BackupLocationUnavailableException
import com.melox.player.data.backup.BackupRollbackException
import com.melox.player.data.backup.BackupScope
import com.melox.player.data.backup.InvalidBackupException
import com.melox.player.data.backup.MissingBackupDataException
import com.melox.player.data.backup.MissingSongs
import com.melox.player.data.backup.RestorePreview
import com.melox.player.data.library.MusicLibraryUpdates
import com.melox.player.data.library.MusicLibrarySaveQueue
import com.melox.player.data.playlist.addTracksToPlaylist
import com.melox.player.data.playlist.PlaylistSortConfig
import com.melox.player.data.playlist.PlaylistSaveQueue
import com.melox.player.data.playlist.removePlaylistEntries
import com.melox.player.data.playlist.replacePlaylistTracks
import com.melox.player.data.playlist.reorderPlaylistEntries
import com.melox.player.data.playlist.reorderPlaylists
import com.melox.player.model.AppSettings
import com.melox.player.model.PlaybackSnapshot
import com.melox.player.model.SpectrumStyle
import com.melox.player.model.ProgressInfo
import com.melox.player.model.DesktopLyricsDisplay
import com.melox.player.model.EqualizerEditSession
import com.melox.player.model.EqualizerSettings
import com.melox.player.model.TransientAudioFocusBehavior
import com.melox.player.model.BottomBarStyle
import com.melox.player.model.BottomBarTab
import com.melox.player.model.DynamicColorSource
import com.melox.player.model.LocalPlaylist
import com.melox.player.model.LyricsFormatPriority
import com.melox.player.model.LyricsSourcePriority
import com.melox.player.model.MusicTrack
import com.melox.player.model.PlaybackMode
import com.melox.player.model.QueueInsertion
import com.melox.player.model.NavigationTransitionStyle
import com.melox.player.model.LyricsUiState
import com.melox.player.model.PlaybackUiState
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.model.PlaybackColorStyle
import com.melox.player.model.ScanStatus
import com.melox.player.model.ThemeMode
import com.melox.player.model.withTrackMetadata
import com.melox.player.model.withoutPosition
import com.melox.player.model.PlaybackMetadataProjection
import com.melox.player.playback.PlaybackController
import com.melox.player.ui.locale.currentAppLanguage
import com.melox.player.ui.locale.setAppLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import java.util.UUID
import java.io.IOException

/** Immutable screen state assembled from persisted settings and the current scan session. */
data class AppUiState(
    val settings: AppSettings,
    val settingsLoaded: Boolean,
    val tracks: List<MusicTrack>,
    val albums: List<AlbumGroup>,
    val artists: List<ArtistGroup>,
    val folders: List<FolderGroup>,
    val scanStatus: ScanStatus,
    val scanGeneration: Long,
)

data class PlaylistUiState(
    val playlists: List<LocalPlaylist> = emptyList(),
    val readableContentUris: Set<String> = emptySet(),
    val loaded: Boolean = false,
)

private data class LoadedSettings(
    val value: AppSettings = AppSettings(),
    val loaded: Boolean = false,
)

internal data class BackupUiState(
    val location: BackupLocation,
    val autoBackupEnabled: Boolean,
    val busy: Boolean = false,
    val locationUnavailable: Boolean = false,
    val restoreUri: Uri? = null,
    val restorePreview: RestorePreview? = null,
    val folderReplacements: Map<String, String> = emptyMap(),
    val missingSongs: MissingSongs? = null,
)

internal data class BackupToast(@StringRes val message: Int, val count: Int? = null)

/** Coordinates appearance persistence, runtime-permission state, and local music scans. */
class MeloxViewModel(
    application: Application,
    initialSettings: AppSettings,
    initialSnapshot: PlaybackSnapshot?,
    hasSavedPlaylists: Boolean,
) : AndroidViewModel(application) {
    private val meloxApplication = application as MeloxApplication
    private val settingsRepository = meloxApplication.settingsRepository
    private val musicRepository = MusicRepository(application)
    private val hasInitialAudioPermission = hasAudioPermission()
    private var startupLibrary = if (hasInitialAudioPermission) {
        viewModelScope.async(Dispatchers.IO) { musicRepository.loadCachedMusic() }
    } else null
    private val playlistRepository = meloxApplication.playlistRepository
    private val backupRepository = meloxApplication.backupRepository
    private val mutableBackupState = MutableStateFlow(
        BackupUiState(backupRepository.location(), backupRepository.autoBackupEnabled),
    )
    internal val backupState = mutableBackupState.asStateFlow()
    private val mutableBackupToasts = Channel<BackupToast>(Channel.BUFFERED)
    internal val backupToasts = mutableBackupToasts.receiveAsFlow()
    private var showBackupRecoveryError = meloxApplication.backupRecoveryFailed
    private val lyricsRepository = meloxApplication.lyricsRepository
    private val playbackController = PlaybackController(application, initialSnapshot)
    val customBackground = CustomBackgroundRepository(application)
        .observeImages(
            settingsRepository.settings.onStart { emit(initialSettings) },
            prepareBlurredImage = !isRuntimeShaderSupported(),
        )
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val mutableSleepTimerSelectionSeconds = MutableStateFlow(initialSettings.sleepTimerSeconds)
    val sleepTimerSelectionSeconds: StateFlow<Int> = mutableSleepTimerSelectionSeconds
    private var scanJob: Job? = null
    private val loadedSettings = settingsRepository.settings
        .map { settings -> LoadedSettings(value = settings, loaded = true) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LoadedSettings(
                value = initialSettings,
                loaded = true,
            ),
        )
    private val mutableEqualizerEdit = MutableStateFlow<EqualizerEditSession?>(null)
    internal val equalizerEdit = mutableEqualizerEdit.asStateFlow()
    private var equalizerEditActive = false
    private var pendingEqualizerSave: EqualizerSettings? = null

    private val allLibraryTracks = MutableStateFlow<List<MusicTrack>>(emptyList())
    private val mutableHiddenFolderPaths = MutableStateFlow(initialSettings.blockedFolderPaths)
    val hiddenFolderPaths: StateFlow<List<String>> = mutableHiddenFolderPaths.asStateFlow()
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val hiddenFolderAddresses: StateFlow<Map<String, String>> = combine(allLibraryTracks, hiddenFolderPaths) { tracks, paths ->
        tracks to paths
    }.mapLatest { (tracks, paths) ->
        withContext(Dispatchers.Default) { hiddenFolderDisplayPaths(tracks, paths) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    private val hiddenFolderSaveMutex = Mutex()
    private var persistedHiddenFolderPaths = initialSettings.blockedFolderPaths
    private val mutableHiddenFolderSaveFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val hiddenFolderSaveFailures = mutableHiddenFolderSaveFailures.asSharedFlow()
    private val mutableHiddenTrackUris = MutableStateFlow(initialSettings.hiddenTrackUris)
    val hiddenTrackUris: StateFlow<Set<String>> = mutableHiddenTrackUris.asStateFlow()
    val hiddenTracks: StateFlow<List<MusicTrack>> = combine(allLibraryTracks, hiddenTrackUris) { tracks, uris ->
        tracks.filter { it.contentUri in uris }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val hiddenTrackSaveMutex = Mutex()
    private var persistedHiddenTrackUris = initialSettings.hiddenTrackUris
    private val mutableHiddenTrackSaveFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val hiddenTrackSaveFailures = mutableHiddenTrackSaveFailures.asSharedFlow()
    private val mutableLibraryCacheSaveFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val libraryCacheSaveFailures = mutableLibraryCacheSaveFailures.asSharedFlow()
    private val libraryUpdates = MusicLibraryUpdates()
    private val librarySaveQueue = MusicLibrarySaveQueue(
        scope = viewModelScope,
        save = { tracks, invalidate -> musicRepository.cacheMusic(tracks, invalidate) },
        clearCache = musicRepository::clearCachedMusic,
        onFailure = { mutableLibraryCacheSaveFailures.tryEmit(Unit) },
    )
    private val filteredLibrary = visibleTrackLists(allLibraryTracks, hiddenFolderPaths, hiddenTrackUris)
        .stateIn(viewModelScope, SharingStarted.Eagerly, VisibleTracks(emptyList(), false))
    private val visibleTracks = filteredLibrary.map { it.tracks }
    private val library = groupVisibleTracks(filteredLibrary)
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryProjection())
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal val internalStorageHierarchy: StateFlow<InternalStorageHierarchy> = library
        .map { it.tracks }.distinctUntilChanged()
        .mapLatest { tracks -> withContext(Dispatchers.Default) { buildInternalStorageHierarchy(tracks) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, buildInternalStorageHierarchy(emptyList()))
    private val scanStatus = MutableStateFlow<ScanStatus>(
        if (hasInitialAudioPermission) ScanStatus.Scanning else ScanStatus.PermissionRequired,
    )
    private val scanGeneration = MutableStateFlow(0L)
    private val mutableScanCompletionEvents = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val scanCompletionEvents: SharedFlow<Int> = mutableScanCompletionEvents.asSharedFlow()
    private val mutableScanNoChangesEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val scanNoChangesEvents: SharedFlow<Unit> = mutableScanNoChangesEvents.asSharedFlow()
    private val mutableFolderScanFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val folderScanFailures: SharedFlow<Unit> = mutableFolderScanFailures.asSharedFlow()
    private val mutableQueueActionMessages = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val queueActionMessages = mutableQueueActionMessages.asSharedFlow()
    private val playlists = MutableStateFlow<List<LocalPlaylist>>(emptyList())
    private val playlistReadableContentUris = MutableStateFlow<Set<String>>(emptySet())
    private val playlistsLoaded = MutableStateFlow(!hasSavedPlaylists)
    private val mutablePlaylistSaveFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val playlistSaveFailures = mutablePlaylistSaveFailures.asSharedFlow()
    private val deletedPlaylistCoverIds = mutableSetOf<String>()
    private val playlistCoverEditMutex = Mutex()
    private var restoringPlaylists = false
    private val canEditPlaylists: Boolean get() = playlistsLoaded.value && !restoringPlaylists
    private val playlistSaveQueue = PlaylistSaveQueue(
        scope = viewModelScope,
        save = { snapshot ->
            playlistRepository.save(snapshot)
            if (deletedPlaylistCoverIds.isNotEmpty()) {
                val savedIds = snapshot.mapTo(HashSet(), LocalPlaylist::id)
                for (id in deletedPlaylistCoverIds.filterNot(savedIds::contains)) {
                    playlistRepository.deleteCustomCover(id)
                    deletedPlaylistCoverIds.remove(id)
                }
            }
        },
        onFailure = { mutablePlaylistSaveFailures.tryEmit(Unit) },
    )
    private val lyricsRefreshRevision = MutableStateFlow(0L)
    val playlistState: StateFlow<PlaylistUiState> = combine(
        playlists.onStart { playlistsLoaded.first { it } },
        playlistReadableContentUris,
    ) { playlists, readableContentUris ->
        PlaylistUiState(
            playlists = playlists,
            readableContentUris = readableContentUris,
            loaded = true,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = PlaylistUiState(loaded = playlistsLoaded.value),
    )
    val playbackState: StateFlow<PlaybackUiState> = playbackController.state
    val sleepTimerState = playbackController.sleepTimerState
    val autoExtendSleepTimer = playbackController.autoExtendSleepTimer
    val playbackPauseFade = playbackController.playbackPauseFade
    val currentTrackId: StateFlow<Long?> = playbackState
        .map { state -> state.currentItem?.trackId }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = playbackState.value.currentItem?.trackId,
        )
    val hasCurrentItem: StateFlow<Boolean> = playbackState
        .map { state -> state.currentItem != null }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = playbackState.value.currentItem != null,
        )
    private val compactControllerPlaybackState = playbackState
        .map { it.withoutPosition() }
        .distinctUntilChanged()
    private val playbackMetadataProjection = PlaybackMetadataProjection()
    val compactPlaybackState: StateFlow<PlaybackUiState> = combine(
        compactControllerPlaybackState,
        allLibraryTracks,
    ) { playback, tracks ->
        playbackMetadataProjection.project(playback, tracks)
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = playbackState.value.withoutPosition().withTrackMetadata(allLibraryTracks.value),
        )
    private val lyricPlaybackTarget = playbackState
        .map { it.currentItem to it.durationMs }
        .distinctUntilChanged()
    private val lyricsRequests = combine(
        lyricPlaybackTarget,
        allLibraryTracks,
        lyricsRefreshRevision,
        loadedSettings,
    ) { target, tracks, refreshRevision, loadedSettings ->
        val item = target.first ?: return@combine null
        val track = item.trackId?.let { trackId ->
            tracks.firstOrNull { it.id == trackId }
        }
        LyricsRequest(
            mediaId = item.mediaId,
            contentUri = item.contentUri,
            fileName = track?.fileName,
            folderPath = track?.folderPath,
            durationMs = target.second,
            refreshRevision = refreshRevision,
            sourcePriority = loadedSettings.value.lyricsSourcePriority,
            formatPriority = loadedSettings.value.lyricsFormatPriority,
        )
    }
        .distinctUntilChanged()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val lyricsState: StateFlow<LyricsUiState> = lyricsRequests
        .resolveLyricsStates(lyricsRepository::load)
        .combine(loadedSettings.map { settings ->
            settings.value.japaneseReadingStyle.takeIf { settings.value.autoLyricsReading }
        }.distinctUntilChanged()) { state, style -> state to style }
        .mapLatest { (state, style) ->
            if (style == null || state !is LyricsUiState.Available) return@mapLatest state
            try {
                state.copy(document = meloxApplication.lyricReadings.annotate(state.document, japaneseStyle = style))
            } catch (_: java.io.IOException) {
                state
            }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = LyricsUiState.Unavailable,
        )
    private val musicPresentationRequest = MutableStateFlow(
        MusicPresentationRequest(sortConfig = MusicSortConfig(
            field = MusicSortField.entries.getOrElse(initialSettings.musicSortFieldOrdinal) { MusicSortField.TITLE },
            descending = initialSettings.musicSortDescending,
        )),
    )
    private val albumPresentationRequest = MutableStateFlow(AlbumPresentationRequest())
    private val artistPresentationRequest = MutableStateFlow(ArtistPresentationRequest())
    private val folderPresentationRequest = MutableStateFlow(FolderPresentationRequest())

    val uiState: StateFlow<AppUiState> = combine(
        loadedSettings,
        library,
        scanStatus,
        scanGeneration,
    ) { loadedSettings, library, scanStatus, scanGeneration ->
        AppUiState(
            settings = loadedSettings.value,
            settingsLoaded = loadedSettings.loaded,
            tracks = library.tracks,
            albums = library.albums,
            artists = library.artists,
            folders = library.folders,
            scanStatus = library.displayStatus(scanStatus, allLibraryTracks.value.isNotEmpty()),
            scanGeneration = scanGeneration,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppUiState(
            settings = loadedSettings.value.value,
            settingsLoaded = loadedSettings.value.loaded,
            tracks = emptyList(),
            albums = emptyList(),
            artists = emptyList(),
            folders = emptyList(),
            scanStatus = scanStatus.value,
            scanGeneration = scanGeneration.value,
        ),
    )

    val musicPresentation: StateFlow<MusicPresentationState> = musicPresentations(
        tracks = visibleTracks,
        requests = musicPresentationRequest,
    )
        .stateIn(viewModelScope, SharingStarted.Eagerly, MusicPresentationState())

    val albumPresentation: StateFlow<AlbumPresentationState> = albumPresentations(
        library = library,
        requests = albumPresentationRequest,
    )
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, AlbumPresentationState())

    val artistPresentation: StateFlow<ArtistPresentationState> = artistPresentations(
        library = library,
        requests = artistPresentationRequest,
    )
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, ArtistPresentationState())

    val folderPresentation: StateFlow<FolderPresentationState> = folderPresentations(
        library = library,
        requests = folderPresentationRequest,
    )
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, FolderPresentationState())

    internal val lyricIndex = com.melox.player.data.repository.LyricSearchIndex(application, lyricsRepository)
    private val editedLyrics = MutableStateFlow<Pair<String, Long>?>(null)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val priorities = loadedSettings.map { loaded ->
                loaded.value.let { it.lyricsSourcePriority to it.lyricsFormatPriority }
            }.distinctUntilChanged()
            combine(visibleTracks, priorities, scanStatus, editedLyrics) { tracks, _, status, edit ->
                if ((status is ScanStatus.Success || status is ScanStatus.Idle) && tracks.isNotEmpty()) tracks to edit else null
            }.collectLatest { work ->
                if (work == null) {
                    if (scanStatus.value !is ScanStatus.Scanning) lyricIndex.finishUpdate()
                    return@collectLatest
                }
                try {
                    work.second?.let { lyricIndex.invalidate(it.first) }
                    lyricIndex.beginUpdate()
                    lyricIndex.update(work.first, loadedSettings.value.value) { playbackState.value.isPlaying }
                } catch (_: android.database.sqlite.SQLiteException) {
                    // The cache can be evicted or unavailable when storage is full.
                }
                lyricIndex.finishUpdate()
            }
        }.invokeOnCompletion { lyricIndex.close() }
        playbackController.setHighPrecisionOutput(initialSettings.highPrecisionOutput)
        playbackController.setPlaybackSpeed(initialSettings.playbackSpeed)
        playbackController.setAutoExtendSleepTimer(initialSettings.autoExtendSleepTimer)
        playbackController.setPlaybackPauseFade(initialSettings.playbackPauseFade)
        playbackController.setPreviousTrackRestarts(initialSettings.previousTrackRestarts)
        if (hasSavedPlaylists) {
            viewModelScope.launch {
                playlists.value = playlistRepository.load()
                playlistsLoaded.value = true
            }
        }
        viewModelScope.launch {
            val candidateUris = combine(
                playlists,
                allLibraryTracks.map { tracks ->
                    tracks.mapTo(HashSet(), MusicTrack::contentUri)
                }.distinctUntilChanged(),
            ) { playlists, libraryContentUris ->
                playlists.asSequence()
                    .flatMap { playlist -> playlist.entries.asSequence() }
                    .map { entry -> entry.trackSnapshot.contentUri }
                    .filter { contentUri -> contentUri in libraryContentUris }
                    .toSet()
            }.distinctUntilChanged()
            combine(
                candidateUris,
                scanGeneration,
                scanStatus.map { it is ScanStatus.PermissionRequired }.distinctUntilChanged(),
            ) { candidates, _, _ -> candidates }
                .collectLatest { candidates ->
                    playlistReadableContentUris.value = playlistRepository.readableContentUris(candidates)
                }
        }
        // Startup scanning never triggers a permission dialog; the Activity owns that UI flow.
        if (hasInitialAudioPermission) {
            startMusicScan(
                restoreCachedTracks = true,
                refreshAfterRestore = initialSettings.refreshLibraryOnStart,
            )
        }
    }

    fun setThemeMode(themeMode: ThemeMode) {
        viewModelScope.launch {
            settingsRepository.setThemeMode(themeMode)
        }
    }

    fun setPureBlackBackground(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setPureBlackBackground(enabled) }
    }

    fun setInterfaceScalePercent(percent: Int) {
        viewModelScope.launch { settingsRepository.setInterfaceScalePercent(percent) }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDynamicColorEnabled(enabled)
        }
    }

    fun setDynamicColorSource(source: DynamicColorSource) {
        viewModelScope.launch {
            settingsRepository.setDynamicColorSource(source)
        }
    }

    fun setDynamicColorPaletteStyle(style: ThemePaletteStyle) {
        viewModelScope.launch { settingsRepository.setDynamicColorPaletteStyle(style) }
    }

    fun setDynamicColorSpec(spec: ThemeColorSpec) {
        viewModelScope.launch { settingsRepository.setDynamicColorSpec(spec) }
    }

    fun setPlaybackBackgroundStyle(style: PlaybackBackgroundStyle) {
        viewModelScope.launch {
            settingsRepository.setPlaybackBackgroundStyle(style)
        }
    }

    fun setDynamicFlowStyle(style: PlaybackColorStyle) {
        viewModelScope.launch {
            settingsRepository.setDynamicFlowStyle(style)
        }
    }

    fun setAllowRectangularImmersiveArtwork(allowed: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAllowRectangularImmersiveArtwork(allowed)
        }
    }

    fun setImmersiveBackgroundStyle(style: PlaybackColorStyle) {
        viewModelScope.launch {
            settingsRepository.setImmersiveBackgroundStyle(style)
        }
    }

    fun setShowSongListDuration(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowSongListDuration(enabled)
        }
    }

    fun setShowListeningDuration(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowListeningDuration(enabled)
        }
    }

    fun setShowSongListArtwork(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowSongListArtwork(enabled)
        }
    }

    fun setAllowRectangularSongListArtwork(allowed: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAllowRectangularSongListArtwork(allowed)
        }
    }

    fun setCircularArtwork(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setCircularArtwork(enabled)
        }
    }

    fun setCoverShape(shape: CoverShape) {
        viewModelScope.launch {
            settingsRepository.setCoverShape(shape)
        }
    }

    fun setArtworkFlipAnimation(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setArtworkFlipAnimation(enabled)
        }
    }

    fun setShowSongListFileName(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowSongListFileName(enabled)
        }
    }
    fun setLyricFontScale(scale: Float) {
        viewModelScope.launch {
            settingsRepository.setLyricFontScale(scale)
        }
    }

    fun setLyricFontWeight(weight: Int) {
        viewModelScope.launch {
            settingsRepository.setLyricFontWeight(weight)
        }
    }

    fun setLyricAnimationMode(mode: LyricAnimationMode) {
        viewModelScope.launch {
            settingsRepository.setLyricAnimationMode(mode)
        }
    }

    fun setLyricBlurEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setLyricBlurEnabled(enabled)
        }
    }

    fun setLyricAdvanceEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setLyricAdvanceEnabled(enabled) }
    }

    fun setCenterLyrics(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setCenterLyrics(enabled)
        }
    }

    fun setLeftAlignPlayerTitle(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setLeftAlignPlayerTitle(enabled)
        }
    }

    fun setHideControlsOnLyrics(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setHideControlsOnLyrics(enabled)
        }
    }

    fun setShowMiniPlayerLyrics(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowMiniPlayerLyrics(enabled) }
    }

    fun setProgressInfo(info: ProgressInfo) {
        viewModelScope.launch { settingsRepository.setProgressInfo(info) }
    }
    fun setBarProgress(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setBarProgress(enabled) }
    }
    fun setSpectrumStyle(style: SpectrumStyle) {
        viewModelScope.launch { settingsRepository.setSpectrumStyle(style) }
    }

    fun setShowArtworkLyrics(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowArtworkLyrics(enabled) }
    }

    fun setArtworkLyricTextSize(sizeSp: Int) {
        viewModelScope.launch { settingsRepository.setArtworkLyricTextSize(sizeSp) }
    }

    fun setShowNotificationLyrics(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowNotificationLyrics(enabled) }
    }

    fun setLsposedLyricsEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setLsposedLyricsEnabled(enabled) }
    }

    fun setShowDesktopLyrics(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowDesktopLyrics(enabled) }
    }

    fun setDesktopLyricsDisplay(display: DesktopLyricsDisplay) {
        viewModelScope.launch { settingsRepository.setDesktopLyricsDisplay(display) }
    }

    fun setHideDesktopLyricsWhenPaused(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setHideDesktopLyricsWhenPaused(enabled) }
    }

    fun setHideDesktopLyricsWithoutLyrics(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setHideDesktopLyricsWithoutLyrics(enabled) }
    }

    fun setKeepPlayerScreenOn(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setKeepPlayerScreenOn(enabled) }
    }

    fun setDesktopLyricsLocked(locked: Boolean) {
        viewModelScope.launch { settingsRepository.setDesktopLyricsLocked(locked) }
    }

    fun setShowLyricsTranslation(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowLyricsTranslation(enabled)
        }
    }

    fun setLyricsTranslationLanguage(language: LyricsTranslationLanguage) {
        viewModelScope.launch { settingsRepository.setLyricsTranslationLanguage(language) }
    }

    fun setAutoLyricsReading(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoLyricsReading(enabled) }
    }

    fun setJapaneseReadingStyle(style: JapaneseReadingStyle) {
        viewModelScope.launch { settingsRepository.setJapaneseReadingStyle(style) }
    }

    fun setShowLyricsRomanization(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowLyricsRomanization(enabled)
        }
    }

    fun setLyricsSourcePriority(priority: LyricsSourcePriority) {
        viewModelScope.launch {
            settingsRepository.setLyricsSourcePriority(priority)
        }
    }

    suspend fun setCustomBackground(uri: Uri): Boolean = settingsRepository.setCustomBackground(uri)

    suspend fun deleteCustomBackground(): Boolean = settingsRepository.deleteCustomBackground()

    fun setCustomBackgroundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setCustomBackgroundEnabled(enabled)
        }
    }

    fun setCustomBackgroundDimPercent(percent: Int) {
        viewModelScope.launch {
            settingsRepository.setCustomBackgroundDimPercent(percent)
        }
    }

    fun setCustomBackgroundBlurPercent(percent: Int) {
        viewModelScope.launch {
            settingsRepository.setCustomBackgroundBlurPercent(percent)
        }
    }

    fun setCustomBackgroundCardBlurPercent(percent: Int) {
        viewModelScope.launch {
            settingsRepository.setCustomBackgroundCardBlurPercent(percent)
        }
    }

    fun setCustomBackgroundCardOpacityPercent(percent: Int) {
        viewModelScope.launch {
            settingsRepository.setCustomBackgroundCardOpacityPercent(percent)
        }
    }

    fun setShowMusicTagEditor(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowMusicTagEditor(enabled)
        }
    }

    fun setShowLyricoEditor(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowLyricoEditor(enabled)
        }
    }

    fun setShowLunaBeatEditor(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowLunaBeatEditor(enabled)
        }
    }

    fun setShowSaltAudioEditor(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowSaltAudioEditor(enabled)
        }
    }

    fun setShowSaltAudioAnalyzer(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowSaltAudioAnalyzer(enabled)
        }
    }

    fun setLyricsFormatPriority(priority: LyricsFormatPriority) {
        viewModelScope.launch {
            settingsRepository.setLyricsFormatPriority(priority)
        }
    }

    fun setBottomBarOrder(order: List<BottomBarTab>) {
        viewModelScope.launch { settingsRepository.setBottomBarOrder(order) }
    }

    fun setBottomBarItemCount(count: Int) {
        viewModelScope.launch { settingsRepository.setBottomBarItemCount(count) }
    }

    fun setSettingsEntryPage(page: BottomBarTab?) {
        viewModelScope.launch { settingsRepository.setSettingsEntryPage(page) }
    }

    fun setBottomBarStyle(bottomBarStyle: BottomBarStyle) {
        viewModelScope.launch {
            settingsRepository.setBottomBarStyle(bottomBarStyle)
        }
    }

    fun setBlurEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setBlurEnabled(enabled)
        }
    }

    fun setSmallPlayerBar(style: BottomBarStyle, enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setSmallPlayerBar(style, enabled)
        }
    }

    fun setImmersiveMode(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setImmersiveMode(enabled)
        }
    }

    fun setHideBottomBarOnSecondary(style: BottomBarStyle, enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setHideBottomBarOnSecondary(style, enabled) }
    }

    fun setHideStatusBar(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setHideStatusBar(enabled)
        }
    }

    fun setNavigationRailExpanded(expanded: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNavigationRailExpanded(expanded)
        }
    }

    fun setPredictiveBackEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPredictiveBackEnabled(enabled)
        }
    }

    fun setNavigationTransitionStyle(style: NavigationTransitionStyle) {
        viewModelScope.launch {
            settingsRepository.setNavigationTransitionStyle(style)
        }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setHapticFeedbackEnabled(enabled)
        }
    }

    fun setSongListPullToRefresh(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setSongListPullToRefresh(enabled)
        }
    }

    fun setRefreshLibraryOnStart(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setRefreshLibraryOnStart(enabled)
        }
    }

    fun setSkipShortAudio(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setSkipShortAudio(enabled)
        }
    }

    fun addCustomFolderUri(uri: Uri) {
        val uriString = uri.toString()
        viewModelScope.launch {
            settingsRepository.addCustomFolderUri(uriString)
            librarySaveQueue.clear()
        }
    }

    fun removeCustomFolderUri(uriString: String) {
        viewModelScope.launch {
            settingsRepository.removeCustomFolderUri(uriString)
            librarySaveQueue.clear()
        }
    }

    fun addBlockedFolderPath(path: String) {
        updateHiddenFolderPaths(normalizedHiddenFolderPaths(hiddenFolderPaths.value + path))
    }

    fun removeBlockedFolderPath(path: String) {
        val normalized = normalizeHiddenFolderPath(path)
        updateHiddenFolderPaths(hiddenFolderPaths.value.filterNot {
            normalizeHiddenFolderPath(it).equals(normalized, ignoreCase = true)
        })
    }

    private fun updateHiddenFolderPaths(paths: List<String>) {
        if (paths == hiddenFolderPaths.value) return
        mutableHiddenFolderPaths.value = paths
        viewModelScope.launch {
            hiddenFolderSaveMutex.withLock {
                val requestedPaths = hiddenFolderPaths.value
                try {
                    settingsRepository.setBlockedFolderPaths(requestedPaths)
                    persistedHiddenFolderPaths = requestedPaths
                } catch (exception: IOException) {
                    if (hiddenFolderPaths.value === requestedPaths) {
                        mutableHiddenFolderPaths.value = persistedHiddenFolderPaths
                    }
                    mutableHiddenFolderSaveFailures.emit(Unit)
                }
            }
        }
    }

    fun hideTrack(track: MusicTrack) {
        updateHiddenTrackUris(hiddenTrackUris.value + track.contentUri)
    }

    fun restoreTracks(contentUris: Set<String>) {
        updateHiddenTrackUris(hiddenTrackUris.value - contentUris)
    }

    private fun updateHiddenTrackUris(contentUris: Set<String>) {
        if (contentUris == hiddenTrackUris.value) return
        mutableHiddenTrackUris.value = contentUris
        viewModelScope.launch {
            hiddenTrackSaveMutex.withLock {
                val requestedUris = hiddenTrackUris.value
                try {
                    settingsRepository.setHiddenTrackUris(requestedUris)
                    persistedHiddenTrackUris = requestedUris
                } catch (exception: IOException) {
                    if (hiddenTrackUris.value === requestedUris) {
                        mutableHiddenTrackUris.value = persistedHiddenTrackUris
                    }
                    mutableHiddenTrackSaveFailures.emit(Unit)
                }
            }
        }
    }

    /** Called only after the source provider confirms successful deletion. */
    fun onTrackSourceDeleted(contentUri: String) {
        libraryUpdates.delete(contentUri)
        allLibraryTracks.value = allLibraryTracks.value.filterNot { it.contentUri == contentUri }
        playlistReadableContentUris.value = playlistReadableContentUris.value - contentUri
        playbackController.removeContentUris(setOf(contentUri))
        restoreTracks(setOf(contentUri))
        librarySaveQueue.enqueue(allLibraryTracks.value, invalidate = true)
    }

    fun setDefaultHomePage(defaultHomePage: BottomBarTab) {
        viewModelScope.launch {
            settingsRepository.setDefaultHomePage(defaultHomePage)
        }
    }

    fun setMusicSortConfig(config: MusicSortConfig) {
        viewModelScope.launch {
            settingsRepository.setMusicSortConfig(config)
        }
    }

    fun setLibrarySplitView(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setLibrarySplitView(enabled)
        }
    }

    fun setAlbumSortConfig(config: AlbumSortConfig) {
        viewModelScope.launch {
            settingsRepository.setAlbumSortConfig(config)
        }
    }

    fun setArtistSortConfig(config: ArtistSortConfig) {
        viewModelScope.launch {
            settingsRepository.setArtistSortConfig(config)
        }
    }

    fun setFolderSortConfig(config: FolderSortConfig) {
        viewModelScope.launch {
            settingsRepository.setFolderSortConfig(config)
        }
    }

    fun updateMusicPresentation(
        query: String,
        sortConfig: MusicSortConfig,
        searchFields: SongSearchFields,
    ) {
        musicPresentationRequest.value = MusicPresentationRequest(query, sortConfig, searchFields)
    }

    fun updateAlbumPresentation(
        query: String,
        sortConfig: AlbumSortConfig,
        unknownName: String,
    ) {
        albumPresentationRequest.value = AlbumPresentationRequest(
            query = query,
            sortConfig = sortConfig,
            unknownName = unknownName,
        )
    }

    fun updateArtistPresentation(
        query: String,
        sortConfig: ArtistSortConfig,
        unknownName: String,
    ) {
        artistPresentationRequest.value = ArtistPresentationRequest(query, sortConfig, unknownName)
    }

    fun updateFolderPresentation(sortConfig: FolderSortConfig) {
        folderPresentationRequest.value = FolderPresentationRequest(sortConfig)
    }

    fun createPlaylist(
        name: String,
        initialTracks: List<MusicTrack> = emptyList(),
    ): String? {
        if (!canEditPlaylists) return null
        val normalizedName = name.trim()
        if (normalizedName.isEmpty()) return null
        val now = System.currentTimeMillis().coerceAtLeast(0L)
        val playlistId = UUID.randomUUID().toString()
        val playlist = addTracksToPlaylist(
            playlist = LocalPlaylist(
                id = playlistId,
                name = normalizedName,
                createdAtEpochMillis = now,
                updatedAtEpochMillis = now,
            ),
            tracks = initialTracks,
            nowEpochMillis = now,
            newEntryId = { UUID.randomUUID().toString() },
        )
        playlists.value = listOf(playlist) + playlists.value
        persistPlaylists()
        return playlistId
    }

    fun importPlaylist(name: String, tracks: List<MusicTrack>, replacing: LocalPlaylist?): Boolean {
        if (replacing == null) return createPlaylist(name, tracks) != null
        if (!canEditPlaylists) return false
        val current = playlists.value
        val index = current.indexOf(replacing)
        if (index < 0) return false

        playlists.value = current.toMutableList().apply {
            set(index, replacePlaylistTracks(
                playlist = replacing,
                tracks = tracks,
                nowEpochMillis = System.currentTimeMillis().coerceAtLeast(0L),
                newEntryId = { UUID.randomUUID().toString() },
            ))
        }
        persistPlaylists()
        return true
    }

    fun renamePlaylist(playlistId: String, name: String): Boolean {
        if (!canEditPlaylists) return false
        val normalizedName = name.trim()
        if (normalizedName.isEmpty()) return false
        val currentPlaylists = playlists.value
        val index = currentPlaylists.indexOfFirst { it.id == playlistId }
        if (index < 0) return false
        val current = currentPlaylists[index]
        if (current.name == normalizedName) return true
        val updated = current.copy(
            name = normalizedName,
            updatedAtEpochMillis = System.currentTimeMillis().coerceAtLeast(0L),
        )
        playlists.value = currentPlaylists.toMutableList().apply { set(index, updated) }
        persistPlaylists()
        return true
    }

    suspend fun setPlaylistCustomCover(playlistId: String, uri: Uri): Boolean = viewModelScope.async {
        playlistCoverEditMutex.withLock {
            if (!canEditPlaylists || playlists.value.none { it.id == playlistId }) return@withLock false
            if (!playlistRepository.setCustomCover(playlistId, uri)) return@withLock false
            playlists.value = playlists.value.map { playlist ->
                if (playlist.id == playlistId) {
                    playlist.copy(customCoverRevision = playlist.customCoverRevision + 1)
                } else {
                    playlist
                }
            }
            true
        }
    }.await()

    fun setFolderTrackSortConfig(folderKey: String, config: MusicSortConfig) {
        viewModelScope.launch {
            settingsRepository.setFolderTrackSortConfig(folderKey, config)
        }
    }

    fun setPlaylistSortConfig(playlistId: String, config: PlaylistSortConfig) {
        viewModelScope.launch {
            settingsRepository.setPlaylistSortConfig(playlistId, config)
        }
    }

    fun deletePlaylist(playlistId: String): Boolean {
        if (!canEditPlaylists) return false
        val currentPlaylists = playlists.value
        val updated = currentPlaylists.filterNot { it.id == playlistId }
        if (updated.size == currentPlaylists.size) return false
        playlists.value = updated
        deletedPlaylistCoverIds.add(playlistId)
        persistPlaylists()
        setPlaylistSortConfig(playlistId, PlaylistSortConfig())
        return true
    }

    fun addTracksToPlaylist(
        playlistId: String,
        tracks: List<MusicTrack>,
    ): Boolean {
        if (!canEditPlaylists || tracks.isEmpty()) return false
        val currentPlaylists = playlists.value
        val index = currentPlaylists.indexOfFirst { it.id == playlistId }
        if (index < 0) return false
        val current = currentPlaylists[index]
        val updated = addTracksToPlaylist(
            playlist = current,
            tracks = tracks,
            nowEpochMillis = System.currentTimeMillis().coerceAtLeast(0L),
            newEntryId = { UUID.randomUUID().toString() },
        )
        if (updated === current) return true
        playlists.value = currentPlaylists.toMutableList().apply { set(index, updated) }
        persistPlaylists()
        return true
    }

    fun removePlaylistEntries(
        playlistId: String,
        entryIds: Set<String>,
    ): Boolean {
        if (!canEditPlaylists) return false
        val currentPlaylists = playlists.value
        val index = currentPlaylists.indexOfFirst { it.id == playlistId }
        if (index < 0) return false
        val current = currentPlaylists[index]
        val updated = removePlaylistEntries(
            playlist = current,
            entryIds = entryIds,
            nowEpochMillis = System.currentTimeMillis().coerceAtLeast(0L),
        )
        if (updated === current) return false
        playlists.value = currentPlaylists.toMutableList().apply { set(index, updated) }
        persistPlaylists()
        return true
    }

    fun movePlaylistEntry(
        playlistId: String,
        orderedEntryIds: List<String>,
    ): Boolean {
        if (!canEditPlaylists) return false
        val currentPlaylists = playlists.value
        val index = currentPlaylists.indexOfFirst { it.id == playlistId }
        if (index < 0) return false
        val current = currentPlaylists[index]
        val updated = reorderPlaylistEntries(
            playlist = current,
            orderedEntryIds = orderedEntryIds,
            nowEpochMillis = System.currentTimeMillis().coerceAtLeast(0L),
        ) ?: return false
        if (updated === current) return true
        playlists.value = currentPlaylists.toMutableList().apply { set(index, updated) }
        persistPlaylists()
        return true
    }

    fun movePlaylists(orderedPlaylistIds: List<String>): Boolean {
        if (!canEditPlaylists) return false
        val current = playlists.value
        val updated = reorderPlaylists(current, orderedPlaylistIds) ?: return false
        if (updated === current) return true
        playlists.value = updated
        persistPlaylists()
        return true
    }

    private fun persistPlaylists() {
        playlistSaveQueue.enqueue(playlists.value)
    }

    internal fun setBackupLocation(tree: Uri?) = runBackupOperation(R.string.backup_location_error) { state ->
        state.copy(location = backupRepository.setLocation(tree), locationUnavailable = false)
    }

    internal fun refreshBackupLocation() {
        if (showBackupRecoveryError) {
            showBackupRecoveryError = false
            showBackupToast(R.string.backup_rollback_error)
        }
        val location = mutableBackupState.value.location
        if (location.tree == null) return
        viewModelScope.launch {
            val available = backupRepository.isLocationAvailable(location)
            val state = mutableBackupState.value
            if (!state.busy && state.location == location) {
                mutableBackupState.value = state.copy(locationUnavailable = !available)
            }
        }
    }

    internal fun setAutoBackupEnabled(enabled: Boolean) {
        val state = mutableBackupState.value
        if (state.busy) return
        backupRepository.autoBackupEnabled = enabled
        mutableBackupState.value = state.copy(autoBackupEnabled = enabled)
    }

    internal fun backupIfDue() {
        if (!backupRepository.autoBackupDue()) return
        runBackupOperation(R.string.auto_backup_failed) { state ->
            if (meloxApplication.backupRecoveryFailed) throw IOException("Incomplete backup recovery")
            saveBackup(state.location, automatic = true)
            state.copy(locationUnavailable = false)
        }
    }

    internal fun backup() = runBackupOperation(R.string.backup_save_error) { state ->
        saveBackup(state.location, automatic = false)
        showBackupToast(R.string.backup_saved)
        state.copy(locationUnavailable = false)
    }

    private suspend fun saveBackup(location: BackupLocation, automatic: Boolean) {
        backupRepository.checkLocation(location)
        playlistsLoaded.first { it }
        val tracks = backupMatchingTracks()
        meloxApplication.checkpointListening?.invoke()
        backupRepository.save(playlists.value, tracks, currentAppLanguage(meloxApplication), location, automatic)
    }

    internal fun previewRestore(uri: Uri) = runBackupOperation(R.string.backup_restore_error) { state ->
        state.copy(
            restoreUri = uri,
            restorePreview = backupRepository.preview(uri),
            folderReplacements = emptyMap(),
        )
    }

    internal fun dismissBackupDialog() {
        val state = mutableBackupState.value
        if (!state.busy) mutableBackupState.value = state.copy(
            restoreUri = null, restorePreview = null, folderReplacements = emptyMap(), missingSongs = null,
        )
    }

    internal fun grantBackupScanFolder(original: String, replacement: Uri) {
        val state = mutableBackupState.value
        if (state.busy || state.restorePreview?.folders?.contains(original) != true) return
        try {
            backupRepository.grantFolder(replacement)
            mutableBackupState.value = state.copy(
                folderReplacements = state.folderReplacements + (original to replacement.toString()),
            )
        } catch (failure: Exception) {
            Log.w("MeloxBackup", "Could not grant restored scan folder", failure)
            showBackupToast(R.string.backup_scan_folder_error)
        }
    }

    internal fun restoreBackup(scope: BackupScope) {
        val choice = mutableBackupState.value
        val uri = choice.restoreUri ?: return
        if (choice.busy || choice.restorePreview?.scopes?.contains(scope) != true) return
        dismissBackupDialog()
        runBackupOperation(R.string.backup_restore_error) { state ->
            val reauthorized = choice.folderReplacements
            val tracks = backupMatchingTracks(if (scope.includes(BackupScope.SETTINGS)) reauthorized.values else emptyList())
            val previous = settingsRepository.loadSettings()
            val restore = suspend {
                if (scope.includes(BackupScope.PLAYLISTS)) {
                    withExclusivePlaylists {
                        val result = backupRepository.restore(scope, uri, playlists.value, tracks, reauthorized)
                        result.playlists?.let(::publishRestoredPlaylists)
                        result
                    }
                } else {
                    backupRepository.restore(scope, uri, emptyList(), tracks, reauthorized)
                }
            }
            val result = if (scope.includes(BackupScope.SETTINGS)) {
                hiddenFolderSaveMutex.withLock {
                    hiddenTrackSaveMutex.withLock {
                        try {
                            restore().also { restored -> restored.settings?.let { applyRestoredSettings(it, previous) } }
                        } catch (failure: BackupRollbackException) {
                            applyRestoredSettings(settingsRepository.loadSettings(), previous)
                            throw failure
                        }
                    }
                }
            } else restore()
            result.language?.let { language ->
                setAppLanguage(meloxApplication, language)
                backupRepository.finishRestoreLanguage()
            }
            if (result.unmatchedSongs > 0) {
                showBackupToast(R.string.backup_restored_unmatched, result.unmatchedSongs)
            } else {
                showBackupToast(R.string.backup_restored)
            }
            state
        }
    }

    internal fun previewMissingSongs() = runBackupOperation(R.string.backup_cleanup_error) { state ->
        if (!hasAudioPermission()) {
            showBackupToast(R.string.backup_cleanup_permission)
            return@runBackupOperation state
        }
        playlistsLoaded.first { it }
        val tracks = backupMatchingTracks(requireComplete = true)
        val missing = backupRepository.findMissingSongs(playlists.value, tracks, completeScan = hasAudioPermission())
        if (missing.isEmpty) {
            showBackupToast(R.string.backup_cleanup_empty)
            state
        } else state.copy(missingSongs = missing)
    }

    internal fun clearMissingSongs() {
        val choice = mutableBackupState.value
        val confirmed = choice.missingSongs ?: return
        if (choice.busy) return
        dismissBackupDialog()
        runBackupOperation(R.string.backup_cleanup_error) { state ->
            if (!hasAudioPermission()) {
                showBackupToast(R.string.backup_cleanup_permission)
                return@runBackupOperation state
            }
            val tracks = backupMatchingTracks(requireComplete = true)
            withExclusivePlaylists {
                val verified = backupRepository.findMissingSongs(playlists.value, tracks, completeScan = hasAudioPermission())
                val missing = MissingSongs(
                    confirmed.playlistEntries intersect verified.playlistEntries,
                    confirmed.history intersect verified.history,
                )
                if (missing.isEmpty) {
                    showBackupToast(R.string.backup_cleanup_empty)
                    return@withExclusivePlaylists state
                }
                val updated = backupRepository.clearMissingSongs(playlists.value, missing)
                if (updated != playlists.value) publishRestoredPlaylists(updated)
                showBackupToast(R.string.backup_cleanup_done)
                state
            }
        }
    }

    private suspend fun <T> withExclusivePlaylists(action: suspend () -> T): T {
        restoringPlaylists = true
        try {
            playlistsLoaded.first { it }
            return playlistCoverEditMutex.withLock {
                playlistSaveQueue.discardPendingWrites()
                try {
                    action().also { persistPlaylists() }
                } catch (failure: Exception) {
                    if (failure is BackupRollbackException) publishRestoredPlaylists(playlistRepository.load())
                    else persistPlaylists()
                    throw failure
                }
            }
        } finally {
            restoringPlaylists = false
        }
    }

    private suspend fun backupMatchingTracks(
        additionalFolders: Collection<String> = emptyList(),
        requireComplete: Boolean = false,
    ): List<MusicTrack> {
        if (!hasAudioPermission()) return emptyList()
        return try {
            val folders = (settingsRepository.loadSettings().customFolderUris + additionalFolders).toSet()
            val availableFolders = settingsRepository.availableBackupFolders(folders)
            musicRepository.backupSongCandidates(allLibraryTracks.value, availableFolders.toList())
        } catch (failure: Exception) {
            if (requireComplete || (failure !is IOException && failure !is SecurityException)) throw failure
            Log.w("MeloxBackup", "Could not verify song identities against the current music library", failure)
            emptyList()
        }
    }

    private fun publishRestoredPlaylists(restored: List<LocalPlaylist>) {
        val revision = System.nanoTime()
        playlists.value = restored.map { it.copy(customCoverRevision = revision) }
    }

    private fun applyRestoredSettings(restored: AppSettings, previous: AppSettings) {
        persistedHiddenFolderPaths = restored.blockedFolderPaths
        mutableHiddenFolderPaths.value = persistedHiddenFolderPaths
        persistedHiddenTrackUris = restored.hiddenTrackUris
        mutableHiddenTrackUris.value = persistedHiddenTrackUris
        mutableSleepTimerSelectionSeconds.value = restored.sleepTimerSeconds
        if (restored.highPrecisionOutput != previous.highPrecisionOutput) {
            playbackController.setHighPrecisionOutput(restored.highPrecisionOutput)
        }
        if (restored.playbackSpeed != previous.playbackSpeed) playbackController.setPlaybackSpeed(restored.playbackSpeed)
        if (restored.autoExtendSleepTimer != previous.autoExtendSleepTimer) {
            playbackController.setAutoExtendSleepTimer(restored.autoExtendSleepTimer)
        }
        if (restored.playbackPauseFade != previous.playbackPauseFade) {
            playbackController.setPlaybackPauseFade(restored.playbackPauseFade)
        }
        if (restored.previousTrackRestarts != previous.previousTrackRestarts) {
            playbackController.setPreviousTrackRestarts(restored.previousTrackRestarts)
        }
        if (restored.customFolderUris != previous.customFolderUris || restored.skipShortAudio != previous.skipShortAudio) {
            viewModelScope.launch {
                val previousScan = scanJob
                if (previousScan != null) {
                    previousScan.cancelAndJoin()
                }
                librarySaveQueue.clear()
                if (hasAudioPermission()) {
                    startMusicScan(restoreCachedTracks = false, refreshAfterRestore = true, settingsOverride = restored)
                }
            }
        }
    }

    private fun showBackupToast(@StringRes message: Int, count: Int? = null) {
        mutableBackupToasts.trySend(BackupToast(message, count))
    }

    private fun runBackupOperation(@StringRes error: Int, action: suspend (BackupUiState) -> BackupUiState) {
        if (mutableBackupState.value.busy) return
        val state = mutableBackupState.value.copy(busy = true)
        mutableBackupState.value = state
        viewModelScope.launch {
            mutableBackupState.value = try {
                action(state).copy(busy = false)
            } catch (cancellation: CancellationException) {
                mutableBackupState.value = state.copy(busy = false)
                throw cancellation
            } catch (failure: Exception) {
                Log.w("MeloxBackup", "Backup operation failed", failure)
                val message = if (error == R.string.auto_backup_failed) error else when (failure) {
                    is InvalidBackupException -> if (error == R.string.backup_restore_error) R.string.backup_invalid else error
                    is MissingBackupDataException -> R.string.backup_missing_selection
                    is BackupRollbackException -> R.string.backup_rollback_error
                    is BackupLocationUnavailableException -> R.string.backup_location_unavailable
                    else -> error
                }
                showBackupToast(message)
                state.copy(
                    busy = false,
                    locationUnavailable = state.locationUnavailable || failure is BackupLocationUnavailableException,
                )
            }
        }
    }

    fun playLyric(track: MusicTrack, time: Long) {
        if (track in visibleMusicTracks(listOf(track), hiddenFolderPaths.value, hiddenTrackUris.value)) playbackController.playQueue(listOf(track), 0, positionMs = time)
    }

    fun playTracks(
        tracks: List<MusicTrack>,
        startIndex: Int,
    ) {
        val visible = visibleMusicTracks(tracks, hiddenFolderPaths.value, hiddenTrackUris.value)
        if (visible.isEmpty()) return
        val retainedUris = visible.mapTo(HashSet(), MusicTrack::contentUri)
        val sourceIndices = tracks.indices.filter { tracks[it].contentUri in retainedUris }
        val nextSourceIndex = sourceIndices.firstOrNull { it >= startIndex } ?: sourceIndices.first()
        playbackController.playQueue(visible, sourceIndices.indexOf(nextSourceIndex))
    }

    fun shuffleTracks(tracks: List<MusicTrack>) {
        val visible = visibleMusicTracks(tracks, hiddenFolderPaths.value, hiddenTrackUris.value)
        if (visible.isEmpty()) return
        playbackController.playQueue(
            tracks = visible,
            startIndex = visible.indices.random(),
            requestedMode = PlaybackMode.RANDOM,
        )
    }

    fun refreshTrackAfterExternalEdit(trackId: Long) {
        val track = allLibraryTracks.value.firstOrNull { it.id == trackId } ?: return
        val request = libraryUpdates.beginTagRefresh(track.contentUri)
        viewModelScope.launch {
            try {
                val refreshedTrack = musicRepository.refreshTrackTags(track)
                val beforeUpdate = libraryUpdates.revision
                if (refreshedTrack != null && libraryUpdates.acceptTagRefresh(refreshedTrack, request)) {
                    val currentTracks = allLibraryTracks.value
                    if (currentTracks.any { it.contentUri == track.contentUri }) {
                        allLibraryTracks.value = libraryUpdates.reconcile(currentTracks, beforeUpdate)
                        librarySaveQueue.enqueue(allLibraryTracks.value)
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Keep the last valid library metadata when the edited file cannot be read.
            } finally {
                if (playbackState.value.currentItem?.trackId == trackId) {
                    lyricsRefreshRevision.value += 1L
                }
                editedLyrics.value = track.contentUri to System.nanoTime()
                playbackController.refreshPlaybackLyrics(track.contentUri)
            }
        }
    }

    fun playHomeRecommendation(
        selectedTrack: MusicTrack,
        loadedRecommendations: List<MusicTrack>,
    ) {
        if (visibleMusicTracks(listOf(selectedTrack), hiddenFolderPaths.value, hiddenTrackUris.value).isEmpty()) return
        playbackController.playHomeRecommendation(
            selectedTrack = selectedTrack,
            loadedRecommendations = loadedRecommendations,
            allTracks = library.value.tracks,
        )
    }

    fun applyStartupPlayback(allowAutoPlay: Boolean) {
        playbackController.applyStartupPlayback(allowAutoPlay)
    }

    fun playExternalAudio(uri: Uri) {
        playbackController.playExternal(uri)
    }

    fun togglePlayPause() = playbackController.togglePlayPause()

    fun seekTo(positionMs: Long) = playbackController.seekTo(positionMs)

    fun previous(restartCurrent: Boolean = willRestartOnPrevious()) = playbackController.previous(restartCurrent)

    fun willRestartOnPrevious() = playbackController.willRestartOnPrevious()

    fun next() = playbackController.next()

    fun cyclePlaybackMode() = playbackController.cyclePlaybackMode()

    fun setPlaybackSpeed(speed: Float) {
        playbackController.setPlaybackSpeed(speed)
        viewModelScope.launch { settingsRepository.setPlaybackSpeed(speed) }
    }

    val highPrecisionOutput = playbackController.highPrecisionOutput

    fun setHighPrecisionOutput(enabled: Boolean) {
        playbackController.setHighPrecisionOutput(enabled)
        viewModelScope.launch { settingsRepository.setHighPrecisionOutput(enabled) }
    }

    fun setSleepTimerSelectionSeconds(seconds: Int) {
        val value = seconds.coerceIn(0, 86_399)
        mutableSleepTimerSelectionSeconds.value = value
        viewModelScope.launch { settingsRepository.setSleepTimerSeconds(value) }
    }

    fun startSleepTimer(seconds: Int) = playbackController.startSleepTimer(seconds)

    fun cancelSleepTimer() = playbackController.cancelSleepTimer()

    fun acknowledgeSleepTimerInterruption() = playbackController.acknowledgeSleepTimerInterruption()

    fun setAutoExtendSleepTimer(enabled: Boolean) {
        playbackController.setAutoExtendSleepTimer(enabled)
        viewModelScope.launch { settingsRepository.setAutoExtendSleepTimer(enabled) }
    }

    fun setPlaybackPauseFade(enabled: Boolean) {
        playbackController.setPlaybackPauseFade(enabled)
        viewModelScope.launch { settingsRepository.setPlaybackPauseFade(enabled) }
    }

    fun setTrackTransitionMode(mode: com.melox.player.model.TrackTransitionMode) {
        viewModelScope.launch { settingsRepository.setTrackTransitionMode(mode) }
    }

    fun setCrossfadeSeconds(seconds: Int) {
        viewModelScope.launch { settingsRepository.setCrossfadeSeconds(seconds) }
    }

    fun setSmartTransitionOnRepeatOne(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setSmartTransitionOnRepeatOne(enabled) }
    }

    internal fun beginEqualizerEdit() {
        if (equalizerEditActive) return
        equalizerEditActive = true
        val settings = pendingEqualizerSave ?: loadedSettings.value.value.equalizer
        mutableEqualizerEdit.value = EqualizerEditSession(settings)
    }

    internal fun editEqualizer(edit: (EqualizerEditSession) -> EqualizerEditSession) {
        if (!equalizerEditActive) return
        val current = mutableEqualizerEdit.value ?: return
        val updated = edit(current)
        if (updated == current) return
        mutableEqualizerEdit.value = updated
        settingsRepository.previewEqualizer(updated.settings)
        if (!updated.hasPresetDraft) saveEqualizer(updated.settings)
    }

    internal fun finishEqualizerEdit() {
        if (!equalizerEditActive) return
        equalizerEditActive = false
        // Keep the final frame stable while navigation animates the page out.
        val draft = mutableEqualizerEdit.value?.settings ?: return
        if (draft == (pendingEqualizerSave ?: loadedSettings.value.value.equalizer)) {
            if (pendingEqualizerSave == null) settingsRepository.previewEqualizer(null)
        } else {
            saveEqualizer(draft)
        }
    }

    private fun saveEqualizer(draft: EqualizerSettings) {
        pendingEqualizerSave = draft
        viewModelScope.launch {
            try {
                settingsRepository.saveEqualizer(draft)
            } catch (failure: IOException) {
                Log.w("MeloxViewModel", "Could not save equalizer settings", failure)
            } finally {
                if (pendingEqualizerSave === draft) {
                    pendingEqualizerSave = null
                    val activeSettings = mutableEqualizerEdit.value?.settings?.takeIf { equalizerEditActive }
                    settingsRepository.previewEqualizer(activeSettings)
                }
            }
        }
    }

    fun setReplayGainEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setReplayGainEnabled(enabled) }
    }

    fun setAudioFocusEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAudioFocusEnabled(enabled) }
    }

    fun setTransientAudioFocusBehavior(behavior: TransientAudioFocusBehavior) {
        viewModelScope.launch { settingsRepository.setTransientAudioFocusBehavior(behavior) }
    }

    fun setAutoPlayOnStart(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoPlayOnStart(enabled) }
    }

    fun setPreviousTrackRestarts(enabled: Boolean) {
        playbackController.setPreviousTrackRestarts(enabled)
        viewModelScope.launch { settingsRepository.setPreviousTrackRestarts(enabled) }
    }

    fun setStartPlaybackFromBeginning(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setStartPlaybackFromBeginning(enabled) }
    }

    fun setTerminateOnTaskRemoved(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setTerminateOnTaskRemoved(enabled) }
    }

    fun setShowNotificationPlaybackModeButton(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowNotificationPlaybackModeButton(enabled) }
    }

    fun setShowNotificationCloseButton(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowNotificationCloseButton(enabled) }
    }

    fun insertIntoQueue(
        tracks: List<MusicTrack>,
        position: QueueInsertion,
        onAdded: () -> Unit,
    ) {
        val visibleTracks = visibleMusicTracks(tracks, hiddenFolderPaths.value, hiddenTrackUris.value)
        playbackController.insertTracks(visibleTracks, position) {
            mutableQueueActionMessages.tryEmit(
                if (tracks.size == 1 && position == QueueInsertion.AFTER_CURRENT) {
                    R.string.music_play_next_confirmation
                } else {
                    R.string.music_add_to_queue_confirmation
                },
            )
            onAdded()
        }
    }

    fun jumpToQueueItem(index: Int) = playbackController.jumpTo(index)

    fun moveQueueItem(fromIndex: Int, toIndex: Int) =
        playbackController.move(fromIndex, toIndex)

    fun removeQueueItem(index: Int) = playbackController.remove(index)

    fun clearQueue() = playbackController.clear()

    fun clearMusicLibrary() {
        if (scanJob?.isActive == true) return
        libraryUpdates.clear()
        playbackController.clear()
        allLibraryTracks.value = emptyList()
        scanStatus.value = ScanStatus.Idle
        scanGeneration.value += 1L
        librarySaveQueue.clear()
    }

    fun scanMusic() {
        if (!hasAudioPermission()) {
            markPermissionRequired()
            return
        }
        startMusicScan(
            restoreCachedTracks = false,
            refreshAfterRestore = true,
            notifyUser = true,
        )
    }

    fun canScanMusicFolder(path: String?, customFolderUris: List<String>): Boolean {
        val folder = path?.let { LocalMusicFolder.fromPath(it, Build.VERSION.SDK_INT) } ?: return false
        return customFolderUris.isEmpty() ||
            customFolderUris.any { uri -> customFolderScope(uri)?.let(folder::isWithin) == true }
    }

    fun scanMusicFolder(path: String) {
        val settings = loadedSettings.value.value
        if (!canScanMusicFolder(path, settings.customFolderUris)) {
            mutableFolderScanFailures.tryEmit(Unit)
            return
        }
        if (!hasAudioPermission()) {
            markPermissionRequired()
            return
        }
        startMusicScan(
            restoreCachedTracks = false,
            refreshAfterRestore = true,
            notifyUser = true,
            settingsOverride = settings,
            onlyFolder = LocalMusicFolder.fromPath(path, Build.VERSION.SDK_INT) ?: return,
        )
    }

    private fun startMusicScan(
        restoreCachedTracks: Boolean,
        refreshAfterRestore: Boolean,
        notifyUser: Boolean = false,
        settingsOverride: AppSettings? = null,
        onlyFolder: LocalMusicFolder? = null,
    ) {
        // The UI invokes commands on the main thread, so this debounces repeated scan taps.
        if (scanJob?.isActive == true) return

        // Publish loading before launch so an empty initial list can never render as confirmed empty.
        scanStatus.value = ScanStatus.Scanning
        scanJob = viewModelScope.launch {
            val scanRevision = libraryUpdates.revision
            val settings = settingsOverride ?: loadedSettings.value.value
            val cachedTracks = if (restoreCachedTracks) {
                try {
                    val pending = startupLibrary
                    startupLibrary = null
                    pending?.await()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
            if (cachedTracks != null) {
                allLibraryTracks.value = libraryUpdates.reconcile(cachedTracks, scanRevision)
            } else if (restoreCachedTracks && !refreshAfterRestore) {
                scanStatus.value = ScanStatus.Idle
                return@launch
            }

            val previousTracks = allLibraryTracks.value
            try {
                val discovered = if (restoreCachedTracks && !refreshAfterRestore) {
                    previousTracks
                } else musicRepository.discoverMusic(
                    previousTracks = previousTracks,
                    refreshAudioProperties = false,
                    customFolderUris = settings.customFolderUris,
                    skipShortAudio = settings.skipShortAudio,
                    onlyFolder = onlyFolder,
                )
                val scannedTracks = musicRepository.completeAudioDetails(discovered)
                val updatedTracks = onlyFolder?.merge(allLibraryTracks.value, scannedTracks) ?: scannedTracks
                val retainedTracks = libraryUpdates.reconcile(updatedTracks, scanRevision)
                val libraryChanged = retainedTracks != previousTracks
                allLibraryTracks.value = retainedTracks
                if (libraryChanged) {
                    librarySaveQueue.enqueue(retainedTracks)
                }
                scanStatus.value = ScanStatus.Success(retainedTracks.size)
                scanGeneration.value += 1L
                if (shouldEmitScanCompletion(libraryChanged, notifyUser)) {
                    val visibleCount = withContext(Dispatchers.Default) {
                        val completedTracks = if (onlyFolder == null) retainedTracks else scannedTracks
                        visibleMusicTracks(completedTracks, hiddenFolderPaths.value, hiddenTrackUris.value).size
                    }
                    mutableScanCompletionEvents.emit(visibleCount)
                }
                if (shouldEmitScanNoChanges(libraryChanged, notifyUser)) {
                    mutableScanNoChangesEvents.emit(Unit)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                // A failed refresh keeps the last successful list visible.
                if (onlyFolder == null) {
                    allLibraryTracks.value = libraryUpdates.reconcile(previousTracks, scanRevision)
                } else {
                    mutableFolderScanFailures.tryEmit(Unit)
                }
                if (libraryUpdates.revision > scanRevision) {
                    librarySaveQueue.enqueue(allLibraryTracks.value)
                }
                scanStatus.value = ScanStatus.Error(
                    exception.message.orEmpty(),
                )
            }
        }
    }

    fun markPermissionRequired() {
        scanStatus.value = ScanStatus.PermissionRequired
    }

    private fun hasAudioPermission(): Boolean {
        // Android 13 split audio access from the legacy shared-storage permission.
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(
            getApplication(),
            permission,
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun onCleared() {
        if (equalizerEditActive || pendingEqualizerSave != null) settingsRepository.previewEqualizer(null)
        playbackController.release()
        super.onCleared()
    }
}

internal fun shouldEmitScanNoChanges(
    libraryChanged: Boolean,
    notifyIfUnchanged: Boolean,
): Boolean = !libraryChanged && notifyIfUnchanged

internal fun shouldEmitScanCompletion(
    libraryChanged: Boolean,
    notifyUser: Boolean,
): Boolean = libraryChanged && notifyUser
