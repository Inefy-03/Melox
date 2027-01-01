package com.melox.player.ui.component.playback

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melox.player.R
import com.melox.player.model.BottomBarStyle
import com.melox.player.model.PlaybackQueueItem
import com.melox.player.model.PlaybackUiState
import androidx.compose.ui.draw.clip
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.squircle.rememberSquircleShape
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.glass.glassShadow
import com.melox.player.ui.MiniPlayerChrome
import com.melox.player.ui.NORMAL_BAR_STROKE_ALPHA
import com.melox.player.ui.component.animation.InteractiveHighlight
import com.melox.player.ui.component.library.PlaybackArtworkBlend
import com.melox.player.ui.screen.playback.toArtworkBlend
import com.melox.player.ui.component.liquid.miuixFloatingBarShadow
import com.melox.player.ui.component.liquid.miniPlayerSurface
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.melox.player.ui.component.Icon
import top.yukonga.miuix.kmp.basic.IconButtonDefaults
import top.yukonga.miuix.kmp.basic.DividerDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MiniPlayer(
    playback: PlaybackUiState,
    artworkState: ArtworkTransitionState<Bitmap>,
    chrome: MiniPlayerChrome,
    interactiveHighlight: InteractiveHighlight?,
    onOpen: (Float, Float) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: (restartCurrent: Boolean) -> Unit,
    willRestartOnPrevious: () -> Boolean,
    onNext: () -> Unit,
    onOpenQueue: () -> Unit,
    onPlayerDragStart: (Float, Float) -> Unit,
    onPlayerDrag: (Float, Float) -> Unit,
    onPlayerDragEnd: (Float, Float) -> Unit,
    onPlayerDragCancel: () -> Unit,
    playerContentLayer: GraphicsLayer?,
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
    progressModifier: Modifier = Modifier,
    circularArtwork: Boolean = false,
    squareArtwork: Boolean = false,
    subtitleContent: (@Composable (String?, String, TextStyle, Color, Dp) -> Unit)? = null,
) {
    val item = playback.currentItem
    val hasItem = item != null
    val isNormal = chrome.style == BottomBarStyle.NORMAL
    val isSmallFloating = chrome.usesSmallPlayerBar && !isNormal
    val isGlass = chrome.style == BottomBarStyle.GLASS
    val isGlassLayout = isGlass && !chrome.useIosLikeLayout
    val surfaceCornerRadius = chrome.cornerRadius
    val glassShape = if (isGlass) rememberSquircleShape(GlassShape(surfaceCornerRadius)) else null
    val artworkCornerRadius = chrome.artworkCornerRadius(circularArtwork)
    val normalOutlineColor = DividerDefaults.DividerColor.copy(
        alpha = NORMAL_BAR_STROKE_ALPHA,
    )
    val playerHeight = chrome.height
    val artworkSize = chrome.artworkSize
    val metadataSpacing = if (isGlassLayout) 4.dp + 4.dp * chrome.contentFraction
        else miniPlayerArtworkMetadataSpacing(isNormal, chrome.usesSmallPlayerBar)
    val controlSize = miniPlayerControlSize()
    val playPauseIconSize = 22.dp
    val controlIconSize = 28.dp
    val titleStyle = if (isGlass) {
        androidx.compose.ui.text.lerp(
            MiuixTheme.textStyles.subtitle,
            MiuixTheme.textStyles.body1,
            chrome.contentFraction,
        ).copy(fontSize = 14.sp)
    } else if (isSmallFloating) {
        MiuixTheme.textStyles.subtitle
    } else {
        MiuixTheme.textStyles.body1
    }
    val artistStyle = if (isGlass) {
        androidx.compose.ui.text.lerp(
            MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
            MiuixTheme.textStyles.footnote1,
            chrome.contentFraction,
        ).copy(fontSize = 12.sp)
    } else if (isSmallFloating) {
        MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp)
    } else {
        MiuixTheme.textStyles.footnote1
    }
    val pressEnabled = chrome.liquidGlassActive && chrome.backdrop != null
    val pressProgress = remember { Animatable(0f, 0.001f) }
    var pressed by remember { mutableStateOf(false) }
    var playerBounds by remember { mutableStateOf(Rect.Zero) }
    var contentCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val pressGrowth = with(LocalDensity.current) { 16.dp.toPx() }
    val recordLayers = !pressEnabled || recordForTransition
    val swipeState = rememberMiniPlayerSwipeState(pressEnabled, recordForTransition)
    val swipeOffsetLimit = with(LocalDensity.current) { 4.dp.toPx() }
    fun pressScale(): Float = if (pressEnabled) {
        capturedPressScale
            ?: (1f + pressGrowth / playerBounds.width.coerceAtLeast(1f) * pressProgress.value)
    } else {
        1f
    }
    fun swipeTranslationX(): Float = when {
        !pressEnabled -> 0f
        capturedSwipeTranslationX != null -> capturedSwipeTranslationX
        else -> swipeState.translationX(playerBounds.width, swipeOffsetLimit)
    }
    fun layoutBounds(coordinates: LayoutCoordinates): Rect {
        val content = contentCoordinates
        return if (content?.isAttached == true) {
            content.localBoundingBoxOf(coordinates, clipBounds = false)
                .translate(playerBounds.topLeft)
        } else {
            coordinates.boundsInRoot()
        }
    }
    LaunchedEffect(pressEnabled, pressed, capturedPressScale) {
        if (!pressEnabled) {
            pressProgress.snapTo(0f)
        } else if (capturedPressScale != null) {
            // Keep the hidden press spring at the shared container's captured size.
            pressProgress.snapTo(
                ((capturedPressScale - 1f) * playerBounds.width / pressGrowth).coerceIn(0f, 1f),
            )
        } else {
            pressProgress.animateTo(
                if (pressed) 1f else 0f,
                spring(1f, 1000f, 0.001f),
            )
        }
    }
    val pressModifier = if (pressEnabled) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                pressed = true
                try {
                    // Observe child controls and existing drags without consuming input.
                    while (awaitPointerEvent(PointerEventPass.Final).changes.any { it.pressed }) {
                        // Keep the press until the pointer is released, including during drags.
                    }
                } finally {
                    pressed = false
                    swipeState.release()
                }
            }
        }
    } else {
        Modifier
    }
    val expansionGestureModifier = rememberPlayerSheetVerticalDragModifier(
        enabled = true,
        hasItem = true,
        onDragStart = { onPlayerDragStart(pressScale(), swipeTranslationX()) },
        onDrag = { onPlayerDrag(it, pressScale()) },
        onDragEnd = { onPlayerDragEnd(it, pressScale()) },
        onDragCancel = onPlayerDragCancel,
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (isNormal) NORMAL_MINI_PLAYER_OUTER_PADDING else 0.dp)
            .padding(
                bottom = when {
                    isNormal -> NORMAL_MINI_PLAYER_OUTER_PADDING
                    // 横屏底栏：卡片贴容器底边，与导航胶囊 / 搜索钮共用同一条视觉底边。
                    chrome.cardBottomAligned -> 0.dp
                    else -> FLOATING_MINI_PLAYER_BOTTOM_PADDING
                },
            )
            .height(playerHeight)
            .onGloballyPositioned { coordinates ->
                playerBounds = coordinates.boundsInRoot()
                onPlayerBoundsChanged(playerBounds)
            }
            .then(
                if (glassShape != null && surfaceVisible) {
                    Modifier.glassShadow(glassShape, GlassShadows.Float).clip(glassShape)
                } else Modifier,
            )
            .then(pressModifier)
            .then(expansionGestureModifier)
            .clickable(
                enabled = hasItem,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onOpen(pressScale(), swipeTranslationX()) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (surfaceVisible && !pressEnabled) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .then(
                        if (isGlass || isNormal) Modifier else Modifier.miuixFloatingBarShadow(
                            cornerRadius = surfaceCornerRadius,
                        ),
                    )
                    .then(
                        if (chrome.style == BottomBarStyle.GLASS) Modifier
                        else Modifier.squircleClip(surfaceCornerRadius),
                    )
                    .miniPlayerSurface(
                        cornerRadius = surfaceCornerRadius,
                        style = chrome.style,
                        glassShape = glassShape,
                        backdrop = chrome.backdrop,
                        glassBackdrop = chrome.glassBackdrop,
                        blurActive = chrome.blurActive,
                        liquidGlassActive = chrome.liquidGlassActive,
                        isDark = chrome.isDark,
                        followsNavigationBar = isNormal,
                        floatingHighlight = chrome.floatingHighlight,
                    )
                    .then(
                        if (isNormal) Modifier.squircleBorder(
                            width = DividerDefaults.Thickness,
                            color = normalOutlineColor,
                            cornerRadius = surfaceCornerRadius,
                        ) else Modifier,
                    ),
            )
        }
        if (pressEnabled && surfaceVisible) {
            // Follow the glass press without changing its inverse backdrop sampling.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        translationX = swipeTranslationX()
                        val scale = pressScale()
                        scaleX = scale
                        scaleY = scale
                    }
                    .miuixFloatingBarShadow(surfaceCornerRadius),
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(
                    if (pressEnabled && surfaceVisible) {
                        Modifier
                            .graphicsLayer { translationX = swipeTranslationX() }
                            .miniPlayerSurface(
                                cornerRadius = surfaceCornerRadius,
                                style = chrome.style,
                                backdrop = chrome.backdrop,
                                glassBackdrop = chrome.glassBackdrop,
                                blurActive = chrome.blurActive,
                                liquidGlassActive = true,
                                isDark = chrome.isDark,
                                followsNavigationBar = isNormal,
                                floatingHighlight = chrome.floatingHighlight,
                                layerBlock = {
                                    val scale = pressScale()
                                    scaleX = scale
                                    scaleY = scale
                                },
                            )
                    } else Modifier,
                )
                .then(
                    if (pressEnabled && interactiveHighlight != null) {
                        val highlight = if (surfaceVisible) interactiveHighlight.modifier else Modifier
                        highlight.then(interactiveHighlight.trackingGestureModifier)
                    } else Modifier,
                )
                .then(progressModifier)
                .onGloballyPositioned { contentCoordinates = it },
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coordinates ->
                        onPlayerContentBoundsChanged(layoutBounds(coordinates))
                    }
                    .then(
                        if (recordLayers && playerContentLayer != null) Modifier.recordPlayerContentLayer(
                            layer = playerContentLayer,
                            drawInPlace = drawInPlace,
                            recordForTransition = recordForTransition,
                            recordingGeneration = frameRecordingGeneration,
                            inPlaceAlpha = inPlaceContentAlpha,
                            onRecorded = onLayerRecorded,
                        ) else Modifier,
                    )
                    .padding(
                        start = if (isGlassLayout) chrome.glassArtworkStartPadding(circularArtwork)
                        else miniPlayerArtworkStartPadding(isNormal, chrome.usesSmallPlayerBar, circularArtwork),
                        end = when {
                            isGlassLayout -> 7.dp
                            isSmallFloating -> 8.dp
                            chrome.usesSmallPlayerBar -> (playerHeight - controlSize) / 2
                            else -> 10.dp
                        },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(artworkSize)
                        .onGloballyPositioned { coordinates ->
                            onArtworkBoundsChanged(layoutBounds(coordinates))
                        }
                        .graphicsLayer {
                            alpha = if (sharedArtworkVisible) 1f else 0f
                        },
                ) {
                    MiniPlayerArtwork(
                        state = artworkState,
                        playerSheetProgress = playerSheetProgress,
                        size = artworkSize,
                        cornerRadius = artworkCornerRadius,
                        modifier = Modifier.fillMaxSize(),
                        circular = circularArtwork,
                        square = squareArtwork,
                    )
                }
                Spacer(modifier = Modifier.width(metadataSpacing))
                SwipeableMetadata(
                    playback = playback,
                    onPrevious = onPrevious,
                    willRestartOnPrevious = willRestartOnPrevious,
                    onNext = onNext,
                    onSwipeStart = swipeState::begin,
                    onSwipeDrag = {
                        if (pressEnabled && !recordForTransition) swipeState.dragBy(it)
                    },
                    onSwipeRelease = swipeState::release,
                    titleStyle = titleStyle,
                    artistStyle = artistStyle,
                    modifier = Modifier.weight(1f),
                    contentStartPadding = 4.dp,
                    subtitleContent = subtitleContent,
                )
                Spacer(modifier = Modifier.width(if (isNormal) 6.dp else 2.dp))
                Row(
                    // Keep the former 54 dp surface's control centers relative to its bottom edge.
                    modifier = Modifier
                        .offset(y = if (isGlassLayout) (-1).dp else 0.dp)
                        .onGloballyPositioned { coordinates ->
                            onPlayerControlsBoundsChanged(layoutBounds(coordinates))
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    val playPausePress = rememberPlayerControlPressFeedback(hasItem)
                    PlayerControlIconButton(
                        modifier = Modifier
                            .offset(x = if (isGlassLayout || chrome.usesSmallPlayerBar) 0.dp else (-6).dp)
                            .then(playPausePress.modifier),
                        enabled = hasItem,
                        onClick = onTogglePlayPause,
                        minWidth = controlSize,
                        minHeight = controlSize,
                    ) {
                        AnimatedContent(
                            modifier = Modifier.graphicsLayer {
                                scaleX = playPausePress.scale.value
                                scaleY = playPausePress.scale.value
                            },
                            targetState = playback.playWhenReady,
                            transitionSpec = { playerControlIconTransition() },
                            label = "miniPlayPauseIcon",
                        ) { playing ->
                            Icon(
                                imageVector = (if (playing) MiuixIcons.Symbol.PauseFill else MiuixIcons.Symbol.PlayFill).toImageVector(),
                                contentDescription = stringResource(
                                    if (playing) R.string.pause else R.string.play,
                                ),
                                modifier = Modifier.size(playPauseIconSize).scale(playPauseVisualScale(playing)),
                            )
                        }
                    }
                    PlayerControlIconButton(
                        modifier = Modifier.offset(x = if (isGlassLayout) 0.dp else miniPlayerQueueOffset(isNormal, chrome.usesSmallPlayerBar)),
                        onClick = onOpenQueue,
                        minWidth = controlSize,
                        minHeight = controlSize,
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Playlist.toImageVector(),
                            contentDescription = stringResource(R.string.open_queue),
                            modifier = Modifier.size(controlIconSize),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MiniPlayerPreview(
    chrome: MiniPlayerChrome,
    circularArtwork: Boolean,
    squareArtwork: Boolean,
    modifier: Modifier = Modifier,
) {
    val playback = remember { PlaybackUiState() }
    val artworkState = remember {
        ArtworkTransitionState<Bitmap>(
            initialTarget = ArtworkTarget(null, null),
            initialFlipAnimationEnabled = false,
            initialPlaceholder = true,
            sameValue = { first, second -> first === second },
        )
    }
    MiniPlayer(
        playback = playback,
        artworkState = artworkState,
        chrome = chrome,
        interactiveHighlight = null,
        onOpen = { _, _ -> },
        onTogglePlayPause = {},
        onPrevious = { _ -> },
        willRestartOnPrevious = { false },
        onNext = {},
        onOpenQueue = {},
        onPlayerDragStart = { _, _ -> },
        onPlayerDrag = { _, _ -> },
        onPlayerDragEnd = { _, _ -> },
        onPlayerDragCancel = {},
        playerContentLayer = null,
        frameRecordingGeneration = 0,
        recordForTransition = false,
        drawInPlace = true,
        inPlaceContentAlpha = null,
        surfaceVisible = true,
        sharedArtworkVisible = true,
        playerSheetProgress = { 0f },
        capturedPressScale = null,
        capturedSwipeTranslationX = null,
        onLayerRecorded = { _, _ -> },
        onPlayerBoundsChanged = {},
        onPlayerContentBoundsChanged = {},
        onPlayerControlsBoundsChanged = {},
        onArtworkBoundsChanged = {},
        modifier = modifier,
        circularArtwork = circularArtwork,
        squareArtwork = squareArtwork,
    )
}

@Composable
private fun MiniPlayerArtwork(
    state: ArtworkTransitionState<Bitmap>,
    playerSheetProgress: () -> Float,
    size: Dp,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    circular: Boolean = false,
    square: Boolean = false,
) {
    val squareClip = circular || square
    PlaybackArtworkBlend(
        blend = state.toArtworkBlend(),
        size = size,
        cornerRadius = cornerRadius,
        modifier = modifier,
        contentScale = if (squareClip) ContentScale.Crop else ContentScale.Fit,
        rectangularCornerRadiusReduction = if (squareClip) {
            0.dp
        } else {
            MINI_PLAYER_RECTANGULAR_ARTWORK_CORNER_REDUCTION
        },
        circular = circular,
        placeholderAlpha = playerSheetPlaceholderArtworkAlpha(playerSheetProgress()),
    )
}

@Composable
internal fun SwipeableMetadata(
    playback: PlaybackUiState,
    onPrevious: (restartCurrent: Boolean) -> Unit,
    willRestartOnPrevious: () -> Boolean,
    onNext: () -> Unit,
    onSwipeStart: () -> Unit,
    onSwipeDrag: (Float) -> Unit,
    onSwipeRelease: () -> Unit,
    titleStyle: TextStyle,
    artistStyle: TextStyle,
    modifier: Modifier = Modifier,
    contentStartPadding: Dp = 0.dp,
    subtitleContent: (@Composable (String?, String, TextStyle, Color, Dp) -> Unit)? = null,
) {
    val item = playback.currentItem
    val currentPlayback by rememberUpdatedState(playback)
    val currentOnPrevious by rememberUpdatedState(onPrevious)
    val currentWillRestartOnPrevious by rememberUpdatedState(willRestartOnPrevious)
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnSwipeStart by rememberUpdatedState(onSwipeStart)
    val currentOnSwipeDrag by rememberUpdatedState(onSwipeDrag)
    val currentOnSwipeRelease by rememberUpdatedState(onSwipeRelease)
    val emptyTitle = stringResource(R.string.mini_player_title)
    val emptyArtist = stringResource(R.string.mini_player_empty)
    val unknownArtist = stringResource(R.string.music_unknown_artist)
    val liveMetadata = item.toMiniPlayerMetadata(
        emptyTitle = emptyTitle,
        emptyArtist = emptyArtist,
        unknownArtist = unknownArtist,
    )
    val hapticFeedback = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var horizontalOffset by remember { mutableFloatStateOf(0f) }
    var restartOnSwipe by remember { mutableStateOf(false) }
    var thresholdHapticDirection by remember { mutableIntStateOf(0) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var contentWidth by remember { mutableFloatStateOf(1f) }
    val edgeMaskWidthPx = with(LocalDensity.current) { MiniMetadataEdgeMaskWidth.toPx() }
    val labelSpacingPx = with(LocalDensity.current) { MiniMetadataLabelSpacing.toPx() }
    var visibleMetadata by remember { mutableStateOf(liveMetadata) }
    var outgoingMetadata by remember { mutableStateOf<MiniPlayerMetadata?>(null) }
    var crossfadeProgress by remember { mutableFloatStateOf(1f) }
    val titleColor = MiuixTheme.colorScheme.onBackground
    val artistColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val previousLabel = stringResource(R.string.previous_track)
    val restartLabel = stringResource(R.string.restart_current_track)
    val nextLabel = stringResource(R.string.next_track)
    val labelStyle = MiuixTheme.textStyles.body2
    val textMeasurer = rememberTextMeasurer()
    fun labelForSwipe(offset: Float, restarts: Boolean): String = when {
        offset > 0f -> if (restarts) restartLabel else previousLabel
        offset < 0f -> nextLabel
        else -> ""
    }
    fun measureLabel(label: String): Float = if (label.isEmpty()) 0f else textMeasurer.measure(
        text = label,
        style = labelStyle,
        maxLines = 1,
        constraints = Constraints(maxWidth = contentWidth.toInt()),
    ).size.width.toFloat()

    val currentSwipeCommits by rememberUpdatedState<(Float, Boolean) -> Boolean> { offset, restarts ->
        miniMetadataSwipeCommits(
            offsetPx = offset,
            contentWidthPx = contentWidth,
            labelWidthPx = measureLabel(labelForSwipe(offset, restarts)),
            edgeMaskWidthPx = edgeMaskWidthPx,
            labelSpacingPx = labelSpacingPx,
        )
    }
    val swipeLabel = labelForSwipe(horizontalOffset, restartOnSwipe)
    val labelWidth = measureLabel(swipeLabel)
    val swipeProgress =
        (
            abs(horizontalOffset) /
                miniMetadataSwipeCommitThreshold(
                    contentWidthPx = contentWidth,
                    labelWidthPx = labelWidth,
                    edgeMaskWidthPx = edgeMaskWidthPx,
                    labelSpacingPx = labelSpacingPx,
                )
            ).coerceIn(0f, 1f)
    LaunchedEffect(liveMetadata) {
        if (liveMetadata != visibleMetadata) {
            outgoingMetadata = visibleMetadata
            crossfadeProgress = 0f
            visibleMetadata = liveMetadata
        }
        if (outgoingMetadata == null) return@LaunchedEffect
        val animation = Animatable(crossfadeProgress)
        animation.animateTo(1f, tween(MiniMetadataReturnDurationMillis)) {
            crossfadeProgress = value
        }
        crossfadeProgress = 1f
        outgoingMetadata = null
    }

    fun settleSwipe() {
        val startOffset = horizontalOffset
        settleJob = scope.launch {
            Animatable(startOffset).animateTo(0f, tween(MiniMetadataReturnDurationMillis)) {
                horizontalOffset = value
            }
            horizontalOffset = 0f
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged {
                contentWidth = it.width.toFloat().coerceAtLeast(1f)
            }
            .graphicsLayer {
                clip = true
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithCache {
                val edgeFraction = (MiniMetadataEdgeMaskWidth.toPx() / size.width.coerceAtLeast(1f))
                    .coerceIn(0f, 0.18f)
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
            .pointerInput(item?.mediaId, contentWidth) {
                if (item == null) return@pointerInput
                var swipeActive = false
                try {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            swipeActive = true
                            currentOnSwipeStart()
                            settleJob?.cancel()
                            horizontalOffset = 0f
                            thresholdHapticDirection = 0
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            currentOnSwipeDrag(dragAmount)
                            val updatedOffset =
                                (horizontalOffset + dragAmount).coerceIn(-contentWidth, contentWidth)
                            horizontalOffset = updatedOffset
                            restartOnSwipe = updatedOffset > 0f && currentWillRestartOnPrevious()
                            val currentThresholdDirection = miniMetadataSwipeThresholdDirection(
                                offsetPx = updatedOffset,
                                commits = currentSwipeCommits(updatedOffset, restartOnSwipe),
                                hasSwipeAction = currentPlayback.hasMetadataSwipeAction(updatedOffset, restartOnSwipe),
                            )
                            if (
                                shouldTriggerMiniMetadataSwipeThresholdHaptic(
                                    previousDirection = thresholdHapticDirection,
                                    currentDirection = currentThresholdDirection,
                                )
                            ) {
                                hapticFeedback.performHapticFeedback(
                                    HapticFeedbackType.GestureThresholdActivate,
                                )
                            }
                            thresholdHapticDirection = currentThresholdDirection
                        },
                        onDragEnd = {
                            swipeActive = false
                            currentOnSwipeRelease()
                            val startOffset = horizontalOffset
                            restartOnSwipe = startOffset > 0f && currentWillRestartOnPrevious()
                            if (currentSwipeCommits(startOffset, restartOnSwipe)) {
                                if (startOffset > 0f) currentOnPrevious(restartOnSwipe) else currentOnNext()
                            }
                            settleSwipe()
                            thresholdHapticDirection = 0
                        },
                        onDragCancel = {
                            swipeActive = false
                            currentOnSwipeRelease()
                            thresholdHapticDirection = 0
                            settleSwipe()
                        },
                    )
                } finally {
                    if (swipeActive) {
                        currentOnSwipeRelease()
                        settleSwipe()
                    }
                }
            },
    ) {
        if (swipeLabel.isNotEmpty()) {
            Text(
                text = swipeLabel,
                style = labelStyle,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                modifier = Modifier
                    .align(
                        if (horizontalOffset > 0f) {
                            Alignment.CenterStart
                        } else {
                            Alignment.CenterEnd
                        },
                    )
                    .graphicsLayer {
                        alpha = swipeProgress
                        translationX = if (horizontalOffset > 0f) {
                            horizontalOffset - labelWidth - labelSpacingPx
                        } else {
                            horizontalOffset + labelWidth + labelSpacingPx
                        }
                    },
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = horizontalOffset },
        ) {
            outgoingMetadata?.let { metadata ->
                MiniMetadataColumn(
                    metadata = metadata,
                    titleColor = titleColor,
                    artistColor = artistColor,
                    alpha = 1f - crossfadeProgress,
                    titleStyle = titleStyle,
                    artistStyle = artistStyle,
                    contentStartPadding = contentStartPadding,
                )
            }
            MiniMetadataColumn(
                metadata = visibleMetadata,
                titleColor = titleColor,
                artistColor = artistColor,
                alpha = if (outgoingMetadata == null) 1f else crossfadeProgress,
                titleStyle = titleStyle,
                artistStyle = artistStyle,
                contentStartPadding = contentStartPadding,
                subtitleContent = subtitleContent,
            )
        }
    }
}

private val MiniMetadataEdgeMaskWidth = 4.dp
private val MiniMetadataLabelSpacing = 12.dp
private const val MiniMetadataReturnDurationMillis = 160

internal fun miniPlayerHeight(style: BottomBarStyle, smallPlayerBar: Boolean): Dp =
    if (style == BottomBarStyle.GLASS) {
        52.dp
    } else if (style == BottomBarStyle.NORMAL) {
        if (smallPlayerBar) 54.dp else 68.dp
    } else {
        if (smallPlayerBar) 48.dp else 64.dp
    }

internal val FLOATING_MINI_PLAYER_BOTTOM_PADDING = 8.dp
internal val NORMAL_MINI_PLAYER_OUTER_PADDING = 6.dp

internal fun miniPlayerControlSize(): Dp = IconButtonDefaults.MinWidth

internal fun miniPlayerArtworkSize(normalChrome: Boolean, smallPlayerBar: Boolean): Dp = when {
    !normalChrome && smallPlayerBar -> 32.dp
    smallPlayerBar -> 36.dp
    else -> miniPlayerHeight(
        if (normalChrome) BottomBarStyle.NORMAL else BottomBarStyle.FLOATING,
        false,
    ) - 20.dp
}

internal fun miniPlayerArtworkStartPadding(
    normalChrome: Boolean,
    smallPlayerBar: Boolean,
    circular: Boolean,
): Dp =
    when {
        normalChrome -> 10.dp
        circular -> {
            val height = miniPlayerHeight(BottomBarStyle.FLOATING, smallPlayerBar)
            (height - miniPlayerArtworkSize(false, smallPlayerBar)) / 2
        }
        smallPlayerBar -> 14.dp
        else -> 16.dp
    }

internal fun miniPlayerArtworkMetadataSpacing(
    normalChrome: Boolean,
    smallPlayerBar: Boolean,
): Dp = when {
    normalChrome -> 6.dp
    smallPlayerBar -> 4.dp
    else -> 8.dp
}

internal fun miniPlayerQueueOffset(normalChrome: Boolean, smallPlayerBar: Boolean): Dp = when {
    normalChrome -> 0.dp
    smallPlayerBar -> 0.dp
    else -> (-2).dp
}

internal fun miniPlayerArtworkCornerRadius(
    normalChrome: Boolean,
    smallPlayerBar: Boolean,
    circular: Boolean = false,
): Dp =
    when {
        circular -> miniPlayerArtworkSize(normalChrome, smallPlayerBar) / 2
        normalChrome -> 7.dp
        smallPlayerBar -> 6.dp
        else -> 8.dp
    }

private data class MiniPlayerMetadata(
    val mediaId: String?,
    val title: String,
    val artist: String,
)

@Composable
private fun MiniMetadataColumn(
    metadata: MiniPlayerMetadata,
    titleColor: Color,
    artistColor: Color,
    alpha: Float,
    titleStyle: TextStyle,
    artistStyle: TextStyle,
    contentStartPadding: Dp,
    subtitleContent: (@Composable (String?, String, TextStyle, Color, Dp) -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { this.alpha = alpha },
    ) {
        Text(
            text = metadata.title,
            modifier = Modifier.padding(start = contentStartPadding),
            style = titleStyle,
            color = titleColor,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Start,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitleContent != null) {
            subtitleContent(metadata.mediaId, metadata.artist, artistStyle, artistColor, contentStartPadding)
        } else {
            Text(
                text = metadata.artist,
                modifier = Modifier.padding(start = contentStartPadding),
                style = artistStyle,
                color = artistColor,
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun PlaybackQueueItem?.toMiniPlayerMetadata(
    emptyTitle: String,
    emptyArtist: String,
    unknownArtist: String,
): MiniPlayerMetadata = if (this == null) {
    MiniPlayerMetadata(
        mediaId = null,
        title = emptyTitle,
        artist = emptyArtist,
    )
} else {
    MiniPlayerMetadata(
        mediaId = mediaId,
        title = title,
        artist = artist ?: unknownArtist,
    )
}

internal fun PlaybackUiState.hasMetadataSwipeAction(offset: Float, restartsTrack: Boolean): Boolean {
    val currentMediaId = currentItem?.mediaId ?: return false
    if (offset == 0f) return false
    if (offset > 0f && restartsTrack) return true
    val targetIndex = if (offset > 0f) {
        (currentIndex - 1 + queue.size) % queue.size
    } else {
        (currentIndex + 1) % queue.size
    }
    return queue.getOrNull(targetIndex)?.mediaId != currentMediaId
}

internal fun miniMetadataSwipeCommitThreshold(
    contentWidthPx: Float,
    labelWidthPx: Float,
    edgeMaskWidthPx: Float,
    labelSpacingPx: Float,
): Float {
    val visibleLabelWidth = if (labelWidthPx > 0f) {
        labelWidthPx
    } else {
        contentWidthPx * 0.24f
    }
    return max(
        visibleLabelWidth + edgeMaskWidthPx + labelSpacingPx,
        1f,
    ).coerceAtMost(contentWidthPx.coerceAtLeast(1f))
}

internal fun miniMetadataSwipeCommits(
    offsetPx: Float,
    contentWidthPx: Float,
    labelWidthPx: Float,
    edgeMaskWidthPx: Float,
    labelSpacingPx: Float,
): Boolean = abs(offsetPx) >= miniMetadataSwipeCommitThreshold(
    contentWidthPx = contentWidthPx,
    labelWidthPx = labelWidthPx,
    edgeMaskWidthPx = edgeMaskWidthPx,
    labelSpacingPx = labelSpacingPx,
)

internal fun miniMetadataSwipeThresholdDirection(
    offsetPx: Float,
    commits: Boolean,
    hasSwipeAction: Boolean,
): Int = when {
    !commits || !hasSwipeAction -> 0
    offsetPx > 0f -> 1
    offsetPx < 0f -> -1
    else -> 0
}

internal fun shouldTriggerMiniMetadataSwipeThresholdHaptic(
    previousDirection: Int,
    currentDirection: Int,
): Boolean = currentDirection != 0 && currentDirection != previousDirection
