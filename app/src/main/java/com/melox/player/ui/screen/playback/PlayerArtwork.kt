package com.melox.player.ui.screen.playback

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.melox.player.R
import com.melox.player.data.library.ArtistGroup
import com.melox.player.data.library.displayArtistName
import com.melox.player.model.MusicTrack
import com.melox.player.model.LyricsUiState
import com.melox.player.model.LyricsDocument
import com.melox.player.model.PlaybackMode
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.model.PlaybackQueueItem
import com.melox.player.model.PlaybackUiState
import com.melox.player.model.withTrackMetadata
import com.melox.player.ui.isMiuixWideLayout
import com.melox.player.ui.component.library.PlaybackArtworkFrame
import com.melox.player.ui.component.playback.playbackArtworkBounds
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
import com.melox.player.ui.component.playback.ArtworkFlipState
import com.melox.player.ui.component.playback.ArtworkTransitionState
import com.melox.player.ui.component.playback.ArtworkFlipLayer
import com.melox.player.ui.component.playback.rememberPlaybackArtworkResource
import com.melox.player.ui.component.playback.playerControlIconTransition
import com.melox.player.ui.component.playback.recordPlayerLayer
import com.melox.player.ui.component.playback.WeightedCrossfadeFrame
import com.melox.player.ui.component.playback.rememberReadyArtworkTarget
import com.melox.player.ui.component.playback.rememberArtworkCrossfadeState
import com.melox.player.ui.component.playback.rememberArtworkFlipState
import com.melox.player.ui.component.playback.rememberPlayerSheetVerticalDragModifier
import com.melox.player.ui.component.playback.playerSheetPlaceholderArtworkAlpha
import com.melox.player.ui.component.playback.artworkInsetRect
import com.melox.player.ui.component.playback.fittedArtworkRect
import com.melox.player.ui.component.playback.lerp
import com.melox.player.ui.component.playback.portraitLyricsArtworkFrame
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.math.roundToInt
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

internal data class ArtworkBlend(
    // Observe changing fade weights only inside artwork consumers, not the player host.
    val frames: () -> List<WeightedCrossfadeFrame<Bitmap>>,
    val currentBitmap: Bitmap?,
    val flipState: ArtworkFlipState<Bitmap>? = null,
    val isPlaceholder: Boolean = false,
)

internal fun ArtworkTransitionState<Bitmap>.toArtworkBlend(): ArtworkBlend = ArtworkBlend(
    frames = { frames },
    currentBitmap = currentValue,
    flipState = flipState,
    isPlaceholder = isPlaceholderArtwork,
)

// This stateless comparison must not occupy a Compose remembered-lambda slot.
private val sameArtworkBitmap: (Bitmap, Bitmap) -> Boolean = { first, second -> first === second }

@Composable
internal fun rememberArtworkBlend(
    targetBitmap: Bitmap?,
    animate: Boolean,
    durationMillis: Int = PLAYER_TRACK_ARTWORK_CROSSFADE_DURATION_MILLIS,
    contentKey: Any? = targetBitmap,
    sameContentDurationMillis: Int? = null,
    transitionDirection: Int = 1,
    flipAnimationEnabled: Boolean = false,
    targetReady: Boolean = true,
    easing: Easing = PLAYER_TRACK_ARTWORK_CROSSFADE_EASING,
): ArtworkBlend {
    val target = rememberReadyArtworkTarget(targetBitmap, contentKey, targetReady)
    if (flipAnimationEnabled) {
        val flip = rememberArtworkFlipState(
            target = target,
            requestedContentKey = contentKey,
            targetReady = targetReady,
            animate = animate,
            direction = transitionDirection,
            durationMillis = durationMillis,
        )
        val visible = flip.visibleValue
        return ArtworkBlend(
            frames = {
                if (flip.isRunning) emptyList()
                else listOfNotNull(visible?.let { WeightedCrossfadeFrame(it, 1f) })
            },
            currentBitmap = visible,
            flipState = flip.takeIf { it.isRunning },
        )
    }
    val fade = rememberArtworkCrossfadeState(
        target = target,
        animate = animate,
        durationMillis = durationMillis,
        sameContentDurationMillis = sameContentDurationMillis,
        easing = easing,
        sameValue = sameArtworkBitmap,
    )
    return ArtworkBlend(frames = { fade.frames }, currentBitmap = fade.currentValue)
}

@Composable
internal fun PlayerArtwork(
    size: Dp,
    artworkPadding: Dp,
    artworkBlend: ArtworkBlend,
    cornerRadius: Dp,
    sharedArtworkVisible: Boolean,
    onArtworkBoundsChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier,
    onArtworkDisplaySizeChanged: (Int) -> Unit = {},
    circularArtwork: Boolean = false,
    squareArtwork: Boolean = false,
    showArtwork: Boolean = true,
    hideArtworkForPreview: Boolean = false,
    onPreview: ((Bitmap, Rect) -> Unit)? = null,
    lyricsProgress: State<Float>? = null,
    lyricsArtworkTarget: () -> Rect = { Rect.Zero },
    lyricsCoverLayer: GraphicsLayer? = null,
) {
    // 方形裁剪：圆形或"圆角矩形"都裁成正方形；默认形状保留等比边长条。
    val squareClip = circularArtwork || squareArtwork
    val resolvedContentScale = if (squareClip) ContentScale.Crop else ContentScale.Fit
    val artworkContainerSize = size + PLAYER_ARTWORK_CONTAINER_EXPANSION
    val placeholderArtworkAlpha = playerSheetPlaceholderArtworkAlpha(1f)
    // The preview replaces the image while its backdrop gradually covers the original shadow.
    val artworkVisibility = if (hideArtworkForPreview) 0f else 1f
    val artworkContentSize =
        (artworkContainerSize - artworkPadding * 2f).coerceAtLeast(0.dp)
    // The playing state expands the artwork content back to the measured size.
    // Decode for that maximum visible edge so padding motion never triggers new requests.
    val artworkDisplaySizePx = with(LocalDensity.current) { size.roundToPx() }
    SideEffect {
        onArtworkDisplaySizeChanged(artworkDisplaySizePx)
    }
    val density = LocalDensity.current
    var artworkLayoutBounds by remember { mutableStateOf(Rect.Zero) }
    var artworkWindowBounds by remember { mutableStateOf(Rect.Zero) }
    val bitmap = artworkBlend.currentBitmap?.takeUnless { artworkBlend.isPlaceholder }
    val previewAction = if (bitmap != null && onPreview != null) {
        {
            val bounds = playbackArtworkBounds(
                bounds = artworkInsetRect(artworkWindowBounds, with(density) { artworkPadding.toPx() }),
                bitmapWidth = bitmap.width,
                bitmapHeight = bitmap.height,
                circular = squareClip,
            )
            if (!bounds.isEmpty) onPreview(bitmap, bounds)
        }
    } else null
    val latestPreviewAction by rememberUpdatedState(previewAction)
    val haptics = LocalHapticFeedback.current
    val previewLabel = stringResource(R.string.artwork_preview)
    val previewModifier = if (previewAction != null) {
        Modifier.semantics {
            onLongClick(label = previewLabel) {
                latestPreviewAction?.invoke()
                true
            }
        }.pointerInput(haptics) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val longPress = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                val action = latestPreviewAction ?: return@awaitEachGesture
                longPress.consume()
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                action()
                do {
                    val event = awaitPointerEvent()
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    } else Modifier
    val artworkWindowSize = LocalWindowInfo.current.containerSize
    var boundsWindowSize by remember { mutableStateOf(artworkWindowSize) }
    fun visibleArtworkBounds(bounds: Rect): Rect {
        val inset = artworkInsetRect(bounds, with(density) { artworkPadding.toPx() })
        return artworkBlend.currentBitmap?.let {
            playbackArtworkBounds(inset, it.width, it.height, circular = squareClip)
        } ?: inset
    }
    val canRecordCover = lyricsCoverLayer != null && showArtwork &&
        boundsWindowSize == artworkWindowSize && !artworkLayoutBounds.isEmpty
    val frameCornerRadius = if (canRecordCover && !circularArtwork) {
        val progress = lyricsProgress?.value ?: 0f
        val target = if (progress > 0f) lyricsArtworkTarget() else Rect.Zero
        val source = visibleArtworkBounds(artworkLayoutBounds)
        if (target.isEmpty || source.isEmpty) cornerRadius else {
            val frame = portraitLyricsArtworkFrame(source, target, progress)
            val scale = frame.width / source.width
            val visibleRadius = lerp(cornerRadius.value, PORTRAIT_LYRICS_ARTWORK_CORNER_RADIUS.value, progress)
            (visibleRadius / scale).dp
        }
    } else cornerRadius
    val coverRecordingModifier = if (canRecordCover) Modifier.drawWithContent {
        if ((lyricsProgress?.value ?: 0f) <= 0f || lyricsArtworkTarget().isEmpty) {
            drawContent()
        } else {
            // Record before the pager and its overscroll clip. Include the artwork's shadow.
            val inset = PLAYBACK_ARTWORK_SHADOW_BLUR_RADIUS.roundToPx() * 2
            val captureSize = IntSize(
                this.size.width.roundToInt() + inset * 2,
                this.size.height.roundToInt() + inset * 2,
            )
            lyricsCoverLayer.record(size = captureSize) {
                translate(inset.toFloat(), inset.toFloat()) { this@drawWithContent.drawContent() }
            }
        }
    } else Modifier
    fun reportArtworkBounds(bounds: Rect) {
        if (!bounds.isEmpty) onArtworkBoundsChanged(visibleArtworkBounds(bounds))
    }
    SideEffect {
        if (boundsWindowSize == artworkWindowSize) reportArtworkBounds(artworkLayoutBounds)
    }
    Box(
        modifier = modifier
            .size(artworkContainerSize)
            .onGloballyPositioned { coordinates ->
                artworkWindowBounds = coordinates.boundsInWindow()
                val root = coordinates.findRootCoordinates()
                artworkLayoutBounds = if (lyricsCoverLayer == null) {
                    root.localBoundingBoxOf(coordinates, clipBounds = false)
                } else {
                    // Measure the stationary artwork slot without the pager's scrolling placement.
                    Rect(
                        root.localPositionOf(coordinates, includeMotionFrameOfReference = false),
                        Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()),
                    )
                }
                boundsWindowSize = artworkWindowSize
                reportArtworkBounds(artworkLayoutBounds)
            }
            .graphicsLayer {
                alpha = if (sharedArtworkVisible) 1f else 0f
                clip = false
            }
            .then(coverRecordingModifier)
            .then(previewModifier),
        contentAlignment = Alignment.Center,
    ) {
        if (!showArtwork) {
            // Keep the measured slot for the player layout, but omit the cover and shadow.
        } else if (artworkBlend.flipState != null) {
            ArtworkFlipLayer(artworkBlend.flipState,
                contentScale = resolvedContentScale) { face, blur ->
                val frameAlpha = if (artworkBlend.flipState.visibleIsPlaceholder) placeholderArtworkAlpha else 1f
                PlaybackArtworkFrame(
                    bitmap = face,
                    size = artworkContentSize,
                    cornerRadius = frameCornerRadius,
                    contentScale = resolvedContentScale,
                    useSquircleClip = true,
                    circular = circularArtwork,
                    drawArtworkShadow = true,
                    artworkAlpha = frameAlpha * artworkVisibility,
                    artworkShadowAlpha = frameAlpha,
                    artworkEffect = blur,
                )
            }
        } else if (artworkBlend.frames().isEmpty()) {
            val frameAlpha = if (artworkBlend.isPlaceholder) placeholderArtworkAlpha else 1f
            PlaybackArtworkFrame(
                bitmap = null,
                size = artworkContentSize,
                cornerRadius = frameCornerRadius,
                modifier = Modifier,
                contentScale = resolvedContentScale,
                useSquircleClip = true,
                circular = circularArtwork,
                drawArtworkShadow = true,
                artworkAlpha = frameAlpha * artworkVisibility,
                artworkShadowAlpha = frameAlpha,
            )
        } else {
            artworkBlend.frames().forEach { frame ->
                val frameAlpha = frame.alpha * if (frame.isPlaceholder) placeholderArtworkAlpha else 1f
                PlaybackArtworkFrame(
                    bitmap = frame.value,
                    size = artworkContentSize,
                    cornerRadius = frameCornerRadius,
                    modifier = Modifier,
                    contentScale = resolvedContentScale,
                    useSquircleClip = true,
                    circular = circularArtwork,
                    drawArtworkShadow = true,
                    artworkAlpha = frameAlpha * artworkVisibility,
                    artworkShadowAlpha = frameAlpha,
                )
            }
        }
    }
}

internal fun Modifier.drawPortraitLyricsCover(
    layer: GraphicsLayer,
    foreground: GraphicsLayer,
    progress: State<Float>,
    sourceBounds: () -> Rect,
    targetBounds: () -> Rect,
    viewportOrigin: () -> Offset,
    headerAlpha: () -> Float,
): Modifier = drawWithContent {
    val fraction = progress.value
    if (fraction <= 0f) {
        drawContent()
        return@drawWithContent
    }
    val source = sourceBounds()
    val target = targetBounds()
    if (source.isEmpty || target.isEmpty) {
        drawContent()
        return@drawWithContent
    }
    // Capture the cover from its original slot, then replay the transparent text above it.
    foreground.record { this@drawWithContent.drawContent() }
    val frame = portraitLyricsArtworkFrame(source, target, fraction)
    val coverScale = frame.width / source.width
    val center = frame.center - viewportOrigin()
    layer.alpha = lerp(1f, headerAlpha(), fraction)
    if (layer.size != IntSize.Zero) {
        withTransform({
            translate(center.x - layer.size.width * coverScale / 2f, center.y - layer.size.height * coverScale / 2f)
            scale(coverScale, coverScale, pivot = Offset.Zero)
        }) {
            drawLayer(layer)
        }
    }
    drawLayer(foreground)
}
