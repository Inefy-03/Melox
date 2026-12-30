package com.melox.player.ui.screen.playback

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.graphics.Bitmap
import android.widget.Toast
import com.melox.player.ui.component.showToast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import com.melox.player.model.JapaneseReadingStyle
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.LyricAnimationMode
import com.melox.player.R
import com.melox.player.data.library.ArtistGroup
import com.melox.player.data.library.displayArtistName
import com.melox.player.model.MusicTrack
import com.melox.player.model.QueueInsertion
import com.melox.player.model.LyricsUiState
import com.melox.player.model.CoverShape
import com.melox.player.model.isDuetForMedia
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.model.PlaybackQueueItem
import com.melox.player.model.PlaybackUiState
import com.melox.player.model.SleepTimerState
import com.melox.player.model.withTrackMetadata
import com.melox.player.ui.usesMiuixSmallTopAppBar
import com.melox.player.ui.screen.settings.LyricsInterfacePreferences
import com.melox.player.ui.screen.settings.LyricsTranslationPreferences
import com.melox.player.ui.component.library.ArtworkPreviewOverlay
import com.melox.player.ui.component.library.ArtworkPreviewRequest
import com.melox.player.ui.component.library.TrackArtistsSheet
import com.melox.player.ui.component.library.TrackActionsOverlay
import com.melox.player.ui.component.library.participatingArtistGroups
import com.melox.player.ui.component.library.rememberPlaybackArtworkShadow
import com.melox.player.ui.component.bottomSheetCardColor
import com.melox.player.ui.component.playback.ArtworkTransitionState
import com.melox.player.ui.component.playback.BlurredArtworkBackground
import com.melox.player.ui.component.playback.DynamicFlowBackground
import com.melox.player.ui.component.playback.DynamicFlowBackgroundState
import com.melox.player.ui.component.playback.DynamicFlowForeground
import com.melox.player.ui.component.playback.PLAYER_FULL_ARTWORK_CORNER_RADIUS
import com.melox.player.ui.component.playback.PlaybackArtworkResource
import com.melox.player.ui.component.playback.PLAYER_TRACK_ARTWORK_CROSSFADE_DURATION_MILLIS
import com.melox.player.ui.component.playback.recordPlayerLayer
import com.melox.player.ui.component.playback.portraitLyricsArtworkFrame
import com.melox.player.ui.component.playback.playerSheetPlaceholderArtworkAlpha
import com.melox.player.ui.component.playback.rememberPlayerSheetVerticalDragModifier
import com.melox.player.ui.component.liquid.rememberCombinedBackdrop
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.icon.MiuixIcons
import com.melox.player.ui.component.OverlayBottomSheet
import com.melox.player.ui.component.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme
import com.melox.player.ui.component.overScrollVertical

private data class ImmersiveArtworkSlot(val layout: PlayerLayout, val bounds: Rect, val viewportSize: IntSize)

@Composable
private fun LyricsPane(
    layout: ProvidedValue<*>,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    CompositionLocalProvider(layout) { Box(modifier, content = content) }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun FullPlayerScreen(
    playback: PlaybackUiState,
    playbackState: State<PlaybackUiState>,
    artworkState: ArtworkTransitionState<Bitmap>,
    currentTrack: MusicTrack?,
    lyrics: LyricsUiState,
    playbackBackgroundStyle: PlaybackBackgroundStyle,
    artworkResource: PlaybackArtworkResource?,
    dynamicFlowBackgroundState: DynamicFlowBackgroundState,
    playbackBackgroundDark: Boolean,
    adaptiveFlow: Boolean,
    immersiveBackdrops: ImmersiveArtworkBackdrops?,
    playbackContentColor: Color,
    immersiveLightAccent: Color?,
    dynamicColorEnabled: Boolean,
    lyricFontScale: Float,
    lyricFontWeight: Int,
    lyricAnimationMode: LyricAnimationMode,
    lyricBlurEnabled: Boolean,
    lyricAdvanceEnabled: Boolean = false,
    centerLyrics: Boolean,
    leftAlignPlayerTitle: Boolean,
    hideControlsOnLyrics: Boolean,
    immersiveMode: Boolean,
    onImmersiveModeChange: (Boolean) -> Unit,
    showLyricsTranslation: Boolean,
    showLyricsRomanization: Boolean,
    autoLyricsReading: Boolean,
    japaneseReadingStyle: JapaneseReadingStyle,
    lyricsTranslationLanguage: LyricsTranslationLanguage,
    showArtworkLyrics: Boolean,
    artworkLyricTextSizeSp: Int,
    onLyricFontScaleChange: (Float) -> Unit,
    onLyricFontWeightChange: (Int) -> Unit,
    onLyricAnimationModeChange: (LyricAnimationMode) -> Unit,
    onLyricBlurEnabledChange: (Boolean) -> Unit,
    onLyricAdvanceEnabledChange: (Boolean) -> Unit = {},
    onCenterLyricsChange: (Boolean) -> Unit,
    onLeftAlignPlayerTitleChange: (Boolean) -> Unit,
    onHideControlsOnLyricsChange: (Boolean) -> Unit,
    onShowLyricsTranslationChange: (Boolean) -> Unit,
    onShowLyricsRomanizationChange: (Boolean) -> Unit,
    onAutoLyricsReadingChange: (Boolean) -> Unit,
    onJapaneseReadingStyleChange: (JapaneseReadingStyle) -> Unit,
    onLyricsTranslationLanguageChange: (LyricsTranslationLanguage) -> Unit,
    onDismiss: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Boolean,
    onNext: () -> Boolean,
    onSeek: (Long) -> Unit,
    onCyclePlaybackMode: () -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    sleepTimerState: SleepTimerState,
    sleepTimerSeconds: Int,
    onSleepTimerSecondsChange: (Int) -> Unit,
    autoExtendSleepTimer: Boolean,
    onAutoExtendSleepTimerChange: (Boolean) -> Unit,
    playbackPauseFade: Boolean,
    onPlaybackPauseFadeChange: (Boolean) -> Unit,
    trackTransitionPreferences: @Composable () -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onAcknowledgeSleepTimerInterruption: () -> Unit,
    onOpenQueue: () -> Unit,
    onAddToQueue: (List<MusicTrack>, QueueInsertion, () -> Unit) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onGoToAlbum: (MusicTrack) -> Unit,
    artistGroups: List<ArtistGroup>,
    onGoToArtist: (ArtistGroup) -> Unit,
    onExternalEditReturned: (Long) -> Unit,
    showMusicTagEditor: Boolean,
    showLyricoEditor: Boolean,
    showLunaBeatEditor: Boolean,
    showSaltAudioEditor: Boolean,
    showSaltAudioAnalyzer: Boolean,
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
    onArtworkDisplaySizeChanged: (Int) -> Unit,
    onArtworkPageSelectedChanged: (Boolean) -> Unit,
    coverShape: CoverShape,
    allowRectangularImmersiveArtwork: Boolean,
    modifier: Modifier = Modifier,
) {
    val immersiveArtwork = immersiveBackdrops != null
    val titleAnimationEnabled = !immersiveArtwork || playerActive
    val circularArtwork = coverShape == CoverShape.CIRCLE
    val squareArtwork = circularArtwork || coverShape == CoverShape.ROUNDED_RECT
    val positionState = remember(playbackState) {
        derivedStateOf(structuralEqualityPolicy()) { playbackState.value.positionMs }
    }
    val playbackPosition = remember(positionState) { { positionState.value } }
    val playbackSampleTime = remember(playbackState) {
        { playbackState.value.positionUpdateElapsedRealtimeMs }
    }
    val lyricPlaybackSample = remember(playbackState) { { playbackState.value } }
    val item = playback.currentItem?.let { queueItem ->
        currentTrack?.let(queueItem::withTrackMetadata) ?: queueItem
    }
    val context = LocalContext.current
    val density = LocalDensity.current
    val artworkBlend = artworkState.toArtworkBlend()
    val songLyricPalette = if (immersiveBackdrops != null && item != null) {
        val artworkKey = artworkState.currentContentKey as? String
        when {
            artworkState.isPlaceholderArtwork && artworkKey?.substringBeforeLast("|placeholder-") == item.contentUri ->
                immersiveBackdrops.fallback
            artworkKey == item.contentUri && artworkBlend.currentBitmap == null ->
                immersiveBackdrops.fallback
            artworkKey == item.contentUri ->
                artworkBlend.currentBitmap?.let { immersiveBackdrops.preparedPalette(it) }
            else -> null
        }
    } else null
    val lyricsReady = !immersiveArtwork || item == null || songLyricPalette != null
    val artworkSynchronizedLyrics = if (lyricsReady) lyrics else LyricsUiState.Loading
    val currentLightAccent = rememberUpdatedState(immersiveLightAccent)
    val flowForegroundTarget = if (adaptiveFlow && item != null) {
        DynamicFlowForeground(playbackContentColor, if (playbackBackgroundDark) 0f else 1f)
    } else null
    val flowForeground = flowForegroundTarget?.let { dynamicFlowBackgroundState.foreground ?: it }
    val emphasisControlColor = if (immersiveBackdrops == null || item == null) {
        flowForeground?.color ?: playbackContentColor
    } else {
        remember(artworkState, immersiveBackdrops) {
            derivedStateOf(structuralEqualityPolicy()) {
                val fallback = immersiveBackdrops.fallback
                immersiveForegroundColor(artworkState.frames, fallback, currentLightAccent.value) { artwork ->
                    immersiveBackdrops[artwork]?.palette?.dark ?: fallback.dark
                }
            }
        }.value
    }
    val immersiveLyricColor = if (immersiveArtwork) {
        songLyricPalette?.foregroundColor(immersiveLightAccent) ?: playbackContentColor
    } else null
    val controlColor = emphasisControlColor.copy(alpha = 0.6f)
    val softForegroundWeight = if (!dynamicColorEnabled &&
        !immersiveArtwork && playbackBackgroundStyle == PlaybackBackgroundStyle.DYNAMIC_FLOW
    ) flowForeground?.lightFraction ?: if (playbackBackgroundDark) 0f else 1f
    else 0f
    val primaryControlAlpha = (1f - 0.1f * softForegroundWeight).takeIf { softForegroundWeight > 0f }
    val activeLyricAlpha = 1f - 0.2f * softForegroundWeight
    val artworkCornerRadius = PLAYER_FULL_ARTWORK_CORNER_RADIUS
    var playerViewport by remember { mutableStateOf(Rect.Zero) }
    var immersiveWindowOrigin by remember(immersiveArtwork) { mutableStateOf(Offset.Zero) }
    var measuredImmersiveSlot by remember(immersiveArtwork) { mutableStateOf<ImmersiveArtworkSlot?>(null) }
    var measuredPortraitCenter by remember(immersiveArtwork) { mutableStateOf<Pair<IntSize, Float>?>(null) }
    var portraitLyricsArtworkTarget by remember(immersiveArtwork) {
        mutableStateOf<Pair<IntSize, Rect>?>(null)
    }
    val progressTrackInset = (PLAYER_PROGRESS_TOUCH_HEIGHT - PLAYER_PROGRESS_IDLE_HEIGHT) / 2f
    val layoutDirection = LocalLayoutDirection.current
    val playerSafeDrawingPadding = WindowInsets.systemBarsIgnoringVisibility
        .union(WindowInsets.displayCutout)
        .asPaddingValues()
    val playerSafeStart = playerSafeDrawingPadding.calculateStartPadding(layoutDirection)
    val playerSafeTop = playerSafeDrawingPadding.calculateTopPadding()
    val playerSafeEnd = playerSafeDrawingPadding.calculateEndPadding(layoutDirection)
    val playerSafeBottom = playerSafeDrawingPadding.calculateBottomPadding()
    // Rebind to the measurements recreated when the cover style enters or leaves immersive mode.
    val immersivePlacement = remember(immersiveArtwork, density, progressTrackInset) {
        derivedStateOf(structuralEqualityPolicy()) {
            val viewport = playerViewport
            val viewportSize = IntSize(viewport.width.roundToInt(), viewport.height.roundToInt())
            val slot = measuredImmersiveSlot?.takeIf { it.viewportSize == viewportSize }
            val localSlot = slot?.bounds?.translate(-viewport.topLeft)
            val frame = if (slot != null && localSlot != null) {
                val center = measuredPortraitCenter?.takeIf { it.first == viewportSize }?.second
                    ?.minus(viewport.top) ?: localSlot.center.y
                val artwork = immersiveArtworkFrame(
                    viewport = Rect(Offset.Zero, viewport.size),
                    slot = localSlot,
                    layout = slot.layout,
                    portraitCenterY = center,
                )
                val left = artwork.left.roundToInt().toFloat()
                val top = artwork.top.roundToInt().toFloat()
                val edge = artwork.width.roundToInt()
                Rect(left, top, left + edge, top + edge)
            } else Rect.Zero
            val backdropFrame = if (slot?.layout == PlayerLayout.PORTRAIT && localSlot != null) {
                val neutralCenter = localSlot.center.y - with(density) { progressTrackInset.toPx() / 2 }
                frame.translate(0f, neutralCenter - frame.center.y)
            } else frame
            val lyricsArtworkTarget = if (slot?.layout == PlayerLayout.PORTRAIT) {
                portraitLyricsArtworkTarget?.takeIf { it.first == viewportSize }?.second
                    ?.translate(-viewport.topLeft) ?: Rect.Zero
            } else Rect.Zero
            ImmersiveCoverLayout(
                viewportSize = viewportSize,
                frame = frame,
                backdropFrame = backdropFrame,
                rasterGeometry = immersiveRasterGeometry(viewport.size, backdropFrame, with(density) { 44.dp.toPx() }),
                lyricsArtworkTarget = lyricsArtworkTarget,
            )
        }
    }
    val immersiveFrame = immersivePlacement.value.frame
    val immersiveLayout = measuredImmersiveSlot?.takeIf {
        it.viewportSize == immersivePlacement.value.viewportSize
    }?.layout
    val currentImmersiveLayout by rememberUpdatedState(immersiveLayout)
    val currentFrame by rememberUpdatedState(
        if (immersiveArtwork && artworkBlend.currentBitmap != null && !artworkBlend.isPlaceholder) {
            immersiveCoverBounds(
                immersiveFrame,
                artworkBlend.currentBitmap.width,
                artworkBlend.currentBitmap.height,
                allowRectangularImmersiveArtwork,
            )
        } else immersiveFrame,
    )
    val currentFeather by rememberUpdatedState(
        if (immersiveArtwork) immersiveArtworkFeather(
            currentFrame, playerViewport.size, allowRectangularImmersiveArtwork,
        ) else null,
    )
    if (immersiveArtwork && !immersiveFrame.isEmpty) {
        SideEffect { onArtworkDisplaySizeChanged(immersiveFrame.width.roundToInt()) }
    }
    val reportForegroundArtworkSize: (Int) -> Unit =
        if (immersiveArtwork) ({}) else onArtworkDisplaySizeChanged
    var artworkPreview by remember { mutableStateOf<ArtworkPreviewRequest?>(null) }
    var artworkPreviewPresented by remember { mutableStateOf(false) }
    val latestItemUri by rememberUpdatedState(item?.contentUri)
    val openArtworkPreview: ((Bitmap, Rect) -> Unit)? =
        if (item != null && interactionEnabled && lyricsPagingEnabled &&
            artworkState.currentContentKey == item.contentUri && artworkPreview == null &&
            (!immersiveArtwork || !immersiveFrame.isEmpty)
        ) {
            { bitmap, bounds ->
                artworkPreview = ArtworkPreviewRequest(
                    contentUri = item.contentUri,
                    title = item.title,
                    sourceBounds = {
                        if (immersiveArtwork) currentFrame.translate(immersiveWindowOrigin)
                        else bounds
                    },
                    thumbnail = bitmap,
                    sourceCornerRadius = if (immersiveArtwork) 0.dp else artworkCornerRadius,
                    circularSource = circularArtwork,
                    sourceMask = if (immersiveArtwork) { progress ->
                        currentFeather?.previewMask(1f - progress) ?: Modifier
                    } else null,
                    drawsPreviewArtwork = if (immersiveArtwork) ({ artworkPreviewPresented }) else null,
                    returnThumbnail = if (immersiveArtwork) ({
                        artworkState.currentValue.takeIf {
                            artworkState.currentContentKey == item.contentUri && !artworkState.isPlaceholderArtwork
                        }
                    }) else null,
                )
            }
        } else null
    val hideArtworkForPreview = artworkPreviewPresented && artworkPreview?.contentUri == item?.contentUri

    var selectedArtists by remember { mutableStateOf(emptyList<ArtistGroup>()) }
    val currentArtists = remember(currentTrack, artistGroups) {
        currentTrack?.let { participatingArtistGroups(it, artistGroups) }.orEmpty()
    }
    val openArtists: (() -> Unit)? =
        if (interactionEnabled && lyricsPagingEnabled && !immersiveMode && currentArtists.isNotEmpty()) {
            {
                if (currentArtists.size == 1) onGoToArtist(currentArtists.single())
                else selectedArtists = currentArtists
            }
        } else null
    var showTrackActions by remember { mutableStateOf(false) }
    var showLyricsSettings by remember { mutableStateOf(false) }
    var showAudioSettings by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showTranslationSettings by remember { mutableStateOf(false) }
    var showTimerInterruption by remember { mutableStateOf(false) }
    LaunchedEffect(sleepTimerState.interruptionNotice) {
        showTimerInterruption = sleepTimerState.interruptionNotice > 0
    }
    var displayedLyricFontScale by remember { mutableFloatStateOf(lyricFontScale) }
    var displayedLyricFontWeight by remember { mutableIntStateOf(lyricFontWeight) }
    var displayedLyricAnimationMode by remember {
        mutableStateOf(lyricAnimationMode)
    }
    var displayedLyricBlurEnabled by remember { mutableStateOf(lyricBlurEnabled) }
    var displayedLyricAdvanceEnabled by remember { mutableStateOf(lyricAdvanceEnabled) }
    var displayedCenterLyrics by remember { mutableStateOf(centerLyrics) }
    val centerLyricsEnabled = !lyrics.isDuetForMedia(playback.currentItem?.mediaId)
    var displayedLeftAlignPlayerTitle by remember {
        mutableStateOf(leftAlignPlayerTitle)
    }
    var displayedHideControlsOnLyrics by remember {
        mutableStateOf(hideControlsOnLyrics)
    }
    val hideLyricsControls = displayedHideControlsOnLyrics
    val onToggleImmersiveMode = {
        val enabled = !immersiveMode
        onImmersiveModeChange(enabled)
        if (enabled) {
            showToast(
                context,
                R.string.settings_immersive_mode_title,
                Toast.LENGTH_SHORT,
            )
        }
    }
    var displayedShowLyricsTranslation by remember {
        mutableStateOf(showLyricsTranslation)
    }
    val toggleLyricsTranslation = {
        displayedShowLyricsTranslation = !displayedShowLyricsTranslation
        onShowLyricsTranslationChange(displayedShowLyricsTranslation)
    }
    var displayedLyricsTranslationLanguage by remember {
        mutableStateOf(lyricsTranslationLanguage)
    }
    var displayedShowLyricsRomanization by remember {
        mutableStateOf(showLyricsRomanization)
    }
    var lyricsFollowRequestKey by remember { mutableIntStateOf(0) }
    var lyricsSeekRequestKey by remember { mutableIntStateOf(0) }
    var lyricsSeekPositionMs by remember { mutableLongStateOf(playbackPosition()) }
    var lyricsSeekPositionUpdateAnchorMs by remember { mutableLongStateOf(0L) }
    var lyricsSeekDiscontinuityAnchor by remember { mutableLongStateOf(0L) }
    var lyricsPreviewPositionMs by remember { mutableStateOf<Long?>(null) }
    val lyricPreview = remember { { lyricsPreviewPositionMs } }
    val artworkLyricPreview = remember {
        { lyricsPreviewPositionMs ?: lyricsSeekPositionMs.takeIf { lyricsSeekRequestKey != 0 } }
    }
    val artworkPadding by animateDpAsState(
        targetValue = if (playback.playWhenReady) {
            PLAYER_ARTWORK_PLAYING_PADDING
        } else {
            PLAYER_ARTWORK_PAUSED_PADDING
        },
        animationSpec = spring(
            dampingRatio = 0.6f,
            stiffness = 200f,
        ),
        label = "playerArtworkPadding",
    )
    val playerHeaderTitleSlotHeight = with(density) {
        PLAYER_HEADER_TITLE_LINE_HEIGHT.toDp()
    }
    val playerHeaderArtistSlotHeight = with(density) {
        PLAYER_HEADER_ARTIST_LINE_HEIGHT.toDp()
    }
    val playerHeaderContentHeight = playerHeaderTitleSlotHeight +
        1.dp +
        playerHeaderArtistSlotHeight
    val playerControlsBottomPadding = playerControlsBottomPadding(playerSafeBottom)
    val onTogglePlayPauseFromPlayer = {
        if (!playback.playWhenReady) lyricsFollowRequestKey += 1
        onTogglePlayPause()
    }
    val onSeekFromPlayer: (Long) -> Unit = { targetPositionMs ->
        val sample = playbackState.value
        lyricsSeekPositionMs = targetPositionMs
        lyricsSeekPositionUpdateAnchorMs = sample.positionUpdateElapsedRealtimeMs
        lyricsSeekDiscontinuityAnchor = sample.positionDiscontinuityRevision
        lyricsSeekRequestKey += 1
        lyricsPreviewPositionMs = null
        onSeek(targetPositionMs)
    }
    val onPreviewSeekFromPlayer: (Long?) -> Unit = { targetPositionMs ->
        lyricsPreviewPositionMs = targetPositionMs
    }
    LaunchedEffect(item?.contentUri, playback.playbackIteration) {
        lyricsPreviewPositionMs = null
        lyricsSeekRequestKey = 0
        lyricsSeekPositionMs = playbackPosition()
        lyricsSeekPositionUpdateAnchorMs = 0L
        lyricsSeekDiscontinuityAnchor = playbackState.value.positionDiscontinuityRevision
    }
    val pendingSeek = lyricsSeekRequestKey
    if (pendingSeek != 0) {
        val target = lyricsSeekPositionMs
        val anchor = lyricsSeekPositionUpdateAnchorMs
        val discontinuityAnchor = lyricsSeekDiscontinuityAnchor
        LaunchedEffect(pendingSeek, target, anchor, discontinuityAnchor, playbackState) {
            withTimeoutOrNull(LYRIC_SEEK_ACK_TIMEOUT_MS) {
                snapshotFlow {
                    val sample = playbackState.value
                    lyricSeekRequestIsAcknowledged(
                        requestKey = pendingSeek,
                        positionUpdateAnchorElapsedRealtimeMs = anchor,
                        positionUpdateElapsedRealtimeMs = sample.positionUpdateElapsedRealtimeMs,
                        currentPositionMs = sample.positionMs,
                        seekPositionMs = target,
                        discontinuityAnchor = discontinuityAnchor,
                        discontinuityRevision = sample.positionDiscontinuityRevision,
                    )
                }.first { it }
            }
            if (lyricsSeekRequestKey == pendingSeek && lyricsSeekPositionMs == target &&
                lyricsSeekPositionUpdateAnchorMs == anchor && lyricsSeekDiscontinuityAnchor == discontinuityAnchor
            ) {
                lyricsSeekRequestKey = 0
            }
        }
    }
    val pagerState = rememberPagerState(
        initialPage = if (initialArtworkPageSelected || item == null) 0 else 1,
        pageCount = { 2 },
    )
    val portraitLyricsProgress = remember(pagerState) {
        derivedStateOf { portraitLyricsPageProgress(pagerState) }
    }
    val chromeAlpha = playerChromeAlpha(!immersiveMode)
    val lyricsArtworkBounds = if (!immersiveMode && item != null &&
        pagerState.settledPage == 1 && !pagerState.isScrollInProgress
    ) {
        if (immersiveArtwork) {
            val header = immersivePlacement.value.lyricsArtworkTarget
            when {
                artworkBlend.isPlaceholder || artworkBlend.currentBitmap == null -> Rect.Zero
                !allowRectangularImmersiveArtwork -> header
                currentFrame.isEmpty || header.isEmpty -> Rect.Zero
                else -> immersiveLyricsArtworkFrame(currentFrame, header, 1f, allowRectangular = true)
            }
        } else {
            val viewport = playerViewport
            val viewportSize = IntSize(viewport.width.roundToInt(), viewport.height.roundToInt())
            portraitLyricsArtworkTarget?.takeIf { it.first == viewportSize }?.second
                ?.translate(-viewport.topLeft) ?: Rect.Zero
        }
    } else Rect.Zero
    SideEffect { onLyricsArtworkBoundsChanged(lyricsArtworkBounds) }
    LaunchedEffect(lyricFontScale) {
        displayedLyricFontScale = lyricFontScale
    }
    LaunchedEffect(lyricFontWeight) {
        displayedLyricFontWeight = lyricFontWeight
    }
    LaunchedEffect(lyricAnimationMode) {
        displayedLyricAnimationMode = lyricAnimationMode
    }
    LaunchedEffect(lyricBlurEnabled) {
        displayedLyricBlurEnabled = lyricBlurEnabled
    }
    LaunchedEffect(lyricAdvanceEnabled) {
        displayedLyricAdvanceEnabled = lyricAdvanceEnabled
    }
    LaunchedEffect(centerLyrics) {
        displayedCenterLyrics = centerLyrics
    }
    LaunchedEffect(leftAlignPlayerTitle) {
        displayedLeftAlignPlayerTitle = leftAlignPlayerTitle
    }
    LaunchedEffect(hideControlsOnLyrics) {
        displayedHideControlsOnLyrics = hideControlsOnLyrics
    }
    LaunchedEffect(immersiveMode) {
        lyricsPreviewPositionMs = null
    }
    LaunchedEffect(showLyricsTranslation) {
        displayedShowLyricsTranslation = showLyricsTranslation
    }
    LaunchedEffect(lyricsTranslationLanguage) {
        displayedLyricsTranslationLanguage = lyricsTranslationLanguage
    }
    LaunchedEffect(showLyricsRomanization) {
        displayedShowLyricsRomanization = showLyricsRomanization
    }
    val previewBitmap = if (immersiveArtwork && !artworkBlend.isPlaceholder) artworkBlend.currentBitmap else null
    val previewVisible = immersiveLayout != PlayerLayout.PORTRAIT ||
        (pagerState.settledPage == 0 && !pagerState.isScrollInProgress)
    val immersivePreview = if (previewBitmap != null && openArtworkPreview != null && previewVisible) {
        { openArtworkPreview(previewBitmap, currentFrame.translate(immersiveWindowOrigin)) }
    } else null
    val currentPreview by rememberUpdatedState(immersivePreview)
    val immersivePreviewGesture = if (immersiveArtwork && interactionEnabled) {
        val haptics = LocalHapticFeedback.current
        Modifier.pointerInput(haptics, item?.contentUri, immersiveMode) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (currentPreview == null || !currentFrame.contains(down.position)) return@awaitEachGesture
                // The compact artwork button also handles taps while the chrome is hidden.
                if (down.isConsumed && !(immersiveMode && currentImmersiveLayout == PlayerLayout.COMPACT_LANDSCAPE)) {
                    return@awaitEachGesture
                }
                val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                val open = currentPreview ?: return@awaitEachGesture
                press.consume()
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                open()
                do {
                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    } else Modifier
    val dismissGestureModifier = rememberPlayerSheetVerticalDragModifier(
        enabled = interactionEnabled,
        hasItem = true,
        onDragStart = onPlayerDragStart,
        onDrag = onPlayerDrag,
        onDragEnd = onPlayerDragEnd,
        onDragCancel = onPlayerDragCancel,
    )
    BackHandler(
        enabled = interactionEnabled,
        onBack = onDismiss,
    )
    val lyricActionsBackground = if (isRuntimeShaderSupported()) {
        rememberLayerBackdrop()
    } else null
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(interactionEnabled, blockUnderlyingInput) {
                if (interactionEnabled || !blockUnderlyingInput) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            .changes.forEach { it.consume() }
                    }
                }
            }
            .onGloballyPositioned { coordinates ->
                onPlayerBoundsChanged(
                    coordinates.findRootCoordinates().localBoundingBoxOf(
                        sourceCoordinates = coordinates,
                        clipBounds = false,
                    ),
                )
            },
        containerColor = Color.Transparent,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(dismissGestureModifier)
                .then(immersivePreviewGesture),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coordinates ->
                        playerViewport = coordinates.findRootCoordinates()
                            .localBoundingBoxOf(coordinates, clipBounds = false)
                        if (immersiveArtwork) {
                            if (measuredPortraitCenter?.first != coordinates.size) measuredPortraitCenter = null
                            immersiveWindowOrigin = coordinates.localToWindow(Offset.Zero)
                        }
                    }
                    .recordPlayerLayer(
                        layer = backgroundLayer,
                        drawInPlace = drawInPlace,
                        recordingGeneration = frameRecordingGeneration,
                        recordInPlace = recordInPlace,
                        backdrop = lyricActionsBackground,
                        active = playerActive,
                        // A drawn fallback is ready for the sheet while the detailed raster is pending.
                        onRecorded = onBackgroundLayerRecorded,
                    ),
            ) {
                if (immersiveBackdrops != null) {
                    ImmersivePlayerArtwork(
                        placement = immersivePlacement,
                        artwork = artworkBlend,
                        backdrops = immersiveBackdrops,
                        active = playerActive,
                        lyricsVisibility = { portraitLyricsProgress.value },
                        lyricsHeaderAlpha = { chromeAlpha.value },
                        showBackdrop = item != null,
                        showArtwork = {
                            sharedArtworkVisible && latestItemUri != null && !(artworkPreviewPresented &&
                                artworkPreview?.contentUri == latestItemUri)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (immersivePreview != null) {
                        val previewLabel = stringResource(R.string.artwork_preview)
                        Spacer(Modifier.absoluteOffset {
                            IntOffset(currentFrame.left.roundToInt(), currentFrame.top.roundToInt())
                        }.size(
                            with(density) { currentFrame.width.toDp() },
                            with(density) { currentFrame.height.toDp() },
                        ).semantics {
                            onLongClick(label = previewLabel) { immersivePreview(); true }
                        })
                    }
                } else if (item == null || artworkResource == null) {
                    val emptyBackground = if (playbackBackgroundStyle == PlaybackBackgroundStyle.BLURRED_ARTWORK) {
                        if (playbackBackgroundDark) MiuixTheme.colorScheme.surface
                        else MiuixTheme.colorScheme.background
                    } else {
                        remember(playbackBackgroundDark) {
                            if (playbackBackgroundDark) darkColorScheme().surface
                            else lightColorScheme().background
                        }
                    }
                    Box(
                        Modifier.fillMaxSize().background(emptyBackground),
                    )
                } else when (playbackBackgroundStyle) {
                    PlaybackBackgroundStyle.BLURRED_ARTWORK -> BlurredArtworkBackground(
                        resource = artworkResource,
                        animate = drawInPlace && playback.isPlaying,
                        animateArtworkTransition = true,
                        modifier = Modifier.fillMaxSize(),
                    )

                    PlaybackBackgroundStyle.DYNAMIC_FLOW -> DynamicFlowBackground(
                        state = dynamicFlowBackgroundState,
                        dark = playbackBackgroundDark,
                        artwork = artworkResource.flowArtwork,
                        artworkLoading = artworkResource.isLoading,
                        backgroundColor = artworkResource.backgroundColor(playbackBackgroundDark),
                        animate = drawInPlace && playback.isPlaying,
                        foregroundTarget = flowForegroundTarget,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .recordPlayerLayer(
                        layer = contentLayer,
                        drawInPlace = drawInPlace,
                        recordingGeneration = frameRecordingGeneration,
                        recordInPlace = recordInPlace,
                        active = playerActive,
                        onRecorded = onContentLayerRecorded,
                    )
                    .then(
                        com.melox.player.ui.spectrumModifier(
                            playerActive || drawInPlace || recordInPlace,
                            playback.isPlaying || (playback.playWhenReady && playback.buffering),
                            playback.positionDiscontinuityRevision,
                            emphasisControlColor,
                            safeStart = playerSafeStart,
                            safeEnd = playerSafeEnd,
                            verticalInsets = playerSafeTop + playerSafeBottom,
                            immersiveArtwork = immersiveArtwork,
                        ),
                    ),
            ) {
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val safeContentWidth = (maxWidth - playerSafeStart - playerSafeEnd)
                        .coerceAtLeast(0.dp)
                    val safeContentHeight = (maxHeight - playerSafeTop - playerSafeBottom)
                        .coerceAtLeast(0.dp)
                    val playerLayout = playerLayout(
                        windowWidth = safeContentWidth,
                        windowHeight = safeContentHeight,
                    )
                    val isLandscape = maxWidth > maxHeight
                    val measuredViewportSize = IntSize(constraints.maxWidth, constraints.maxHeight)
                    val artworkSlotModifier = if (immersiveArtwork) {
                        Modifier.onGloballyPositioned { coordinates ->
                            val bounds = if (playerLayout == PlayerLayout.PORTRAIT) {
                                // Preserve the slot position when only its height collapses.
                                Rect(coordinates.localToRoot(Offset.Zero), coordinates.size.toSize())
                            } else {
                                coordinates.findRootCoordinates().localBoundingBoxOf(coordinates, clipBounds = false)
                            }
                            measuredImmersiveSlot = ImmersiveArtworkSlot(
                                layout = playerLayout,
                                bounds = bounds,
                                viewportSize = measuredViewportSize,
                            )
                        }
                    } else null
                    val headerTopPadding = playerHeaderTopPadding(playerLayout, playerSafeTop)
                    val lyricsActive = playerActive && playerLyricsAreActive(
                        layout = playerLayout,
                        currentPage = pagerState.currentPage,
                        targetPage = pagerState.targetPage,
                    )
                    SideEffect {
                        onArtworkPageSelectedChanged(
                            playerLayout != PlayerLayout.PORTRAIT || pagerState.settledPage == 0,
                        )
                    }
                    val portraitArtworkSize = playerArtworkSizeForContent(
                        playerContentWidth(
                            safeContentWidth,
                            PLAYER_PORTRAIT_CONTENT_MAX_WIDTH,
                        ),
                    )
                    val portraitArtworkContentWidth = playerArtworkAlignmentContentSize(
                        portraitArtworkSize,
                    )
                    val headerSpacing = playerVerticalSpacing(
                        availableHeight = maxHeight - playerHeaderContentHeight -
                            headerTopPadding,
                        preferredArtworkSize = portraitArtworkSize,
                    ).headerToArtwork
                    val portraitHeaderHeight = headerTopPadding + playerHeaderContentHeight + headerSpacing
                    val lyricArtworkCenterY = remember(playerLayout, safeContentWidth, maxHeight) {
                        mutableStateOf<Float?>(null)
                    }
                    val renderPortraitCover = playerLayout == PlayerLayout.PORTRAIT && !immersiveArtwork && item != null
                    val windowSize = LocalWindowInfo.current.containerSize
                    var lyricsCoverDestination by remember(measuredViewportSize, windowSize, layoutDirection) {
                        mutableStateOf(Rect.Zero)
                    }
                    var artworkShadowBounds by remember(playerLayout, measuredViewportSize, windowSize) {
                        mutableStateOf(Rect.Zero)
                    }
                    val viewportMatchesLayout = {
                        val viewport = playerViewport
                        IntSize(viewport.width.roundToInt(), viewport.height.roundToInt()) == measuredViewportSize
                    }
                    val lyricsCoverReady by remember(renderPortraitCover, measuredViewportSize, windowSize, layoutDirection) {
                        derivedStateOf {
                            !renderPortraitCover || (
                                viewportMatchesLayout() && !artworkShadowBounds.isEmpty && !lyricsCoverDestination.isEmpty
                            )
                        }
                    }
                    val coverProgress = {
                        if (renderPortraitCover && lyricsCoverReady) portraitLyricsProgress.value else 0f
                    }
                    val artworkFrame = {
                        if (!viewportMatchesLayout() || artworkShadowBounds.isEmpty) Rect.Zero
                        else portraitLyricsArtworkFrame(artworkShadowBounds, lyricsCoverDestination, coverProgress())
                            .translate(-playerViewport.topLeft)
                    }
                    val reportArtworkBounds: (Rect) -> Unit = { bounds ->
                        lyricArtworkCenterY.value = bounds.center.y
                        if (!immersiveArtwork) {
                            artworkShadowBounds = bounds
                            onArtworkBoundsChanged(bounds)
                        }
                    }
                    val shadowModifier = if (item != null && !immersiveArtwork && sharedArtworkVisible) {
                        val shadow = rememberPlaybackArtworkShadow()
                        Modifier.drawBehind {
                            val bounds = artworkFrame()
                            val progress = coverProgress()
                            val radius = androidx.compose.ui.util.lerp(
                                artworkCornerRadius.value, PORTRAIT_LYRICS_ARTWORK_CORNER_RADIUS.value, progress,
                            ).dp
                            val coverAlpha = if (artworkBlend.isPlaceholder) playerSheetPlaceholderArtworkAlpha(1f) else 1f
                            val chromeShadowAlpha = androidx.compose.ui.util.lerp(1f, chromeAlpha.value, progress)
                            shadow.draw(this, bounds, radius, circularArtwork, coverAlpha * chromeShadowAlpha)
                        }
                    } else Modifier
                    Spacer(Modifier.matchParentSize().then(shadowModifier))
                    if (renderPortraitCover && sharedArtworkVisible && !hideArtworkForPreview) {
                        PortraitPlayerArtwork(
                            frame = artworkFrame,
                            progress = coverProgress,
                            artworkBlend = artworkBlend,
                            cornerRadius = artworkCornerRadius,
                            circularArtwork = circularArtwork,
                            squareArtwork = squareArtwork,
                            headerAlpha = chromeAlpha,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = playerSafeStart,
                                end = playerSafeEnd,
                            ),
                    ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (playerLayout == PlayerLayout.WIDE_TWO_PANE) {
                            val playbackPaneWidth = landscapePlayerPlaybackPaneWidth(maxWidth)
                            val lyricsPaneWidth = landscapePlayerLyricsPaneWidth(maxWidth)
                            val lyricsContentWidth = landscapePlayerLyricsContentWidth(lyricsPaneWidth)
                            val paneSpacing = landscapePlayerPaneSpacing(maxWidth)
                            val artworkSize = landscapePlayerArtworkSize(
                                availableWidth = playbackPaneWidth,
                                availableHeight = maxHeight,
                            )
                            val artworkContentWidth = playerUnboundedContentWidth(playbackPaneWidth)
                            val controlsAlignment = if (immersiveArtwork) {
                                Modifier.absoluteOffset {
                                    val placement = immersivePlacement.value
                                    val slot = measuredImmersiveSlot
                                    val offsetX = if (placement.viewportSize == measuredViewportSize &&
                                        slot?.layout == PlayerLayout.WIDE_TWO_PANE && !placement.frame.isEmpty
                                    ) {
                                        val coverCenterX = playerViewport.left + placement.frame.center.x
                                        (coverCenterX - slot.bounds.center.x).roundToInt()
                                    } else 0
                                    IntOffset(offsetX, 0)
                                }
                            } else Modifier
                            WidePlayerContent(
                                topPadding = headerTopPadding,
                                bottomPadding = playerControlsBottomPadding,
                                playbackPaneWidth = playbackPaneWidth,
                                lyricsPaneWidth = lyricsPaneWidth,
                                paneSpacing = paneSpacing,
                                playbackContent = {
                                    val spacing = landscapePlayerSpacing()
                                    if (immersiveArtwork) {
                                        // Keep the measured artwork slot stable when the header moves to Lyrics.
                                        Spacer(Modifier.height(playerHeaderContentHeight))
                                    } else {
                                        PlayerHeader(
                                            item = item,
                                            trackChangeDirection = playback.trackChangeDirection,
                                            titleAnimationEnabled = titleAnimationEnabled,
                                            titleColor = emphasisControlColor,
                                            artistColor = controlColor,
                                            leftAligned = displayedLeftAlignPlayerTitle,
                                            titleSlotHeight = playerHeaderTitleSlotHeight,
                                            artistSlotHeight = playerHeaderArtistSlotHeight,
                                            onOpenArtists = openArtists,
                                            modifier = Modifier
                                                .width(artworkContentWidth)
                                                .playerChromeVisibility(!immersiveMode),
                                        )
                                    }
                                    Spacer(Modifier.height(LANDSCAPE_PLAYER_TITLE_TO_ARTWORK_SPACING))
                                    BoxWithConstraints(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .then(artworkSlotModifier ?: Modifier),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        PlayerArtwork(
                                            circularArtwork = circularArtwork, squareArtwork = squareArtwork,
                                            drawArtworkShadow = false,
                                            showArtwork = item != null && !immersiveArtwork,
                                            size = fitPlayerArtworkSize(
                                                preferredSize = artworkSize,
                                                availableHeight = maxHeight,
                                            ),
                                            artworkPadding = artworkPadding,
                                            artworkBlend = artworkBlend,
                                            cornerRadius = artworkCornerRadius,
                                            sharedArtworkVisible = sharedArtworkVisible,
                                            hideArtworkForPreview = hideArtworkForPreview,
                                            onPreview = openArtworkPreview.takeUnless { immersiveArtwork },
                                            onArtworkBoundsChanged = reportArtworkBounds,
                                            onArtworkDisplaySizeChanged =
                                                reportForegroundArtworkSize,
                                        )
                                    }
                                    Spacer(Modifier.height(LANDSCAPE_PLAYER_ARTWORK_TO_PROGRESS_SPACING))
                                    PlayerDetails(
                                        currentTrack = currentTrack,
                                        playerActive = playerActive,
                                        playbackBackgroundDark = playbackBackgroundDark,
                                        primaryControlAlpha = primaryControlAlpha,
                                        immersiveMode = immersiveMode,
                                        onToggleImmersiveMode = onToggleImmersiveMode,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .wrapContentHeight()
                                            .then(controlsAlignment),
                                        contentWidth = artworkContentWidth,
                                        spacing = spacing,
                                        playback = playback,
                                        positionMs = playbackPosition,
                                        emphasisControlColor = emphasisControlColor,
                                        onTogglePlayPause = onTogglePlayPauseFromPlayer,
                                        onPrevious = onPrevious,
                                        onNext = onNext,
                                        onSeek = onSeekFromPlayer,
                                        onPreviewPositionChange = onPreviewSeekFromPlayer,
                                        onCyclePlaybackMode = onCyclePlaybackMode,
                                        onOpenAudioSettings = { showAudioSettings = true },
                                        onOpenSleepTimer = { showSleepTimer = true },
                                        onOpenQueue = onOpenQueue,
                                        onOpenTrackActions = {
                                            if (currentTrack != null) showTrackActions = true
                                        },
                                        primaryControlsWidth = artworkContentWidth,
                                        secondaryControlsWidth = playbackPaneWidth,
                                    )
                                    Spacer(Modifier.height(spacing.panelBottom))
                                },
                                lyricsContent = {
                                    val maskLyricsBelowHeader = immersiveArtwork && isLandscape
                                    val lyricsHeaderTopPadding = playerHeaderTopPadding(PlayerLayout.PORTRAIT, playerSafeTop)
                                    val defaultLyricsHeaderHeight = lyricsHeaderTopPadding + playerHeaderContentHeight
                                    var lyricsHeaderHeight by remember(defaultLyricsHeaderHeight, density) {
                                        mutableStateOf(defaultLyricsHeaderHeight)
                                    }
                                    val lyricsViewport = if (maskLyricsBelowHeader) {
                                        Modifier.playerLyricViewport(
                                            topInset = lyricsHeaderHeight + headerSpacing,
                                            bottomInset = 0.dp,
                                            showBottomFade = true,
                                            immersiveMode = immersiveMode,
                                            immersiveAlpha = playerChromeAlpha(immersiveMode),
                                        )
                                    } else Modifier
                                    val lyricBackdrop = if (lyricActionsBackground != null) {
                                        rememberLayerBackdrop()
                                    } else null
                                    val actionBackdrop = if (lyricActionsBackground != null && lyricBackdrop != null) {
                                        rememberCombinedBackdrop(lyricActionsBackground, lyricBackdrop)
                                    } else null
                                    val preparedLyrics = rememberPlayerLyricLayout(
                                        compactLyricsDocument(lyrics, playback.currentItem?.mediaId),
                                        displayedLyricFontScale, displayedLyricFontWeight, lyricsContentWidth,
                                        { with(density) { lyricsPaneWidth.roundToPx() } }, playbackPosition,
                                        immersiveLyricColor ?: emphasisControlColor, displayedLyricAnimationMode,
                                        displayedLyricAdvanceEnabled, autoLyricsReading || displayedShowLyricsRomanization,
                                        warm = playerActive && !lyricsReady,
                                    )
                                    LyricsPane(preparedLyrics, Modifier.fillMaxSize()) {
                                        SyncedLyrics(
                                            activeLyricAlpha = activeLyricAlpha,
                                            lyrics = artworkSynchronizedLyrics,
                                            immersiveLyricColor = immersiveLyricColor,
                                            currentMediaId = playback.currentItem?.mediaId,
                                            positionMs = playbackPosition,
                                            positionUpdateElapsedRealtimeMs = playbackSampleTime,
                                            playbackSample = lyricPlaybackSample,
                                            playbackIteration = playback.playbackIteration,
                                            playbackSpeed = playback.playbackPositionSpeed,
                                            previewPositionMs = lyricPreview,
                                            isPlaying = playback.isPlaybackPositionAdvancing,
                                            active = lyricsActive,
                                            playerActive = playerActive,
                                            positionDiscontinuityRevision = playback.positionDiscontinuityRevision,
                                            onSeek = onSeekFromPlayer,
                                            contentWidth = lyricsContentWidth,
                                            controlColor = controlColor,
                                            emphasisControlColor = emphasisControlColor,
                                            lyricFontScale = displayedLyricFontScale,
                                            lyricFontWeight = displayedLyricFontWeight,
                                            lyricAnimationMode = displayedLyricAnimationMode,
                                            lyricBlurEnabled = displayedLyricBlurEnabled,
                                            lyricAdvanceEnabled = displayedLyricAdvanceEnabled,
                                            centerLyrics = displayedCenterLyrics,
                                            lyricCenterOffsetY = 0.dp,
                                            artworkCenterInRootY = lyricArtworkCenterY,
                                            showLyricsTranslation = displayedShowLyricsTranslation,
                                            showLyricsRomanization = autoLyricsReading || displayedShowLyricsRomanization,
                                            lyricsTranslationLanguage = displayedLyricsTranslationLanguage,
                                            showBottomFade = true,
                                            applyEdgeFade = !maskLyricsBelowHeader,
                                            resumeFollowRequestKey = lyricsFollowRequestKey,
                                            seekRequestKey = lyricsSeekRequestKey,
                                            seekPositionMs = lyricsSeekPositionMs,
                                            modifier = Modifier.fillMaxSize()
                                                .then(
                                                    if (lyricBackdrop != null) Modifier.layerBackdrop(lyricBackdrop)
                                                    else Modifier,
                                                )
                                                .then(lyricsViewport),
                                        )
                                        if (immersiveArtwork) {
                                            PlayerHeader(
                                                item = item,
                                                trackChangeDirection = playback.trackChangeDirection,
                                                titleAnimationEnabled = titleAnimationEnabled,
                                                titleColor = emphasisControlColor,
                                                artistColor = controlColor,
                                                leftAligned = displayedLeftAlignPlayerTitle,
                                                titleSlotHeight = playerHeaderTitleSlotHeight,
                                                artistSlotHeight = playerHeaderArtistSlotHeight,
                                                onOpenArtists = openArtists,
                                                modifier = Modifier.align(Alignment.TopCenter)
                                                    .then(
                                                        if (maskLyricsBelowHeader) Modifier.onSizeChanged {
                                                            lyricsHeaderHeight = with(density) { it.height.toDp() }
                                                        } else Modifier,
                                                    )
                                                    .padding(top = lyricsHeaderTopPadding)
                                                    .width(lyricsContentWidth)
                                                    .playerChromeVisibility(!immersiveMode, contentAlpha = chromeAlpha),
                                            )
                                        }
                                        PlayerLyricActionsRow(
                                            showLyricsTranslation = displayedShowLyricsTranslation,
                                            emphasisControlColor = emphasisControlColor,
                                            onOpenLyricsSettings = { showLyricsSettings = true },
                                            onToggleLyricsTranslation = toggleLyricsTranslation,
                                            onOpenTranslationSettings = { showTranslationSettings = true },
                                            enabled = !immersiveMode,
                                            blurBackdrop = actionBackdrop,
                                            modifier = Modifier.align(Alignment.BottomCenter)
                                                .padding(bottom = playerControlsBottomPadding)
                                                .fillMaxWidth().playerChromeVisibility(!immersiveMode),
                                        )
                                    }
                                },
                            )
                        } else if (playerLayout == PlayerLayout.COMPACT_LANDSCAPE) {
                            CompactLandscapePlayerLayout(
                                pagerState = pagerState,
                                lyricsPagingEnabled = lyricsPagingEnabled && item != null,
                                immersiveMode = immersiveMode,
                                chromeVerticalInset = playerSafeTop,
                                artworkSlotModifier = artworkSlotModifier ?: Modifier,
                                artworkContent = { artworkSize ->
                                    PlayerArtwork(
                                        circularArtwork = circularArtwork, squareArtwork = squareArtwork,
                                        drawArtworkShadow = false,
                                        showArtwork = item != null && !immersiveArtwork,
                                        size = artworkSize,
                                        artworkPadding = artworkPadding,
                                        artworkBlend = artworkBlend,
                                        cornerRadius = artworkCornerRadius,
                                        sharedArtworkVisible = sharedArtworkVisible,
                                        hideArtworkForPreview = hideArtworkForPreview,
                                        onPreview = openArtworkPreview.takeUnless { immersiveArtwork },
                                        onArtworkBoundsChanged = { bounds ->
                                            if (!immersiveArtwork) {
                                                artworkShadowBounds = bounds
                                                onArtworkBoundsChanged(bounds)
                                            }
                                        },
                                        onArtworkDisplaySizeChanged =
                                            reportForegroundArtworkSize,
                                    )
                                },
                                headerContent = { contentWidth, headerCenterOffsetPx ->
                                    PlayerHeader(
                                        item = item,
                                        trackChangeDirection = playback.trackChangeDirection,
                                        titleAnimationEnabled = titleAnimationEnabled,
                                        titleColor = emphasisControlColor,
                                        artistColor = controlColor,
                                        leftAligned = displayedLeftAlignPlayerTitle,
                                        titleSlotHeight = playerHeaderTitleSlotHeight,
                                        artistSlotHeight = playerHeaderArtistSlotHeight,
                                        onOpenArtists = openArtists,
                                        headerCenterOffsetPx = headerCenterOffsetPx,
                                        modifier = Modifier
                                            .width(contentWidth)
                                            .playerChromeVisibility(!immersiveMode),
                                    )
                                },
                                lyricsToggleContent = { showLyrics, enabled, onToggle ->
                                    PlayerIconButton(
                                        icon = if (showLyrics) {
                                            MiuixIcons.Symbol.VoiceMessageFill.toImageVector()
                                        } else {
                                            MiuixIcons.Symbol.VoiceMessage.toImageVector()
                                        },
                                        description = stringResource(
                                            if (showLyrics) R.string.player_show_controls
                                            else R.string.player_show_lyrics,
                                        ),
                                        onClick = onToggle,
                                        size = 28.dp,
                                        tint = emphasisControlColor.copy(alpha = 0.6f),
                                        enabled = enabled,
                                    )
                                },
                                lyricsContent = { paneWidth, contentWidth, contentHeight, centerOffsetY, lyricsVisible ->
                                    val preparedLyrics = rememberPlayerLyricLayout(
                                        compactLyricsDocument(lyrics, playback.currentItem?.mediaId),
                                        displayedLyricFontScale, displayedLyricFontWeight, contentWidth,
                                        { with(density) { paneWidth.roundToPx() } }, playbackPosition,
                                        immersiveLyricColor ?: emphasisControlColor, displayedLyricAnimationMode,
                                        displayedLyricAdvanceEnabled, autoLyricsReading || displayedShowLyricsRomanization,
                                        warm = playerActive && !lyricsReady && lyricsVisible,
                                    )
                                    val lyricBackdrop = if (lyricActionsBackground != null) {
                                        rememberLayerBackdrop()
                                    } else null
                                    val actionBackdrop = if (lyricActionsBackground != null && lyricBackdrop != null) {
                                        rememberCombinedBackdrop(lyricActionsBackground, lyricBackdrop)
                                    } else null
                                    LyricsPane(
                                        preparedLyrics,
                                        modifier = Modifier
                                            .width(paneWidth)
                                            .height(contentHeight),
                                    ) {
                                        SyncedLyrics(
                                            activeLyricAlpha = activeLyricAlpha,
                                            lyrics = artworkSynchronizedLyrics,
                                            immersiveLyricColor = immersiveLyricColor,
                                            currentMediaId = playback.currentItem?.mediaId,
                                            positionMs = playbackPosition,
                                            positionUpdateElapsedRealtimeMs = playbackSampleTime,
                                            playbackSample = lyricPlaybackSample,
                                            playbackIteration = playback.playbackIteration,
                                            playbackSpeed = playback.playbackPositionSpeed,
                                            previewPositionMs = lyricPreview,
                                            isPlaying = playback.isPlaybackPositionAdvancing,
                                            active = playerActive && lyricsVisible,
                                            playerActive = playerActive && lyricsVisible,
                                            positionDiscontinuityRevision = playback.positionDiscontinuityRevision,
                                            onSeek = onSeekFromPlayer,
                                            contentWidth = contentWidth,
                                            controlColor = controlColor,
                                            emphasisControlColor = emphasisControlColor,
                                            lyricFontScale = displayedLyricFontScale,
                                            lyricFontWeight = displayedLyricFontWeight,
                                            lyricAnimationMode = displayedLyricAnimationMode,
                                            lyricBlurEnabled = displayedLyricBlurEnabled,
                                            lyricAdvanceEnabled = displayedLyricAdvanceEnabled,
                                            centerLyrics = displayedCenterLyrics,
                                            lyricCenterOffsetY = centerOffsetY,
                                            showLyricsTranslation = displayedShowLyricsTranslation,
                                            showLyricsRomanization = autoLyricsReading || displayedShowLyricsRomanization,
                                            lyricsTranslationLanguage = displayedLyricsTranslationLanguage,
                                            showBottomFade = true,
                                            resumeFollowRequestKey = lyricsFollowRequestKey,
                                            seekRequestKey = lyricsSeekRequestKey,
                                            seekPositionMs = lyricsSeekPositionMs,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .then(
                                                    if (lyricBackdrop != null) Modifier.layerBackdrop(lyricBackdrop)
                                                    else Modifier,
                                                ),
                                        )
                                        PlayerLyricActionsRow(
                                            showLyricsTranslation = displayedShowLyricsTranslation,
                                            emphasisControlColor = emphasisControlColor,
                                            onOpenLyricsSettings = { showLyricsSettings = true },
                                            onToggleLyricsTranslation = toggleLyricsTranslation,
                                            onOpenTranslationSettings = { showTranslationSettings = true },
                                            enabled = !immersiveMode,
                                            blurBackdrop = actionBackdrop,
                                            modifier = Modifier.align(Alignment.BottomCenter)
                                                .fillMaxWidth().playerChromeVisibility(!immersiveMode),
                                        )
                                    }
                                },
                                controlsContent = { paneWidth, contentWidth ->
                                    Column(
                                        modifier = Modifier
                                            .width(paneWidth)
                                            .wrapContentHeight(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        PlayerDetails(
                                            currentTrack = currentTrack,
                                            playerActive = playerActive,
                                            playbackBackgroundDark = playbackBackgroundDark,
                                            primaryControlAlpha = primaryControlAlpha,
                                            immersiveMode = immersiveMode,
                                            onToggleImmersiveMode = onToggleImmersiveMode,
                                            modifier = Modifier.fillMaxWidth(),
                                            contentWidth = contentWidth,
                                            spacing = compactLandscapePlayerSpacing(),
                                            playback = playback,
                                            positionMs = playbackPosition,
                                            emphasisControlColor = emphasisControlColor,
                                            onTogglePlayPause = onTogglePlayPauseFromPlayer,
                                            onPrevious = onPrevious,
                                            onNext = onNext,
                                            onSeek = onSeekFromPlayer,
                                            onPreviewPositionChange = onPreviewSeekFromPlayer,
                                            onCyclePlaybackMode = onCyclePlaybackMode,
                                            onOpenAudioSettings = { showAudioSettings = true },
                                            onOpenSleepTimer = { showSleepTimer = true },
                                            onOpenQueue = onOpenQueue,
                                            onOpenTrackActions = {
                                                if (currentTrack != null) showTrackActions = true
                                            },
                                            primaryControlsWidth = minOf(contentWidth, 320.dp),
                                            secondaryControlsWidth = paneWidth,
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(
                                        start = compactLandscapeSidePadding(
                                            ownSafeInset = playerSafeStart,
                                            oppositeSafeInset = playerSafeEnd,
                                        ),
                                        end = compactLandscapeSidePadding(
                                            ownSafeInset = playerSafeEnd,
                                            oppositeSafeInset = playerSafeStart,
                                        ),
                                    ),
                            )
                        } else {
                            val contentWidth = playerContentWidth(
                                maxWidth, PLAYER_PORTRAIT_CONTENT_MAX_WIDTH,
                            )
                            val artworkSize = playerArtworkSizeForContent(contentWidth)
                            val artworkContentWidth = playerArtworkAlignmentContentSize(artworkSize)
                            val spacing = playerVerticalSpacing(
                                availableHeight = maxHeight,
                                preferredArtworkSize = artworkSize,
                                panelBottom = playerControlsBottomPadding,
                            )
                            val controlsHiddenProgress = animateFloatAsState(
                                targetValue = if (hideLyricsControls && pagerState.currentPage == 1) 1f else 0f,
                                animationSpec = PlayerPaneSlideSpec,
                                label = "portraitLyricsControlsHiddenProgress",
                            )
                            val lyricBackdrop = if (lyricActionsBackground != null) {
                                rememberLayerBackdrop()
                            } else null
                            val controlsBackdrop = if (lyricActionsBackground != null && lyricBackdrop != null) {
                                rememberCombinedBackdrop(lyricActionsBackground, lyricBackdrop)
                            } else null
                            PortraitPlayerLayout(
                                spacing = spacing.copy(artworkToProgress = 0.dp),
                                artworkBottomOverlap = progressTrackInset,
                                artworkTopPadding = portraitHeaderHeight,
                                artworkSlotModifier = artworkSlotModifier,
                                overlayDetails = true,
                                controlsHiddenProgress = controlsHiddenProgress,
                                detailsModifier = if (!immersiveMode) dismissGestureModifier else Modifier,
                                artworkContent = { artworkHeight ->
                                    val lyricsBottomInset =
                                        (maxHeight - portraitHeaderHeight - artworkHeight).coerceAtLeast(0.dp)
                                    val visibleActionsBottomPadding =
                                        lyricsBottomInset + PLAYER_PROGRESS_TIME_SPACING + 12.dp
                                    PlayerContentPager(
                                        activeLyricAlpha = activeLyricAlpha,
                                        pagerState = pagerState,
                                        lyrics = artworkSynchronizedLyrics,
                                        incomingLyrics = lyrics,
                                        immersiveLyricColor = immersiveLyricColor,
                                        currentMediaId = playback.currentItem?.mediaId,
                                        positionMs = playbackPosition,
                                        positionUpdateElapsedRealtimeMs = playbackSampleTime,
                                        playbackSample = lyricPlaybackSample,
                                        playbackIteration = playback.playbackIteration,
                                        playbackSpeed = playback.playbackPositionSpeed,
                                        previewPositionMs = lyricPreview,
                                        isPlaying = playback.isPlaybackPositionAdvancing,
                                        lyricsActive = lyricsActive,
                                        playerActive = playerActive,
                                        positionDiscontinuityRevision = playback.positionDiscontinuityRevision,
                                        onSeek = onSeekFromPlayer,
                                        contentWidth = artworkContentWidth,
                                        controlColor = controlColor,
                                        emphasisControlColor = emphasisControlColor,
                                        lyricsPagingEnabled = lyricsPagingEnabled && lyricsCoverReady,
                                        lyricFontScale = displayedLyricFontScale,
                                        lyricFontWeight = displayedLyricFontWeight,
                                        lyricAnimationMode = displayedLyricAnimationMode,
                                        lyricBlurEnabled = displayedLyricBlurEnabled,
                                        lyricAdvanceEnabled = displayedLyricAdvanceEnabled,
                                        centerLyrics = displayedCenterLyrics,
                                        lyricCenterOffsetY = 0.dp,
                                        artworkCenterInRootY = if (immersiveArtwork) {
                                            rememberUpdatedState(
                                                immersiveFrame.takeUnless { it.isEmpty }?.let {
                                                    it.center.y + playerViewport.top
                                                },
                                            )
                                        } else lyricArtworkCenterY,
                                        showLyricsTranslation =
                                            displayedShowLyricsTranslation,
                                        showLyricsRomanization = autoLyricsReading || displayedShowLyricsRomanization,
                                        lyricsTranslationLanguage = displayedLyricsTranslationLanguage,
                                        showBottomFade = true,
                                        resumeFollowRequestKey = lyricsFollowRequestKey,
                                        seekRequestKey = lyricsSeekRequestKey,
                                        seekPositionMs = lyricsSeekPositionMs,
                                        modifier = Modifier.fillMaxSize(),
                                        lyricsBackground = lyricActionsBackground,
                                        lyricsBackdrop = lyricBackdrop,
                                        lyricsViewportTopInset = portraitHeaderHeight,
                                        lyricsViewportBottomInset = lyricsBottomInset,
                                        allowPagingOutsideLyricViewport = immersiveArtwork,
                                        retainArtworkPage = renderPortraitCover,
                                        controlsHiddenProgress = controlsHiddenProgress,
                                        immersiveMode = immersiveMode,
                                        artworkAlignment = Alignment.TopCenter,
                                        lyricsBottomContent = { blurBackdrop ->
                                            PlayerLyricActionsRow(
                                                showLyricsTranslation = displayedShowLyricsTranslation,
                                                emphasisControlColor = emphasisControlColor,
                                                onOpenLyricsSettings = { showLyricsSettings = true },
                                                onToggleLyricsTranslation = toggleLyricsTranslation,
                                                onOpenTranslationSettings = { showTranslationSettings = true },
                                                enabled = !immersiveMode,
                                                blurBackdrop = blurBackdrop,
                                                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                                    .graphicsLayer {
                                                        translationY = (spacing.panelBottom - visibleActionsBottomPadding)
                                                            .toPx() * (1f - controlsHiddenProgress.value)
                                                    }
                                                    .then(if (!immersiveMode) dismissGestureModifier else Modifier)
                                                    .padding(bottom = spacing.panelBottom)
                                                    .playerChromeVisibility(!immersiveMode),
                                            )
                                        },
                                        artworkContent = { overscrollModifier ->
                                            PortraitArtworkWithLyrics(
                                                activeLyricAlpha = activeLyricAlpha,
                                                lyrics = lyrics,
                                                lyricsReady = lyricsReady,
                                                immersiveLyricColor = immersiveLyricColor,
                                                playback = playback,
                                                playbackSample = { playbackState.value },
                                                enabled = showArtworkLyrics,
                                                lyricTextSizeSp = artworkLyricTextSizeSp,
                                                lyricsVisible = !immersiveMode,
                                                active = playerActive &&
                                                    (pagerState.currentPage == 0 || pagerState.targetPage == 0),
                                                showTranslation = displayedShowLyricsTranslation,
                                                translationLanguage = displayedLyricsTranslationLanguage,
                                                centerLyrics = displayedCenterLyrics,
                                                animationMode = displayedLyricAnimationMode,
                                                lyricBlurEnabled = displayedLyricBlurEnabled,
                                                lyricAdvanceEnabled = displayedLyricAdvanceEnabled,
                                                lyricFontWeight = displayedLyricFontWeight,
                                                preferredArtworkSize = artworkSize,
                                                contentWidth = artworkContentWidth,
                                                color = emphasisControlColor,
                                                previewPositionMs = artworkLyricPreview,
                                                modifier = Modifier
                                                    .padding(top = portraitHeaderHeight)
                                                    .fillMaxWidth().height(artworkHeight)
                                                    .padding(bottom = spacing.artworkToProgress + progressTrackInset)
                                                    .then(overscrollModifier),
                                                artworkContent = { captionArtworkHeight ->
                                                    PlayerArtwork(
                                                        circularArtwork = circularArtwork, squareArtwork = squareArtwork,
                                                        drawArtworkShadow = false,
                                                        showArtwork = item != null && !immersiveArtwork,
                                                        size = fitPlayerArtworkSize(
                                                            artworkSize,
                                                            captionArtworkHeight,
                                                        ),
                                                        artworkPadding = artworkPadding,
                                                        artworkBlend = artworkBlend,
                                                        cornerRadius = artworkCornerRadius,
                                                        sharedArtworkVisible = sharedArtworkVisible,
                                                        hideArtworkForPreview = hideArtworkForPreview,
                                                        onPreview = openArtworkPreview.takeIf {
                                                            !immersiveArtwork && pagerState.settledPage == 0
                                                        },
                                                        portraitViewportSize = measuredViewportSize.takeIf { renderPortraitCover },
                                                        onArtworkBoundsChanged = reportArtworkBounds,
                                                        modifier = if (immersiveArtwork) Modifier.onGloballyPositioned {
                                                            val center = it.localToRoot(Offset(0f, it.size.height / 2f))
                                                            measuredPortraitCenter = measuredViewportSize to center.y
                                                        } else Modifier,
                                                        onArtworkDisplaySizeChanged =
                                                            reportForegroundArtworkSize,
                                                    )
                                                },
                                            )
                                        },
                                    )
                                },
                                detailsContent = {
                                    PlayerDetails(
                                        currentTrack = currentTrack,
                                        playerActive = playerActive,
                                        playbackBackgroundDark = playbackBackgroundDark,
                                        primaryControlAlpha = primaryControlAlpha,
                                        primaryControlsBackdrop = controlsBackdrop,
                                        primaryControlsBackdropAlpha = {
                                            if (immersiveMode || chromeAlpha.value < 1f) {
                                                (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                                    .coerceIn(0f, 1f)
                                            } else 0f
                                        },
                                        immersiveMode = immersiveMode,
                                        onToggleImmersiveMode = onToggleImmersiveMode,
                                        modifier = Modifier.fillMaxWidth(),
                                        contentWidth = artworkContentWidth,
                                        secondaryControlsWidth = maxWidth,
                                        spacing = spacing,
                                        playback = playback,
                                        positionMs = playbackPosition,
                                        emphasisControlColor = emphasisControlColor,
                                        onTogglePlayPause = onTogglePlayPauseFromPlayer,
                                        onPrevious = onPrevious,
                                        onNext = onNext,
                                        onSeek = onSeekFromPlayer,
                                        onPreviewPositionChange = onPreviewSeekFromPlayer,
                                        onCyclePlaybackMode = onCyclePlaybackMode,
                                        onOpenAudioSettings = { showAudioSettings = true },
                                        onOpenSleepTimer = { showSleepTimer = true },
                                        onOpenQueue = onOpenQueue,
                                        onOpenTrackActions = {
                                            if (currentTrack != null) {
                                                showTrackActions = true
                                            }
                                        },
                                    )
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    if (playerLayout == PlayerLayout.PORTRAIT) {
                        val lyricsCoverSize = if (item != null) {
                            minOf(PORTRAIT_LYRICS_ARTWORK_SIZE, portraitArtworkContentWidth / 3f)
                        } else 0.dp
                        val lyricsCoverProgress = portraitLyricsProgress.takeIf { lyricsCoverSize > 0.dp }
                        val lyricsCoverModifier = if (lyricsCoverProgress != null) {
                            val edge = with(density) { lyricsCoverSize.roundToPx().toFloat() }
                            Modifier.onGloballyPositioned { coordinates ->
                                val header = coordinates.findRootCoordinates()
                                    .localBoundingBoxOf(coordinates, clipBounds = false)
                                val left = if (layoutDirection == LayoutDirection.Rtl) {
                                    header.right - edge
                                } else header.left
                                val top = header.center.y - edge / 2f
                                val target = Rect(left, top, left + edge, top + edge)
                                lyricsCoverDestination = target
                                portraitLyricsArtworkTarget = measuredViewportSize to target
                            }
                        } else Modifier
                        Column(
                            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                                .then(if (!immersiveMode) dismissGestureModifier else Modifier)
                                .playerChromeVisibility(!immersiveMode)
                                .padding(top = headerTopPadding),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val headerPlaybackGesturesEnabled = !immersiveMode && hideLyricsControls &&
                                lyricsPagingEnabled && item != null &&
                                pagerState.settledPage == 1 && !pagerState.isScrollInProgress
                            PlayerHeader(
                                item = item,
                                trackChangeDirection = playback.trackChangeDirection,
                                titleAnimationEnabled = titleAnimationEnabled,
                                titleColor = emphasisControlColor,
                                artistColor = controlColor,
                                leftAligned = displayedLeftAlignPlayerTitle,
                                titleSlotHeight = playerHeaderTitleSlotHeight,
                                artistSlotHeight = playerHeaderArtistSlotHeight,
                                lyricsCoverProgress = lyricsCoverProgress,
                                lyricsCoverSize = lyricsCoverSize,
                                onOpenArtists = openArtists,
                                onArtistDoubleTap = onTogglePlayPause.takeIf { headerPlaybackGesturesEnabled },
                                modifier = Modifier
                                    .width(portraitArtworkContentWidth)
                                    .then(lyricsCoverModifier)
                                    .then(
                                        rememberPlayerHeaderGestureModifier(
                                            enabled = headerPlaybackGesturesEnabled,
                                            playWhenReady = playback.playWhenReady,
                                            onTogglePlayPause = onTogglePlayPause,
                                            onPrevious = { onPrevious() },
                                            onNext = { onNext() },
                                        ),
                                    ),
                            )
                            Spacer(Modifier.height(headerSpacing))
                        }
                    }
                    }
                }
                TrackActionsOverlay(
                    track = currentTrack.takeIf { showTrackActions },
                    onDismiss = { showTrackActions = false },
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
                TrackArtistsSheet(
                    artists = selectedArtists,
                    onDismiss = { selectedArtists = emptyList() },
                    onGoToArtist = onGoToArtist,
                )
                artworkPreview?.let { request ->
                    ArtworkPreviewOverlay(
                        request = request,
                        onPresented = { artworkPreviewPresented = it },
                        onClosed = { artworkPreview = null },
                    )
                }
                PlayerSettingsSheet(
                    show = showLyricsSettings,
                    leftAlignPlayerTitle = displayedLeftAlignPlayerTitle,
                    lyricFontScale = displayedLyricFontScale,
                    lyricFontWeight = displayedLyricFontWeight,
                    lyricAnimationMode = displayedLyricAnimationMode,
                    lyricBlurEnabled = displayedLyricBlurEnabled,
                    lyricAdvanceEnabled = displayedLyricAdvanceEnabled,
                    centerLyrics = displayedCenterLyrics,
                    centerLyricsEnabled = centerLyricsEnabled,
                    hideControlsOnLyrics = displayedHideControlsOnLyrics,
                    onDismiss = { showLyricsSettings = false },
                    onLeftAlignPlayerTitleChange = {
                        displayedLeftAlignPlayerTitle = it
                        onLeftAlignPlayerTitleChange(it)
                    },
                    onLyricFontScalePreview = { displayedLyricFontScale = it },
                    onLyricFontScaleCommit = {
                        onLyricFontScaleChange(displayedLyricFontScale)
                    },
                    onLyricFontWeightPreview = { displayedLyricFontWeight = it },
                    onLyricFontWeightCommit = {
                        onLyricFontWeightChange(displayedLyricFontWeight)
                    },
                    onLyricAnimationModeChange = {
                        displayedLyricAnimationMode = it
                        onLyricAnimationModeChange(it)
                    },
                    onLyricBlurEnabledChange = {
                        displayedLyricBlurEnabled = it
                        onLyricBlurEnabledChange(it)
                    },
                    onLyricAdvanceEnabledChange = {
                        displayedLyricAdvanceEnabled = it
                        onLyricAdvanceEnabledChange(it)
                    },
                    onCenterLyricsChange = {
                        displayedCenterLyrics = it
                        onCenterLyricsChange(it)
                    },
                    onHideControlsOnLyricsChange = {
                        displayedHideControlsOnLyrics = it
                        onHideControlsOnLyricsChange(it)
                    },
                )
                LyricsTranslationSheet(
                    show = showTranslationSettings,
                    onDismiss = { showTranslationSettings = false },
                    showLyricsTranslation = displayedShowLyricsTranslation,
                    showLyricsRomanization = displayedShowLyricsRomanization,
                    autoLyricsReading = autoLyricsReading,
                    japaneseReadingStyle = japaneseReadingStyle,
                    lyricsTranslationLanguage = displayedLyricsTranslationLanguage,
                    onShowLyricsTranslationChange = {
                        displayedShowLyricsTranslation = it
                        onShowLyricsTranslationChange(it)
                    },
                    onAutoLyricsReadingChange = onAutoLyricsReadingChange,
                    onJapaneseReadingStyleChange = onJapaneseReadingStyleChange,
                    onLyricsTranslationLanguageChange = {
                        displayedLyricsTranslationLanguage = it
                        onLyricsTranslationLanguageChange(it)
                    },
                    onShowLyricsRomanizationChange = {
                        displayedShowLyricsRomanization = it
                        onShowLyricsRomanizationChange(it)
                    },
                )
                SleepTimerSheet(
                    show = showSleepTimer,
                    timerSeconds = sleepTimerSeconds,
                    timerState = sleepTimerState,
                    autoExtendSleepTimer = autoExtendSleepTimer,
                    onAutoExtendSleepTimerChange = onAutoExtendSleepTimerChange,
                    onDismiss = { showSleepTimer = false },
                    onTimerSecondsChange = onSleepTimerSecondsChange,
                    onStartTimer = onStartSleepTimer,
                    onCancelTimer = onCancelSleepTimer,
                )
                AudioSettingsSheet(
                    show = showAudioSettings,
                    playbackSpeed = playback.playbackSpeed,
                    audioSessionId = playback.audioSessionId,
                    onOpenEqualizer = {
                        showAudioSettings = false
                        onOpenEqualizer()
                    },
                    playbackPauseFade = playbackPauseFade,
                    onPlaybackPauseFadeChange = onPlaybackPauseFadeChange,
                    trackTransitionPreferences = trackTransitionPreferences,
                    onDismiss = { showAudioSettings = false },
                    onPlaybackSpeedChange = onPlaybackSpeedChange,
                )
                OverlayDialog(
                    show = showTimerInterruption,
                    title = stringResource(R.string.playback_timer_extension_title),
                    summary = stringResource(R.string.playback_timer_extension_interrupted),
                    onDismissRequest = {
                        showTimerInterruption = false
                        onAcknowledgeSleepTimerInterruption()
                    },
                ) {
                    GlassDialogButton(
                        onClick = {
                            showTimerInterruption = false
                            onAcknowledgeSleepTimerInterruption()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        role = GlassDialogButtonRole.Primary,
                    ) {
                        Text(stringResource(R.string.playback_timer_confirm), style = MiuixTheme.textStyles.button)
                    }
                }
            }
    }
}

}

@Composable
private fun PlayerSettingsSheet(
    show: Boolean,
    leftAlignPlayerTitle: Boolean,
    lyricFontScale: Float,
    lyricFontWeight: Int,
    lyricAnimationMode: LyricAnimationMode,
    lyricBlurEnabled: Boolean,
    lyricAdvanceEnabled: Boolean = false,
    centerLyrics: Boolean,
    centerLyricsEnabled: Boolean,
    hideControlsOnLyrics: Boolean,
    onDismiss: () -> Unit,
    onLeftAlignPlayerTitleChange: (Boolean) -> Unit,
    onLyricFontScalePreview: (Float) -> Unit,
    onLyricFontScaleCommit: () -> Unit,
    onLyricFontWeightPreview: (Int) -> Unit,
    onLyricFontWeightCommit: () -> Unit,
    onLyricAnimationModeChange: (LyricAnimationMode) -> Unit,
    onLyricBlurEnabledChange: (Boolean) -> Unit,
    onLyricAdvanceEnabledChange: (Boolean) -> Unit = {},
    onCenterLyricsChange: (Boolean) -> Unit,
    onHideControlsOnLyricsChange: (Boolean) -> Unit,
) {
    val wideLayout = usesMiuixSmallTopAppBar()
    val scrollState = rememberScrollState()
    val bottomPadding = WindowInsets.navigationBars
        .asPaddingValues()
        .calculateBottomPadding()
    OverlayBottomSheet(
        show = show,
        title = stringResource(R.string.player_settings),
        enableWindowDim = true,
        onDismissRequest = onDismiss,
        onDismissFinished = { scrollState.dispatchRawDelta(-scrollState.value.toFloat()) },
        progressiveBlur = true,
        scrollOffset = { scrollState.value.toFloat() },
    ) { headerPadding ->
        LyricsInterfacePreferences(
            leftAlignPlayerTitle = leftAlignPlayerTitle,
            centerLyrics = centerLyrics,
            centerLyricsEnabled = centerLyricsEnabled,
            lyricFontScale = lyricFontScale,
            lyricFontWeight = lyricFontWeight,
            lyricBlurEnabled = lyricBlurEnabled,
            lyricAdvanceEnabled = lyricAdvanceEnabled,
            lyricAnimationMode = lyricAnimationMode,
            hideControlsOnLyrics = hideControlsOnLyrics,
            onLeftAlignPlayerTitleChange = onLeftAlignPlayerTitleChange,
            onCenterLyricsChange = onCenterLyricsChange,
            onLyricFontScalePreview = onLyricFontScalePreview,
            onLyricFontScaleCommit = onLyricFontScaleCommit,
            onLyricFontWeightPreview = onLyricFontWeightPreview,
            onLyricFontWeightCommit = onLyricFontWeightCommit,
            onLyricBlurEnabledChange = onLyricBlurEnabledChange,
            onLyricAdvanceEnabledChange = onLyricAdvanceEnabledChange,
            onLyricAnimationModeChange = onLyricAnimationModeChange,
            onHideControlsOnLyricsChange = onHideControlsOnLyricsChange,
            modifier = Modifier
                .fillMaxWidth()
                .overScrollVertical(
                    isEnabled = { scrollState.maxValue > 0 },
                )
                .verticalScroll(scrollState, overscrollEffect = null)
                .padding(headerPadding)
                .padding(bottom = bottomPadding + 16.dp),
            cardColor = bottomSheetCardColor(),
            usePageMaterial = false,
            showHideControls = !wideLayout,
        )
    }
}

@Composable
private fun LyricsTranslationSheet(
    show: Boolean,
    showLyricsTranslation: Boolean,
    showLyricsRomanization: Boolean,
    autoLyricsReading: Boolean,
    japaneseReadingStyle: JapaneseReadingStyle,
    lyricsTranslationLanguage: LyricsTranslationLanguage,
    onDismiss: () -> Unit,
    onShowLyricsTranslationChange: (Boolean) -> Unit,
    onShowLyricsRomanizationChange: (Boolean) -> Unit,
    onAutoLyricsReadingChange: (Boolean) -> Unit,
    onJapaneseReadingStyleChange: (JapaneseReadingStyle) -> Unit,
    onLyricsTranslationLanguageChange: (LyricsTranslationLanguage) -> Unit,
) {
    val scrollState = rememberScrollState()
    val bottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    OverlayBottomSheet(
        show = show,
        title = stringResource(R.string.lyrics_translation),
        enableWindowDim = true,
        onDismissRequest = onDismiss,
        progressiveBlur = true,
        scrollOffset = { scrollState.value.toFloat() },
    ) { headerPadding ->
        Column(
            modifier = Modifier.fillMaxWidth()
                .overScrollVertical(
                    isEnabled = { scrollState.maxValue > 0 },
                )
                .verticalScroll(scrollState, overscrollEffect = null)
                .padding(headerPadding)
                .padding(bottom = bottomPadding + 16.dp),
        ) {
            LyricsTranslationPreferences(
                showLyricsTranslation = showLyricsTranslation,
                showLyricsRomanization = showLyricsRomanization,
                autoLyricsReading = autoLyricsReading,
                japaneseReadingStyle = japaneseReadingStyle,
                lyricsTranslationLanguage = lyricsTranslationLanguage,
                onShowLyricsTranslationChange = onShowLyricsTranslationChange,
                onShowLyricsRomanizationChange = onShowLyricsRomanizationChange,
                onAutoLyricsReadingChange = onAutoLyricsReadingChange,
                onJapaneseReadingStyleChange = onJapaneseReadingStyleChange,
                onLyricsTranslationLanguageChange = onLyricsTranslationLanguageChange,
                cardColor = bottomSheetCardColor(),
                usePageMaterial = false,
            )
        }
    }
}

@Composable
internal fun TappableSliderPreference(
    value: Float,
    onValueChange: (Float) -> Unit,
    title: String,
    valueText: String,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    showKeyPoints: Boolean = false,
    keyPoints: List<Float>? = null,
    magnetThreshold: Float = 0.02f,
    enabled: Boolean = true,
    summary: String? = null,
    onTitleClick: (() -> Unit)? = null,
    onTitleClickLabel: String? = null,
) {
    val layoutDirection = LocalLayoutDirection.current
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val currentEnabled by rememberUpdatedState(enabled)

    BasicComponent(
        title = title,
        summary = summary,
        enabled = enabled,
        onClick = onTitleClick,
        onClickLabel = onTitleClickLabel,
        endActions = {
            Row(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .align(Alignment.CenterVertically)
                    .weight(1f, fill = false),
            ) {
                Text(
                    text = valueText,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    color = if (enabled) MiuixTheme.colorScheme.onSurfaceVariantActions
                    else MiuixTheme.colorScheme.disabledOnSecondaryVariant,
                )
            }
        },
        bottomAction = {
            Slider(
                value = value,
                enabled = enabled,
                onValueChange = { if (currentEnabled) currentOnValueChange(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        if (!enabled) {
                            disabled()
                            setProgress { false }
                        }
                    }
                    .pointerInput(enabled, valueRange, steps, keyPoints, magnetThreshold, layoutDirection, onTitleClick != null) {
                        if (!enabled) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var pointerPosition = down.position
                            var maxDistance = 0f
                            while (true) {
                                val change = awaitPointerEvent().changes
                                    .firstOrNull { it.id == down.id }
                                    ?: break
                                pointerPosition = change.position
                                maxDistance = maxOf(
                                    maxDistance,
                                    (pointerPosition - down.position).getDistance(),
                                )
                                if (!change.pressed) {
                                    if (maxDistance < viewConfiguration.touchSlop) {
                                        val tappedValue = sliderValueAtPosition(
                                            positionX = pointerPosition.x,
                                            width = size.width,
                                            height = size.height,
                                            valueRange = valueRange,
                                            steps = steps,
                                            keyPoints = keyPoints,
                                            magnetThreshold = magnetThreshold,
                                            reverseDirection = layoutDirection == LayoutDirection.Rtl,
                                        )
                                        if (onTitleClick != null) change.consume()
                                        currentOnValueChange(tappedValue)
                                        currentOnValueChangeFinished?.invoke()
                                    }
                                    break
                                }
                            }
                        }
                    },
                valueRange = valueRange,
                steps = steps,
                onValueChangeFinished = currentOnValueChangeFinished?.let { callback ->
                    { if (currentEnabled) callback() }
                },
                showKeyPoints = showKeyPoints,
                keyPoints = keyPoints,
                magnetThreshold = magnetThreshold,
            )
        },
    )
}

internal fun sliderValueAtPosition(
    positionX: Float,
    width: Int,
    height: Int,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    keyPoints: List<Float>?,
    magnetThreshold: Float,
    reverseDirection: Boolean,
): Float {
    val thumbRadius = height / 2f
    val availableWidth = (width - 2f * thumbRadius).coerceAtLeast(0f)
    val visualFraction = if (availableWidth == 0f) {
        0f
    } else {
        ((positionX - thumbRadius) / availableWidth).coerceIn(0f, 1f)
    }
    val fraction = if (reverseDirection) 1f - visualFraction else visualFraction
    val rangeLength = valueRange.endInclusive - valueRange.start
    if (steps > 0) {
        val intervalCount = steps + 1
        val stepIndex = (fraction * intervalCount).roundToInt().coerceIn(0, intervalCount)
        return valueRange.start + rangeLength * stepIndex / intervalCount
    }
    val baseValue = valueRange.start + rangeLength * fraction
    val nearestKeyPoint = keyPoints
        ?.minByOrNull { point ->
            abs((point - valueRange.start) / rangeLength - fraction)
        }
        ?: return baseValue
    val keyPointFraction = (nearestKeyPoint - valueRange.start) / rangeLength
    return if (abs(keyPointFraction - fraction) < magnetThreshold) {
        nearestKeyPoint
    } else {
        baseValue
    }
}

private data class PlayerHeaderContent(
    val trackKey: String?,
    val direction: Int,
    val title: String,
    val artist: String,
)

internal fun playerHeaderArtistText(artist: String): AnnotatedString = buildAnnotatedString {
    artist.split(" / ").forEachIndexed { index, name ->
        if (index > 0) {
            append(' ')
            withStyle(SpanStyle(fontWeight = FontWeight.Thin)) {
                append('/')
            }
            append(' ')
        }
        append(name)
    }
}

@Composable
private fun PlayerHeader(
    item: PlaybackQueueItem?,
    trackChangeDirection: Int,
    titleAnimationEnabled: Boolean,
    titleColor: Color,
    artistColor: Color,
    leftAligned: Boolean,
    titleSlotHeight: Dp,
    artistSlotHeight: Dp,
    modifier: Modifier = Modifier,
    onOpenArtists: (() -> Unit)? = null,
    onArtistDoubleTap: (() -> Unit)? = null,
    headerCenterOffsetPx: Float = 0f,
    lyricsCoverProgress: State<Float>? = null,
    lyricsCoverSize: Dp = 0.dp,
) {
    val direction = remember(item?.contentUri) { trackChangeDirection }
    val header = PlayerHeaderContent(
        trackKey = item?.contentUri,
        direction = direction,
        title = item?.title ?: stringResource(R.string.mini_player_title),
        artist = displayArtistName(item?.artist)
            ?: stringResource(if (item == null) R.string.mini_player_empty else R.string.music_unknown_artist),
    )
    val headerTransition = updateTransition(header, label = "playerHeaderTrack")
    val preferredAlignment = animateFloatAsState(
        targetValue = if (leftAligned) 0f else 1f,
        animationSpec = playerTextAlignmentSpec(),
        label = "playerHeaderAlignment",
    )
    val measuredCoverInset = remember { mutableIntStateOf(0) }
    val lyricsCoverInset = if (lyricsCoverProgress != null) Modifier.layout { measurable, constraints ->
        val targetInset = (lyricsCoverSize.roundToPx() + PORTRAIT_LYRICS_ARTWORK_GAP.roundToPx())
            .coerceAtMost(constraints.maxWidth)
        measuredCoverInset.intValue = targetInset
        val inset = (targetInset * lyricsCoverProgress.value).roundToInt()
        val placeable = measurable.measure(constraints.offset(horizontal = -inset))
        layout(placeable.width + inset, placeable.height) {
            placeable.placeRelative(inset, 0)
        }
    } else Modifier
    val titleFadeWidthPx = with(LocalDensity.current) {
        PLAYER_HEADER_TITLE_EDGE_FADE_WIDTH.roundToPx()
    }
    val lyricsTextOffset: ((Float, Float) -> Float)? = if (lyricsCoverProgress != null) {
        { viewportWidth, textWidth ->
            playerLyricsHeaderTextOffset(
                viewportWidth = viewportWidth,
                textWidth = textWidth,
                coverInset = measuredCoverInset.intValue,
                progress = lyricsCoverProgress.value,
                centerPreference = preferredAlignment.value,
            )
        }
    } else null
    val artistAlignment = remember(preferredAlignment, headerCenterOffsetPx, titleFadeWidthPx) {
        Alignment { size, space, direction ->
            val start = Alignment.CenterStart.align(size, space, direction)
            val centerOffset = if (headerCenterOffsetPx == 0f) {
                val center = Alignment.Center.align(size, space, direction)
                (center.x - start.x) * preferredAlignment.value
            } else {
                playerTextAlignmentOffset(
                    lineLeft = start.x.toFloat(),
                    lineRight = (start.x + size.width).toFloat(),
                    containerWidth = space.width.toFloat(),
                    progress = preferredAlignment.value,
                    centerOffsetPx = if (direction == LayoutDirection.Rtl) -headerCenterOffsetPx else headerCenterOffsetPx,
                    edgeFadePx = titleFadeWidthPx.toFloat(),
                )
            }
            IntOffset(
                x = (start.x + centerOffset).roundToInt(),
                y = start.y,
            )
        }
    }
    Box(modifier = modifier.fillMaxWidth().then(lyricsCoverInset)) {
        Box(
            modifier = Modifier
                .expandLeftForMarquee(PLAYER_HEADER_TITLE_EDGE_FADE_WIDTH)
                .fillMaxWidth()
                .playerHeaderEdgeMask(),
        ) {
            headerTransition.AnimatedContent(
                modifier = Modifier.fillMaxWidth(),
                contentKey = { it.trackKey },
                transitionSpec = {
                    if (titleAnimationEnabled) {
                        val slideDirection = targetState.direction
                        slideInHorizontally(tween(PLAYER_TRACK_ARTWORK_CROSSFADE_DURATION_MILLIS)) { it * slideDirection }
                            .togetherWith(
                                slideOutHorizontally(tween(PLAYER_TRACK_ARTWORK_CROSSFADE_DURATION_MILLIS)) { -it * slideDirection },
                            ).using(null)
                    } else {
                        (EnterTransition.None togetherWith ExitTransition.None).using(null)
                    }
                },
                contentAlignment = if (leftAligned) Alignment.CenterStart else Alignment.Center,
            ) { target ->
                var titleLayout by remember(target.trackKey) {
                    mutableStateOf<TextLayoutResult?>(null)
                }
                val marqueeEnabled = titleAnimationEnabled && !headerTransition.isRunning
                val titleMarquee = if (lyricsTextOffset != null) {
                    Modifier.playerHeaderMarquee(marqueeEnabled, lyricsTextOffset)
                } else {
                    Modifier.animatedPlayerTextAlignment(
                        layout = titleLayout,
                        progress = preferredAlignment,
                        viewportInsetPx = titleFadeWidthPx.toFloat(),
                        centerOffsetPx = headerCenterOffsetPx,
                    ).basicMarquee(
                        iterations = if (marqueeEnabled) 1 else 0,
                        spacing = MarqueeSpacing.fractionOfContainer(
                            PLAYER_HEADER_MARQUEE_SPACING_FRACTION,
                        ),
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (leftAligned) Alignment.Start else Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().heightIn(min = titleSlotHeight),
                        contentAlignment = if (leftAligned) Alignment.CenterStart else Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().then(titleMarquee),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = target.title,
                                modifier = Modifier.fillMaxWidth()
                                    .padding(start = PLAYER_HEADER_TITLE_EDGE_FADE_WIDTH),
                                style = MiuixTheme.textStyles.title3.copy(
                                    lineHeight = PLAYER_HEADER_TITLE_LINE_HEIGHT,
                                ),
                                color = titleColor,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Start,
                                maxLines = 1,
                                overflow = TextOverflow.Clip,
                                onTextLayout = if (lyricsCoverProgress == null) {
                                    { titleLayout = it }
                                } else null,
                            )
                        }
                    }
                    Layout(
                        modifier = Modifier.fillMaxWidth().heightIn(min = artistSlotHeight)
                            .padding(start = PLAYER_HEADER_TITLE_EDGE_FADE_WIDTH),
                        content = {
                            Text(
                                text = playerHeaderArtistText(target.artist),
                                modifier = Modifier.playerArtistTextAction(
                                    onOpenArtists = onOpenArtists.takeIf { target.trackKey == header.trackKey },
                                    onTogglePlayPause = onArtistDoubleTap,
                                ),
                                style = MiuixTheme.textStyles.body2.copy(
                                    fontSize = 14.sp,
                                    lineHeight = PLAYER_HEADER_ARTIST_LINE_HEIGHT,
                                ),
                                color = artistColor,
                                textAlign = TextAlign.Start,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    ) { measurables, constraints ->
                        val text = measurables.single()
                        val placeable = text.measure(constraints.copy(minWidth = 0, minHeight = 0))
                        val rowSize = IntSize(constraints.maxWidth, constraints.constrainHeight(placeable.height))
                        val textSize = IntSize(placeable.width, placeable.height)
                        val position = if (lyricsTextOffset != null) {
                            val start = Alignment.CenterStart.align(textSize, rowSize, layoutDirection)
                            val textWidth = if (placeable.width == rowSize.width &&
                                lyricsCoverProgress?.value != 1f && preferredAlignment.value > 0f
                            ) text.maxIntrinsicWidth(placeable.height) else placeable.width
                            val offset = lyricsTextOffset(rowSize.width.toFloat(), textWidth.toFloat()).roundToInt()
                            start.copy(x = start.x + if (layoutDirection == LayoutDirection.Ltr) offset else -offset)
                        } else artistAlignment.align(textSize, rowSize, layoutDirection)
                        layout(rowSize.width, rowSize.height) {
                            placeable.place(position)
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.playerHeaderEdgeMask(): Modifier = this
    .graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
    }
    .drawWithCache {
        val fadeWidth = PLAYER_HEADER_TITLE_EDGE_FADE_WIDTH.toPx()
        val edgeFraction = (
            fadeWidth / size.width.coerceAtLeast(1f)
        ).coerceIn(0f, 0.18f)
        val edgeMask = Brush.horizontalGradient(
            0f to Color.Transparent,
            edgeFraction to Color.Black,
            1f - edgeFraction to Color.Black,
            1f to Color.Transparent,
        )
        onDrawWithContent {
            drawContent()
            drawRect(edgeMask, blendMode = BlendMode.DstIn)
        }
    }

internal fun Modifier.expandLeftForMarquee(extra: Dp): Modifier = layout { measurable, constraints ->
    val extraPx = extra.roundToPx()
    val expandedConstraints = constraints.copy(
        minWidth = constraints.minWidth + extraPx,
        maxWidth = constraints.maxWidth + extraPx,
    )
    val placeable = measurable.measure(expandedConstraints)
    layout(constraints.maxWidth, placeable.height) {
        placeable.placeRelative(-extraPx, 0)
    }
}

internal fun progressGestureIsDrag(
    horizontalDistancePx: Float,
    touchSlopPx: Float,
): Boolean = abs(horizontalDistancePx) >= touchSlopPx
