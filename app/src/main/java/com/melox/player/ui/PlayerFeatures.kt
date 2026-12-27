package com.melox.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.togetherWith
import com.melox.player.ui.component.glassBarVisibilityMotion
import androidx.compose.animation.core.tween
import com.melox.player.ui.component.playback.PLAYER_TRACK_ARTWORK_CROSSFADE_DURATION_MILLIS
import androidx.compose.ui.res.stringResource
import com.melox.player.R
import com.melox.player.ui.component.library.badgeColors
import com.melox.player.ui.component.library.label
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import com.melox.player.ui.screen.playback.PLAYER_HEADER_MARQUEE_SPACING_FRACTION
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.layout.layout
import com.melox.player.ui.component.library.audioFormatLabel
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.exp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.melox.player.ui.component.Icon
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.squircle.addSquircleRect
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melox.player.model.*
import kotlinx.coroutines.flow.StateFlow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LocalPlayerFeatures = compositionLocalOf { AppSettings() }

@Composable
internal fun barProgress(
    playback: StateFlow<PlaybackUiState>,
    cornerRadius: Dp,
    circular: Boolean,
    alpha: Float = 1f,
): Modifier {
    if (alpha <= 0f || !LocalPlayerFeatures.current.barProgress) return Modifier
    val state = playback.collectAsStateWithLifecycle()
    val color = MiuixTheme.colorScheme.primary.copy(alpha = alpha)
    val squircle = isSquircleEnabled() && !circular
    return Modifier.drawWithCache {
        val height = 2.dp.toPx()
        val top = size.height - height
        val outline = Path().apply {
            addSquircleRect(size.width, size.height, cornerRadius.toPx(), squircleEnabled = squircle)
        }
        // Map time to the visible top edge. Only the panel outline trims the fill.
        val slice = Path().apply { addRect(Rect(0f, top, size.width, top + 0.25f)) }
        val bounds = Path.combine(PathOperation.Intersect, outline, slice).getBounds()
        onDrawWithContent {
            drawContent()
            val item = state.value
            if (item.durationMs > 0 && item.positionMs > 0 && bounds.width > 0f) {
                val fraction = (item.positionMs.toFloat() / item.durationMs).coerceAtMost(1f)
                val radius = height / 2
                // The straight edge ends at the panel contour when playback reaches 100%.
                val capX = bounds.left + (bounds.width * fraction).coerceAtLeast(radius).coerceAtMost(bounds.width)
                clipPath(outline) {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(-radius, top),
                        size = Size(capX + height, height),
                        cornerRadius = CornerRadius(radius),
                    )
                }
            }
        }
    }
}

private sealed interface ProgressLabel {
    data class Value(val kind: ProgressInfo, val text: String, val output: OutputKind? = null) : ProgressLabel
    data class Quality(val quality: AudioQuality) : ProgressLabel
}

@Composable
internal fun ProgressInfoLabel(track: MusicTrack?, color: Color, playerActive: Boolean, playbackBackgroundDark: Boolean) {
    val kind = LocalPlayerFeatures.current.progressInfo
    val label = when (kind) {
        ProgressInfo.OFF -> null
        ProgressInfo.DEVICE -> {
            val device = rememberPlaybackDevice()
            ProgressLabel.Value(kind, device.name ?: stringResource(device.kind.fallback), device.kind)
        }
        ProgressInfo.FORMAT -> track?.audioFormatLabel()?.let { ProgressLabel.Value(kind, it) }
        ProgressInfo.BITRATE -> track?.bitrateBitsPerSecond?.takeIf { it > 0 }?.let {
            ProgressLabel.Value(kind, stringResource(R.string.song_info_bitrate_value, it / 1_000f))
        }
        ProgressInfo.SAMPLE_RATE -> track?.sampleRateHz?.takeIf { it > 0 }?.let {
            ProgressLabel.Value(kind, stringResource(R.string.song_info_sample_rate_value, it / 1_000f))
        }
        ProgressInfo.QUALITY -> remember(track) { track?.resolveAudioQuality()?.let { ProgressLabel.Quality(it) } }
    }
    AnimatedContent(
        targetState = label,
        transitionSpec = { (EnterTransition.None togetherWith ExitTransition.None).using(null) },
        contentAlignment = Alignment.Center,
        label = "progressInfo",
    ) { current ->
        if (current == null) return@AnimatedContent
        val progress = transition.animateFloat(
            transitionSpec = { tween(PLAYER_TRACK_ARTWORK_CROSSFADE_DURATION_MILLIS) },
            label = "progressInfoVisibility",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        val style = MiuixTheme.textStyles.footnote1
        val iconSize = with(LocalDensity.current) { style.fontSize.toDp() * 1.15f }
        Row(
            modifier = Modifier.glassBarVisibilityMotion(progress).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val quality = (current as? ProgressLabel.Quality)?.quality
            val value = current as? ProgressLabel.Value
            val text = quality?.label() ?: value?.text ?: return@Row
            if (quality != null) {
                Icon(
                    painter = painterResource(R.drawable.ic_audio_quality),
                    contentDescription = null,
                    modifier = Modifier.size(iconSize),
                    tint = quality.badgeColors(playbackBackgroundDark).first,
                )
                Spacer(Modifier.width(4.dp))
            } else if (value?.output != null) {
                Icon(
                    imageVector = value.output.icon.toImageVector(),
                    contentDescription = null,
                    modifier = Modifier.size(iconSize),
                    tint = color,
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text,
                modifier = Modifier.weight(1f, fill = false)
                    .progressInfoMarquee(playerActive && !transition.isRunning),
                color = color,
                style = style.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

// Extend the fade outside the resting text so neither end loses a glyph.
private fun Modifier.progressInfoMarquee(enabled: Boolean): Modifier = this
    .layout { measurable, constraints ->
        val edge = 4.dp.roundToPx()
        val child = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + 2 * edge))
        layout((child.width - 2 * edge).coerceAtLeast(0), child.height) {
            child.place(-edge, 0)
        }
    }
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val fraction = (4.dp.toPx() / size.width.coerceAtLeast(1f)).coerceAtMost(.5f)
        val mask = Brush.horizontalGradient(
            0f to Color.Transparent, fraction to Color.Black,
            1f - fraction to Color.Black, 1f to Color.Transparent,
        )
        onDrawWithContent {
            drawContent()
            drawRect(mask, blendMode = BlendMode.DstIn)
        }
    }
    .basicMarquee(
        iterations = if (enabled) 1 else 0,
        spacing = MarqueeSpacing.fractionOfContainer(PLAYER_HEADER_MARQUEE_SPACING_FRACTION),
    )
    .padding(horizontal = 4.dp)
