package com.melox.player.ui.component.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import com.melox.player.model.PlaybackUiState
import com.melox.player.ui.barProgress
import kotlinx.coroutines.flow.StateFlow
import com.melox.player.model.BottomBarStyle
import com.melox.player.ui.glass.GlassShape
import com.melox.player.ui.glass.GlassShadows
import com.melox.player.ui.glass.glassShadow
import com.melox.player.ui.glass.GlassNavigationBarDefaults
import com.melox.player.ui.glass.internal.drawGlassStroke
import com.melox.player.ui.MiniPlayerChrome
import com.melox.player.ui.NORMAL_BAR_STROKE_ALPHA
import com.melox.player.ui.component.animation.InteractiveHighlight
import com.melox.player.ui.component.library.PlaybackArtworkFrame
import com.melox.player.ui.component.library.PLAYBACK_ARTWORK_SHADOW_BLUR_RADIUS
import com.melox.player.ui.component.library.playbackArtworkShadow
import com.melox.player.ui.component.library.playbackArtworkCornerRadius
import com.melox.player.ui.component.library.playbackArtworkClip
import com.melox.player.ui.component.liquid.miuixFloatingBarShadow
import com.melox.player.ui.component.liquid.miniPlayerSurface
import com.melox.player.ui.screen.playback.PORTRAIT_LYRICS_ARTWORK_CORNER_RADIUS
import com.melox.player.ui.screen.playback.toArtworkBlend
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.basic.DividerDefaults
import top.yukonga.miuix.kmp.utils.getRoundedCorner

internal fun playerSheetBarAlpha(progress: Float): Float {
    val handoff = (progress.coerceIn(0f, 1f) / PLAYER_LAYER_HANDOFF_END_PROGRESS)
        .coerceIn(0f, 1f)
    return 1f - easeOutCubic(handoff)
}

internal fun playerSheetPlaceholderArtworkAlpha(progress: Float): Float {
    val handoff = (progress.coerceIn(0f, 1f) / PLAYER_LAYER_HANDOFF_END_PROGRESS)
        .coerceIn(0f, 1f)
    return lerp(0.3f, 0.9f, easeOutCubic(handoff))
}
internal fun playerSheetMiniContentAlpha(progress: Float): Float {
    val fade = (progress.coerceIn(0f, 1f) / PLAYER_MINI_CONTENT_FADE_END_PROGRESS)
        .coerceIn(0f, 1f)
    return 1f - easeOutCubic(fade)
}

internal fun playerSheetPageAlpha(progress: Float): Float {
    return playerSheetContentAlpha(progress)
}

internal fun playerSheetBackgroundAlpha(progress: Float): Float {
    val handoff = (progress.coerceIn(0f, 1f) / PLAYER_LAYER_HANDOFF_END_PROGRESS)
        .coerceIn(0f, 1f)
    return easeInCubic(handoff)
}

internal fun playerSheetContentAlpha(progress: Float): Float {
    val fraction = (
        (progress.coerceIn(0f, 1f) - PLAYER_CONTENT_APPEAR_START_PROGRESS) /
            (PLAYER_CONTENT_APPEAR_END_PROGRESS - PLAYER_CONTENT_APPEAR_START_PROGRESS)
        ).coerceIn(0f, 1f)
    return easeInCubic(fraction)
}

internal fun playerSheetGlassVisible(progress: Float): Boolean =
    progress.coerceIn(0f, 1f) < PLAYER_LAYER_HANDOFF_END_PROGRESS

internal fun Modifier.recordPlayerLayer(
    layer: GraphicsLayer,
    drawInPlace: Boolean,
    recordingGeneration: Int = 0,
    recordInPlace: Boolean = false,
    backdrop: LayerBackdrop? = null,
    active: Boolean = true,
    onRecorded: (generation: Int, size: IntSize) -> Unit = { _, _ -> },
): Modifier = drawWithContent {
    // A resident player still measures offscreen. Only record when a frame can be used.
    if (!active && !drawInPlace && !recordInPlace) return@drawWithContent
    if (drawInPlace && !recordInPlace) {
        // Draw descendants into one target per frame across the live handoff.
        this@drawWithContent.drawContent()
    } else {
        layer.record {
            this@drawWithContent.drawContent()
        }
        if (drawInPlace) {
            // Prepare resized frames without drawing descendants into a second target.
            layer.alpha = 1f
            drawLayer(layer)
        }
        onRecorded(recordingGeneration, layer.size)
    }
}.then(
    // Capture inside the handoff recorder, including frames that are not drawn live.
    if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier,
)

internal fun Modifier.recordPlayerContentLayer(
    layer: GraphicsLayer,
    drawInPlace: Boolean,
    recordForTransition: Boolean,
    recordingGeneration: Int,
    inPlaceAlpha: (() -> Float)? = null,
    onRecorded: (generation: Int, size: IntSize) -> Unit,
): Modifier = drawWithContent {
    layer.record {
        this@drawWithContent.drawContent()
    }
    if (drawInPlace) {
        val opacity = inPlaceAlpha?.invoke() ?: 1f
        if (opacity > 0f) {
            if (recordForTransition && opacity == 1f) {
                this@drawWithContent.drawContent()
            } else {
                layer.alpha = opacity
                drawLayer(layer)
            }
        }
    }
    onRecorded(recordingGeneration, layer.size)
}

@Composable
internal fun PlayerSheetDragInputOverlay(
    transition: PlayerSheetTransitionState,
    hasItem: Boolean,
    modifier: Modifier = Modifier,
    collapsedCornerRadius: Dp = 18.dp,
    liquidGlassActive: Boolean = false,
) {
    if (!transition.sharedLayersReady || !transition.isTransitionActive) return
    val bounds = sharedContainerRect(
        transition.overlayMiniPlayerBounds,
        transition.fullPlayerBounds,
        transition.progress,
    )
    val density = LocalDensity.current
    val cornerRadii = playerSheetContainerCornerRadii(transition, collapsedCornerRadius)
    val squircleEnabled = isSquircleEnabled() && !liquidGlassActive
    val dragModifier = rememberPlayerSheetVerticalDragModifier(
        enabled = true,
        hasItem = hasItem,
        onDragStart = transition::beginFullPlayerDrag,
        onDrag = transition::dragBy,
        onDragEnd = transition::endDrag,
        onDragCancel = transition::cancelDrag,
    )
    Box(
        modifier = modifier
            .offset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
            .size(
                width = with(density) { bounds.width.toDp() },
                height = with(density) { bounds.height.toDp() },
            )
            .playerSheetHostLayer(
                hostBounds = bounds,
                inputBounds = bounds,
                miniPlayerBounds = transition.overlayMiniPlayerBounds.takeIf {
                    transition.miniPlayerAcceptsInput
                },
                inputCornerRadiusPx = with(density) { cornerRadii.topStart.dp.toPx() },
                squircleEnabled = squircleEnabled,
            )
            .then(dragModifier)
            .pointerInput(Unit) {
                // Transition snapshots are not live button targets.
                detectTapGestures { }
            },
    )
}

@Composable
internal fun PlayerSheetMiniControlsInputOverlay(
    transition: PlayerSheetTransitionState,
    hasItem: Boolean,
    normalChrome: Boolean,
    smallPlayerBar: Boolean,
    onTogglePlayPause: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!transition.sharedLayersReady || !transition.isTransitionActive ||
        transition.progress >= PLAYER_MINI_CONTENT_FADE_END_PROGRESS
    ) return
    val source = transition.overlayMiniPlayerBounds
    val content = transition.overlayMiniPlayerContentBounds
    val controls = transition.overlayMiniPlayerControlsBounds
    if (!source.isUsable() || !content.isUsable() || !controls.isUsable()) return

    val bounds = sharedContainerRect(source, transition.fullPlayerBounds, transition.progress)
    val renderedControls = sharedMiniPlayerControlsRenderRect(
        sourcePlayerBounds = source,
        animatedPlayerBounds = bounds,
        contentBounds = content,
        controlsBounds = controls,
    )
    val density = LocalDensity.current
    val miniScale = transition.overlayMiniPlayerScale
    val playOffset = miniScale * with(density) { (if (smallPlayerBar) 0.dp else (-6).dp).toPx() }
    val queueOffset = miniScale * with(density) { miniPlayerQueueOffset(normalChrome, smallPlayerBar).toPx() }
    val controlSizeDp = miniPlayerControlSize() * miniScale
    val controlSize = with(density) { controlSizeDp.toPx() }
    val currentOnTogglePlayPause by rememberUpdatedState(onTogglePlayPause)
    val currentOnOpenQueue by rememberUpdatedState(onOpenQueue)

    Box(
        modifier = modifier
            .offset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
            .size(
                width = with(density) { bounds.width.toDp() },
                height = with(density) { bounds.height.toDp() },
            )
            .graphicsLayer {
                clip = true
                shape = RectangleShape
            },
    ) {
        if (hasItem) {
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (renderedControls.left - bounds.left + playOffset).roundToInt(),
                            (renderedControls.top - bounds.top).roundToInt(),
                        )
                    }
                    .size(controlSizeDp)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { currentOnTogglePlayPause() },
                        )
                    },
            )
        }
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        (renderedControls.left - bounds.left + controlSize + queueOffset)
                            .roundToInt(),
                        (renderedControls.top - bounds.top).roundToInt(),
                    )
                }
                .size(controlSizeDp)
                .pointerInput(Unit) {
                    detectTapGestures { currentOnOpenQueue() }
                },
        )
    }
}

/**
 * Shared container overlay. Mini-player and full-player content are recorded
 * independently, then drawn inside one expanding squircle instead of fading a
 * fixed bar under a fixed screen.
 */
@Composable
internal fun PlayerSheetContentOverlay(
    transition: PlayerSheetTransitionState,
    playbackState: StateFlow<PlaybackUiState>,
    miniPlayerContentLayer: GraphicsLayer,
    fullPlayerBackgroundLayer: GraphicsLayer,
    fullPlayerContentLayer: GraphicsLayer,
    miniPlayerChrome: MiniPlayerChrome?,
    miniPlayerInteractiveHighlight: InteractiveHighlight,
    collapsedCornerRadius: Dp,
    floatingMiniPlayer: Boolean,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    immersiveArtwork: Boolean = false,
) {
    if (!transition.sharedLayersReady || !transition.isTransitionActive) return

    val progress = transition.progress
    val density = LocalDensity.current
    val contentBounds = sharedContainerRect(
        source = transition.overlayMiniPlayerBounds,
        target = transition.fullPlayerBounds,
        progress = progress,
    )
    val bounds = sharedContainerRenderRect(
        source = transition.overlayMiniPlayerBounds,
        target = transition.fullPlayerBounds,
        progress = progress,
    )
    val cornerRadii = playerSheetContainerCornerRadii(transition, collapsedCornerRadius)
    val cornerRadius = cornerRadii.topStart.dp
    val miniChromeAlpha = playerSheetBarAlpha(progress)
    val glassShape = GlassShape(
        topStart = cornerRadii.topStart.dp,
        topEnd = cornerRadii.topEnd.dp,
        bottomEnd = cornerRadii.bottomEnd.dp,
        bottomStart = cornerRadii.bottomStart.dp,
        // The default shader switches from circular to continuous corners as the pill
        // expands. Keep its outline identical to Compose's circular clipping path.
        smoothing = 0f,
    )
    val glassStroke = GlassNavigationBarDefaults.stroke()

    val glassChrome = miniPlayerChrome?.takeIf {
        playerSheetGlassVisible(progress)
    }
    val glassSurfaceModifier = if (glassChrome != null) {
        Modifier
            .miniPlayerSurface(
                cornerRadius = cornerRadius,
                style = glassChrome.style,
                glassShape = glassShape,
                showGlassStroke = glassChrome.style != BottomBarStyle.GLASS,
                backdrop = glassChrome.backdrop,
                glassBackdrop = glassChrome.glassBackdrop,
                blurActive = glassChrome.blurActive,
                liquidGlassActive = glassChrome.liquidGlassActive,
                isDark = glassChrome.isDark,
                followsNavigationBar = glassChrome.style == BottomBarStyle.NORMAL,
                floatingHighlight = glassChrome.floatingHighlight,
                highlightAlpha = miniChromeAlpha,
            )
            .then(
                if (glassChrome.liquidGlassActive && glassChrome.backdrop != null) {
                    with(miniPlayerInteractiveHighlight) {
                        Modifier.drawHighlight(
                            alpha = { miniChromeAlpha },
                            sourceScale = transition.overlayMiniPlayerScale,
                        )
                    }
                } else Modifier,
            )
            .then(
                if (glassChrome.style == BottomBarStyle.NORMAL) {
                    Modifier.squircleBorder(
                        width = DividerDefaults.Thickness,
                        color = DividerDefaults.DividerColor.copy(
                            alpha = NORMAL_BAR_STROKE_ALPHA,
                        ),
                        cornerRadius = cornerRadius,
                    )
                } else {
                    Modifier
                },
            )
    } else {
        Modifier
    }
    val frame = PlayerSheetFrame(bounds)
    Box(
        modifier = modifier
            .absoluteOffset { frame.origin }
            .size(
                width = with(density) { frame.size.width.toDp() },
                height = with(density) { frame.size.height.toDp() },
            )
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = frame.translation.x
                translationY = frame.translation.y
                scaleX = frame.scaleX
                scaleY = frame.scaleY
            }
            .then(
                if (miniPlayerChrome?.style == BottomBarStyle.GLASS) {
                    Modifier.glassShadow(glassShape, GlassShadows.Float, miniChromeAlpha)
                } else if (floatingMiniPlayer) {
                    Modifier.miuixFloatingBarShadow(
                        cornerRadius = cornerRadius,
                        isDark = isDark,
                        alpha = miniChromeAlpha,
                    )
                } else {
                    Modifier
                },
            )
            .then(
                if (miniPlayerChrome?.style == BottomBarStyle.GLASS) {
                    Modifier.clip(glassShape)
                } else if (miniPlayerChrome?.liquidGlassActive == true && miniPlayerChrome.backdrop != null) {
                    // Preserve the glass pill's outline after its material fades away.
                    if (glassChrome != null) Modifier else Modifier.clip(RoundedCornerShape(cornerRadius))
                } else {
                    Modifier.squircleClip(
                        topStart = cornerRadii.topStart.dp,
                        topEnd = cornerRadii.topEnd.dp,
                        bottomEnd = cornerRadii.bottomEnd.dp,
                        bottomStart = cornerRadii.bottomStart.dp,
                    )
                },
            )
            .then(glassSurfaceModifier)
            // Anchor progress to the moving panel, outside the split metadata and controls layers.
            .then(
                barProgress(
                    playback = playbackState,
                    cornerRadius = cornerRadii.bottomStart.dp,
                    circular = miniPlayerChrome?.style == BottomBarStyle.GLASS ||
                        (miniPlayerChrome?.liquidGlassActive == true && miniPlayerChrome.backdrop != null),
                    alpha = playerSheetMiniContentAlpha(progress),
                ),
            )
            .then(
                if (miniPlayerChrome?.style == BottomBarStyle.GLASS) {
                    Modifier.drawWithContent {
                        drawContent()
                        drawGlassStroke(glassShape, layoutDirection, glassStroke, (1f - progress).coerceIn(0f, 1f))
                    }
                } else Modifier,
            ),
    ) {
        // Recorded content already uses floating-point coordinates. Only the clip needs resizing.
        Canvas(
            modifier = Modifier.fillMaxSize().drawWithContent {
                withTransform({
                    scale(1f / frame.scaleX, 1f / frame.scaleY, pivot = Offset.Zero)
                }) { this@drawWithContent.drawContent() }
            },
        ) {
            fun drawMiniContent() {
                if (miniPlayerContentLayer.size.width <= 0 || progress >= PLAYER_MINI_CONTENT_FADE_END_PROGRESS) {
                    return
                }
                miniPlayerContentLayer.alpha = playerSheetMiniContentAlpha(progress)
                val sourceBounds = transition.overlayMiniPlayerBounds
                val contentLayerBounds = transition.overlayMiniPlayerContentBounds
                val contentOffset = if (contentLayerBounds.isUsable()) {
                    sharedMiniPlayerContentOffset(
                        sourcePlayerBounds = sourceBounds,
                        animatedPlayerBounds = contentBounds,
                        contentBounds = contentLayerBounds,
                    )
                } else {
                    Offset.Zero
                }
                val controlsBounds = transition.overlayMiniPlayerControlsBounds
                if (sourceBounds.isUsable() && controlsBounds.isUsable()) {
                    val controlsLeft = controlsBounds.left - sourceBounds.left
                    val controlsTranslationX = sharedMiniPlayerControlsTranslationX(
                        sourcePlayerBounds = sourceBounds,
                        animatedPlayerBounds = contentBounds,
                        controlsBounds = controlsBounds,
                    )
                    clipRect(right = controlsLeft) {
                        withTransform({
                            translate(
                                left = contentOffset.x,
                                top = contentOffset.y,
                            )
                            scale(
                                scaleX = transition.overlayMiniPlayerScale,
                                scaleY = transition.overlayMiniPlayerScale,
                                pivot = Offset.Zero,
                            )
                        }) {
                            drawLayer(miniPlayerContentLayer)
                        }
                    }
                    clipRect(left = controlsLeft + controlsTranslationX) {
                        withTransform({
                            translate(
                                left = contentOffset.x + controlsTranslationX,
                                top = contentOffset.y,
                            )
                            scale(
                                scaleX = transition.overlayMiniPlayerScale,
                                scaleY = transition.overlayMiniPlayerScale,
                                pivot = Offset.Zero,
                            )
                        }) {
                            drawLayer(miniPlayerContentLayer)
                        }
                    }
                } else {
                    withTransform({
                        translate(
                            left = contentOffset.x,
                            top = contentOffset.y,
                        )
                        scale(
                            scaleX = transition.overlayMiniPlayerScale,
                            scaleY = transition.overlayMiniPlayerScale,
                            pivot = Offset.Zero,
                        )
                    }) {
                        drawLayer(miniPlayerContentLayer)
                    }
                }
            }
            if (!immersiveArtwork) drawMiniContent()
            if (fullPlayerBackgroundLayer.size.width > 0 && progress > 0f) {
                val contentOffset = sharedContainerContentOffset(
                    renderBounds = bounds,
                    contentBounds = contentBounds,
                )
                val scale = contentBounds.width / fullPlayerBackgroundLayer.size.width
                fullPlayerBackgroundLayer.alpha = playerSheetBackgroundAlpha(progress)
                withTransform({
                    translate(left = contentOffset.x, top = contentOffset.y)
                    scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
                }) {
                    drawLayer(fullPlayerBackgroundLayer)
                }
            }
            if (fullPlayerContentLayer.size.width > 0 && progress > PLAYER_CONTENT_APPEAR_START_PROGRESS) {
                val contentOffset = sharedContainerContentOffset(
                    renderBounds = bounds,
                    contentBounds = contentBounds,
                )
                val scale = contentBounds.width / fullPlayerContentLayer.size.width
                fullPlayerContentLayer.alpha = playerSheetContentAlpha(progress)
                withTransform({
                    translate(left = contentOffset.x, top = contentOffset.y)
                    scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
                }) {
                    drawLayer(fullPlayerContentLayer)
                }
            }
            // Immersive artwork can still cover the entire moving panel as the mini player fades in.
            if (immersiveArtwork) drawMiniContent()
        }
    }
}

/**
 * Shared cover overlay. Landscape uses direct edge interpolation so horizontal
 * and vertical movement follow their measured start-to-end distances; portrait
 * keeps the established eased center path.
 */
@Composable
internal fun PlayerSheetArtworkOverlay(
    playback: PlaybackUiState,
    artworkState: ArtworkTransitionState<Bitmap>,
    transition: PlayerSheetTransitionState,
    collapsedCornerRadius: Dp,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    circularArtwork: Boolean = false,
    squareArtwork: Boolean = false,
    fitImmersiveLyricsArtwork: Boolean = false,
) {
    if (!enabled || playback.currentItem == null ||
        !transition.separateArtworkOverlayReady || !transition.isTransitionActive
    ) return
    val target = transition.overlayFullArtworkBounds
    val viewportBounds = transition.fullPlayerBounds
    if (!sharedArtworkTargetIsOnscreen(artworkBounds = target, viewportBounds = viewportBounds)) return

    val progress = transition.progress
    val source = transition.overlayMiniArtworkBounds
    val artworkBlend = artworkState.toArtworkBlend()
    val bitmap = artworkBlend.currentBitmap
    val placeholderArtworkAlpha = playerSheetPlaceholderArtworkAlpha(progress)
    val density = LocalDensity.current
    // 方形裁剪：圆形或"圆角矩形"都按正方形铺满封面。
    val squareClip = circularArtwork || squareArtwork
    val sourceArtworkBounds = bitmap?.let {
        playbackArtworkBounds(source, it.width, it.height, squareClip)
    }
    val sourceBounds = sourceArtworkBounds ?: source
    val trackContainerEdges = viewportBounds.width > viewportBounds.height
    val collapsedArtworkCornerRadius = bitmap?.takeUnless { squareClip }?.let {
        playbackArtworkCornerRadius(
            cornerRadius = collapsedCornerRadius,
            bitmapWidth = it.width,
            bitmapHeight = it.height,
            rectangularReduction = MINI_PLAYER_RECTANGULAR_ARTWORK_CORNER_REDUCTION,
        )
    } ?: collapsedCornerRadius
    val lyricsArtwork = transition.usesLyricsArtwork
    val immersiveLyricsArtwork = transition.usesImmersiveLyricsArtwork
    val lyricsArtworkScale = if (lyricsArtwork && !immersiveLyricsArtwork) {
        (target.width / transition.fullArtworkBounds.width).coerceIn(0.001f, 1f)
    } else 1f
    val shadowBlurRadius = PLAYBACK_ARTWORK_SHADOW_BLUR_RADIUS * lyricsArtworkScale
    val expandedArtworkCornerRadius = when {
        circularArtwork -> with(density) { (target.width / 2f).toDp() }
        lyricsArtwork -> PORTRAIT_LYRICS_ARTWORK_CORNER_RADIUS
        else -> PLAYER_FULL_ARTWORK_CORNER_RADIUS
    }
    val artworkCornerRadius = lerp(
        collapsedArtworkCornerRadius.value * transition.overlayMiniPlayerScale,
        expandedArtworkCornerRadius.value,
        progress,
    )

    fun artworkFrame(frameProgress: Float): Rect = if (lyricsArtwork) {
        sharedContainerRect(sourceBounds, target, frameProgress)
    } else {
        sharedArtworkRect(sourceBounds, target, frameProgress, trackContainerEdges)
    }

    if (immersiveLyricsArtwork && !fitImmersiveLyricsArtwork && bitmap != null) {
        // The lyric thumbnail crops to a square, while the mini player may fit a rectangular cover.
        // Interpolate both measured edges and crop into that frame without stretching the image.
        val frame = artworkFrame(progress)
        val frames = artworkBlend.frames().filterNot { it.isPlaceholder }
        val alphas = sourceOverAlphas(frames) { it.alpha }
        Box(
            modifier = modifier
                .absoluteOffset { IntOffset(frame.left.roundToInt(), frame.top.roundToInt()) }
                .size(with(density) { frame.width.toDp() }, with(density) { frame.height.toDp() })
                .playbackArtworkClip(artworkCornerRadius.dp, circular = false),
        ) {
            frames.forEachIndexed { index, entry ->
                Image(
                    bitmap = remember(entry.value) { entry.value.asImageBitmap() },
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = alphas[index] },
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                )
            }
        }
        return
    }

    if (bitmap == null) {
        val renderedBounds = artworkFrame(progress)
        val scaleX = renderedBounds.width / source.width.coerceAtLeast(1f)
        val localCornerRadius = (artworkCornerRadius / scaleX.coerceAtLeast(if (lyricsArtwork) 0.001f else 1f)).dp
        Box(
            modifier = modifier
                .absoluteOffset {
                    IntOffset(
                        source.left.roundToInt(),
                        source.top.roundToInt(),
                    )
                }
                .size(
                    with(density) { source.width.coerceAtLeast(1f).toDp() },
                )
                .graphicsLayer {
                    val frameBounds = artworkFrame(transition.progress)
                    transformOrigin = TransformOrigin(0f, 0f)
                    this.scaleX = frameBounds.width / source.width.coerceAtLeast(1f)
                    this.scaleY = frameBounds.height / source.height.coerceAtLeast(1f)
                    translationX = frameBounds.left - source.left
                    translationY = frameBounds.top - source.top
                },
        ) {
            PlaybackArtworkFrame(
                bitmap = null,
                size = with(density) { source.width.coerceAtLeast(1f).toDp() },
                cornerRadius = localCornerRadius,
                modifier = Modifier,
                contentScale = if (squareClip) ContentScale.Crop else ContentScale.Fit,
                useSquircleClip = true,
                drawArtworkShadow = !immersiveLyricsArtwork,
                artworkAlpha = if (artworkBlend.isPlaceholder) placeholderArtworkAlpha else 1f,
                artworkShadowAlpha = if (immersiveLyricsArtwork) 0f else progress,
                artworkShadowBlurRadius = if (lyricsArtwork) {
                    shadowBlurRadius * (source.width / target.width)
                } else shadowBlurRadius,
                circular = circularArtwork,
            )
        }
    } else {
        val targetBounds = target
        val targetArtworkWidth = targetBounds.width.coerceAtLeast(1f)
        val targetArtworkHeight = targetBounds.height.coerceAtLeast(1f)
        val renderedBounds = artworkFrame(progress)
        val scaleX = renderedBounds.width / targetArtworkWidth
        val localCornerRadius = (artworkCornerRadius / scaleX.coerceAtLeast(0.001f)).dp
        Box(
            modifier = modifier
                .absoluteOffset {
                    IntOffset(
                        targetBounds.left.roundToInt(),
                        targetBounds.top.roundToInt(),
                    )
                }
                .size(
                    width = with(density) { targetArtworkWidth.toDp() },
                    height = with(density) { targetArtworkHeight.toDp() },
                )
                .graphicsLayer {
                    val frameBounds = artworkFrame(transition.progress)
                    transformOrigin = TransformOrigin(0f, 0f)
                    this.scaleX = frameBounds.width / targetArtworkWidth
                    this.scaleY = frameBounds.height / targetArtworkHeight
                    translationX = frameBounds.left - targetBounds.left
                    translationY = frameBounds.top - targetBounds.top
                },
        ) {
            if (artworkBlend.flipState != null) {
                ArtworkFlipLayer(artworkBlend.flipState, Modifier.fillMaxSize(),
                    contentScale = if (squareClip) ContentScale.Crop else ContentScale.Fit) { face, blur ->
                    Image(
                        bitmap = remember(face) { face.asImageBitmap() },
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize()
                            .playbackArtworkShadow(
                                localCornerRadius,
                                if (immersiveLyricsArtwork) 0f else progress,
                                circular = circularArtwork,
                                blurRadius = shadowBlurRadius,
                            )
                            .playbackArtworkClip(localCornerRadius, circularArtwork)
                            .graphicsLayer {
                                alpha = if (artworkBlend.flipState.visibleIsPlaceholder) {
                                    placeholderArtworkAlpha
                                } else {
                                    1f
                                }
                            }
                            .then(blur),
                        contentScale = if (squareClip) ContentScale.Crop else ContentScale.Fit,
                        filterQuality = FilterQuality.High,
                    )
                }
            } else {
                val frames = artworkBlend.frames()
                val artworkLayerAlphas = sourceOverAlphas(frames) { frame ->
                    frame.alpha * if (frame.isPlaceholder) placeholderArtworkAlpha else 1f
                }
                frames.forEachIndexed { index, frame ->
                    Image(
                        bitmap = remember(frame.value) { frame.value.asImageBitmap() },
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .playbackArtworkShadow(
                                cornerRadius = localCornerRadius,
                                alpha = if (frame.isPlaceholder) {
                                    progress * placeholderArtworkAlpha
                                } else {
                                    progress
                                } * (if (lyricsArtwork) frame.alpha else 1f) *
                                    (if (immersiveLyricsArtwork) 0f else 1f),
                                circular = circularArtwork,
                                blurRadius = shadowBlurRadius,
                            )
                            .playbackArtworkClip(localCornerRadius, circularArtwork)
                            .graphicsLayer {
                                alpha = artworkLayerAlphas[index]
                            },
                        contentScale = if (squareClip) ContentScale.Crop else ContentScale.Fit,
                        filterQuality = FilterQuality.High,
                    )
                }
            }
        }
    }
}

@Composable
private fun playerSheetContainerCornerRadii(
    transition: PlayerSheetTransitionState,
    collapsedCornerRadius: Dp,
): SharedContainerCornerRadii {
    val density = LocalDensity.current
    val deviceCornerRadius = getRoundedCorner()
    val expandedCornerRadius = if (rememberPlayerWindowUsesPhysicalScreenCorners()) {
        deviceCornerRadius
    } else {
        0.dp
    }
    val sourceBounds = transition.overlayMiniPlayerBounds
    val sourceRadius = with(density) {
        sharedContainerSourceCornerRadius(
            nominalRadius = collapsedCornerRadius.value * transition.overlayMiniPlayerScale,
            sourceWidth = sourceBounds.width.toDp().value,
            sourceHeight = sourceBounds.height.toDp().value,
        )
    }
    return sharedContainerCornerRadii(
        source = SharedContainerCornerRadii.uniform(sourceRadius),
        target = SharedContainerCornerRadii.uniform(expandedCornerRadius.value),
        progress = transition.progress,
    )
}

@Composable
private fun rememberPlayerWindowUsesPhysicalScreenCorners(): Boolean {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(
        context,
        configuration.screenWidthDp,
        configuration.screenHeightDp,
    ) {
        context.playerWindowUsesPhysicalScreenCorners()
    }
}

private fun Context.playerWindowUsesPhysicalScreenCorners(): Boolean {
    val activity = findActivity() ?: return false
    if (activity.isInMultiWindowMode || activity.isInPictureInPictureMode) return false
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return true

    val currentBounds = activity.windowManager.currentWindowMetrics.bounds
    val maximumBounds = activity.windowManager.maximumWindowMetrics.bounds
    return playerWindowUsesPhysicalScreenCorners(
        currentWidth = currentBounds.width(),
        currentHeight = currentBounds.height(),
        maximumWidth = maximumBounds.width(),
        maximumHeight = maximumBounds.height(),
        isInMultiWindowMode = false,
        isInPictureInPictureMode = false,
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
