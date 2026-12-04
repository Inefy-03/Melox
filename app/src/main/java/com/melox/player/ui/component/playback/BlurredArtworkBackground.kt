package com.melox.player.ui.component.playback

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.melox.player.ui.component.library.createArtworkCacheKey
import com.melox.player.ui.component.library.canRetainArtworkInMemory
import com.melox.player.util.blurBitmapWithBoxPasses
import java.util.WeakHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.random.Random

internal const val PLAYBACK_BACKGROUND_BLUR_SIZE_PX = 128
private const val PLAYBACK_BACKGROUND_BLUR_RADIUS = 25
private const val KEN_BURNS_TRANSITION_DURATION_MILLIS = 12_000
private const val BLURRED_ARTWORK_CACHE_SCHEMA_VERSION = 2
private const val BLURRED_ARTWORK_BACKGROUND_SATURATION = 1.5f
private const val BLURRED_ARTWORK_BACKGROUND_OVERLAY_COLOR = 0x4D000000
private val MissingArtworkBackgroundColor = Color(0xFF242424)
private val blurredArtworkMemoryCache = WeakHashMap<Bitmap, Bitmap>()

private data class BlurredArtworkLayer(
    val key: String,
    val blurredArtwork: Bitmap,
)

internal fun trimBlurredArtworkMemoryCache() {
    synchronized(blurredArtworkMemoryCache) { blurredArtworkMemoryCache.clear() }
}

private data class BlurredArtworkLayerBlend(
    val frames: List<WeightedCrossfadeFrame<BlurredArtworkLayer>>,
    val currentLayer: BlurredArtworkLayer?,
)

internal data class KenBurnsFrame(
    val scale: Float,
    val horizontalBias: Float,
    val verticalBias: Float,
)

@Composable
internal fun BlurredArtworkBackground(
    resource: PlaybackArtworkResource,
    animate: Boolean,
    modifier: Modifier = Modifier,
    animateArtworkTransition: Boolean = true,
) {
    val targetLayer = remember(resource.blurredCacheKey, resource.blurredArtwork) {
        resource.blurredArtwork?.let { bitmap ->
            BlurredArtworkLayer(
                key = resource.blurredCacheKey,
                blurredArtwork = bitmap,
            )
        }
    }
    val layerBlend = rememberBlurredArtworkLayerBlend(
        targetLayer = targetLayer,
        animateTransition = animateArtworkTransition,
    )
    Box(
        modifier = modifier
            .background(MissingArtworkBackgroundColor)
            .clipToBounds(),
    ) {
        MovingBlurredArtworkLayer(
            layerBlend = layerBlend,
            animate = animate,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun MovingBlurredArtworkLayer(
    layerBlend: BlurredArtworkLayerBlend,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val animationKey = layerBlend.currentLayer?.key ?: layerBlend.frames.lastOrNull()?.value?.key
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val animationEnabled = animate &&
        animationKey != null &&
        lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val phase = remember(animationKey) { Animatable(0f) }
    var segmentIndex by remember(animationKey) { mutableIntStateOf(0) }

    LaunchedEffect(animationEnabled, animationKey) {
        if (!animationEnabled) return@LaunchedEffect
        while (true) {
            val remainingDuration =
                (KEN_BURNS_TRANSITION_DURATION_MILLIS * (1f - phase.value))
                    .roundToInt()
                    .coerceAtLeast(1)
            phase.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = remainingDuration,
                    easing = LinearEasing,
                ),
            )
            segmentIndex += 1
            phase.snapTo(0f)
        }
    }

    val startFrame = remember(animationKey, segmentIndex) {
        createKenBurnsFrame(animationKey.orEmpty(), segmentIndex)
    }
    val endFrame = remember(animationKey, segmentIndex) {
        createKenBurnsFrame(animationKey.orEmpty(), segmentIndex + 1)
    }
    val layerAlphas = sourceOverAlphas(layerBlend.frames) { it.alpha }
    Box(modifier = modifier) {
        layerBlend.frames.forEachIndexed { index, blendFrame ->
            MovingArtworkImage(
                bitmap = blendFrame.value.blurredArtwork,
                frame = {
                    interpolateKenBurnsFrame(
                        start = startFrame,
                        end = endFrame,
                        progress = accelerateDecelerate(phase.value),
                    )
                },
                alpha = layerAlphas[index],
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun MovingArtworkImage(
    bitmap: Bitmap,
    frame: () -> KenBurnsFrame,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    val painter = remember(bitmap) {
        BitmapPainter(
            image = bitmap.asImageBitmap(),
            filterQuality = FilterQuality.Low,
        )
    }
    Image(
        painter = painter,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.graphicsLayer {
            val currentFrame = frame()
            scaleX = currentFrame.scale
            scaleY = currentFrame.scale
            translationX = currentFrame.horizontalBias * size.width * (currentFrame.scale - 1f) * 0.5f
            translationY = currentFrame.verticalBias * size.height * (currentFrame.scale - 1f) * 0.5f
            this.alpha = alpha.coerceIn(0f, 1f)
        },
    )
}

internal fun createBlurredArtworkLayerKey(
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
): String {
    val artworkKey = createArtworkCacheKey(
        contentUri = contentUri,
        dateModifiedEpochSeconds = dateModifiedEpochSeconds,
        fileSizeBytes = fileSizeBytes,
        targetSizePx = PLAYBACK_BACKGROUND_BLUR_SIZE_PX,
    )
    return buildString {
        append(artworkKey)
        append("|playback-blur|")
        append(BLURRED_ARTWORK_CACHE_SCHEMA_VERSION)
        append('|')
        append(PLAYBACK_BACKGROUND_BLUR_SIZE_PX)
        append('|')
        append(PLAYBACK_BACKGROUND_BLUR_RADIUS)
    }
}

@Composable
private fun rememberBlurredArtworkLayerBlend(
    targetLayer: BlurredArtworkLayer?,
    animateTransition: Boolean,
): BlurredArtworkLayerBlend {
    var startingFrames by remember {
        mutableStateOf<List<WeightedCrossfadeFrame<BlurredArtworkLayer>>>(emptyList())
    }
    var currentLayer by remember { mutableStateOf(targetLayer) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(targetLayer?.key, animateTransition) {
        if (targetLayer?.key == currentLayer?.key && progress.value >= 1f) {
            return@LaunchedEffect
        }
        if (!animateTransition) {
            startingFrames = emptyList()
            currentLayer = targetLayer
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        startingFrames = weightedCrossfadeFrames(
            startingFrames = startingFrames,
            currentValue = currentLayer,
            progress = progress.value,
            sameValue = { first, second -> first.key == second.key },
        )
        currentLayer = targetLayer
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = PLAYBACK_BACKGROUND_TRANSITION_DURATION_MILLIS,
                easing = PLAYER_TRACK_ARTWORK_CROSSFADE_EASING,
            ),
        )
        startingFrames = emptyList()
    }

    return BlurredArtworkLayerBlend(
        frames = weightedCrossfadeFrames(
            startingFrames = startingFrames,
            currentValue = currentLayer,
            progress = progress.value,
            sameValue = { first, second -> first.key == second.key },
        ),
        currentLayer = currentLayer,
    )
}

internal fun createBlurredArtwork(source: Bitmap): Bitmap {
    synchronized(blurredArtworkMemoryCache) {
        blurredArtworkMemoryCache[source]
    }?.let { return it }

    val sampled = Bitmap.createBitmap(
        PLAYBACK_BACKGROUND_BLUR_SIZE_PX,
        PLAYBACK_BACKGROUND_BLUR_SIZE_PX,
        Bitmap.Config.ARGB_8888,
    )
    val sourceSize = minOf(source.width, source.height)
    val sourceLeft = (source.width - sourceSize) / 2
    val sourceTop = (source.height - sourceSize) / 2
    val artworkPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix().apply {
                setSaturation(BLURRED_ARTWORK_BACKGROUND_SATURATION)
            },
        )
    }
    Canvas(sampled).apply {
        drawBitmap(
            source,
            Rect(sourceLeft, sourceTop, sourceLeft + sourceSize, sourceTop + sourceSize),
            RectF(
                0f,
                0f,
                PLAYBACK_BACKGROUND_BLUR_SIZE_PX.toFloat(),
                PLAYBACK_BACKGROUND_BLUR_SIZE_PX.toFloat(),
            ),
            artworkPaint,
        )
        drawColor(BLURRED_ARTWORK_BACKGROUND_OVERLAY_COLOR, PorterDuff.Mode.OVERLAY)
        drawColor(BLURRED_ARTWORK_BACKGROUND_OVERLAY_COLOR)
    }
    val blurred = blurBitmapWithBoxPasses(
        source = sampled,
        radius = PLAYBACK_BACKGROUND_BLUR_RADIUS,
    )
    sampled.recycle()
    synchronized(blurredArtworkMemoryCache) {
        if (canRetainArtworkInMemory()) blurredArtworkMemoryCache[source] = blurred
    }
    return blurred
}

private fun createKenBurnsFrame(key: String, segmentIndex: Int): KenBurnsFrame {
    val seed = key.hashCode().toLong() xor
        (segmentIndex.toLong() * -7046029254386353131L)
    val random = Random(seed)
    return KenBurnsFrame(
        scale = 1.08f + random.nextFloat() * 0.12f,
        horizontalBias = random.nextFloat() * 2f - 1f,
        verticalBias = random.nextFloat() * 2f - 1f,
    )
}

internal fun interpolateKenBurnsFrame(
    start: KenBurnsFrame,
    end: KenBurnsFrame,
    progress: Float,
): KenBurnsFrame {
    val amount = progress.coerceIn(0f, 1f)
    return KenBurnsFrame(
        scale = start.scale + (end.scale - start.scale) * amount,
        horizontalBias = start.horizontalBias +
            (end.horizontalBias - start.horizontalBias) * amount,
        verticalBias = start.verticalBias +
            (end.verticalBias - start.verticalBias) * amount,
    )
}

private fun accelerateDecelerate(progress: Float): Float =
    (cos((progress.coerceIn(0f, 1f) + 1f) * PI) / 2.0 + 0.5).toFloat()
