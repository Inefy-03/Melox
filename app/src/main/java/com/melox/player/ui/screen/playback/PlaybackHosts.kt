package com.melox.player.ui.screen.playback

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melox.player.data.library.ArtistGroup
import com.melox.player.model.LyricAnimationMode
import com.melox.player.model.JapaneseReadingStyle
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.MusicTrack
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.model.CoverShape
import com.melox.player.model.PlaybackQueueItem
import com.melox.player.model.PlaybackUiState
import com.melox.player.ui.barProgress
import com.melox.player.model.BottomBarStyle
import com.melox.player.model.withoutPosition
import com.melox.player.ui.MiniPlayerChrome
import com.melox.player.ui.component.animation.InteractiveHighlight
import com.melox.player.ui.component.library.currentPlaceholderArtworkPalette
import com.melox.player.ui.component.playback.ArtworkTransitionState
import com.melox.player.ui.component.playback.DynamicFlowBackgroundState
import com.melox.player.ui.component.playback.MiniPlayer
import com.melox.player.ui.component.playback.PLAYER_FULL_ARTWORK_REQUEST_SIZE
import com.melox.player.ui.component.playback.PlaybackArtworkResource
import com.melox.player.ui.component.playback.prefetchPlaybackArtworkResource
import com.melox.player.ui.component.playback.prefetchPlaybackBackground
import com.melox.player.ui.viewmodel.MeloxViewModel

@Composable
internal fun FullPlayerHost(
    viewModel: MeloxViewModel,
    compactPlayback: State<PlaybackUiState>,
    artworkState: ArtworkTransitionState<Bitmap>,
    onArtworkDisplaySizeChanged: (Int) -> Unit,
    coverShape: CoverShape,
    allowRectangularImmersiveArtwork: Boolean,
    tracks: List<MusicTrack>,
    artistGroups: List<ArtistGroup>,
    playbackBackgroundStyle: PlaybackBackgroundStyle,
    artworkResource: PlaybackArtworkResource?,
    dynamicFlowBackgroundState: DynamicFlowBackgroundState,
    playbackBackgroundDark: Boolean,
    adaptiveFlow: Boolean,
    immersiveBackdrops: ImmersiveArtworkBackdrops?,
    dynamicColorEnabled: Boolean,
    playbackContentColor: Color,
    immersiveLightAccent: Color?,
    lyricFontScale: Float,
    lyricFontWeight: Int,
    lyricAnimationMode: LyricAnimationMode,
    lyricBlurEnabled: Boolean,
    lyricAdvanceEnabled: Boolean = false,
    centerLyrics: Boolean,
    leftAlignPlayerTitle: Boolean,
    hideControlsOnLyrics: Boolean,
    immersiveMode: Boolean,
    showLyricsTranslation: Boolean,
    showLyricsRomanization: Boolean,
    autoLyricsReading: Boolean,
    japaneseReadingStyle: JapaneseReadingStyle,
    lyricsTranslationLanguage: LyricsTranslationLanguage,
    showArtworkLyrics: Boolean,
    artworkLyricTextSizeSp: Int,
    showMusicTagEditor: Boolean,
    showLyricoEditor: Boolean,
    showLunaBeatEditor: Boolean,
    showSaltAudioEditor: Boolean,
    showSaltAudioAnalyzer: Boolean,
    onDismiss: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenQueue: () -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onGoToAlbum: (MusicTrack) -> Unit,
    onGoToArtist: (ArtistGroup) -> Unit,
    backgroundLayer: GraphicsLayer,
    contentLayer: GraphicsLayer,
    frameRecordingGeneration: Int,
    interactionEnabled: Boolean,
    playerActive: Boolean,
    blockUnderlyingInput: Boolean,
    lyricsPagingEnabled: Boolean,
    drawInPlace: Boolean,
    recordInPlace: Boolean,
    sharedArtworkVisible: Boolean,
    initialArtworkPageSelected: Boolean,
    onPlayerDragStart: () -> Unit,
    onPlayerDrag: (Float) -> Unit,
    onPlayerDragEnd: (Float) -> Unit,
    onPlayerDragCancel: () -> Unit,
    onBackgroundLayerRecorded: (generation: Int, size: IntSize) -> Unit,
    onContentLayerRecorded: (generation: Int, size: IntSize) -> Unit,
    onPlayerBoundsChanged: (Rect) -> Unit,
    onArtworkBoundsChanged: (Rect) -> Unit,
    onLyricsArtworkBoundsChanged: (Rect) -> Unit,
    onArtworkPageSelectedChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Keep the layout resident, but only observe transport samples while a player frame is needed.
    val playbackState = if (playerActive || recordInPlace || drawInPlace) {
        viewModel.playbackState.collectAsStateWithLifecycle()
    } else {
        compactPlayback
    }
    val playback by remember(playbackState) {
        derivedStateOf(structuralEqualityPolicy()) { playbackState.value.withoutPosition() }
    }
    val lyrics by viewModel.lyricsState.collectAsStateWithLifecycle()
    val sleepTimerState by viewModel.sleepTimerState.collectAsStateWithLifecycle()
    val sleepTimerSelectionSeconds by viewModel.sleepTimerSelectionSeconds.collectAsStateWithLifecycle()
    val autoExtendSleepTimer by viewModel.autoExtendSleepTimer.collectAsStateWithLifecycle()
    val playbackPauseFade by viewModel.playbackPauseFade.collectAsStateWithLifecycle()
    val currentTrack = remember(tracks, playback.currentItem?.trackId) {
        val trackId = playback.currentItem?.trackId
        tracks.firstOrNull { it.id == trackId }
    }
    FullPlayerScreen(
        playback = playback,
        playbackState = playbackState,
        artworkState = artworkState,
        onArtworkDisplaySizeChanged = onArtworkDisplaySizeChanged,
        coverShape = coverShape,
        allowRectangularImmersiveArtwork = allowRectangularImmersiveArtwork,
        currentTrack = currentTrack,
        lyrics = lyrics,
        playbackBackgroundStyle = playbackBackgroundStyle,
        artworkResource = artworkResource,
        dynamicFlowBackgroundState = dynamicFlowBackgroundState,
        playbackBackgroundDark = playbackBackgroundDark,
        adaptiveFlow = adaptiveFlow,
        immersiveBackdrops = immersiveBackdrops,
        dynamicColorEnabled = dynamicColorEnabled,
        playbackContentColor = playbackContentColor,
        immersiveLightAccent = immersiveLightAccent,
        lyricFontScale = lyricFontScale,
        lyricFontWeight = lyricFontWeight,
        lyricAnimationMode = lyricAnimationMode,
        lyricBlurEnabled = lyricBlurEnabled,
        lyricAdvanceEnabled = lyricAdvanceEnabled,
        centerLyrics = centerLyrics,
        leftAlignPlayerTitle = leftAlignPlayerTitle,
        hideControlsOnLyrics = hideControlsOnLyrics,
        immersiveMode = immersiveMode,
        onImmersiveModeChange = viewModel::setImmersiveMode,
        showLyricsTranslation = showLyricsTranslation,
        showLyricsRomanization = showLyricsRomanization,
        autoLyricsReading = autoLyricsReading,
        japaneseReadingStyle = japaneseReadingStyle,
        lyricsTranslationLanguage = lyricsTranslationLanguage,
        showArtworkLyrics = showArtworkLyrics,
        artworkLyricTextSizeSp = artworkLyricTextSizeSp,
        onLyricFontScaleChange = viewModel::setLyricFontScale,
        onLyricFontWeightChange = viewModel::setLyricFontWeight,
        onLyricAnimationModeChange = viewModel::setLyricAnimationMode,
        onLyricBlurEnabledChange = viewModel::setLyricBlurEnabled,
        onLyricAdvanceEnabledChange = viewModel::setLyricAdvanceEnabled,
        onCenterLyricsChange = viewModel::setCenterLyrics,
        onLeftAlignPlayerTitleChange = viewModel::setLeftAlignPlayerTitle,
        onHideControlsOnLyricsChange = viewModel::setHideControlsOnLyrics,
        onShowLyricsTranslationChange = viewModel::setShowLyricsTranslation,
        onShowLyricsRomanizationChange = viewModel::setShowLyricsRomanization,
        onAutoLyricsReadingChange = viewModel::setAutoLyricsReading,
        onJapaneseReadingStyleChange = viewModel::setJapaneseReadingStyle,
        onLyricsTranslationLanguageChange = viewModel::setLyricsTranslationLanguage,
        onDismiss = onDismiss,
        onOpenEqualizer = onOpenEqualizer,
        onTogglePlayPause = viewModel::togglePlayPause,
        onPrevious = viewModel::previous,
        onNext = viewModel::next,
        onSeek = viewModel::seekTo,
        onCyclePlaybackMode = viewModel::cyclePlaybackMode,
        onPlaybackSpeedChange = viewModel::setPlaybackSpeed,
        sleepTimerState = sleepTimerState,
        sleepTimerSeconds = sleepTimerSelectionSeconds,
        onSleepTimerSecondsChange = viewModel::setSleepTimerSelectionSeconds,
        autoExtendSleepTimer = autoExtendSleepTimer,
        onAutoExtendSleepTimerChange = viewModel::setAutoExtendSleepTimer,
        playbackPauseFade = playbackPauseFade,
        onPlaybackPauseFadeChange = viewModel::setPlaybackPauseFade,
        trackTransitionPreferences = {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            TrackTransitionPreferences(
                uiState.settings.trackTransition,
                viewModel::setTrackTransitionMode,
                viewModel::setCrossfadeSeconds,
                viewModel::setSmartTransitionOnRepeatOne,
            )
        },
        onStartSleepTimer = viewModel::startSleepTimer,
        onCancelSleepTimer = viewModel::cancelSleepTimer,
        onAcknowledgeSleepTimerInterruption = viewModel::acknowledgeSleepTimerInterruption,
        onOpenQueue = onOpenQueue,
        onAddToQueue = viewModel::insertIntoQueue,
        onAddToPlaylist = onAddToPlaylist,
        onGoToAlbum = onGoToAlbum,
        artistGroups = artistGroups,
        onGoToArtist = onGoToArtist,
        onExternalEditReturned = viewModel::refreshTrackAfterExternalEdit,
        showMusicTagEditor = showMusicTagEditor,
        showLyricoEditor = showLyricoEditor,
        showLunaBeatEditor = showLunaBeatEditor,
        showSaltAudioEditor = showSaltAudioEditor,
        showSaltAudioAnalyzer = showSaltAudioAnalyzer,
        backgroundLayer = backgroundLayer,
        contentLayer = contentLayer,
        frameRecordingGeneration = frameRecordingGeneration,
        interactionEnabled = interactionEnabled,
        playerActive = playerActive,
        blockUnderlyingInput = blockUnderlyingInput,
        lyricsPagingEnabled = lyricsPagingEnabled,
        drawInPlace = drawInPlace,
        recordInPlace = recordInPlace,
        sharedArtworkVisible = sharedArtworkVisible,
        initialArtworkPageSelected = initialArtworkPageSelected,
        onPlayerDragStart = onPlayerDragStart,
        onPlayerDrag = onPlayerDrag,
        onPlayerDragEnd = onPlayerDragEnd,
        onPlayerDragCancel = onPlayerDragCancel,
        onBackgroundLayerRecorded = onBackgroundLayerRecorded,
        onContentLayerRecorded = onContentLayerRecorded,
        onPlayerBoundsChanged = onPlayerBoundsChanged,
        onArtworkBoundsChanged = onArtworkBoundsChanged,
        onLyricsArtworkBoundsChanged = onLyricsArtworkBoundsChanged,
        onArtworkPageSelectedChanged = onArtworkPageSelectedChanged,
        modifier = modifier,
    )
}

@Composable
internal fun MiniPlayerHost(
    viewModel: MeloxViewModel,
    compactPlayback: State<PlaybackUiState>,
    artworkState: ArtworkTransitionState<Bitmap>,
    circularArtwork: Boolean,
    squareArtwork: Boolean,
    showMiniPlayerLyrics: Boolean,
    lyricAnimationMode: LyricAnimationMode,
    lyricAdvanceEnabled: Boolean = false,
    chrome: MiniPlayerChrome,
    onChromeChanged: (MiniPlayerChrome) -> Unit,
    interactiveHighlight: InteractiveHighlight,
    onOpen: (Float, Float) -> Unit,
    onOpenQueue: () -> Unit,
    onPlayerDragStart: (Float, Float) -> Unit,
    onPlayerDrag: (Float, Float) -> Unit,
    onPlayerDragEnd: (Float, Float) -> Unit,
    onPlayerDragCancel: () -> Unit,
    playerContentLayer: GraphicsLayer,
    frameRecordingGeneration: Int,
    recordForTransition: Boolean,
    drawInPlace: Boolean,
    inPlaceContentAlpha: (() -> Float)?,
    surfaceVisible: Boolean,
    sharedArtworkVisible: Boolean,
    playerSheetProgress: () -> Float,
    capturedPressScale: Float?,
    capturedSwipeTranslationX: Float?,
    onLayerRecorded: (generation: Int, size: IntSize) -> Unit,
    onPlayerBoundsChanged: (Rect) -> Unit,
    onPlayerContentBoundsChanged: (Rect) -> Unit,
    onPlayerControlsBoundsChanged: (Rect) -> Unit,
    onArtworkBoundsChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val playback by compactPlayback
    SideEffect {
        onChromeChanged(chrome)
    }
    MiniPlayer(
        modifier = modifier,
        progressModifier = if (drawInPlace) {
            barProgress(
                playback = viewModel.playbackState,
                cornerRadius = chrome.cornerRadius,
                circular = chrome.style == BottomBarStyle.GLASS ||
                    (chrome.liquidGlassActive && chrome.backdrop != null),
                alpha = inPlaceContentAlpha?.invoke() ?: 1f,
            )
        } else Modifier,
        playback = playback,
        artworkState = artworkState,
        circularArtwork = circularArtwork,
        squareArtwork = squareArtwork,
        chrome = chrome,
        interactiveHighlight = interactiveHighlight,
        onOpen = { scale, offsetX ->
            if (playback.currentItem != null) onOpen(scale, offsetX)
        },
        onTogglePlayPause = viewModel::togglePlayPause,
        onPrevious = viewModel::previous,
        willRestartOnPrevious = viewModel::willRestartOnPrevious,
        onNext = viewModel::next,
        onOpenQueue = onOpenQueue,
        onPlayerDragStart = onPlayerDragStart,
        onPlayerDrag = onPlayerDrag,
        onPlayerDragEnd = onPlayerDragEnd,
        onPlayerDragCancel = onPlayerDragCancel,
        playerContentLayer = playerContentLayer,
        frameRecordingGeneration = frameRecordingGeneration,
        recordForTransition = recordForTransition,
        drawInPlace = drawInPlace,
        inPlaceContentAlpha = inPlaceContentAlpha,
        surfaceVisible = surfaceVisible,
        sharedArtworkVisible = sharedArtworkVisible,
        playerSheetProgress = playerSheetProgress,
        capturedPressScale = capturedPressScale,
        capturedSwipeTranslationX = capturedSwipeTranslationX,
        onLayerRecorded = onLayerRecorded,
        onPlayerBoundsChanged = onPlayerBoundsChanged,
        onPlayerContentBoundsChanged = onPlayerContentBoundsChanged,
        onPlayerControlsBoundsChanged = onPlayerControlsBoundsChanged,
        onArtworkBoundsChanged = onArtworkBoundsChanged,
        subtitleContent = { mediaId, artist, style, color, textStartPadding ->
            MiniPlayerSubtitleHost(
                viewModel = viewModel,
                mediaId = mediaId,
                currentMediaId = playback.currentItem?.mediaId,
                artist = artist,
                style = style,
                color = color,
                textStartPadding = textStartPadding,
                enabled = showMiniPlayerLyrics,
                active = drawInPlace && surfaceVisible && !recordForTransition,
                animationMode = lyricAnimationMode,
                lyricAdvanceEnabled = lyricAdvanceEnabled,
            )
        },
    )
}

@Composable
private fun MiniPlayerSubtitleHost(
    viewModel: MeloxViewModel,
    mediaId: String?,
    currentMediaId: String?,
    artist: String,
    style: TextStyle,
    color: Color,
    textStartPadding: Dp,
    enabled: Boolean,
    active: Boolean,
    animationMode: LyricAnimationMode,
    lyricAdvanceEnabled: Boolean,
) {
    val document = if (enabled) {
        val lyrics by viewModel.lyricsState.collectAsStateWithLifecycle()
        compactLyricsDocument(
            lyrics, mediaId.takeIf { it == currentMediaId },
        )
    } else {
        null
    }
    key(mediaId, currentMediaId) {
        MiniPlayerLyrics(
            document = document,
            playback = viewModel.playbackState,
            artist = artist,
            style = style,
            color = color,
            active = active,
            animationMode = animationMode,
            lyricAdvanceEnabled = lyricAdvanceEnabled,
            modifier = Modifier.fillMaxWidth(),
            textStartPadding = textStartPadding,
        )
    }
}

internal fun playbackArtworkPrefetchItems(playback: PlaybackUiState): List<PlaybackQueueItem> {
    val queue = playback.queue
    val currentIndex = playback.currentIndex
    if (currentIndex !in queue.indices) return emptyList()
    return buildList(3) {
        add(queue[currentIndex])
        if (queue.size > 1) add(queue[(currentIndex + 1) % queue.size])
        if (queue.size > 2) add(queue[if (currentIndex == 0) queue.lastIndex else currentIndex - 1])
    }
}

@Composable
internal fun PlaybackArtworkPrefetchEffect(
    playback: State<PlaybackUiState>,
    includeBlurredArtwork: Boolean,
) {
    val items = remember(playback) {
        derivedStateOf(structuralEqualityPolicy()) { playbackArtworkPrefetchItems(playback.value) }
    }.value
    val applicationContext = LocalContext.current.applicationContext
    val artworkPrefetchSizePx = with(LocalDensity.current) {
        PLAYER_FULL_ARTWORK_REQUEST_SIZE.roundToPx()
    }
    val placeholderPalette = currentPlaceholderArtworkPalette()
    LaunchedEffect(
        items,
        artworkPrefetchSizePx,
        placeholderPalette,
        includeBlurredArtwork,
    ) {
        items.forEachIndexed { index, item ->
            if (index == 0 && includeBlurredArtwork) {
                prefetchPlaybackBackground(
                    context = applicationContext,
                    contentUri = item.contentUri,
                    dateModifiedEpochSeconds = item.dateModifiedEpochSeconds,
                    fileSizeBytes = item.fileSizeBytes,
                    placeholderPalette = placeholderPalette,
                )
            }
            prefetchPlaybackArtworkResource(
                context = applicationContext,
                contentUri = item.contentUri,
                dateModifiedEpochSeconds = item.dateModifiedEpochSeconds,
                fileSizeBytes = item.fileSizeBytes,
                targetSizePx = artworkPrefetchSizePx,
                placeholderPalette = placeholderPalette,
                includeBlurredArtwork = includeBlurredArtwork,
                foreground = index == 0,
            )
        }
    }
}

@Composable
internal fun QueueSheetHost(
    viewModel: MeloxViewModel,
    playback: State<PlaybackUiState>,
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val queue by remember(playback) {
        derivedStateOf(structuralEqualityPolicy()) { playback.value.queue }
    }
    val currentIndex by remember(playback) {
        derivedStateOf(structuralEqualityPolicy()) { playback.value.currentIndex }
    }
    QueueSheet(
        show = show,
        queue = queue,
        currentIndex = currentIndex,
        onDismiss = onDismiss,
        onJumpTo = viewModel::jumpToQueueItem,
        onMove = viewModel::moveQueueItem,
        onRemove = viewModel::removeQueueItem,
        onClear = viewModel::clearQueue,
    )
}
