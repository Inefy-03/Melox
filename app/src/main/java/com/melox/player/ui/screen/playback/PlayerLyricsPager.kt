package com.melox.player.ui.screen.playback

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.withoutVisualEffect
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.LyricAnimationMode
import com.melox.player.R
import com.melox.player.data.library.ArtistGroup
import com.melox.player.data.library.displayArtistName
import com.melox.player.model.MusicTrack
import com.melox.player.model.LyricsUiState
import com.melox.player.model.PlaybackMode
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.model.PlaybackQueueItem
import com.melox.player.model.PlaybackUiState
import com.melox.player.model.withTrackMetadata
import com.melox.player.ui.isMiuixWideLayout
import com.melox.player.ui.component.liquid.rememberCombinedBackdrop
import com.melox.player.ui.component.library.PlaybackArtworkFrame
import com.melox.player.ui.component.library.PLAYBACK_ARTWORK_SHADOW_BLUR_RADIUS
import com.melox.player.ui.component.library.TrackActionsOverlay
import com.melox.player.ui.component.library.formatDuration
import com.melox.player.ui.component.playback.BlurredArtworkBackground
import com.melox.player.ui.component.playback.DynamicFlowBackground
import com.melox.player.ui.component.playback.DynamicFlowBackgroundState
import com.melox.player.ui.component.playback.PLAYER_FULL_ARTWORK_CORNER_RADIUS
import com.melox.player.ui.component.playback.PLAYER_FULL_ARTWORK_REQUEST_SIZE
import com.melox.player.ui.component.playback.PLAYER_TRACK_ARTWORK_CROSSFADE_DURATION_MILLIS
import com.melox.player.ui.component.playback.PLAYER_TRACK_ARTWORK_CROSSFADE_EASING
import com.melox.player.ui.component.playback.rememberPlaybackArtworkResource
import com.melox.player.ui.component.playback.playerControlIconTransition
import com.melox.player.ui.component.playback.recordPlayerLayer
import com.melox.player.ui.component.playback.WeightedCrossfadeFrame
import com.melox.player.ui.component.playback.weightedCrossfadeFrames
import com.melox.player.ui.component.playback.rememberPlayerSheetVerticalDragModifier
import com.melox.player.ui.component.playback.artworkInsetRect
import com.melox.player.ui.component.playback.fittedArtworkRect
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.BasicComponent
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import com.melox.player.ui.component.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.melox.player.ui.component.overScrollVertical

@Composable
internal fun PlayerContentPager(
    pagerState: PagerState,
    lyrics: LyricsUiState,
    positionMs: () -> Long,
    positionUpdateElapsedRealtimeMs: () -> Long,
    playbackSample: (() -> PlaybackUiState)? = null,
    playbackIteration: Long,
    playbackSpeed: Float,
    previewPositionMs: () -> Long?,
    isPlaying: Boolean,
    lyricsActive: Boolean,
    onSeek: (Long) -> Unit,
    contentWidth: Dp,
    controlColor: Color,
    emphasisControlColor: Color,
    lyricsPagingEnabled: Boolean,
    lyricFontScale: Float,
    lyricFontWeight: Int,
    lyricAnimationMode: LyricAnimationMode,
    lyricBlurEnabled: Boolean,
    lyricAdvanceEnabled: Boolean = false,
    centerLyrics: Boolean,
    lyricCenterOffsetY: Dp,
    showLyricsTranslation: Boolean,
    showBottomFade: Boolean,
    resumeFollowRequestKey: Int,
    seekRequestKey: Int,
    seekPositionMs: Long,
    artworkContent: @Composable (overscrollModifier: Modifier) -> Unit,
    modifier: Modifier = Modifier,
    currentMediaId: String? = (lyrics as? LyricsUiState.Available)?.mediaId,
    activeLyricAlpha: Float = 1f,
    showLyricsRomanization: Boolean = true,
    lyricsTranslationLanguage: LyricsTranslationLanguage = LyricsTranslationLanguage.AUTO,
    playerActive: Boolean = true,
    positionDiscontinuityRevision: Long = 0L,
    lyricsBottomContent: (@Composable BoxScope.(Backdrop?) -> Unit)? = null,
    lyricsBackground: Backdrop? = null,
    lyricsBackdrop: LayerBackdrop? = null,
    artworkAlignment: Alignment = Alignment.Center,
    lyricsViewportTopInset: Dp = 0.dp,
    lyricsViewportBottomInset: Dp = 0.dp,
    controlsHiddenProgress: State<Float>? = null,
    immersiveMode: Boolean = false,
    allowPagingOutsideLyricViewport: Boolean = false,
    artworkCenterInRootY: State<Float?>? = null,
    immersiveLyricColor: Color? = null,
    retainArtworkPage: Boolean = false,
    incomingLyrics: LyricsUiState = lyrics,
) {
    // Keep both pages once the lyrics have been reached. The first artwork opening
    // can prepare its transition frame without also laying out the offscreen list.
    var keepAdjacentPage by remember(pagerState) { mutableStateOf(pagerState.currentPage == 1) }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.first { it == 1 }
        keepAdjacentPage = true
    }
    val immersiveAlpha = playerChromeAlpha(immersiveMode)
    val overscrollEffect = rememberOverscrollEffect()
    val pagerOverscroll = remember(overscrollEffect) {
        overscrollEffect?.let(::PlayerPagerOverscroll)
    }
    val eventOverscrollEffect = remember(overscrollEffect) {
        overscrollEffect?.withoutVisualEffect()
    }
    val layout = rememberPlayerLyricLayout(
        (incomingLyrics as? LyricsUiState.Available)?.takeIf { it.mediaId == currentMediaId }?.document,
        lyricFontScale, lyricFontWeight, contentWidth,
        { pagerState.layoutInfo.pageSize }, positionMs, immersiveLyricColor ?: emphasisControlColor,
        lyricAnimationMode, lyricAdvanceEnabled, showLyricsRomanization,
        warm = playerActive && lyricsPagingEnabled &&
            (lyrics === LyricsUiState.Loading || !keepAdjacentPage && !lyricsActive),
    )
    HorizontalPager(
        state = pagerState,
        userScrollEnabled = lyricsPagingEnabled,
        overscrollEffect = eventOverscrollEffect,
        modifier = modifier.clipToBounds(),
        beyondViewportPageCount = if (keepAdjacentPage || retainArtworkPage && pagerState.currentPage == 1) 1 else 0,
        verticalAlignment = Alignment.CenterVertically,
        key = { it },
    ) { page ->
        val overscrollModifier = pagerOverscroll?.run {
            Modifier.visualModifier(page == pagerState.currentPage)
        } ?: Modifier
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = if (page == 0) artworkAlignment else Alignment.Center,
        ) {
            if (page == 0) {
                artworkContent(overscrollModifier)
            } else {
                val pageVisible by remember(pagerState, page) {
                    derivedStateOf(structuralEqualityPolicy()) {
                        abs(page - pagerState.currentPage - pagerState.currentPageOffsetFraction) < 1f ||
                            pagerState.targetPage == page
                    }
                }
                val lyricBackdrop = lyricsBackdrop ?: if (lyricsBackground != null && lyricsBottomContent != null) {
                    rememberLayerBackdrop()
                } else null
                val actionBackdrop = if (lyricsBackground != null && lyricBackdrop != null) {
                    rememberCombinedBackdrop(lyricsBackground, lyricBackdrop)
                } else null
                CompositionLocalProvider(layout) {
                    SyncedLyrics(
                        activeLyricAlpha = activeLyricAlpha,
                        lyrics = lyrics,
                        currentMediaId = currentMediaId,
                        positionMs = positionMs,
                        positionUpdateElapsedRealtimeMs = positionUpdateElapsedRealtimeMs,
                        playbackSample = playbackSample,
                        playbackIteration = playbackIteration,
                        playbackSpeed = playbackSpeed,
                        previewPositionMs = if (lyricsActive) previewPositionMs else NoLyricPreview,
                        isPlaying = isPlaying,
                        active = lyricsActive && playerActive,
                        playerActive = playerActive,
                        pageVisible = pageVisible,
                        positionDiscontinuityRevision = positionDiscontinuityRevision,
                        onSeek = onSeek,
                        contentWidth = contentWidth,
                        controlColor = controlColor,
                        emphasisControlColor = emphasisControlColor,
                        immersiveLyricColor = immersiveLyricColor,
                        lyricFontScale = lyricFontScale,
                        lyricFontWeight = lyricFontWeight,
                        lyricAnimationMode = lyricAnimationMode,
                        lyricBlurEnabled = lyricBlurEnabled,
                        lyricAdvanceEnabled = lyricAdvanceEnabled,
                        centerLyrics = centerLyrics,
                        lyricCenterOffsetY = lyricCenterOffsetY,
                        artworkCenterInRootY = artworkCenterInRootY,
                        showLyricsTranslation = showLyricsTranslation,
                        showLyricsRomanization = showLyricsRomanization,
                        lyricsTranslationLanguage = lyricsTranslationLanguage,
                        showBottomFade = showBottomFade,
                        applyEdgeFade = lyricsViewportTopInset == 0.dp && lyricsViewportBottomInset == 0.dp,
                        resumeFollowRequestKey = resumeFollowRequestKey,
                        seekRequestKey = seekRequestKey,
                        seekPositionMs = seekPositionMs,
                        modifier = Modifier.fillMaxSize().then(overscrollModifier).then(
                            if (lyricBackdrop != null) Modifier.layerBackdrop(lyricBackdrop)
                            else Modifier,
                        ).then(
                            if (lyricsViewportTopInset > 0.dp || lyricsViewportBottomInset > 0.dp) {
                                Modifier.playerLyricViewport(
                                    topInset = lyricsViewportTopInset,
                                    bottomInset = lyricsViewportBottomInset,
                                    showBottomFade = showBottomFade,
                                    immersiveMode = immersiveMode,
                                    immersiveAlpha = immersiveAlpha,
                                    controlsHiddenProgress = controlsHiddenProgress,
                                    allowHorizontalSwipe = allowPagingOutsideLyricViewport,
                                )
                            } else Modifier,
                        ),
                    )
                }
                lyricsBottomContent?.invoke(this, actionBackdrop)
            }
        }
    }
}

internal fun portraitLyricsPageProgress(pagerState: PagerState): Float =
    (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)

internal fun Modifier.playerLyricViewport(
    topInset: Dp,
    bottomInset: Dp,
    showBottomFade: Boolean,
    immersiveMode: Boolean,
    immersiveAlpha: State<Float>,
    controlsHiddenProgress: State<Float>? = null,
    allowHorizontalSwipe: Boolean = false,
): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val top = topInset.toPx().coerceIn(0f, size.height)
        val controlsVisible = 1f - (controlsHiddenProgress?.value ?: 0f)
        val bottom = (size.height - bottomInset.toPx() * controlsVisible).coerceIn(top, size.height)
        val fade = lyricEdgeFadeHeights(showBottomFade).first.dp.toPx()
        val bottomFadeProgress = if (showBottomFade) controlsVisible else 0f
        fun edgeAlpha(y: Float, start: Float, end: Float, band: Float): Float {
            if (start == end || y < start || y > end) return 0f
            val enter = ((y - start) / band.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val bottomBand = band * bottomFadeProgress
            val exit = if (bottomBand > 0f) ((end - y) / bottomBand).coerceIn(0f, 1f) else 1f
            return minOf(enter, exit)
        }
        val normalBand = minOf(fade, (bottom - top) / 2f)
        val fullBand = minOf(fade, size.height / 2f)
        val stops = listOf(
            0f, top, top + normalBand, bottom - normalBand * bottomFadeProgress, bottom,
            fullBand, size.height - fullBand * bottomFadeProgress, size.height,
        ).distinct().sorted()
        val alpha = immersiveAlpha.value
        val mask = Brush.verticalGradient(
            colorStops = stops.map { y ->
                val opacity = edgeAlpha(y, top, bottom, normalBand) * (1f - alpha) +
                    edgeAlpha(y, 0f, size.height, fullBand) * alpha
                y / size.height.coerceAtLeast(1f) to Color.Black.copy(alpha = opacity)
            }.toTypedArray(),
        )
        onDrawWithContent {
            drawContent()
            drawRect(brush = mask, blendMode = BlendMode.DstIn)
        }
    }
    .pointerInput(topInset, bottomInset, immersiveMode, controlsHiddenProgress, allowHorizontalSwipe) {
        if (immersiveMode) return@pointerInput
        val top = topInset.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val controlsVisible = 1f - (controlsHiddenProgress?.value ?: 0f)
            val bottom = size.height - bottomInset.toPx() * controlsVisible
            if (down.position.y < top || down.position.y >= bottom) {
                if (allowHorizontalSwipe) {
                    // The faded margins still belong to the pager for horizontal gestures.
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes
                            .firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                        val delta = change.position - down.position
                        if (change.pressed && abs(delta.x) > abs(delta.y) &&
                            abs(delta.x) >= viewConfiguration.touchSlop
                        ) return@awaitEachGesture
                        if (!change.pressed || abs(delta.y) >= viewConfiguration.touchSlop) {
                            change.consume()
                            break
                        }
                    }
                } else down.consume()
                if (currentEvent.changes.any { it.pressed }) {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
        }
    }

@Composable
internal fun rememberRetainedLyricDocument(lyrics: LyricsUiState): LyricsUiState.Available? {
    var retained by remember { mutableStateOf<LyricsUiState.Available?>(null) }
    val available = when (lyrics) {
        is LyricsUiState.Available -> lyrics
        LyricsUiState.Loading -> retained
        LyricsUiState.Unavailable -> null
    }
    SideEffect { retained = available }
    return available
}

/** Empty lyric documents use the same placeholder as an absent document. */
internal fun lyricPagePresentation(lyrics: LyricsUiState.Available?): LyricsUiState =
    lyrics?.takeIf { available ->
        available.document.lines.any { !it.isBackground && it.displayText.isNotBlank() }
    } ?: LyricsUiState.Unavailable

// Identity intentionally distinguishes a fresh entrance after a rapid reversal.
internal class LyricContentFrame(val lyrics: LyricsUiState, val annotationsVisible: Boolean)

@Composable
internal fun rememberLyricContentFrame(lyrics: LyricsUiState, annotationsVisible: Boolean): LyricContentFrame =
    remember(lyrics, annotationsVisible) { LyricContentFrame(lyrics, annotationsVisible) }

@Composable
internal fun LyricContentTransition(
    lyrics: LyricsUiState,
    modifier: Modifier = Modifier,
    annotationsVisible: Boolean = false,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable (LyricsUiState, Boolean, Boolean) -> Unit,
) {
    val target = rememberLyricContentFrame(lyrics, annotationsVisible)
    AnimatedContent(
        targetState = target,
        modifier = modifier,
        contentAlignment = contentAlignment,
        transitionSpec = {
            val enter = lyricContentEnterSpec(fromEmpty = initialState.lyrics == LyricsUiState.Loading)
            ((fadeIn(enter) + scaleIn(enter, LYRIC_CONTENT_MIN_SCALE))
                togetherWith (fadeOut(lyricContentExitSpec()) +
                    scaleOut(lyricContentExitSpec(), LYRIC_CONTENT_MIN_SCALE))).using(null)
        },
        label = "lyricContent",
    ) { frame -> content(frame.lyrics, frame.annotationsVisible, frame === target) }
}

@Composable
internal fun rememberLyricFrameColor(
    liveColor: Color,
    immersiveColor: Color?,
    currentFrame: Boolean,
): Color {
    if (immersiveColor == null) return liveColor
    var retainedColor by remember { mutableStateOf(immersiveColor) }
    if (!currentFrame) return retainedColor
    SideEffect { retainedColor = immersiveColor }
    return immersiveColor
}

private val NoLyricPreview: () -> Long? = { null }
private val NoLyricSampleTime: () -> Long = { 0L }

@Composable
internal fun SyncedLyrics(
    lyrics: LyricsUiState,
    positionMs: () -> Long,
    positionUpdateElapsedRealtimeMs: () -> Long,
    playbackSample: (() -> PlaybackUiState)? = null,
    playbackIteration: Long,
    playbackSpeed: Float,
    previewPositionMs: () -> Long?,
    isPlaying: Boolean,
    active: Boolean,
    onSeek: (Long) -> Unit,
    contentWidth: Dp,
    controlColor: Color,
    emphasisControlColor: Color,
    lyricFontScale: Float,
    lyricFontWeight: Int,
    lyricAnimationMode: LyricAnimationMode,
    lyricBlurEnabled: Boolean,
    lyricAdvanceEnabled: Boolean = false,
    centerLyrics: Boolean,
    lyricCenterOffsetY: Dp,
    showLyricsTranslation: Boolean,
    showBottomFade: Boolean,
    resumeFollowRequestKey: Int,
    seekRequestKey: Int,
    seekPositionMs: Long,
    modifier: Modifier = Modifier,
    currentMediaId: String? = (lyrics as? LyricsUiState.Available)?.mediaId,
    activeLyricAlpha: Float = 1f,
    showLyricsRomanization: Boolean = true,
    lyricsTranslationLanguage: LyricsTranslationLanguage = LyricsTranslationLanguage.AUTO,
    playerActive: Boolean = true,
    pageVisible: Boolean = true,
    positionDiscontinuityRevision: Long = 0L,
    applyEdgeFade: Boolean = true,
    artworkCenterInRootY: State<Float?>? = null,
    immersiveLyricColor: Color? = null,
) {
    val density = LocalDensity.current
    var viewportInRoot by remember(artworkCenterInRootY) { mutableStateOf(Rect.Zero) }
    var viewportHeightPx by remember(artworkCenterInRootY) { mutableIntStateOf(0) }
    val artworkCenter = artworkCenterInRootY?.value
    val lyricAnchorOffsetY = if (artworkCenter != null && viewportInRoot.height > 0f) {
        with(density) {
            ((artworkCenter - viewportInRoot.center.y) * viewportHeightPx / viewportInRoot.height)
                .roundToInt().toDp()
        }
    } else {
        lyricCenterOffsetY
    }
    val positionedModifier = if (artworkCenterInRootY != null) {
        modifier.onGloballyPositioned { coordinates ->
            viewportInRoot = coordinates.findRootCoordinates().localBoundingBoxOf(
                sourceCoordinates = coordinates,
                clipBounds = false,
            )
            viewportHeightPx = coordinates.size.height
        }
    } else {
        modifier
    }
    val displayedLyrics = rememberRetainedLyricDocument(lyrics)
    val annotations = rememberLyricAnnotations(displayedLyrics?.document)
    val hasAnnotations = remember(annotations) { annotations?.any { it.hasAnnotations } == true }
    var browseAnchor by remember(displayedLyrics?.document) { mutableStateOf<LyricBrowseAnchor?>(null) }

    var unavailableTextLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val alignmentProgress = animateFloatAsState(
        targetValue = if (centerLyrics) 1f else 0f,
        animationSpec = playerTextAlignmentSpec(),
        label = "unavailableLyricsAlignment",
    )

    LyricContentTransition(lyricPagePresentation(displayedLyrics), positionedModifier, hasAnnotations && showLyricsRomanization,
        contentAlignment = Alignment.Center) { frame, annotated, target ->
        val available = frame as? LyricsUiState.Available
        val document = available?.document
        val current = target && frame == lyrics && currentMediaId != null && available?.mediaId == currentMediaId
        val frameColor = rememberLyricFrameColor(
            liveColor = emphasisControlColor,
            immersiveColor = immersiveLyricColor,
            currentFrame = current || target && frame == LyricsUiState.Unavailable && lyrics != LyricsUiState.Loading,
        )
        // Seed each entering layout once; ongoing drag samples must not recompose the viewport.
        val initialBrowseAnchor = remember(frame) { browseAnchor }
        if (document != null) {
            var retainedPosition by remember(frame) { mutableLongStateOf(positionMs()) }
            val followsPlayback = current && playerActive
            LaunchedEffect(frame, followsPlayback, positionMs) {
                if (followsPlayback) snapshotFlow { positionMs() }.collect { retainedPosition = it }
            }
            val renderPosition = remember(frame, followsPlayback, positionMs) {
                { if (followsPlayback) positionMs() else retainedPosition }
            }
            document.let { document ->
                Box(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LyricsView(
                        activeLyricAlpha = activeLyricAlpha,
                        document = document,
                        annotationLayout = annotated,
                        annotationFrameTarget = target,
                        initialBrowseAnchor = initialBrowseAnchor,
                        annotations = annotations.takeIf { document === displayedLyrics?.document },
                        onBrowseAnchorChange = { if (target) browseAnchor = it },
                        positionMs = renderPosition,
                        positionUpdateElapsedRealtimeMs = if (followsPlayback) positionUpdateElapsedRealtimeMs else NoLyricSampleTime,
                        playbackSample = playbackSample.takeIf { followsPlayback },
                        playbackIteration = playbackIteration,
                        playbackSpeed = playbackSpeed,
                        previewPositionMs = previewPositionMs,
                        isPlaying = isPlaying && current,
                        active = active && current,
                        // Keep the retained page in sync with transport samples while its frame loop is off.
                        playerActive = followsPlayback && pageVisible,
                        positionDiscontinuityRevision = positionDiscontinuityRevision,
                        onSeek = onSeek,
                        contentWidth = contentWidth,
                        lyricFontScale = lyricFontScale,
                        lyricFontWeight = lyricFontWeight,
                        lyricAnimationMode = lyricAnimationMode,
                        lyricBlurEnabled = lyricBlurEnabled,
                        lyricAdvanceEnabled = lyricAdvanceEnabled,
                        centerLyrics = centerLyrics,
                        centerOffsetY = lyricAnchorOffsetY,
                        showLyricsTranslation = showLyricsTranslation,
                        showLyricsRomanization = if (!target && frame == displayedLyrics) annotated && showLyricsRomanization
                            else showLyricsRomanization,
                        lyricsTranslationLanguage = lyricsTranslationLanguage,
                        showBottomFade = showBottomFade,
                        applyEdgeFade = applyEdgeFade,
                        resumeFollowRequestKey = if (current) resumeFollowRequestKey else 0,
                        seekRequestKey = if (current) seekRequestKey else 0,
                        seekPositionMs = seekPositionMs,
                        emphasisColor = frameColor,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        } else if (frame is LyricsUiState.Unavailable) {
            val lyricFontFamily = rememberLyricFontFamily(lyricFontWeight)
            // Consume viewport constraints here so Text keeps its natural line height.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.lyrics_unavailable),
                    modifier = Modifier.width(contentWidth)
                        .offset {
                            val layout = unavailableTextLayout
                            val lineOffset = layout?.let {
                                it.size.height / 2f - it.getLineBottom(0)
                            } ?: 0f
                            IntOffset(0, (lyricAnchorOffsetY.toPx() + lineOffset).roundToInt())
                        }
                        .animatedPlayerTextAlignment(unavailableTextLayout, alignmentProgress),
                    style = MiuixTheme.textStyles.title3.copy(
                        fontSize = (LYRIC_PRIMARY_FONT_SIZE_SP * lyricFontScale).sp,
                        lineHeight = (LYRIC_PRIMARY_LINE_HEIGHT_SP * lyricFontScale).sp,
                        fontFamily = lyricFontFamily,
                        fontWeight = FontWeight(lyricFontWeight.coerceIn(1, 1000)),
                        fontSynthesis = FontSynthesis.None,
                    ),
                    color = (if (immersiveLyricColor != null) frameColor else controlColor).copy(alpha = 0.72f),
                    textAlign = TextAlign.Start,
                    onTextLayout = { unavailableTextLayout = it },
                )
            }
        }
    }
}
