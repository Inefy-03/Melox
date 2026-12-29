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
import com.melox.player.playback.OutputKind
import com.melox.player.ui.component.library.badgeColors
import com.melox.player.ui.component.library.label
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.VideoEffects
import top.yukonga.miuix.kmp.icon.symbol.MagicClone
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.inset
import com.melox.player.ui.screen.playback.PlayerLayout
import com.melox.player.ui.screen.playback.playerLayout
import com.melox.player.ui.screen.playback.COMPACT_LANDSCAPE_ARTWORK_WEIGHT
import kotlin.math.roundToInt
import com.melox.player.ui.component.Icon
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.squircle.addSquircleRect
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melox.player.model.*
import com.melox.player.playback.Spectrum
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

internal class SpectrumMotion {
    val targets = FloatArray(Spectrum.Bands)
    val bars = FloatArray(Spectrum.Bands)
    val wave = FloatArray(Spectrum.Bands / 2)
    private val boundaries = intArrayOf(0, 29, 74, Spectrum.Bands)
    private val attack = floatArrayOf(.038f, .045f, .05f)
    private val release = floatArrayOf(.24f, .26f, .21f)
    var frame by mutableIntStateOf(0)

    private var transitionSeconds = 0f

    fun beginTransition() {
        transitionSeconds = 0f
    }

    fun decay(seconds: Float, style: SpectrumStyle) {
        val values = if (style == SpectrumStyle.BARS) bars else wave
        val remaining = (1f - seconds / .4f).coerceAtLeast(0f)
        val factor = (1f - transitionSeconds / .4f).coerceAtLeast(.0001f)
        val ratio = remaining / factor
        for (i in values.indices) values[i] *= ratio * ratio
        transitionSeconds = seconds
        frame++
    }

    fun advance(seconds: Float, style: SpectrumStyle) {
        // Ease the response of both rising and falling bands after a discontinuity.
        transitionSeconds += seconds
        val t = (transitionSeconds / .18f).coerceAtMost(1f)
        val blend = t * t * (3f - 2f * t)
        val step = seconds * blend
        if (style == SpectrumStyle.BARS) {
            // 40–250 Hz, 250–4000 Hz, then the upper octave bands.
            for (band in 0..2) {
                val first = boundaries[band]
                val end = boundaries[band + 1]
                val rise = 1f - exp(-step / attack[band])
                val fall = 1f - exp(-step / release[band])
                for (i in first until end) {
                    val delta = targets[i] - bars[i]
                    bars[i] += delta * if (delta > 0) rise else fall
                }
            }
        } else {
            smoothWave(step)
        }
        frame++
    }

    private fun smoothWave(seconds: Float) {
        val rise = 1f - exp(-seconds / .040f)
        val fall = 1f - exp(-seconds / .190f)
        for (i in wave.indices) {
            val left = targets[2 * i]
            val right = targets[2 * i + 1]
            val mean = (left + right) * .5f
            val delta = .6f * maxOf(left, right) + .4f * mean - wave[i]
            wave[i] += delta * if (delta > 0) rise else fall
        }
    }
}

internal fun spectrumBarCount(width: Dp): Int =
    ((width.value / (4.2f * 8)).roundToInt() * 8).coerceIn(64, 288)

internal fun spectrumWaveCount(width: Dp): Int {
    val points = if (width <= 400.dp) width.value / 10f else 40f + (width.value - 400f) / 27f
    return ((points / 4f).roundToInt() * 4).coerceIn(32, 72)
}

// Harmonic slopes for equally spaced Hermite samples. Flatten only at extrema or plateaus.
internal fun waveSlope(before: Float, after: Float): Float =
    if (before * after <= 0f) 0f else 2f * before * after / (before + after)

internal fun spectrumStartInset(
    layout: PlayerLayout,
    width: Float,
    safeSide: Float,
    artworkEnd: Float,
): Float {
    if (layout != PlayerLayout.COMPACT_LANDSCAPE) return 0f
    val paneEnd = safeSide + ((width - 2 * safeSide).coerceAtLeast(0f) * COMPACT_LANDSCAPE_ARTWORK_WEIGHT).roundToInt()
    return maxOf(paneEnd, artworkEnd).coerceIn(0f, width)
}

// Linear interpolation keeps every sample between its neighbors and preserves both endpoints.
internal class SpectrumMapping(sourceCount: Int, count: Int) {
    private val lower = IntArray(count)
    private val weights = FloatArray(count)
    private val values = FloatArray(count)

    init {
        for (i in values.indices) {
            val position = i * (sourceCount - 1).toFloat() / (count - 1)
            lower[i] = position.toInt().coerceAtMost(sourceCount - 2)
            weights[i] = position - lower[i]
        }
    }

    fun sample(source: FloatArray): FloatArray {
        for (i in values.indices) {
            val j = lower[i]
            values[i] = source[j] + (source[j + 1] - source[j]) * weights[i]
        }
        return values
    }
}

private fun DrawScope.drawSpectrumWave(path: Path, points: FloatArray, height: Float, brush: Brush) {
    val bottom = size.height
    val step = size.width / (points.size - 1)
    path.reset()
    path.moveTo(0f, bottom)
    var y = bottom - points[0] * height
    path.lineTo(0f, y)
    var slope = (points[1] - points[0]) * height
    for (i in 1 until points.size) {
        val delta = points[i] - points[i - 1]
        val nextSlope = if (i == points.lastIndex) delta * height
            else waveSlope(delta, points[i + 1] - points[i]) * height
        val next = bottom - points[i] * height
        val x = i * step
        path.cubicTo(
            x - 2f * step / 3f, y - slope / 3f,
            x - step / 3f, next + nextSlope / 3f,
            x, next,
        )
        y = next
        slope = nextSlope
    }
    path.lineTo(size.width, bottom)
    path.close()
    drawPath(path, brush)
}

@Composable
internal fun spectrumModifier(
    active: Boolean,
    playing: Boolean,
    discontinuity: Long,
    color: Color,
    safeStart: Dp,
    safeEnd: Dp,
    verticalInsets: Dp,
    artwork: Rect,
): Modifier {
    val style = LocalPlayerFeatures.current.spectrumStyle
    if (!active || style == SpectrumStyle.OFF) return Modifier
    val analyzer = remember { Spectrum() }
    val motion = remember(style) { SpectrumMotion() }
    // Keep receiving flushes and prebuffered PCM while paused, without running the FFT.
    DisposableEffect(analyzer) {
        Spectrum.active = analyzer
        onDispose { if (Spectrum.active === analyzer) Spectrum.active = null }
    }
    LaunchedEffect(playing, style, discontinuity) {
        if (!playing) {
            if (motion.frame == 0) return@LaunchedEffect
            delay(120)
            motion.beginTransition()
            val start = withFrameNanos { it }
            var elapsed = 0f
            while (elapsed < .4f) {
                elapsed = (withFrameNanos { it } - start) / 1e9f
                motion.decay(elapsed, style)
            }
            return@LaunchedEffect
        }
        val baseline = analyzer.sequence()
        launch(Dispatchers.Default) {
            while (isActive) {
                analyzer.analyze(wave = style == SpectrumStyle.WAVE)
                delay(25)
            }
        }
        var generation: Long? = null
        var last = withFrameNanos { it }
        while (isActive) {
            val now = withFrameNanos { it }
            val seconds = ((now - last) / 1e9f).coerceIn(0f, .05f)
            last = now
            val current = analyzer.read(motion.targets, baseline) ?: continue
            if (generation != current) {
                generation = current
                motion.beginTransition()
            }
            motion.advance(seconds, style)
        }
    }
    return Modifier.drawWithCache {
        val path = Path()
        val layout = playerLayout(size.width.toDp() - safeStart - safeEnd, size.height.toDp() - verticalInsets)
        val rtl = layoutDirection == LayoutDirection.Rtl
        val artworkEnd = when {
            artwork.isEmpty -> 0f
            rtl -> size.width - artwork.left
            else -> artwork.right
        }
        val start = spectrumStartInset(layout, size.width, maxOf(safeStart, safeEnd).toPx(), artworkEnd)
        val available = size.width - start
        val wave = style == SpectrumStyle.WAVE
        val count = if (wave) spectrumWaveCount(available.toDp()) else spectrumBarCount(available.toDp())
        val mapping = SpectrumMapping(if (wave) motion.wave.size else motion.bars.size, count)
        val spacing = available / count
        val width = spacing * .68f
        val maxHeight = 44.dp.toPx()
        val tint = color.copy(alpha = .36f)
        val fade = minOf(20.dp.toPx(), available)
        val brush = when {
            start == 0f || fade <= 0f -> SolidColor(tint)
            rtl -> Brush.horizontalGradient(listOf(tint, Color.Transparent), available - fade, available)
            else -> Brush.horizontalGradient(listOf(Color.Transparent, tint), 0f, fade)
        }
        onDrawWithContent {
            drawContent()
            if (motion.frame == 0 || available <= 0f) return@onDrawWithContent
            inset(left = if (rtl) 0f else start, right = if (rtl) start else 0f, top = 0f, bottom = 0f) {
                clipRect {
                    if (wave) {
                        drawSpectrumWave(path, mapping.sample(motion.wave), maxHeight, brush)
                    } else {
                        mapping.sample(motion.bars).forEachIndexed { i, level ->
                            val height = level * maxHeight
                            if (height > 0f) {
                                val radius = minOf(width / 2, height)
                                drawRoundRect(
                                    brush = brush,
                                    topLeft = Offset((i + .5f) * spacing - width / 2, size.height - height),
                                    size = Size(width, height + radius),
                                    cornerRadius = CornerRadius(radius),
                                )
                            }
                        }
                    }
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
            val labelColor = quality?.badgeColors(playbackBackgroundDark)?.first ?: color
            if (quality != null) {
                val symbol = when (quality) {
                    AudioQuality.RAW, AudioQuality.HI_RES -> MiuixIcons.Symbol.VideoEffects
                    AudioQuality.HQ, AudioQuality.SQ -> MiuixIcons.Symbol.MagicClone
                }
                Icon(
                    imageVector = symbol.toImageVector(),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = labelColor,
                )
                Spacer(Modifier.width(2.dp))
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
                color = labelColor,
                style = style,
                fontSize = if (quality != null) 12.sp else style.fontSize,
                fontWeight = if (quality != null) FontWeight.SemiBold else FontWeight.Medium,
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
