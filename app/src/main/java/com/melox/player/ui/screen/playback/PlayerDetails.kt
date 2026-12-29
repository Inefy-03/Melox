package com.melox.player.ui.screen.playback
import com.melox.player.ui.ProgressInfoLabel
import com.melox.player.model.MusicTrack

import android.os.Build
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.draw.scale
import com.melox.player.ui.component.playback.playPauseVisualScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.melox.player.R
import com.melox.player.model.PlaybackMode
import com.melox.player.model.PlaybackUiState
import com.melox.player.ui.component.library.formatDuration
import com.melox.player.ui.component.playback.playerControlIconTransition
import com.melox.player.ui.component.playback.PlayerTrackSkipButton
import com.melox.player.ui.component.playback.rememberPlayerControlPressFeedback
import com.melox.player.ui.component.playback.PlayerControlIconButton
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import top.yukonga.miuix.kmp.basic.IconButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.pressable

@Composable
internal fun PlayerDetails(
    contentWidth: Dp,
    playback: PlaybackUiState,
    emphasisControlColor: Color,
    onTogglePlayPause: () -> Unit,
    immersiveMode: Boolean,
    onToggleImmersiveMode: () -> Unit,
    onPrevious: () -> Boolean,
    onNext: () -> Boolean,
    onSeek: (Long) -> Unit,
    onPreviewPositionChange: (Long?) -> Unit,
    onCyclePlaybackMode: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenTrackActions: () -> Unit,
    modifier: Modifier = Modifier,
    currentTrack: MusicTrack? = null,
    playerActive: Boolean = true,
    playbackBackgroundDark: Boolean = false,
    primaryControlAlpha: Float? = null,
    primaryControlsBackdrop: Backdrop? = null,
    primaryControlsBackdropAlpha: () -> Float = { 1f },
    primaryControlsWidth: Dp = contentWidth,
    secondaryControlsWidth: Dp = contentWidth,
    spacing: PlayerVerticalSpacing = PlayerVerticalSpacing(),
    positionMs: () -> Long = { playback.positionMs },
) {
    val hasTrack = playback.currentItem != null
    val primaryControlColor = emphasisControlColor.copy(
        alpha = primaryControlAlpha ?: emphasisControlColor.alpha,
    )
    val progressIndicatorColor = emphasisControlColor.copy(alpha = 0.6f)
    val progressLabelColor = emphasisControlColor.copy(alpha = 0.6f)
    val secondaryControlColor = emphasisControlColor.copy(alpha = 0.6f)
    Box(
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PlayerProgress(
                currentTrack = currentTrack,
                playerActive = playerActive,
                playbackBackgroundDark = playbackBackgroundDark,
                positionMs = positionMs,
                durationMs = playback.durationMs,
                playbackIteration = playback.playbackIteration,
                smartTransitionId = playback.smartTransitionId,
                enabled = hasTrack,
                interactive = !immersiveMode,
                indicatorColor = progressIndicatorColor,
                labelColor = progressLabelColor,
                primaryControlSpacing = spacing.progressToPrimary,
                onSeek = onSeek,
                onPreviewPositionChange = onPreviewPositionChange,
                modifier = Modifier.width(contentWidth).zIndex(1f),
            )
            BoxWithConstraints(
                modifier = Modifier
                    .width(primaryControlsWidth)
                    .height(PLAYER_PLAY_PAUSE_TOUCH_SIZE),
            ) {
                val layout = playerPrimaryControlLayout(maxWidth)
                PlayerPrimaryControlSurface(
                    touchSize = PLAYER_SIDE_CONTROL_TOUCH_SIZE,
                    backdrop = primaryControlsBackdrop,
                    backdropAlpha = primaryControlsBackdropAlpha,
                    modifier = Modifier.align(Alignment.CenterStart).offset(x = layout.previousTouchOffset),
                ) {
                    PlayerTrackSkipButton(
                        direction = -1,
                        tint = primaryControlColor,
                        iconSize = PLAYER_SIDE_CONTROL_ICON_SIZE,
                        touchSize = PLAYER_SIDE_CONTROL_TOUCH_SIZE,
                        onClick = { hasTrack && onPrevious() },
                    )
                }
                PlayerPrimaryControlSurface(
                    touchSize = PLAYER_PLAY_PAUSE_TOUCH_SIZE,
                    backdrop = primaryControlsBackdrop,
                    backdropAlpha = primaryControlsBackdropAlpha,
                    modifier = Modifier.align(Alignment.CenterStart).offset(x = layout.playPauseTouchOffset),
                ) {
                    AnimatedPlayPauseButton(
                        playWhenReady = playback.playWhenReady,
                        tint = primaryControlColor,
                        onClick = {
                            if (hasTrack) onTogglePlayPause()
                        },
                        onLongClick = onToggleImmersiveMode,
                        onLongClickLabel = stringResource(
                            if (immersiveMode) R.string.player_immersive_mode_disable
                            else R.string.player_immersive_mode_enable,
                        ),
                    )
                }
                PlayerPrimaryControlSurface(
                    touchSize = PLAYER_SIDE_CONTROL_TOUCH_SIZE,
                    backdrop = primaryControlsBackdrop,
                    backdropAlpha = primaryControlsBackdropAlpha,
                    modifier = Modifier.align(Alignment.CenterStart).offset(x = layout.nextTouchOffset),
                ) {
                    PlayerTrackSkipButton(
                        direction = 1,
                        tint = primaryControlColor,
                        iconSize = PLAYER_SIDE_CONTROL_ICON_SIZE,
                        touchSize = PLAYER_SIDE_CONTROL_TOUCH_SIZE,
                        onClick = { hasTrack && onNext() },
                    )
                }
            }
            Spacer(Modifier.height(spacing.controlGroup))
            Row(
                modifier = Modifier
                    .width(secondaryControlsWidth)
                    .playerChromeVisibility(!immersiveMode),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlaybackModeButton(
                    mode = playback.playbackMode,
                    tint = secondaryControlColor,
                    enabled = !immersiveMode,
                    onClick = onCyclePlaybackMode,
                )
                PlayerFunctionButton(
                    onClick = onOpenSleepTimer,
                    enabled = !immersiveMode,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.TimeLapse.toImageVector(),
                        contentDescription = stringResource(R.string.playback_sleep_timer),
                        modifier = Modifier.size(28.dp),
                        tint = secondaryControlColor,
                    )
                }
                PlayerFunctionButton(
                    onClick = onOpenAudioSettings,
                    enabled = !immersiveMode,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Audio.toImageVector(),
                        contentDescription = stringResource(R.string.playback_audio_settings),
                        modifier = Modifier.size(28.dp),
                        tint = secondaryControlColor,
                    )
                }
                PlayerIconButton(
                    icon = MiuixIcons.Symbol.Playlist.toImageVector(),
                    description = stringResource(R.string.open_queue),
                    size = 28.dp,
                    tint = secondaryControlColor,
                    enabled = !immersiveMode,
                    onClick = onOpenQueue,
                )
                PlayerIconButton(
                    icon = MiuixIcons.Symbol.More.toImageVector(),
                    description = stringResource(R.string.track_actions),
                    size = 28.dp,
                    tint = secondaryControlColor,
                    enabled = !immersiveMode,
                    onClick = onOpenTrackActions,
                )
            }
        }
    }
}

@Composable
private fun PlayerPrimaryControlSurface(
    touchSize: Dp,
    backdrop: Backdrop?,
    backdropAlpha: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.size(touchSize), contentAlignment = Alignment.Center) {
        if (backdrop != null) {
            PlayerRadialControlBackdrop(
                backdrop = backdrop,
                modifier = Modifier.matchParentSize()
                    .requiredSize(touchSize + 48.dp)
                    .graphicsLayer { alpha = backdropAlpha() },
            )
        }
        content()
    }
}

@Composable
private fun PlayerRadialControlBackdrop(backdrop: Backdrop, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val mask = Brush.radialGradient(
                    0f to Color.White,
                    0.45f to Color.White,
                    1f to Color.Transparent,
                    radius = size.minDimension / 2f,
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(mask, blendMode = BlendMode.DstIn)
                }
            }
            .drawBackdrop(
                backdrop = backdrop,
                shape = { RectangleShape },
                effects = { blur(12.dp.toPx()) },
            ),
    )
}
@Composable
internal fun AnimatedPlayPauseButton(
    playWhenReady: Boolean,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    touchSize: Dp = PLAYER_PLAY_PAUSE_TOUCH_SIZE,
    iconSize: Dp = PLAYER_PLAY_PAUSE_ICON_SIZE,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    val press = rememberPlayerControlPressFeedback(enabled)
    PlayerControlIconButton(
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
        modifier = modifier.then(press.modifier),
        enabled = enabled,
        minWidth = touchSize,
        minHeight = touchSize,
    ) {
        AnimatedContent(
            modifier = Modifier.graphicsLayer {
                scaleX = press.scale.value
                scaleY = press.scale.value
            },
            targetState = playWhenReady,
            transitionSpec = { playerControlIconTransition() },
            label = "playPauseIcon",
        ) { playing ->
            Icon(
                imageVector = (if (playing) MiuixIcons.Symbol.PauseFill else MiuixIcons.Symbol.PlayFill).toImageVector(),
                contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
                modifier = Modifier.size(iconSize).scale(playPauseVisualScale(playing)),
                tint = tint,
            )
        }
    }
}

@Composable
private fun PlaybackModeButton(
    mode: PlaybackMode,
    tint: Color,
    onClick: () -> Unit,
    enabled: Boolean,
) {
    PlayerFunctionButton(
        onClick = onClick,
        enabled = enabled,
    ) {
        val (icon, description) = when (mode) {
            PlaybackMode.ORDER -> R.drawable.ic_player_repeat_all to
                R.string.playback_mode_order
            PlaybackMode.REPEAT_ONE -> R.drawable.ic_player_repeat_one to
                R.string.playback_mode_repeat_one
            PlaybackMode.RANDOM -> R.drawable.ic_player_shuffle to
                R.string.playback_mode_random
        }
        Icon(
            painter = painterResource(icon),
            contentDescription = stringResource(description),
            modifier = Modifier.size(25.dp),
            tint = tint,
        )
    }
}

private val PlayerProgressPressedHeight = 12.dp
private val PlayerProgressStartCap = RoundedCornerShape(
    topStart = CornerSize(50), topEnd = CornerSize(0),
    bottomStart = CornerSize(50), bottomEnd = CornerSize(0),
)
private val PlayerProgressEndCap = RoundedCornerShape(
    topStart = CornerSize(0), topEnd = CornerSize(50),
    bottomStart = CornerSize(0), bottomEnd = CornerSize(50),
)
private val PlayerProgressGlowOutsets = LayerOutsets(left = 52.dp, top = 44.dp, right = 52.dp, bottom = 44.dp)
private val PlayerProgressHeightSpring = spring<Dp>(dampingRatio = 0.85f, stiffness = 550f)
private val PlayerProgressGlowDurationMillis = (
    TargetBasedAnimation(
        animationSpec = PlayerProgressHeightSpring,
        typeConverter = Dp.VectorConverter,
        initialValue = PLAYER_PROGRESS_IDLE_HEIGHT,
        targetValue = PlayerProgressPressedHeight,
    ).durationNanos / 1_000_000.0
).roundToLong().toInt()

@Composable
private fun PlayerProgress(
    currentTrack: MusicTrack?,
    playerActive: Boolean,
    playbackBackgroundDark: Boolean,
    positionMs: () -> Long,
    durationMs: Long,
    playbackIteration: Long,
    smartTransitionId: Long,
    enabled: Boolean,
    interactive: Boolean,
    indicatorColor: Color,
    labelColor: Color,
    primaryControlSpacing: Dp,
    onSeek: (Long) -> Unit,
    onPreviewPositionChange: (Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val interactionEnabled = enabled && interactive && durationMs > 0L
    var seekPositionMs by remember { mutableLongStateOf(0L) }
    var isSeeking by remember { mutableStateOf(false) }
    var hiddenGlowId by remember { mutableLongStateOf(0L) }
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentOnPreviewPositionChange by rememberUpdatedState(onPreviewPositionChange)
    val currentSmartTransitionId by rememberUpdatedState(smartTransitionId)
    val currentPositionMs by rememberUpdatedState(positionMs)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val showGlow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        enabled && interactive && !isSeeking && smartTransitionId != 0L && smartTransitionId != hiddenGlowId
    val glowAlpha = animateFloatAsState(
        targetValue = if (showGlow) 1f else 0f,
        animationSpec = tween(PlayerProgressGlowDurationMillis, easing = LinearOutSlowInEasing),
        label = "smartTransitionProgressGlow",
    )
    val glow = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val context = LocalContext.current
        val painter = remember(context) { lazy { runCatching { PlayerProgressGlow(context) }.getOrNull() } }
        val glowVisible by remember(showGlow, glowAlpha) {
            derivedStateOf(structuralEqualityPolicy()) { showGlow || glowAlpha.value > 0f }
        }
        if (glowVisible) painter.value else null
    } else null
    val displayedPosition = remember(positionMs, safeDuration) {
        { if (isSeeking) seekPositionMs else positionMs().coerceIn(0L, safeDuration) }
    }
    val progress = remember(displayedPosition, safeDuration) {
        { (displayedPosition() / safeDuration.toFloat()).coerceIn(0f, 1f) }
    }
    val semanticProgress = remember(displayedPosition, safeDuration) {
        val step = (safeDuration / 100).coerceIn(1L, 1_000L)
        derivedStateOf(structuralEqualityPolicy()) {
            val position = displayedPosition()
            // Avoid invalidating accessibility for slider movements too small to announce.
            val reportedPosition = if (position >= safeDuration) safeDuration else position / step * step
            reportedPosition / safeDuration.toFloat()
        }
    }
    val unavailableTime = stringResource(R.string.player_time_unavailable)
    val indicatorHeight = animateDpAsState(
        targetValue = if (isSeeking) PlayerProgressPressedHeight else PLAYER_PROGRESS_IDLE_HEIGHT,
        animationSpec = PlayerProgressHeightSpring,
        label = "playerProgressPressedHeight",
    )
    val useIdleTrack by remember(indicatorHeight, isSeeking) {
        derivedStateOf { !isSeeking && indicatorHeight.value == PLAYER_PROGRESS_IDLE_HEIGHT }
    }
    Box(
        modifier = modifier
            .playerChromeVisibility(
                visible = interactive,
                drawingOutsets = { alpha ->
                    // The chrome fade can also place time labels outside the layer bounds.
                    if (glow != null || (alpha > 0f && alpha < 1f)) PlayerProgressGlowOutsets else LayerOutsets.Zero
                },
            )
            .fillMaxWidth()
            .height(playerProgressLayoutHeight(primaryControlSpacing)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(PLAYER_PROGRESS_TOUCH_HEIGHT)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(semanticProgress.value, 0f..1f)
                    if (interactionEnabled) {
                        setProgress { targetProgress ->
                            hiddenGlowId = currentSmartTransitionId
                            seekPositionMs = (targetProgress.coerceIn(0f, 1f).toDouble() * safeDuration).roundToLong()
                            currentOnSeek(seekPositionMs)
                            true
                        }
                    }
                }
                .pointerInput(interactionEnabled, safeDuration, rtl, playbackIteration) {
                    if (!interactionEnabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val anchorPositionMs = currentPositionMs().coerceIn(0L, safeDuration)
                        seekPositionMs = anchorPositionMs
                        isSeeking = true
                        down.consume()
                        var isDragging = false
                        var committedDrag = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed || event.changes.any { it.id != down.id && it.pressed }) break
                                val horizontalDistance = change.position.x - down.position.x
                                if (!isDragging) {
                                    val verticalDistance = abs(change.position.y - down.position.y)
                                    if (verticalDistance > abs(horizontalDistance) &&
                                        verticalDistance >= viewConfiguration.touchSlop
                                    ) break
                                    isDragging = progressGestureIsDrag(horizontalDistance, viewConfiguration.touchSlop)
                                }
                                val dragTarget = if (isDragging) {
                                    playerProgressSeekPosition(
                                        anchorPositionMs, horizontalDistance, size.width, safeDuration, rtl,
                                    )
                                } else null
                                if (!change.pressed) {
                                    val elapsed = change.uptimeMillis - down.uptimeMillis
                                    val target = dragTarget ?: if (elapsed < viewConfiguration.longPressTimeoutMillis) {
                                        playerProgressSeekPosition(
                                            if (rtl) safeDuration else 0L, down.position.x, size.width, safeDuration, rtl,
                                        )
                                    } else null
                                    change.consume()
                                    if (target != null) {
                                        hiddenGlowId = currentSmartTransitionId
                                        committedDrag = isDragging
                                        currentOnSeek(target)
                                    }
                                    break
                                }
                                if (dragTarget != null) {
                                    seekPositionMs = dragTarget
                                    currentOnPreviewPositionChange(dragTarget)
                                }
                                change.consume()
                            }
                        } finally {
                            if (!committedDrag) {
                                currentOnPreviewPositionChange(null)
                            }
                            isSeeking = false
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val foreground = if (enabled) indicatorColor else indicatorColor.copy(alpha = indicatorColor.alpha * 0.6f)
            val background = indicatorColor.copy(alpha = 0.3f)
            if (useIdleTrack) {
                // The start cap is fixed by the clip. Only move the recorded end cap on playback ticks.
                Box(
                    Modifier.fillMaxWidth()
                        .height(PLAYER_PROGRESS_IDLE_HEIGHT)
                        .background(background, CircleShape)
                        .clip(PlayerProgressStartCap),
                ) {
                    Spacer(
                        Modifier.matchParentSize()
                            .graphicsLayer {
                                val travel = (size.width - size.height).coerceAtLeast(0f)
                                translationX = (if (rtl) 1f else -1f) * travel * (1f - progress())
                            }
                            .background(foreground, PlayerProgressEndCap),
                    )
                }
            } else {
                Spacer(
                    Modifier.matchParentSize()
                        .graphicsLayer()
                        .drawBehind {
                            if (size.isEmpty()) return@drawBehind
                            val height = indicatorHeight.value.roundToPx().toFloat()
                            val top = ((size.height - height) / 2f).roundToInt().toFloat()
                            val corner = CornerRadius(height / 2f)
                            val cap = height.coerceAtMost(size.width)
                            val filled = cap + (size.width - cap) * progress()
                            drawRoundRect(background, Offset(0f, top), Size(size.width, height), corner)
                            drawRoundRect(
                                foreground,
                                Offset(if (rtl) size.width - filled else 0f, top),
                                Size(filled, height),
                                corner,
                            )
                        },
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && glow != null) {
                Spacer(
                    Modifier.matchParentSize()
                        .graphicsLayer { outsets = PlayerProgressGlowOutsets }
                        .drawBehind {
                            glow.draw(
                                scope = this,
                                progress = progress(),
                                trackHeight = indicatorHeight.value.roundToPx().toFloat(),
                                alpha = glowAlpha.value,
                                tint = indicatorColor,
                                rtl = rtl,
                            )
                        },
                )
            }
        }
        androidx.compose.ui.layout.Layout(
            modifier = Modifier.fillMaxWidth().offset(y = PLAYER_PROGRESS_LABEL_OFFSET),
            content = {
                if (enabled) {
                    PlayerElapsedTime(displayedPosition, labelColor)
                } else {
                    Text(unavailableTime, style = MiuixTheme.textStyles.footnote1, color = labelColor)
                }
                Text(
                    text = if (enabled) remember(durationMs) { formatPlayerProgressTime(durationMs) } else unavailableTime,
                    style = MiuixTheme.textStyles.footnote1,
                    color = labelColor,
                )
                Box { ProgressInfoLabel(currentTrack, labelColor, playerActive, playbackBackgroundDark) }
            },
        ) { children, constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val elapsed = children[0].measure(loose)
            val total = children[1].measure(loose)
            val width = constraints.maxWidth
            val available = (width - 2 * maxOf(elapsed.width, total.width)).coerceIn(0, (width * .6f).toInt())
            val device = children[2].measure(loose.copy(maxWidth = available))
            val height = maxOf(elapsed.height, total.height, device.height)
            layout(width, height) {
                elapsed.placeRelative(0, (height - elapsed.height) / 2)
                total.placeRelative(width - total.width, (height - total.height) / 2)
                device.place((width - device.width) / 2, (height - device.height) / 2)
            }
        }
    }
}

@Composable
private fun PlayerElapsedTime(positionMs: () -> Long, color: Color) {
    val second by remember(positionMs) {
        derivedStateOf(structuralEqualityPolicy()) { positionMs() / 1_000L }
    }
    Text(
        text = remember(second) { formatPlayerProgressTime(second * 1_000L) },
        style = MiuixTheme.textStyles.footnote1,
        color = color,
    )
}

internal fun playerProgressSeekPosition(
    anchorPositionMs: Long,
    horizontalDistancePx: Float,
    widthPx: Int,
    durationMs: Long,
    rtl: Boolean,
): Long {
    if (widthPx <= 0) return anchorPositionMs
    val fraction = horizontalDistancePx.toDouble() / widthPx
    val offset = fraction * durationMs * if (rtl) -1 else 1
    return (anchorPositionMs + offset).roundToLong().coerceIn(0L, durationMs)
}

internal fun formatPlayerProgressTime(durationMs: Long): String {
    val safeDuration = durationMs.coerceAtLeast(0L)
    val formatted = formatDuration(safeDuration)
    return if (safeDuration < 600_000L) "0$formatted" else formatted
}

@Composable
internal fun PlayerIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    tint: Color = MiuixTheme.colorScheme.onSurface,
    enabled: Boolean = true,
) {
    PlayerFunctionButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(size),
            tint = tint,
        )
    }
}

@Composable
internal fun PlayerLyricActionsRow(
    showLyricsTranslation: Boolean,
    emphasisControlColor: Color,
    onOpenLyricsSettings: () -> Unit,
    onToggleLyricsTranslation: () -> Unit,
    onOpenTranslationSettings: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    blurBackdrop: Backdrop? = null,
) {
    val secondaryControlColor = emphasisControlColor.copy(alpha = 0.6f)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerFunctionButton(
            onClick = onOpenLyricsSettings,
            blurBackdrop = blurBackdrop,
            enabled = enabled,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.EditSubtitle.toImageVector(),
                contentDescription = stringResource(R.string.player_settings_open),
                modifier = Modifier.size(28.dp),
                tint = secondaryControlColor,
            )
        }
        repeat(3) { Spacer(Modifier.width(IconButtonDefaults.MinWidth)) }
        PlayerFunctionButton(
            onClick = onToggleLyricsTranslation,
            onLongClick = onOpenTranslationSettings,
            onLongClickLabel = stringResource(R.string.lyrics_translation_open),
            enabled = enabled,
            blurBackdrop = blurBackdrop,
            modifier = Modifier.semantics {
                toggleableState = ToggleableState(showLyricsTranslation)
            },
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.Translate.toImageVector(),
                contentDescription = stringResource(R.string.lyrics_translation),
                modifier = Modifier.size(28.dp),
                tint = if (showLyricsTranslation) secondaryControlColor
                    else emphasisControlColor.copy(alpha = 0.3f),
            )
        }
    }
}

@Composable
private fun PlayerFunctionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    blurBackdrop: Backdrop? = null,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val feedback = remember { SinkFeedback() }
    Box(
        modifier = modifier.then(if (enabled) {
            Modifier.pressable(
                interactionSource = interactionSource,
                indication = feedback,
                delay = null,
            )
            .combinedClickable(
                role = Role.Button,
                interactionSource = null,
                indication = null,
                onLongClick = onLongClick,
                onLongClickLabel = onLongClickLabel,
                onClick = onClick,
            )
        } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (blurBackdrop != null) {
            PlayerRadialControlBackdrop(
                backdrop = blurBackdrop,
                modifier = Modifier.matchParentSize()
                    .requiredSize(64.dp),
            )
        }
        IconButton(onClick = onClick, enabled = false, glassEnabled = false, content = content)
    }
}
