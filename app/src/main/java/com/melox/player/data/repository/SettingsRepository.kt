package com.melox.player.data.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferencesFileSerializer
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.melox.player.data.backup.BackupArchive
import com.melox.player.data.backup.InvalidBackupException
import com.melox.player.model.JapaneseReadingStyle
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.LyricAnimationMode
import com.melox.player.model.resolveLyricAnimationMode
import com.melox.player.data.library.AlbumSortConfig
import com.melox.player.data.library.AlbumSortField
import com.melox.player.data.library.AlbumGridStyle
import com.melox.player.data.library.ArtistSortConfig
import com.melox.player.data.library.ArtistSortField
import com.melox.player.data.library.FolderSortConfig
import com.melox.player.data.library.FolderSortField
import com.melox.player.data.library.MusicSortConfig
import com.melox.player.data.library.MusicSortField
import com.melox.player.model.AppSettings
import com.melox.player.model.SpectrumStyle
import com.melox.player.model.ProgressInfo
import com.melox.player.model.NavigationStyleOptions
import com.melox.player.model.defaultNavigationOptions
import com.melox.player.model.navigationOptionsStyle
import com.melox.player.model.ArtworkLyricTextSizeRange
import com.melox.player.model.DEFAULT_ARTWORK_LYRIC_TEXT_SIZE_SP
import com.melox.player.model.DesktopLyricsDisplay
import com.melox.player.model.EQUALIZER_BAND_COUNT
import com.melox.player.model.EqualizerPreset
import com.melox.player.model.EqualizerSettings
import com.melox.player.model.TrackTransitionMode
import com.melox.player.model.TrackTransitionSettings
import com.melox.player.model.TransientAudioFocusBehavior
import com.melox.player.data.playlist.PlaylistSortConfig
import com.melox.player.data.playlist.PlaylistSortField
import com.melox.player.model.normalizeCustomBackgroundBlurPercent
import com.melox.player.model.resolveCustomBackgroundBlurPercent
import com.melox.player.model.normalizeCustomBackgroundDimPercent
import com.melox.player.model.normalizeCustomBackgroundCardBlurPercent
import com.melox.player.model.DEFAULT_CUSTOM_BACKGROUND_CARD_BLUR_PERCENT
import com.melox.player.model.DEFAULT_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT
import com.melox.player.model.normalizeCustomBackgroundCardOpacityPercent
import com.melox.player.model.resolveStoredNavigationStyle
import android.os.Build
import com.melox.player.model.availableBottomBarStyle
import com.melox.player.model.BottomBarStyle
import com.melox.player.model.BottomBarTab
import com.melox.player.model.VISIBLE_BOTTOM_BAR_TABS
import com.melox.player.model.MIN_BOTTOM_BAR_TABS
import com.melox.player.model.MAX_BOTTOM_BAR_TABS
import com.melox.player.model.normalizeBottomBarOrder
import com.melox.player.model.parseBottomBarOrder
import com.melox.player.model.defaultHomePageChoices
import com.melox.player.model.resolveDefaultHomePage
import com.melox.player.model.resolveSettingsEntryPage
import com.melox.player.model.DynamicColorSource
import com.melox.player.model.DEFAULT_INTERFACE_SCALE_PERCENT
import com.melox.player.model.normalizeInterfaceScalePercent
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import com.melox.player.model.CoverShape
import com.melox.player.model.PlaybackColorStyle
import com.melox.player.model.LyricsFormatPriority
import com.melox.player.model.LyricsSourcePriority
import com.melox.player.model.NavigationTransitionStyle
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.model.normalizePlaybackSpeed
import com.melox.player.model.DEFAULT_REPLAY_GAIN_ENABLED
import com.melox.player.model.ThemeMode
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.melox.player.data.backup.BackupRollbackException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "melox_settings",
)

internal fun Flow<AppSettings>.playbackExclusionUpdates(): Flow<Set<String>> =
    map { it.hiddenTrackUris }.distinctUntilChanged()

/**
 * Persists appearance choices for the whole application.
 *
 * Enum names are the on-disk representation, so renaming an enum constant requires a migration.
 * Unknown values deliberately fall back to defaults to remain compatible with older app versions.
 */
class SettingsRepository(context: Context) {
    private val dataStore = context.applicationContext.settingsDataStore
    private val contentResolver = context.applicationContext.contentResolver
    private val customBackgroundRepository = CustomBackgroundRepository(context)
    private val backgroundImageMutex = Mutex()
    private val playbackExclusionRestoreMutex = Mutex()
    private val playbackExclusionSnapshot = MutableStateFlow(PlaybackExclusionSnapshot())
    private val equalizerPreview = MutableStateFlow<EqualizerSettings?>(null)

    private class PlaybackExclusionSnapshot(val frozenUris: Set<String>? = null)

    val settings: Flow<AppSettings> = dataStore.data
        .catch { exception ->
            // An I/O read failure uses defaults; programming and cancellation errors still propagate.
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map(::decodeSettings)

    internal val playbackEqualizerGains: Flow<List<Float>> = combine(
        settings.map { it.equalizer }.distinctUntilChanged(),
        equalizerPreview,
    ) { saved, preview -> (preview ?: saved).playbackGains }.distinctUntilChanged()

    internal fun currentPlaybackEqualizerGains(saved: EqualizerSettings): List<Float> =
        (equalizerPreview.value ?: saved).playbackGains

    internal fun previewEqualizer(settings: EqualizerSettings?) {
        equalizerPreview.value = settings
    }

    internal val playbackHiddenTrackUris: Flow<Set<String>> = combine(
        settings.playbackExclusionUpdates(),
        playbackExclusionSnapshot,
    ) { _, _ -> loadPlaybackHiddenTrackUris() }.distinctUntilChanged()

    internal suspend fun loadPlaybackHiddenTrackUris(): Set<String> {
        // A DataStore read may span a restore. Retry if the committed view changed.
        while (true) {
            val snapshot = playbackExclusionSnapshot.value
            val uris = snapshot.frozenUris ?: loadSettings().hiddenTrackUris
            if (snapshot === playbackExclusionSnapshot.value) return uris
        }
    }

    internal suspend fun <T> withFrozenPlaybackExclusions(
        restore: suspend () -> T,
    ): T = playbackExclusionRestoreMutex.withLock {
        val previous = playbackExclusionSnapshot.value.frozenUris
        playbackExclusionSnapshot.value = PlaybackExclusionSnapshot(previous ?: loadSettings().hiddenTrackUris)
        var rollbackFailed = false
        try {
            restore()
        } catch (failure: BackupRollbackException) {
            rollbackFailed = true
            throw failure
        } finally {
            // An unresolved journal must not publish uncommitted exclusions in this process.
            if (!rollbackFailed) playbackExclusionSnapshot.value = PlaybackExclusionSnapshot(previous)
        }
    }

    private fun decodeSettings(preferences: Preferences): AppSettings {
        val bottomBarItemCount = (preferences[Keys.BottomBarItemCount] ?: VISIBLE_BOTTOM_BAR_TABS)
            .coerceIn(MIN_BOTTOM_BAR_TABS, MAX_BOTTOM_BAR_TABS)
        val bottomBarOrder = parseBottomBarOrder(preferences[Keys.BottomBarOrder], bottomBarItemCount)
        val visibleBottomBarTabs = bottomBarOrder.take(bottomBarItemCount)
        val navigationStyle = storedBottomBarStyle(preferences)
        return AppSettings(
            themeMode = preferences[Keys.ThemeMode]
                ?.let { storedValue ->
                    enumValueOrDefault(storedValue, ThemeMode.SYSTEM)
                }
                ?: ThemeMode.SYSTEM,
            pureBlackBackground = preferences[Keys.PureBlackBackground] ?: false,
            interfaceScalePercent = normalizeInterfaceScalePercent(
                preferences[Keys.InterfaceScalePercent] ?: DEFAULT_INTERFACE_SCALE_PERCENT,
            ),
            dynamicColorEnabled = preferences[Keys.DynamicColorEnabled] ?: false,
            dynamicColorPaletteStyle = preferences[Keys.DynamicColorPaletteStyle]
                ?.let { enumValueOrDefault(it, ThemePaletteStyle.Cmf) } ?: ThemePaletteStyle.Cmf,
            dynamicColorSpec = preferences[Keys.DynamicColorSpec]
                ?.let { enumValueOrDefault(it, ThemeColorSpec.Spec2021) } ?: ThemeColorSpec.Spec2021,
            customBackgroundId = preferences[Keys.CustomBackgroundId]?.takeIf(::isCustomBackgroundId),
            customBackgroundEnabled = preferences[Keys.CustomBackgroundEnabled] ?: true,
            customBackgroundBlurPercent = resolveCustomBackgroundBlurPercent(
                preferences[Keys.CustomBackgroundBlurPercent],
                preferences[Keys.LegacyCustomBackgroundBlurEnabled],
            ),
            customBackgroundDimPercent = preferences[Keys.CustomBackgroundDimPercent]
                ?.let(::normalizeCustomBackgroundDimPercent) ?: 0,
            customBackgroundCardBlurPercent = preferences[Keys.CustomBackgroundCardBlurPercent]
                ?.let(::normalizeCustomBackgroundCardBlurPercent) ?: DEFAULT_CUSTOM_BACKGROUND_CARD_BLUR_PERCENT,
            customBackgroundCardOpacityPercent = preferences[Keys.CustomBackgroundCardOpacityPercent]
                ?.let(::normalizeCustomBackgroundCardOpacityPercent) ?: DEFAULT_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT,
            dynamicColorSource = preferences[Keys.DynamicColorSource]
                ?.let { storedValue ->
                    enumValueOrDefault(storedValue, DynamicColorSource.PLAYBACK_ARTWORK)
                }
                ?: DynamicColorSource.PLAYBACK_ARTWORK,
            playbackBackgroundStyle = preferences[Keys.PlaybackBackgroundStyle]
                ?.let { storedValue ->
                    enumValueOrDefault(
                        storedValue,
                        PlaybackBackgroundStyle.DYNAMIC_FLOW,
                    )
                }
                ?: PlaybackBackgroundStyle.DYNAMIC_FLOW,
            dynamicFlowStyle = preferences[Keys.DynamicFlowStyle]
                ?.let { enumValueOrDefault(it, PlaybackColorStyle.ADAPTIVE) }
                ?: PlaybackColorStyle.ADAPTIVE,
            allowRectangularImmersiveArtwork = preferences[Keys.AllowRectangularImmersiveArtwork] ?: true,
            immersiveBackgroundStyle = preferences[Keys.ImmersiveBackgroundStyle]
                ?.let { enumValueOrDefault(it, PlaybackColorStyle.ADAPTIVE) }
                ?: PlaybackColorStyle.ADAPTIVE,
            showSongListArtwork = preferences[Keys.ShowSongListArtwork] ?: true,
            allowRectangularSongListArtwork = preferences[Keys.AllowRectangularSongListArtwork] ?: true,
            coverShape = preferences[Keys.CoverShape]
                ?.let { enumValueOrDefault(it, CoverShape.DEFAULT) }
                ?: if (preferences[Keys.CircularArtwork] == true) {
                    CoverShape.CIRCLE
                } else {
                    CoverShape.DEFAULT
                },
            artworkFlipAnimation = preferences[Keys.ArtworkFlipAnimation] ?: true,
            showSongListFileName = preferences[Keys.ShowSongListFileName] ?: false,
            showSongListDuration = preferences[Keys.ShowSongListDuration] ?: true,
            showListeningDuration = preferences[Keys.ShowListeningDuration] ?: false,
            playbackSpeed = preferences[Keys.PlaybackSpeed]
                ?.let(::normalizePlaybackSpeed) ?: 1f,
            highPrecisionOutput = preferences[Keys.HighPrecisionOutput] ?: true,
            sleepTimerSeconds = preferences[Keys.SleepTimerSeconds]
                ?.coerceIn(0, 86_399) ?: 600,
            autoExtendSleepTimer = preferences[Keys.AutoExtendSleepTimer] ?: false,
            playbackPauseFade = preferences[Keys.PlaybackPauseFade] ?: true,
            trackTransition = TrackTransitionSettings(
                mode = preferences[Keys.TrackTransitionMode]
                    ?.let { enumValueOrDefault(it, TrackTransitionMode.DEFAULT) } ?: TrackTransitionMode.DEFAULT,
                crossfadeSeconds = (preferences[Keys.CrossfadeSeconds] ?: 4).coerceIn(3, 10),
                smartTransitionOnRepeatOne = preferences[Keys.SmartTransitionOnRepeatOne] ?: true,
            ),
            audioFocusEnabled = preferences[Keys.AudioFocusEnabled] ?: true,
            transientAudioFocusBehavior = preferences[Keys.TransientAudioFocusBehavior]
                ?.let { enumValueOrDefault(it, TransientAudioFocusBehavior.DUCK) }
                ?: TransientAudioFocusBehavior.DUCK,
            equalizer = EqualizerSettings(
                enabled = preferences[Keys.EqualizerEnabled] ?: true,
                preset = preferences[Keys.EqualizerPreset]
                    ?.let { enumValueOrDefault(it, EqualizerPreset.CUSTOM) } ?: EqualizerPreset.CUSTOM,
                customGains = Keys.EqualizerBands.map { key ->
                    preferences[key]?.takeIf(Float::isFinite)?.coerceIn(-6f, 6f) ?: 0f
                },
            ),
            replayGainEnabled = preferences[Keys.ReplayGainEnabled] ?: DEFAULT_REPLAY_GAIN_ENABLED,
            autoPlayOnStart = preferences[Keys.AutoPlayOnStart] ?: false,
            previousTrackRestarts = preferences[Keys.PreviousTrackRestarts] ?: false,
            startPlaybackFromBeginning = preferences[Keys.StartPlaybackFromBeginning] ?: false,
            terminateOnTaskRemoved = preferences[Keys.TerminateOnTaskRemoved] ?: false,
            showNotificationPlaybackModeButton =
                preferences[Keys.ShowNotificationPlaybackModeButton] ?: true,
            showNotificationCloseButton = preferences[Keys.ShowNotificationCloseButton] ?: true,
            lyricFontScale = preferences[Keys.LyricFontScale]
                ?.coerceIn(MIN_LYRIC_FONT_SCALE, MAX_LYRIC_FONT_SCALE)
                ?: preferences[Keys.LegacyLyricFontScale]
                    ?.let(::migrateLegacyLyricFontScale)
                ?: DEFAULT_LYRIC_FONT_SCALE,
            lyricFontWeight = preferences[Keys.LyricFontWeight]
                ?.let(::normalizeLyricFontWeight)
                ?: DEFAULT_LYRIC_FONT_WEIGHT,
            lyricAnimationMode = resolveLyricAnimationMode(
                preferences[Keys.LyricAnimationMode],
                preferences[Keys.LegacyForceWordByWordLyrics],
            ),
            lyricBlurEnabled = preferences[Keys.LyricBlurEnabled] ?: false,
            lyricAdvanceEnabled = preferences[Keys.LyricAdvanceEnabled] ?: false,
            centerLyrics = preferences[Keys.CenterLyrics] ?: false,
            leftAlignPlayerTitle = preferences[Keys.LeftAlignPlayerTitle] ?: false,
            hideControlsOnLyrics = preferences[Keys.HideControlsOnLyrics] ?: false,
            showLyricsTranslation = preferences[Keys.ShowLyricsTranslation] ?: true,
            autoLyricsReading = preferences[Keys.AutoLyricsReading] ?: true,
            japaneseReadingStyle = preferences[Keys.JapaneseReadingStyle]
                ?.let { enumValueOrDefault(it, JapaneseReadingStyle.ROMAJI) } ?: JapaneseReadingStyle.ROMAJI,
            showLyricsRomanization = preferences[Keys.ShowLyricsRomanization] ?: true,
            lyricsTranslationLanguage = preferences[Keys.LyricsTranslationLanguage]
                ?.let { enumValueOrDefault(it, LyricsTranslationLanguage.AUTO) }
                ?: LyricsTranslationLanguage.AUTO,
            showMiniPlayerLyrics = preferences[Keys.ShowMiniPlayerLyrics] ?: true,
            progressInfo = preferences[Keys.ProgressInfo]?.let { enumValueOrDefault(it, ProgressInfo.DEVICE) }
                ?: if (preferences[Keys.BluetoothName] == false) ProgressInfo.OFF else ProgressInfo.DEVICE,
            barProgress = preferences[Keys.BarProgress] ?: false,
            spectrumStyle = when {
                preferences[Keys.Spectrum] != true -> SpectrumStyle.OFF
                preferences[Keys.WaveSpectrum] == true -> SpectrumStyle.WAVE
                else -> SpectrumStyle.BARS
            },
            showArtworkLyrics = preferences[Keys.ShowArtworkLyrics] ?: false,
            artworkLyricTextSizeSp = (preferences[Keys.ArtworkLyricTextSizeSp] ?: DEFAULT_ARTWORK_LYRIC_TEXT_SIZE_SP)
                .coerceIn(ArtworkLyricTextSizeRange),
            showNotificationLyrics = preferences[Keys.ShowNotificationLyrics] ?: false,
            lsposedLyricsEnabled = preferences[Keys.LsposedLyricsEnabled] ?: false,
            showDesktopLyrics = preferences[Keys.ShowDesktopLyrics] ?: false,
            showDesktopLyricsTranslation = preferences[Keys.ShowDesktopLyricsTranslation] ?: true,
            autoDesktopLyricsReading = preferences[Keys.AutoDesktopLyricsReading] ?: true,
            desktopLyricsDisplay = preferences[Keys.DesktopLyricsDisplayMode]
                ?.let { enumValueOrDefault(it, DesktopLyricsDisplay.ALWAYS) } ?: DesktopLyricsDisplay.ALWAYS,
            hideDesktopLyricsWhenPaused = preferences[Keys.HideDesktopLyricsWhenPaused] ?: false,
            hideDesktopLyricsWithoutLyrics = preferences[Keys.HideDesktopLyricsWithoutLyrics] ?: false,
            keepPlayerScreenOn = preferences[Keys.KeepPlayerScreenOn] ?: false,
            desktopLyricsLocked = preferences[Keys.DesktopLyricsLocked] ?: false,
            desktopLyricsTextArgb = preferences[Keys.DesktopLyricsTextArgb] ?: -1,
            desktopLyricsTextSizeSp = (preferences[Keys.DesktopLyricsTextSizeSp] ?: 18).coerceIn(12, 24),
            desktopLyricsTopOffsetDp = preferences[Keys.DesktopLyricsTopOffsetDp],
            showMusicTagEditor = preferences[Keys.ShowMusicTagEditor] ?: true,
            showLyricoEditor = preferences[Keys.ShowLyricoEditor] ?: true,
            showLunaBeatEditor = preferences[Keys.ShowLunaBeatEditor] ?: true,
            showSaltAudioEditor = preferences[Keys.ShowSaltAudioEditor] ?: true,
            showSaltAudioAnalyzer = preferences[Keys.ShowSaltAudioAnalyzer] ?: true,
            lyricsSourcePriority = preferences[Keys.LyricsSourcePriority]
                ?.let { storedValue ->
                    enumValueOrDefault(storedValue, LyricsSourcePriority.EMBEDDED)
                }
                ?: LyricsSourcePriority.EMBEDDED,
            lyricsFormatPriority = preferences[Keys.LyricsFormatPriority]
                ?.let { storedValue ->
                    enumValueOrDefault(storedValue, LyricsFormatPriority.LRC)
                }
                ?: LyricsFormatPriority.LRC,
            bottomBarOrder = bottomBarOrder,
            bottomBarItemCount = bottomBarItemCount,
            settingsEntryPage = preferences[Keys.SettingsEntryPage]
                ?.let { stored -> BottomBarTab.entries.firstOrNull { it.name == stored } }
                ?.let { resolveSettingsEntryPage(it, visibleBottomBarTabs) },
            selectedBottomBarStyle = navigationStyle,
            blurEnabled = preferences[Keys.BlurEnabled] ?: true,
            navigationStyleOptions = BottomBarStyle.entries
                .filter { it == it.navigationOptionsStyle }
                .associateWith { style -> navigationStyleOptions(preferences, style, navigationStyle) },
            immersiveMode = preferences[Keys.ImmersiveMode] ?: false,
            hideStatusBar = preferences[Keys.HideStatusBar] ?: false,
            navigationRailExpanded = preferences[Keys.NavigationRailExpanded] ?: true,
            predictiveBackEnabled = preferences[Keys.PredictiveBackEnabled] ?: true,
            navigationTransitionStyle = preferences[Keys.NavigationTransitionStyle]
                ?.let { storedValue ->
                    enumValueOrDefault(storedValue, NavigationTransitionStyle.MIUIX)
                }
                ?: NavigationTransitionStyle.MIUIX,
            hapticFeedbackEnabled = preferences[Keys.TabSwitchHapticsEnabled] ?: false,
            songListPullToRefresh = preferences[Keys.SongListPullToRefresh] ?: true,
            refreshLibraryOnStart = preferences[Keys.RefreshLibraryOnStart] ?: false,
            skipShortAudio = preferences[Keys.SkipShortAudio] ?: false,
            customFolderUris = preferences[Keys.CustomFolderUris]
                ?.toList()
                ?.sorted()
                ?: emptyList(),
            blockedFolderPaths = preferences[Keys.BlockedFolderPaths]
                ?.toList()
                ?.mapNotNull { it.trim().takeIf(String::isNotEmpty) }
                ?.distinctBy { it.lowercase() }
                ?.sorted()
                ?: emptyList(),
            hiddenTrackUris = preferences[Keys.HiddenTrackUris].orEmpty(),
            musicSortFieldOrdinal = preferences[Keys.MusicSortField]
                ?.coerceIn(MusicSortField.entries.indices)
                ?: MusicSortField.TITLE.ordinal,
            musicSortDescending = preferences[Keys.MusicSortDescending] ?: false,
            librarySplitView = preferences[Keys.LibrarySplitView] ?: false,
            albumSortFieldOrdinal = preferences[Keys.AlbumSortField]
                ?.coerceIn(AlbumSortField.entries.indices)
                ?: AlbumSortField.ALBUM.ordinal,
            albumSortDescending = preferences[Keys.AlbumSortDescending] ?: false,
            albumGridStyleOrdinal = resolveAlbumGridStyleOrdinal(
                storedStyleOrdinal = preferences[Keys.AlbumGridStyle],
                legacyColumns = preferences[Keys.AlbumGridColumns],
            ),
            artistSortFieldOrdinal = preferences[Keys.ArtistSortField]
                ?.coerceIn(ArtistSortField.entries.indices)
                ?: ArtistSortField.NAME.ordinal,
            artistSortDescending = preferences[Keys.ArtistSortDescending] ?: false,
            folderSortFieldOrdinal = preferences[Keys.FolderSortField]
                ?.coerceIn(FolderSortField.entries.indices)
                ?: FolderSortField.NAME.ordinal,
            folderSortDescending = preferences[Keys.FolderSortDescending] ?: false,
            folderTrackSortConfigs = decodeFolderTrackSortConfigs(
                preferences[Keys.FolderTrackSortConfigs].orEmpty(),
            ),
            playlistSortConfigs = decodePlaylistSortConfigs(
                preferences[Keys.PlaylistSortConfigs].orEmpty(),
            ),
            defaultHomePage = resolveDefaultHomePage(preferences[Keys.DefaultHomePage], bottomBarOrder, bottomBarItemCount),
        )
    }

    suspend fun loadSettings(): AppSettings = settings.first()

    internal suspend fun writeBackup(directory: File, portableUri: ((String) -> String)? = null) = backgroundImageMutex.withLock {
        withContext(Dispatchers.IO) {
            val preferences = dataStore.data.first().toMutablePreferences()
            if (portableUri != null && preferences.contains(Keys.HiddenTrackUris)) {
                preferences[Keys.HiddenTrackUris] = preferences[Keys.HiddenTrackUris].orEmpty().mapTo(HashSet(), portableUri)
            }
            val background = preferences[Keys.CustomBackgroundId]?.let(customBackgroundRepository::imageFile)
            if (background?.isFile == true) {
                background.copyTo(directory.resolve(BackupArchive.BACKGROUND))
            } else {
                preferences.remove(Keys.CustomBackgroundId)
            }
            directory.resolve(BackupArchive.SETTINGS).outputStream().use {
                PreferencesFileSerializer.writeTo(preferences, it)
            }
        }
    }

    internal suspend fun readBackup(directory: File): Preferences {
        val preferences = directory.resolve(BackupArchive.SETTINGS).inputStream().use { PreferencesFileSerializer.readFrom(it) }
        if (preferences.asMap().values.any { it is Float && !it.isFinite() }) throw InvalidBackupException()
        val settings = decodeSettings(preferences)
        val background = directory.resolve(BackupArchive.BACKGROUND)
        if (background.isFile != (settings.customBackgroundId != null)) throw InvalidBackupException()
        if (background.isFile) validateBackupImage(background, CUSTOM_BACKGROUND_MAX_EDGE_PX)
        return preferences
    }

    internal fun unavailableFolders(preferences: Preferences): Set<String> {
        val folders = preferences[Keys.CustomFolderUris].orEmpty()
        return folders - availableBackupFoldersOnIo(folders)
    }

    internal suspend fun availableBackupFolders(folders: Set<String>): Set<String> = withContext(Dispatchers.IO) {
        availableBackupFoldersOnIo(folders)
    }

    internal fun prepareBackupSettings(
        preferences: Preferences,
        current: AppSettings,
        replacements: Map<String, String>,
        resolveSong: (String) -> String,
        restorePlaylists: Boolean,
        playlistSorts: Set<String>?,
    ): Preferences = preferences.toMutablePreferences().apply {
        val folders = preferences[Keys.CustomFolderUris].orEmpty()
        val requestedFolders = folders.mapTo(HashSet()) { replacements[it] ?: it }
        val granted = availableBackupFoldersOnIo(requestedFolders)
        if (folders.isNotEmpty()) {
            val restored = folders.mapNotNullTo(linkedSetOf()) { folder ->
                (replacements[folder] ?: folder).takeIf(granted::contains)
            }
            // A missing grant must not turn a restricted scan into a whole-device scan.
            this[Keys.CustomFolderUris] = restored.ifEmpty { current.customFolderUris.toSet() }
        }
        this[Keys.HiddenTrackUris] = preferences[Keys.HiddenTrackUris].orEmpty().mapTo(HashSet(), resolveSong)
        if (!restorePlaylists) this[Keys.PlaylistSortConfigs] = encodePlaylistSortConfigs(current.playlistSortConfigs)
        else if (playlistSorts != null) this[Keys.PlaylistSortConfigs] = playlistSorts
    }

    private fun availableBackupFoldersOnIo(folders: Set<String>): Set<String> {
        if (folders.isEmpty()) return emptySet()
        val grants = contentResolver.persistedUriPermissions.filter { it.isReadPermission }
        return grants.asSequence().map { it.uri }.filter { uri ->
            uri.toString() in folders && runCatching {
                val document = DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri))
                contentResolver.query(document, arrayOf(DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)
                    ?.use { it.moveToFirst() && it.getString(0) == DocumentsContract.Document.MIME_TYPE_DIR } == true
            }.getOrDefault(false)
        }.mapTo(HashSet()) { it.toString() }
    }

    internal suspend fun writePlaylistSortBackup(directory: File, playlistIds: Set<String>) {
        val configs = loadSettings().playlistSortConfigs.filterKeys(playlistIds::contains)
        directory.resolve(BackupArchive.PLAYLIST_SORT).writeText(encodePlaylistSortConfigs(configs).joinToString("\n"))
    }

    internal suspend fun readPlaylistSortBackup(directory: File, playlistIds: Set<String>): Set<String>? {
        val file = directory.resolve(BackupArchive.PLAYLIST_SORT)
        val legacySettings = directory.resolve(BackupArchive.SETTINGS)
        val stored = when {
            file.isFile -> file.readLines().filter(String::isNotBlank).toSet()
            legacySettings.isFile -> legacySettings.inputStream().use {
                PreferencesFileSerializer.readFrom(it)[Keys.PlaylistSortConfigs].orEmpty()
            }
            else -> return null
        }
        val configs = decodePlaylistSortConfigs(stored)
        return encodePlaylistSortConfigs(configs.filterKeys(playlistIds::contains))
    }

    internal suspend fun replacePlaylistSorts(config: Set<String>) {
        dataStore.edit { it[Keys.PlaylistSortConfigs] = config }
    }

    internal suspend fun replaceFromBackup(directory: File, preferences: Preferences): AppSettings =
        backgroundImageMutex.withLock {
            withContext(Dispatchers.IO) {
                val restored = preferences.toMutablePreferences()
                val image = directory.resolve(BackupArchive.BACKGROUND)
                val id = if (image.isFile) UUID.randomUUID().toString() else null
                val destination = id?.let(customBackgroundRepository::imageFile)
                val previous = try {
                    if (destination != null) {
                        image.copyTo(destination)
                        restored[Keys.CustomBackgroundId] = id
                    } else {
                        restored.remove(Keys.CustomBackgroundId)
                    }
                    var previousId: String? = null
                    dataStore.updateData { current ->
                        previousId = current[Keys.CustomBackgroundId]
                        restored
                    }
                    previousId
                } catch (failure: Exception) {
                    destination?.delete()
                    throw failure
                }
                previous?.let { customBackgroundRepository.imageFile(it)?.delete() }
                decodeSettings(restored)
            }
        }

    suspend fun setCustomBackground(uri: Uri): Boolean = backgroundImageMutex.withLock {
        val id = customBackgroundRepository.importImage(uri) ?: return@withLock false
        withContext(NonCancellable) {
            var previousId: String? = null
            try {
                dataStore.edit { preferences ->
                    previousId = preferences[Keys.CustomBackgroundId]
                    preferences[Keys.CustomBackgroundId] = id
                    preferences[Keys.CustomBackgroundEnabled] = true
                }
            } catch (error: CancellationException) {
                customBackgroundRepository.deleteImage(id)
                throw error
            } catch (_: IOException) {
                customBackgroundRepository.deleteImage(id)
                return@withContext false
            }
            previousId?.let { customBackgroundRepository.deleteImage(it) }
            true
        }
    }

    suspend fun deleteCustomBackground(): Boolean = backgroundImageMutex.withLock {
        withContext(NonCancellable) {
            var previousId: String? = null
            try {
                dataStore.edit { preferences ->
                    previousId = preferences.remove(Keys.CustomBackgroundId)
                    preferences.remove(Keys.CustomBackgroundEnabled)
                    preferences.remove(Keys.LegacyCustomBackgroundBlurEnabled)
                    preferences.remove(Keys.CustomBackgroundBlurPercent)
                    preferences.remove(Keys.CustomBackgroundDimPercent)
                    preferences.remove(Keys.CustomBackgroundCardBlurPercent)
                    preferences.remove(Keys.CustomBackgroundCardOpacityPercent)
                }
            } catch (_: IOException) {
                return@withContext false
            }
            previousId?.let { customBackgroundRepository.deleteImage(it) }
            true
        }
    }

    suspend fun setCustomBackgroundEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.CustomBackgroundEnabled] = enabled }
    }

    suspend fun setCustomBackgroundBlurPercent(percent: Int) {
        dataStore.edit {
            it[Keys.CustomBackgroundBlurPercent] = normalizeCustomBackgroundBlurPercent(percent)
            it.remove(Keys.LegacyCustomBackgroundBlurEnabled)
        }
    }

    suspend fun setCustomBackgroundDimPercent(percent: Int) {
        dataStore.edit { it[Keys.CustomBackgroundDimPercent] = normalizeCustomBackgroundDimPercent(percent) }
    }

    suspend fun setCustomBackgroundCardBlurPercent(percent: Int) {
        dataStore.edit { it[Keys.CustomBackgroundCardBlurPercent] = normalizeCustomBackgroundCardBlurPercent(percent) }
    }

    suspend fun setCustomBackgroundCardOpacityPercent(percent: Int) {
        dataStore.edit { it[Keys.CustomBackgroundCardOpacityPercent] = normalizeCustomBackgroundCardOpacityPercent(percent) }
    }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        dataStore.edit { preferences ->
            preferences[Keys.ThemeMode] = themeMode.name
        }
    }

    suspend fun setPureBlackBackground(enabled: Boolean) {
        dataStore.edit { it[Keys.PureBlackBackground] = enabled }
    }

    suspend fun setInterfaceScalePercent(percent: Int) {
        dataStore.edit { it[Keys.InterfaceScalePercent] = normalizeInterfaceScalePercent(percent) }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.DynamicColorEnabled] = enabled
        }
    }

    suspend fun setDynamicColorSource(source: DynamicColorSource) {
        dataStore.edit { preferences ->
            preferences[Keys.DynamicColorSource] = source.name
        }
    }

    suspend fun setDynamicColorPaletteStyle(style: ThemePaletteStyle) {
        dataStore.edit { it[Keys.DynamicColorPaletteStyle] = style.name }
    }

    suspend fun setDynamicColorSpec(spec: ThemeColorSpec) {
        dataStore.edit { it[Keys.DynamicColorSpec] = spec.name }
    }

    suspend fun setPlaybackBackgroundStyle(style: PlaybackBackgroundStyle) {
        dataStore.edit { preferences ->
            preferences[Keys.PlaybackBackgroundStyle] = style.name
        }
    }

    suspend fun setDynamicFlowStyle(style: PlaybackColorStyle) {
        dataStore.edit { preferences ->
            preferences[Keys.DynamicFlowStyle] = style.name
        }
    }

    suspend fun setAllowRectangularImmersiveArtwork(allowed: Boolean) {
        dataStore.edit { it[Keys.AllowRectangularImmersiveArtwork] = allowed }
    }

    suspend fun setImmersiveBackgroundStyle(style: PlaybackColorStyle) {
        dataStore.edit { it[Keys.ImmersiveBackgroundStyle] = style.name }
    }

    suspend fun setShowSongListArtwork(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowSongListArtwork] = enabled }
    }

    suspend fun setAllowRectangularSongListArtwork(allowed: Boolean) {
        dataStore.edit { it[Keys.AllowRectangularSongListArtwork] = allowed }
    }

    suspend fun setCircularArtwork(enabled: Boolean) {
        setCoverShape(if (enabled) CoverShape.CIRCLE else CoverShape.DEFAULT)
    }

    suspend fun setCoverShape(shape: CoverShape) {
        dataStore.edit { preferences ->
            preferences[Keys.CoverShape] = shape.name
        }
    }

    suspend fun setArtworkFlipAnimation(enabled: Boolean) {
        dataStore.edit { it[Keys.ArtworkFlipAnimation] = enabled }
    }

    suspend fun setShowSongListFileName(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowSongListFileName] = enabled }
    }

    suspend fun setShowSongListDuration(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowSongListDuration] = enabled }
    }

    suspend fun setShowListeningDuration(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowListeningDuration] = enabled }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        dataStore.edit { it[Keys.PlaybackSpeed] = normalizePlaybackSpeed(speed) }
    }

    suspend fun setHighPrecisionOutput(enabled: Boolean) {
        dataStore.edit { it[Keys.HighPrecisionOutput] = enabled }
    }

    suspend fun setSleepTimerSeconds(seconds: Int) {
        dataStore.edit { it[Keys.SleepTimerSeconds] = seconds.coerceIn(0, 86_399) }
    }

    suspend fun setAutoExtendSleepTimer(enabled: Boolean) {
        dataStore.edit { it[Keys.AutoExtendSleepTimer] = enabled }
    }

    suspend fun setPlaybackPauseFade(enabled: Boolean) {
        dataStore.edit { it[Keys.PlaybackPauseFade] = enabled }
    }

    suspend fun setTrackTransitionMode(mode: TrackTransitionMode) {
        dataStore.edit { it[Keys.TrackTransitionMode] = mode.name }
    }

    suspend fun setCrossfadeSeconds(seconds: Int) {
        dataStore.edit { it[Keys.CrossfadeSeconds] = seconds.coerceIn(3, 10) }
    }

    suspend fun setSmartTransitionOnRepeatOne(enabled: Boolean) {
        dataStore.edit { it[Keys.SmartTransitionOnRepeatOne] = enabled }
    }

    suspend fun setAutoPlayOnStart(enabled: Boolean) {
        dataStore.edit { it[Keys.AutoPlayOnStart] = enabled }
    }

    suspend fun setPreviousTrackRestarts(enabled: Boolean) {
        dataStore.edit { it[Keys.PreviousTrackRestarts] = enabled }
    }

    suspend fun setStartPlaybackFromBeginning(enabled: Boolean) {
        dataStore.edit { it[Keys.StartPlaybackFromBeginning] = enabled }
    }

    suspend fun setAudioFocusEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AudioFocusEnabled] = enabled }
    }

    suspend fun setTransientAudioFocusBehavior(behavior: TransientAudioFocusBehavior) {
        dataStore.edit { it[Keys.TransientAudioFocusBehavior] = behavior.name }
    }

    internal suspend fun saveEqualizer(settings: EqualizerSettings) {
        dataStore.edit { preferences ->
            preferences[Keys.EqualizerEnabled] = settings.enabled
            preferences[Keys.EqualizerPreset] = settings.preset.name
            Keys.EqualizerBands.forEachIndexed { band, key ->
                val gain = settings.customGains[band]
                if (gain == 0f) preferences.remove(key) else preferences[key] = gain
            }
        }
    }

    suspend fun setReplayGainEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.ReplayGainEnabled] = enabled }
    }

    suspend fun setTerminateOnTaskRemoved(enabled: Boolean) {
        dataStore.edit { it[Keys.TerminateOnTaskRemoved] = enabled }
    }

    suspend fun setShowNotificationPlaybackModeButton(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowNotificationPlaybackModeButton] = enabled }
    }

    suspend fun setShowNotificationCloseButton(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowNotificationCloseButton] = enabled }
    }

    suspend fun setLyricFontScale(scale: Float) {
        dataStore.edit { preferences ->
            preferences[Keys.LyricFontScale] = scale.coerceIn(
                MIN_LYRIC_FONT_SCALE,
                MAX_LYRIC_FONT_SCALE,
            )
        }
    }

    suspend fun setLyricFontWeight(weight: Int) {
        dataStore.edit { preferences ->
            preferences[Keys.LyricFontWeight] = normalizeLyricFontWeight(weight)
        }
    }

    suspend fun setLyricAnimationMode(mode: LyricAnimationMode) {
        dataStore.edit { preferences ->
            preferences[Keys.LyricAnimationMode] = mode.name
            preferences.remove(Keys.LegacyForceWordByWordLyrics)
        }
    }

    suspend fun setLyricBlurEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.LyricBlurEnabled] = enabled
        }
    }

    suspend fun setLyricAdvanceEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[Keys.LyricAdvanceEnabled] = enabled }
    }

    suspend fun setCenterLyrics(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.CenterLyrics] = enabled
        }
    }

    suspend fun setLeftAlignPlayerTitle(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.LeftAlignPlayerTitle] = enabled
        }
    }

    suspend fun setHideControlsOnLyrics(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.HideControlsOnLyrics] = enabled
        }
    }

    suspend fun setShowMiniPlayerLyrics(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowMiniPlayerLyrics] = enabled }
    }

    suspend fun setProgressInfo(info: ProgressInfo) {
        dataStore.edit {
            it[Keys.ProgressInfo] = info.name
            it.remove(Keys.BluetoothName)
        }
    }
    suspend fun setBarProgress(enabled: Boolean) {
        dataStore.edit { it[Keys.BarProgress] = enabled }
    }
    suspend fun setSpectrumStyle(style: SpectrumStyle) {
        dataStore.edit {
            it[Keys.Spectrum] = style != SpectrumStyle.OFF
            it[Keys.WaveSpectrum] = style == SpectrumStyle.WAVE
        }
    }

    suspend fun setShowArtworkLyrics(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowArtworkLyrics] = enabled }
    }

    suspend fun setArtworkLyricTextSize(sizeSp: Int) {
        dataStore.edit { it[Keys.ArtworkLyricTextSizeSp] = sizeSp.coerceIn(ArtworkLyricTextSizeRange) }
    }

    suspend fun setShowNotificationLyrics(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowNotificationLyrics] = enabled }
    }

    suspend fun setLsposedLyricsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.LsposedLyricsEnabled] = enabled }
    }

    suspend fun setShowDesktopLyrics(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowDesktopLyrics] = enabled }
    }

    suspend fun setShowDesktopLyricsTranslation(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowDesktopLyricsTranslation] = enabled }
    }

    suspend fun setAutoDesktopLyricsReading(enabled: Boolean) {
        dataStore.edit { it[Keys.AutoDesktopLyricsReading] = enabled }
    }

    suspend fun setDesktopLyricsDisplay(display: DesktopLyricsDisplay) {
        dataStore.edit { it[Keys.DesktopLyricsDisplayMode] = display.name }
    }

    suspend fun setHideDesktopLyricsWhenPaused(enabled: Boolean) {
        dataStore.edit { it[Keys.HideDesktopLyricsWhenPaused] = enabled }
    }

    suspend fun setHideDesktopLyricsWithoutLyrics(enabled: Boolean) {
        dataStore.edit { it[Keys.HideDesktopLyricsWithoutLyrics] = enabled }
    }

    suspend fun setKeepPlayerScreenOn(enabled: Boolean) {
        dataStore.edit { it[Keys.KeepPlayerScreenOn] = enabled }
    }

    suspend fun setDesktopLyricsLocked(locked: Boolean) {
        dataStore.edit { it[Keys.DesktopLyricsLocked] = locked }
    }

    suspend fun setDesktopLyricsTextColor(argb: Int) {
        dataStore.edit { it[Keys.DesktopLyricsTextArgb] = argb }
    }

    suspend fun setDesktopLyricsTextSize(sizeSp: Int) {
        dataStore.edit { it[Keys.DesktopLyricsTextSizeSp] = sizeSp.coerceIn(12, 24) }
    }

    suspend fun setDesktopLyricsTopOffset(topDp: Int) {
        dataStore.edit { it[Keys.DesktopLyricsTopOffsetDp] = topDp.coerceAtLeast(0) }
    }

    suspend fun setShowLyricsTranslation(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.ShowLyricsTranslation] = enabled
        }
    }

    suspend fun setLyricsTranslationLanguage(language: LyricsTranslationLanguage) {
        dataStore.edit { it[Keys.LyricsTranslationLanguage] = language.name }
    }

    suspend fun setAutoLyricsReading(enabled: Boolean) {
        dataStore.edit { it[Keys.AutoLyricsReading] = enabled }
    }

    suspend fun setJapaneseReadingStyle(style: JapaneseReadingStyle) {
        dataStore.edit { it[Keys.JapaneseReadingStyle] = style.name }
    }

    suspend fun setShowLyricsRomanization(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowLyricsRomanization] = enabled }
    }

    suspend fun setLyricsSourcePriority(priority: LyricsSourcePriority) {
        dataStore.edit { preferences ->
            preferences[Keys.LyricsSourcePriority] = priority.name
        }
    }

    suspend fun setShowMusicTagEditor(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowMusicTagEditor] = enabled }
    }

    suspend fun setShowLyricoEditor(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowLyricoEditor] = enabled }
    }

    suspend fun setShowLunaBeatEditor(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowLunaBeatEditor] = enabled }
    }

    suspend fun setShowSaltAudioEditor(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowSaltAudioEditor] = enabled }
    }

    suspend fun setShowSaltAudioAnalyzer(enabled: Boolean) {
        dataStore.edit { it[Keys.ShowSaltAudioAnalyzer] = enabled }
    }

    suspend fun setLyricsFormatPriority(priority: LyricsFormatPriority) {
        dataStore.edit { preferences ->
            preferences[Keys.LyricsFormatPriority] = priority.name
        }
    }

    suspend fun setBottomBarOrder(order: List<BottomBarTab>) {
        val count = settings.first().bottomBarItemCount
        val normalized = normalizeBottomBarOrder(order, count)
        dataStore.edit { preferences ->
            preferences[Keys.BottomBarOrder] = normalized.joinToString(",") { tab -> tab.name }
            preferences[Keys.DefaultHomePage] = resolveDefaultHomePage(
                preferences[Keys.DefaultHomePage], normalized, count,
            ).name
        }
    }

    suspend fun setBottomBarItemCount(count: Int) {
        val normalizedCount = count.coerceIn(MIN_BOTTOM_BAR_TABS, MAX_BOTTOM_BAR_TABS)
        dataStore.edit { preferences ->
            val order = normalizeBottomBarOrder(parseBottomBarOrder(preferences[Keys.BottomBarOrder]), normalizedCount)
            preferences[Keys.BottomBarItemCount] = normalizedCount
            preferences[Keys.BottomBarOrder] = order.joinToString(",") { it.name }
            preferences[Keys.DefaultHomePage] = resolveDefaultHomePage(
                preferences[Keys.DefaultHomePage], order, normalizedCount,
            ).name
        }
    }

    suspend fun setSettingsEntryPage(page: BottomBarTab?) {
        dataStore.edit { preferences ->
            if (page == null) {
                preferences.remove(Keys.SettingsEntryPage)
            } else {
                val count = (preferences[Keys.BottomBarItemCount] ?: VISIBLE_BOTTOM_BAR_TABS)
                    .coerceIn(MIN_BOTTOM_BAR_TABS, MAX_BOTTOM_BAR_TABS)
                val visible = parseBottomBarOrder(preferences[Keys.BottomBarOrder], count).take(count)
                resolveSettingsEntryPage(page, visible)?.let { resolved ->
                    preferences[Keys.SettingsEntryPage] = resolved.name
                }
            }
        }
    }

    suspend fun setBottomBarStyle(bottomBarStyle: BottomBarStyle) {
        if (availableBottomBarStyle(bottomBarStyle, Build.VERSION.SDK_INT >= 33) != bottomBarStyle) return
        dataStore.edit { preferences ->
            preferences.migrateLegacyNavigationOptions()
            preferences[Keys.NavigationBarStyle] = bottomBarStyle.name
            preferences[Keys.FloatingBottomBar] = bottomBarStyle != BottomBarStyle.NORMAL
            preferences[Keys.LiquidGlass] = bottomBarStyle == BottomBarStyle.LIQUID_GLASS
        }
    }

    suspend fun setBlurEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.BlurEnabled] = enabled
        }
    }

    suspend fun setSmallPlayerBar(style: BottomBarStyle, enabled: Boolean) {
        if (!style.supportsSmallPlayerBar) return
        dataStore.edit { preferences ->
            preferences[Keys.smallPlayerBar(style)] = enabled
        }
    }

    suspend fun setImmersiveMode(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.ImmersiveMode] = enabled
        }
    }

    suspend fun setHideBottomBarOnSecondary(style: BottomBarStyle, enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.hideBottomBarOnSecondary(style)] = enabled
        }
    }

    private fun storedBottomBarStyle(preferences: Preferences): BottomBarStyle =
        resolveStoredNavigationStyle(
            stored = preferences[Keys.NavigationBarStyle],
            legacyStyle = preferences[Keys.BottomBarStyle],
            floating = preferences[Keys.FloatingBottomBar],
        ).let { availableBottomBarStyle(it, Build.VERSION.SDK_INT >= 33) }

    private fun navigationStyleOptions(
        preferences: Preferences,
        style: BottomBarStyle,
        storedStyle: BottomBarStyle,
    ): NavigationStyleOptions {
        val defaults = style.defaultNavigationOptions
        val legacySmallPlayer = preferences[Keys.SmallPlayerBar].takeIf { style == storedStyle }
        val legacyHideBottomBar = preferences[Keys.HideBottomBarOnSecondary].takeIf { style == storedStyle }
        return NavigationStyleOptions(
            smallPlayerBar = style.supportsSmallPlayerBar &&
                (preferences[Keys.smallPlayerBar(style)] ?: legacySmallPlayer ?: defaults.smallPlayerBar),
            hideBottomBarOnSecondary = preferences[Keys.hideBottomBarOnSecondary(style)]
                ?: legacyHideBottomBar ?: defaults.hideBottomBarOnSecondary,
        )
    }

    private fun MutablePreferences.migrateLegacyNavigationOptions() {
        val previousStyle = storedBottomBarStyle(this)
        val compactKey = Keys.smallPlayerBar(previousStyle)
        val hideKey = Keys.hideBottomBarOnSecondary(previousStyle)
        val compact = this[Keys.SmallPlayerBar]
        val hide = this[Keys.HideBottomBarOnSecondary]
        if (compact != null && previousStyle.supportsSmallPlayerBar && this[compactKey] == null) {
            this[compactKey] = compact
        }
        if (hide != null && this[hideKey] == null) {
            this[hideKey] = hide
        }
        remove(Keys.SmallPlayerBar)
        remove(Keys.HideBottomBarOnSecondary)
    }

    suspend fun setHideStatusBar(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.HideStatusBar] = enabled
        }
    }

    suspend fun setNavigationRailExpanded(expanded: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.NavigationRailExpanded] = expanded
        }
    }

    suspend fun setPredictiveBackEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.PredictiveBackEnabled] = enabled
        }
    }

    suspend fun setNavigationTransitionStyle(style: NavigationTransitionStyle) {
        dataStore.edit { preferences ->
            preferences[Keys.NavigationTransitionStyle] = style.name
        }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.TabSwitchHapticsEnabled] = enabled
        }
    }

    suspend fun setSongListPullToRefresh(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.SongListPullToRefresh] = enabled
        }
    }

    suspend fun setRefreshLibraryOnStart(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.RefreshLibraryOnStart] = enabled
        }
    }

    suspend fun setSkipShortAudio(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.SkipShortAudio] = enabled
        }
    }

    suspend fun addCustomFolderUri(uri: String) {
        dataStore.edit { preferences ->
            preferences[Keys.CustomFolderUris] =
                preferences[Keys.CustomFolderUris].orEmpty() + uri
        }
    }

    suspend fun removeCustomFolderUri(uri: String) {
        dataStore.edit { preferences ->
            preferences[Keys.CustomFolderUris] =
                preferences[Keys.CustomFolderUris].orEmpty() - uri
        }
    }

    suspend fun setBlockedFolderPaths(paths: List<String>) {
        dataStore.edit { preferences ->
            preferences[Keys.BlockedFolderPaths] = paths.toSet()
        }
    }

    suspend fun setHiddenTrackUris(contentUris: Set<String>) {
        dataStore.edit { preferences ->
            preferences[Keys.HiddenTrackUris] = contentUris
        }
    }

    suspend fun setDefaultHomePage(defaultHomePage: BottomBarTab) {
        dataStore.edit { preferences ->
            val count = (preferences[Keys.BottomBarItemCount] ?: VISIBLE_BOTTOM_BAR_TABS)
                .coerceIn(MIN_BOTTOM_BAR_TABS, MAX_BOTTOM_BAR_TABS)
            val choices = parseBottomBarOrder(preferences[Keys.BottomBarOrder], count).defaultHomePageChoices(count)
            if (defaultHomePage in choices) preferences[Keys.DefaultHomePage] = defaultHomePage.name
        }
    }

    suspend fun setMusicSortConfig(config: MusicSortConfig) {
        dataStore.edit { preferences ->
            preferences[Keys.MusicSortField] = config.field.ordinal
            preferences[Keys.MusicSortDescending] = config.descending
        }
    }

    suspend fun setLibrarySplitView(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[Keys.LibrarySplitView] = enabled
        }
    }

    suspend fun setAlbumSortConfig(config: AlbumSortConfig) {
        dataStore.edit { preferences ->
            preferences[Keys.AlbumSortField] = config.field.ordinal
            preferences[Keys.AlbumSortDescending] = config.descending
            preferences[Keys.AlbumGridStyle] = config.gridStyle.ordinal
            preferences[Keys.AlbumGridColumns] = config.gridStyle.columns
        }
    }

    suspend fun setArtistSortConfig(config: ArtistSortConfig) {
        dataStore.edit { preferences ->
            preferences[Keys.ArtistSortField] = config.field.ordinal
            preferences[Keys.ArtistSortDescending] = config.descending
        }
    }

    suspend fun setFolderSortConfig(config: FolderSortConfig) {
        dataStore.edit { preferences ->
            preferences[Keys.FolderSortField] = config.field.ordinal
            preferences[Keys.FolderSortDescending] = config.descending
        }
    }

    suspend fun setFolderTrackSortConfig(folderKey: String, config: MusicSortConfig) {
        dataStore.edit { preferences ->
            val configs = decodeFolderTrackSortConfigs(
                preferences[Keys.FolderTrackSortConfigs].orEmpty(),
            ).toMutableMap()
            if (config == MusicSortConfig()) configs.remove(folderKey)
            else configs[folderKey] = config
            preferences[Keys.FolderTrackSortConfigs] = encodeFolderTrackSortConfigs(configs)
        }
    }

    suspend fun setPlaylistSortConfig(playlistId: String, config: PlaylistSortConfig) {
        dataStore.edit { preferences ->
            val configs = decodePlaylistSortConfigs(
                preferences[Keys.PlaylistSortConfigs].orEmpty(),
            ).toMutableMap()
            if (config == PlaylistSortConfig()) configs.remove(playlistId)
            else configs[playlistId] = config
            preferences[Keys.PlaylistSortConfigs] = encodePlaylistSortConfigs(configs)
        }
    }

    private object Keys {
        val ThemeMode = stringPreferencesKey("theme_mode")
        val PureBlackBackground = booleanPreferencesKey("pure_black_background")
        val InterfaceScalePercent = intPreferencesKey("interface_scale_percent")
        val DynamicColorEnabled = booleanPreferencesKey("dynamic_color_enabled")
        val DynamicColorPaletteStyle = stringPreferencesKey("dynamic_color_palette_style")
        val DynamicColorSpec = stringPreferencesKey("dynamic_color_spec")
        val CustomBackgroundId = stringPreferencesKey("custom_background_id")
        val CustomBackgroundEnabled = booleanPreferencesKey("custom_background_enabled")
        val LegacyCustomBackgroundBlurEnabled = booleanPreferencesKey("custom_background_blur_enabled")
        val CustomBackgroundBlurPercent = intPreferencesKey("custom_background_blur_percent")
        val CustomBackgroundDimPercent = intPreferencesKey("custom_background_dim_percent")
        val CustomBackgroundCardBlurPercent = intPreferencesKey("custom_background_card_blur_percent")
        val CustomBackgroundCardOpacityPercent = intPreferencesKey("custom_background_card_opacity_percent")
        val DynamicColorSource = stringPreferencesKey("dynamic_color_source")
        val PlaybackBackgroundStyle = stringPreferencesKey("playback_background_style")
        val DynamicFlowStyle = stringPreferencesKey("dynamic_flow_style")
        val AllowRectangularImmersiveArtwork = booleanPreferencesKey("allow_rectangular_immersive_artwork")
        val ImmersiveBackgroundStyle = stringPreferencesKey("immersive_background_style")
        val ShowSongListArtwork = booleanPreferencesKey("show_song_list_artwork")
        val AllowRectangularSongListArtwork = booleanPreferencesKey("allow_rectangular_song_list_artwork")
        val CircularArtwork = booleanPreferencesKey("circular_artwork")
        val CoverShape = stringPreferencesKey("cover_shape")
        val ArtworkFlipAnimation = booleanPreferencesKey("artwork_flip_animation")
        val ShowSongListFileName = booleanPreferencesKey("show_song_list_file_name")
        val ShowSongListDuration = booleanPreferencesKey("show_song_list_duration")
        val ShowListeningDuration = booleanPreferencesKey("show_listening_duration")
        val PlaybackSpeed = floatPreferencesKey("playback_speed")
        val HighPrecisionOutput = booleanPreferencesKey("high_precision_output")
        val SleepTimerSeconds = intPreferencesKey("sleep_timer_seconds")
        val AutoExtendSleepTimer = booleanPreferencesKey("auto_extend_sleep_timer")
        val PlaybackPauseFade = booleanPreferencesKey("playback_pause_fade")
        val TrackTransitionMode = stringPreferencesKey("track_transition_mode")
        val CrossfadeSeconds = intPreferencesKey("crossfade_seconds")
        val SmartTransitionOnRepeatOne = booleanPreferencesKey("smart_transition_on_repeat_one")
        val AudioFocusEnabled = booleanPreferencesKey("audio_focus_enabled")
        val TransientAudioFocusBehavior = stringPreferencesKey("transient_audio_focus_behavior")
        val EqualizerEnabled = booleanPreferencesKey("equalizer_enabled")
        val EqualizerPreset = stringPreferencesKey("equalizer_preset")
        val EqualizerBands = List(EQUALIZER_BAND_COUNT) { floatPreferencesKey("equalizer_band_$it") }
        val ReplayGainEnabled = booleanPreferencesKey("replay_gain_enabled")
        val AutoPlayOnStart = booleanPreferencesKey("auto_play_on_start")
        val PreviousTrackRestarts = booleanPreferencesKey("previous_track_restarts")
        val StartPlaybackFromBeginning = booleanPreferencesKey("start_playback_from_beginning")
        val TerminateOnTaskRemoved = booleanPreferencesKey("terminate_on_task_removed")
        val ShowNotificationPlaybackModeButton =
            booleanPreferencesKey("show_notification_playback_mode_button")
        val ShowNotificationCloseButton =
            booleanPreferencesKey("show_notification_close_button")
        val LyricFontScale = floatPreferencesKey("lyric_font_scale_v2")
        val LegacyLyricFontScale = floatPreferencesKey("lyric_font_scale")
        val LyricFontWeight = intPreferencesKey("lyric_font_weight")
        val LyricAnimationMode = stringPreferencesKey("lyric_animation_mode")
        val LegacyForceWordByWordLyrics = booleanPreferencesKey("force_word_by_word_lyrics")
        val LyricBlurEnabled = booleanPreferencesKey("lyric_blur_enabled")
        val LyricAdvanceEnabled = booleanPreferencesKey("lyric_advance_enabled")
        val CenterLyrics = booleanPreferencesKey("center_lyrics")
        val LeftAlignPlayerTitle = booleanPreferencesKey("left_align_player_title")
        val HideControlsOnLyrics = booleanPreferencesKey("hide_controls_on_lyrics")
        val ShowLyricsTranslation = booleanPreferencesKey("show_lyrics_translation")
        val AutoLyricsReading = booleanPreferencesKey("auto_lyrics_reading")
        val JapaneseReadingStyle = stringPreferencesKey("japanese_reading_style")
        val ShowLyricsRomanization = booleanPreferencesKey("show_lyrics_romanization")
        val LyricsTranslationLanguage = stringPreferencesKey("lyrics_translation_language")
        val ShowMiniPlayerLyrics = booleanPreferencesKey("show_mini_player_lyrics")
        val ProgressInfo = stringPreferencesKey("progress_info")
        val BluetoothName = booleanPreferencesKey("bluetoothName")
        val BarProgress = booleanPreferencesKey("barProgress")
        val WaveSpectrum = booleanPreferencesKey("waveSpectrum")
        val Spectrum = booleanPreferencesKey("spectrum")
        val ShowArtworkLyrics = booleanPreferencesKey("show_artwork_lyrics")
        val ArtworkLyricTextSizeSp = intPreferencesKey("artwork_lyric_text_size_sp")
        val ShowNotificationLyrics = booleanPreferencesKey("show_notification_lyrics")
        val LsposedLyricsEnabled = booleanPreferencesKey("lsposed_lyrics_enabled")
        val ShowDesktopLyrics = booleanPreferencesKey("show_desktop_lyrics")
        val ShowDesktopLyricsTranslation = booleanPreferencesKey("show_desktop_lyrics_translation")
        val AutoDesktopLyricsReading = booleanPreferencesKey("auto_desktop_lyrics_reading")
        val DesktopLyricsDisplayMode = stringPreferencesKey("desktop_lyrics_display")
        val HideDesktopLyricsWhenPaused = booleanPreferencesKey("hide_desktop_lyrics_when_paused")
        val HideDesktopLyricsWithoutLyrics = booleanPreferencesKey("hide_desktop_lyrics_without_lyrics")
        val KeepPlayerScreenOn = booleanPreferencesKey("keep_player_screen_on")
        val DesktopLyricsLocked = booleanPreferencesKey("desktop_lyrics_locked")
        val DesktopLyricsTextArgb = intPreferencesKey("desktop_lyrics_text_argb")
        val DesktopLyricsTextSizeSp = intPreferencesKey("desktop_lyrics_text_size_sp")
        val DesktopLyricsTopOffsetDp = intPreferencesKey("desktop_lyrics_top_offset_dp")
        val ShowMusicTagEditor = booleanPreferencesKey("show_music_tag_editor")
        val ShowLyricoEditor = booleanPreferencesKey("show_lyrico_editor")
        val ShowLunaBeatEditor = booleanPreferencesKey("show_luna_beat_editor")
        val ShowSaltAudioEditor = booleanPreferencesKey("show_salt_audio_editor")
        val ShowSaltAudioAnalyzer = booleanPreferencesKey("show_salt_audio_analyzer")
        val LyricsSourcePriority = stringPreferencesKey("lyrics_source_priority")
        // Keep the existing key so saved external-format preferences apply to both sources.
        val LyricsFormatPriority = stringPreferencesKey("lyrics_sidecar_format_priority")
        val NavigationBarStyle = stringPreferencesKey("navigation_bar_style")
        val BottomBarStyle = stringPreferencesKey("bottom_bar_style")
        val BottomBarOrder = stringPreferencesKey("bottom_bar_order")
        val BlurEnabled = booleanPreferencesKey("blur_enabled")
        val FloatingBottomBar = booleanPreferencesKey("floating_bottom_bar")
        val NavigationRailExpanded = booleanPreferencesKey("navigation_rail_expanded")
        val SmallPlayerBar = booleanPreferencesKey("small_player_bar")
        val ImmersiveMode = booleanPreferencesKey("immersive_mode")
        val HideBottomBarOnSecondary = booleanPreferencesKey("hide_bottom_bar_on_secondary")
        fun smallPlayerBar(style: BottomBarStyle) =
            booleanPreferencesKey("small_player_bar_${style.navigationOptionsStyle.name.lowercase()}")

        fun hideBottomBarOnSecondary(style: BottomBarStyle) =
            booleanPreferencesKey("hide_bottom_bar_on_secondary_${style.navigationOptionsStyle.name.lowercase()}")

        val HideStatusBar = booleanPreferencesKey("hide_status_bar")
        val LiquidGlass = booleanPreferencesKey("liquid_glass")
        val PredictiveBackEnabled = booleanPreferencesKey("predictive_back_enabled")
        val NavigationTransitionStyle = stringPreferencesKey("navigation_transition_style")
        val TabSwitchHapticsEnabled = booleanPreferencesKey("bottom_bar_switch_haptics_enabled")
        val SongListPullToRefresh = booleanPreferencesKey("song_list_pull_to_refresh")
        val RefreshLibraryOnStart = booleanPreferencesKey("refresh_library_on_start")
        val SkipShortAudio = booleanPreferencesKey("skip_short_audio")
        val CustomFolderUris = stringSetPreferencesKey("custom_folder_uris")
        val BlockedFolderPaths = stringSetPreferencesKey("blocked_folder_paths")
        val HiddenTrackUris = stringSetPreferencesKey("hidden_track_uris")
        val DefaultHomePage = stringPreferencesKey("default_home_page")
        val SettingsEntryPage = stringPreferencesKey("settings_entry_page")
        val BottomBarItemCount = intPreferencesKey("bottom_bar_item_count")
        val MusicSortField = intPreferencesKey("music_sort_field")
        val MusicSortDescending = booleanPreferencesKey("music_sort_descending")
        val LibrarySplitView = booleanPreferencesKey("library_split_view")
        val AlbumSortField = intPreferencesKey("album_sort_field")
        val AlbumSortDescending = booleanPreferencesKey("album_sort_descending")
        val AlbumGridStyle = intPreferencesKey("album_grid_style")
        val AlbumGridColumns = intPreferencesKey("album_grid_columns")
        val ArtistSortField = intPreferencesKey("artist_sort_field")
        val ArtistSortDescending = booleanPreferencesKey("artist_sort_descending")
        val FolderSortField = intPreferencesKey("folder_sort_field")
        val FolderSortDescending = booleanPreferencesKey("folder_sort_descending")
        val FolderTrackSortConfigs = stringSetPreferencesKey("folder_track_sort_configs")
        val PlaylistSortConfigs = stringSetPreferencesKey("playlist_sort_configs")
    }
}

internal fun encodeFolderTrackSortConfigs(configs: Map<String, MusicSortConfig>): Set<String> =
    configs.mapTo(mutableSetOf()) { (key, config) ->
        "${config.field.name}|${config.descending}|$key"
    }

internal fun decodeFolderTrackSortConfigs(stored: Set<String>): Map<String, MusicSortConfig> =
    stored.mapNotNull { value ->
        val parts = value.split('|', limit = 3)
        if (parts.size != 3) return@mapNotNull null
        val field = MusicSortField.entries.firstOrNull { it.name == parts[0] }
            ?: return@mapNotNull null
        val descending = parts[1].toBooleanStrictOrNull() ?: return@mapNotNull null
        parts[2] to MusicSortConfig(field, descending)
    }.toMap()

internal fun encodePlaylistSortConfigs(configs: Map<String, PlaylistSortConfig>): Set<String> =
    configs.mapTo(mutableSetOf()) { (id, config) ->
        "${config.field.name}|${config.descending}|$id"
    }

internal fun decodePlaylistSortConfigs(stored: Set<String>): Map<String, PlaylistSortConfig> =
    stored.mapNotNull { value ->
        val parts = value.split('|', limit = 3)
        if (parts.size != 3 || parts[2].isBlank()) return@mapNotNull null
        val field = PlaylistSortField.entries.firstOrNull { it.name == parts[0] }
            ?: return@mapNotNull null
        val descending = parts[1].toBooleanStrictOrNull() ?: return@mapNotNull null
        parts[2] to PlaylistSortConfig(field, descending)
    }.toMap()

private inline fun <reified T : Enum<T>> enumValueOrDefault(value: String, default: T): T =
    enumValues<T>().firstOrNull { enumValue -> enumValue.name == value } ?: default

internal fun resolveAlbumGridStyleOrdinal(
    storedStyleOrdinal: Int?,
    legacyColumns: Int?,
): Int = when {
    storedStyleOrdinal == AlbumGridStyle.TWO_SMALL.ordinal -> AlbumGridStyle.TWO_SMALL.ordinal
    storedStyleOrdinal == LEGACY_ALBUM_GRID_THREE_ORDINAL -> AlbumGridStyle.THREE.ordinal
    legacyColumns == AlbumGridStyle.THREE.columns -> AlbumGridStyle.THREE.ordinal
    legacyColumns == AlbumGridStyle.TWO_SMALL.columns -> AlbumGridStyle.TWO_SMALL.ordinal
    else -> AlbumGridStyle.THREE.ordinal
}

internal fun migrateLegacyLyricFontScale(storedScale: Float): Float =
    (storedScale / LEGACY_LYRIC_FONT_BASE_SCALE).coerceIn(
        MIN_LYRIC_FONT_SCALE,
        MAX_LYRIC_FONT_SCALE,
    )

internal fun normalizeLyricFontWeight(weight: Int): Int =
    ((weight.coerceIn(MIN_LYRIC_FONT_WEIGHT, MAX_LYRIC_FONT_WEIGHT) +
        LYRICS_FONT_WEIGHT_STEP / 2) / LYRICS_FONT_WEIGHT_STEP) * LYRICS_FONT_WEIGHT_STEP

private const val LIBRARY_TAB_COUNT = 3
private const val LEGACY_ALBUM_GRID_THREE_ORDINAL = 2
private const val LEGACY_LYRIC_FONT_BASE_SCALE = 0.8f
private const val MIN_LYRIC_FONT_SCALE = 0.6666667f
private const val MAX_LYRIC_FONT_SCALE = 2f
private const val DEFAULT_LYRIC_FONT_SCALE = 1f
private const val MIN_LYRIC_FONT_WEIGHT = 100
private const val MAX_LYRIC_FONT_WEIGHT = 900
private const val DEFAULT_LYRIC_FONT_WEIGHT = 400
private const val LYRICS_FONT_WEIGHT_STEP = 100
