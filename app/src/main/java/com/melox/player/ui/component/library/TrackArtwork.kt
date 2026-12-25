package com.melox.player.ui.component.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.os.SystemClock
import android.util.AtomicFile
import android.util.LruCache
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.melox.player.data.library.PlaceholderArtworkPalette
import com.melox.player.data.library.readTrackArtwork
import com.melox.player.data.library.renderPlaceholderArtwork
import com.melox.player.model.MusicTrack
import com.melox.player.ui.component.playback.ArtworkFlipLayer
import com.melox.player.ui.screen.playback.rememberArtworkBlend
import com.melox.player.ui.screen.playback.ArtworkBlend
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.squircle.addSquircleRect
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val ArtworkSize = 48.dp
private val ArtworkCornerRadius = 6.dp
internal val PLACEHOLDER_ARTWORK_REQUEST_SIZE = 420.dp

/** Displays a bounded cached thumbnail without blocking the Compose thread. */
@Composable
fun TrackArtwork(
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    modifier: Modifier = Modifier,
    size: Dp = ArtworkSize,
    cornerRadius: Dp = ArtworkCornerRadius,
    showLoadingBackground: Boolean = false,
    allowRectangular: Boolean = false,
) {
    val artwork = rememberArtworkBitmapLoadState(
        contentUri = contentUri,
        dateModifiedEpochSeconds = dateModifiedEpochSeconds,
        fileSizeBytes = fileSizeBytes,
        size = size,
    )
    val bitmap = rememberRetainedArtworkBitmap(artwork)

    if (bitmap != null) {
        val imageModifier = if (allowRectangular) {
            Modifier.wrapContentSize().size(fittedArtworkSize(bitmap, size))
        } else {
            Modifier
        }
        Image(
            bitmap = remember(bitmap) { bitmap.asImageBitmap() },
            contentDescription = null,
            modifier = modifier
                .size(size)
                .then(imageModifier)
                .squircleClip(cornerRadius),
            contentScale = if (allowRectangular) ContentScale.Fit else ContentScale.Crop,
            filterQuality = FilterQuality.High,
        )
    } else if (showLoadingBackground && artwork.isLoading) {
        Box(
            modifier = modifier
                .size(size)
                .squircleBackground(MiuixTheme.colorScheme.secondaryContainer, cornerRadius),
        )
    } else {
        TrackArtworkPlaceholder(size, cornerRadius, modifier)
    }
}

@Composable
internal fun TrackArtworkPlaceholder(size: Dp, cornerRadius: Dp, modifier: Modifier = Modifier) {
    PlaceholderArtwork(modifier.size(size).squircleClip(cornerRadius).graphicsLayer { alpha = 0.3f })
}

/** Displays artwork at a caller-selected size while sharing the bounded memory/disk cache. */
@Composable
fun PlaybackArtwork(
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    size: Dp,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    requestSize: Dp = size,
    contentScale: ContentScale = ContentScale.Crop,
    bitmapCrossfadeDurationMillis: Int = 0,
    bitmapCrossfadeEasing: Easing = LinearEasing,
    rectangularCornerRadiusReduction: Dp = 0.dp,
    circular: Boolean = false,
    flipAnimationEnabled: Boolean = false,
    transitionDirection: Int = 1,
    foreground: Boolean = false,
) {
    val artwork = rememberArtworkBitmapLoadState(
        contentUri = contentUri,
        dateModifiedEpochSeconds = dateModifiedEpochSeconds,
        fileSizeBytes = fileSizeBytes,
        size = requestSize,
        foreground = foreground,
    )
    val placeholder = if (artwork.bitmap == null) {
        rememberPlaceholderArtworkBitmapLoadState(PLACEHOLDER_ARTWORK_REQUEST_SIZE)
    } else null
    val bitmap = artwork.bitmap ?: placeholder?.bitmap
    val targetReady = !artwork.isLoading &&
        (artwork.bitmap != null || placeholder?.isLoading == false)
    if (bitmapCrossfadeDurationMillis > 0) {
        PlaybackArtworkStackedFade(
            targetBitmap = bitmap,
            size = size,
            cornerRadius = cornerRadius,
            durationMillis = bitmapCrossfadeDurationMillis,
            easing = bitmapCrossfadeEasing,
            modifier = modifier,
            contentScale = contentScale,
            rectangularCornerRadiusReduction = rectangularCornerRadiusReduction,
            circular = circular,
            flipAnimationEnabled = flipAnimationEnabled,
            transitionDirection = transitionDirection,
            contentKey = contentUri,
            targetReady = targetReady,
        )
    } else {
        PlaybackArtworkFrame(
            bitmap = bitmap,
            size = size,
            cornerRadius = cornerRadius,
            modifier = modifier,
            contentScale = contentScale,
            rectangularCornerRadiusReduction = rectangularCornerRadiusReduction,
            circular = circular,
        )
    }
}

@Composable
private fun PlaybackArtworkStackedFade(
    targetBitmap: Bitmap?,
    size: Dp,
    cornerRadius: Dp,
    durationMillis: Int,
    easing: Easing,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    rectangularCornerRadiusReduction: Dp = 0.dp,
    circular: Boolean = false,
    flipAnimationEnabled: Boolean,
    transitionDirection: Int,
    contentKey: Any?,
    targetReady: Boolean,
) {
    val blend = rememberArtworkBlend(
        targetBitmap = targetBitmap,
        animate = true,
        durationMillis = durationMillis,
        contentKey = contentKey,
        sameContentDurationMillis = 100,
        transitionDirection = transitionDirection,
        flipAnimationEnabled = flipAnimationEnabled,
        targetReady = targetReady,
        easing = easing,
    )
    PlaybackArtworkBlend(blend, size, cornerRadius, modifier, contentScale,
        rectangularCornerRadiusReduction, circular)
}

@Composable
internal fun PlaybackArtworkBlend(
    blend: ArtworkBlend,
    size: Dp,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    rectangularCornerRadiusReduction: Dp = 0.dp,
    circular: Boolean = false,
    placeholderAlpha: Float = 1f,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        val flip = blend.flipState
        if (flip != null) {
            ArtworkFlipLayer(flip, Modifier.fillMaxSize(),
                contentScale = if (circular) ContentScale.Crop else contentScale) { face, blur ->
                PlaybackArtworkFrame(
                    bitmap = face,
                    size = size,
                    cornerRadius = cornerRadius,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = contentScale,
                    rectangularCornerRadiusReduction = rectangularCornerRadiusReduction,
                    circular = circular,
                    artworkAlpha = if (flip.visibleIsPlaceholder) placeholderAlpha else 1f,
                    artworkEffect = blur,
                )
            }
        } else if (blend.frames().isEmpty()) {
            PlaybackArtworkFrame(
                bitmap = null,
                size = size,
                cornerRadius = cornerRadius,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
                rectangularCornerRadiusReduction = rectangularCornerRadiusReduction,
                circular = circular,
                artworkAlpha = if (blend.isPlaceholder) placeholderAlpha else 1f,
            )
        } else {
            blend.frames().forEach { frame ->
                PlaybackArtworkFrame(
                    bitmap = frame.value,
                    size = size,
                    cornerRadius = cornerRadius,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        alpha = frame.alpha * if (frame.isPlaceholder) {
                            placeholderAlpha.coerceIn(0f, 1f)
                        } else {
                            1f
                        }
                    },
                    contentScale = contentScale,
                    rectangularCornerRadiusReduction = rectangularCornerRadiusReduction,
                    circular = circular,
                )
            }
        }
    }
}

/** Draws one already-resolved playback artwork frame without starting another cache request. */
@Composable
internal fun PlaybackArtworkFrame(
    bitmap: Bitmap?,
    size: Dp,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    useSquircleClip: Boolean = false,
    drawArtworkShadow: Boolean = false,
    artworkAlpha: Float = 1f,
    artworkShadowAlpha: Float = artworkAlpha,
    onContentBoundsChanged: ((Rect) -> Unit)? = null,
    rectangularCornerRadiusReduction: Dp = 0.dp,
    circular: Boolean = false,
    artworkEffect: Modifier = Modifier,
    artworkShadowBlurRadius: Dp = PLAYBACK_ARTWORK_SHADOW_BLUR_RADIUS,
) {
    val resolvedContentScale = if (circular) ContentScale.Crop else contentScale
    if (bitmap != null) {
        val resolvedCornerRadius = playbackArtworkCornerRadius(
            cornerRadius = cornerRadius,
            bitmapWidth = bitmap.width,
            bitmapHeight = bitmap.height,
            rectangularReduction = rectangularCornerRadiusReduction,
        )
        val imageSize = remember(bitmap.width, bitmap.height, size, resolvedContentScale) {
            if (resolvedContentScale == ContentScale.Fit) {
                fittedArtworkSize(bitmap = bitmap, bound = size)
            } else {
                DpSize(size, size)
            }
        }
        val imageModifier = Modifier
            .size(imageSize)
            .onGloballyPositioned { coordinates ->
                onContentBoundsChanged?.invoke(coordinates.boundsInParent())
            }
            .let { baseModifier ->
                if (useSquircleClip || circular) {
                    val shadowModifier = if (drawArtworkShadow) {
                        baseModifier.playbackArtworkShadow(
                            cornerRadius = resolvedCornerRadius,
                            alpha = artworkShadowAlpha,
                            circular = circular,
                            blurRadius = artworkShadowBlurRadius,
                        )
                    } else {
                        baseModifier
                    }
                    shadowModifier
                        .graphicsLayer { alpha = artworkAlpha.coerceIn(0f, 1f) }
                        .playbackArtworkClip(resolvedCornerRadius, circular)
                        .then(artworkEffect)
                } else {
                    baseModifier
                        .graphicsLayer { alpha = artworkAlpha.coerceIn(0f, 1f) }
                        .playbackArtworkClip(resolvedCornerRadius, circular)
                        .then(artworkEffect)
                }
            }
        Box(
            modifier = modifier.size(size),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                contentDescription = null,
                modifier = imageModifier,
                contentScale = resolvedContentScale,
                filterQuality = FilterQuality.High,
            )
        }
    } else {
        val placeholderModifier = if (drawArtworkShadow) {
            modifier.size(size)
                .playbackArtworkShadow(
                    cornerRadius = cornerRadius,
                    alpha = artworkShadowAlpha,
                    circular = circular,
                    blurRadius = artworkShadowBlurRadius,
                )
        } else {
            modifier.size(size)
        }
        val fadedPlaceholderModifier = if (artworkAlpha < 1f) {
            placeholderModifier.graphicsLayer {
                alpha = artworkAlpha.coerceIn(0f, 1f)
            }
        } else {
            placeholderModifier
        }
        PlaceholderArtwork(fadedPlaceholderModifier.playbackArtworkClip(cornerRadius, circular))
    }
}

@Composable
internal fun Modifier.playbackArtworkClip(cornerRadius: Dp, circular: Boolean): Modifier =
    if (circular) clip(CircleShape) else squircleClip(cornerRadius)

@Composable
internal fun Modifier.playbackArtworkShadow(
    cornerRadius: Dp,
    alpha: Float,
    circular: Boolean = false,
    blurRadius: Dp = PLAYBACK_ARTWORK_SHADOW_BLUR_RADIUS,
): Modifier {
    if (alpha <= 0f || blurRadius <= 0.dp) return this
    val shadow = rememberPlaybackArtworkShadow(blurRadius)
    return drawBehind {
        shadow.draw(this, Rect(Offset.Zero, size), cornerRadius, circular, alpha)
    }
}

@Composable
internal fun rememberPlaybackArtworkShadow(
    blurRadius: Dp = PLAYBACK_ARTWORK_SHADOW_BLUR_RADIUS,
): PlaybackArtworkShadow {
    val radiusPx = with(LocalDensity.current) { blurRadius.toPx() }
    val squircleEnabled = isSquircleEnabled()
    return remember(radiusPx, squircleEnabled) {
        PlaybackArtworkShadow(radiusPx, squircleEnabled)
    }
}

/** Renders a soft alpha mask in software before compositing it beneath the cover. */
internal class PlaybackArtworkShadow(
    blurRadius: Float,
    private val squircleEnabled: Boolean,
) {
    // Keep the bitmap work bounded during cover transitions on high-density displays.
    private val rasterScale = minOf(1f, 8f / blurRadius)
    private val rasterBlurRadius = blurRadius * rasterScale
    private val rasterPadding = ceil(rasterBlurRadius * 3f).toInt()
    private val maskPaint = Paint().apply {
        nativePaint.maskFilter = BlurMaskFilter(rasterBlurRadius, BlurMaskFilter.Blur.NORMAL)
    }
    private val paint = Paint().apply {
        color = Color.Black
        filterQuality = FilterQuality.Low
    }
    private var cachedMask: ShadowMask? = null

    fun draw(scope: DrawScope, bounds: Rect, cornerRadius: Dp, circular: Boolean, alpha: Float = 1f) {
        if (bounds.isEmpty || alpha <= 0f) return
        val shadow = playbackArtworkShadowBounds(bounds.width, bounds.height)
        val width = (shadow.width * rasterScale).roundToInt().coerceAtLeast(1)
        val height = (shadow.height * rasterScale).roundToInt().coerceAtLeast(1)
        val corner = if (circular) 0 else with(scope) { (cornerRadius.toPx() * rasterScale).roundToInt() }
        val mask = cachedMask?.takeIf {
            it.width == width && it.height == height && it.corner == corner && it.circular == circular
        } ?: createMask(width, height, corner, circular).also { cachedMask = it }

        paint.alpha = 0.12f * alpha.coerceIn(0f, 1f)
        val center = bounds.topLeft + shadow.center
        scope.drawIntoCanvas { canvas ->
            canvas.save()
            canvas.translate(
                center.x - mask.bitmap.width / (2f * rasterScale),
                center.y - mask.bitmap.height / (2f * rasterScale),
            )
            canvas.scale(1f / rasterScale, 1f / rasterScale)
            canvas.drawImage(mask.bitmap, Offset.Zero, paint)
            canvas.restore()
        }
    }

    private fun createMask(width: Int, height: Int, corner: Int, circular: Boolean): ShadowMask {
        val path = Path()
        if (circular) {
            path.addOval(Rect(0f, 0f, width.toFloat(), height.toFloat()))
        } else {
            path.addSquircleRect(
                width = width.toFloat(),
                height = height.toFloat(),
                cornerRadius = corner.toFloat(),
                squircleEnabled = squircleEnabled,
            )
        }
        // Rasterize the blur in software and leave room for its falloff outside the outline.
        val bitmap = Bitmap.createBitmap(
            width + rasterPadding * 2,
            height + rasterPadding * 2,
            Bitmap.Config.ALPHA_8,
        ).asImageBitmap()
        val canvas = Canvas(bitmap)
        canvas.translate(rasterPadding.toFloat(), rasterPadding.toFloat())
        canvas.drawPath(path, maskPaint)
        return ShadowMask(width, height, corner, circular, bitmap)
    }

    private class ShadowMask(
        val width: Int,
        val height: Int,
        val corner: Int,
        val circular: Boolean,
        val bitmap: ImageBitmap,
    )
}

internal fun playbackArtworkShadowBounds(
    width: Float,
    height: Float,
): Rect {
    val resolvedWidth = width.coerceAtLeast(0f)
    val resolvedHeight = height.coerceAtLeast(0f)
    val shadowWidth = resolvedWidth * PLAYBACK_ARTWORK_SHADOW_SIZE_FRACTION
    val shadowHeight = resolvedHeight * PLAYBACK_ARTWORK_SHADOW_SIZE_FRACTION
    val left = (resolvedWidth - shadowWidth) / 2f
    val top = (resolvedHeight - shadowHeight) / 2f +
        resolvedHeight * PLAYBACK_ARTWORK_SHADOW_VERTICAL_OFFSET_FRACTION
    return Rect(
        left = left,
        top = top,
        right = left + shadowWidth,
        bottom = top + shadowHeight,
    )
}

internal fun playbackArtworkCornerRadius(
    cornerRadius: Dp,
    bitmapWidth: Int,
    bitmapHeight: Int,
    rectangularReduction: Dp,
): Dp = if (bitmapWidth != bitmapHeight) {
    maxOf(0.dp, cornerRadius - rectangularReduction)
} else {
    cornerRadius
}

private fun fittedArtworkSize(bitmap: Bitmap, bound: Dp): DpSize {
    val width = bitmap.width.coerceAtLeast(1)
    val height = bitmap.height.coerceAtLeast(1)
    return if (width >= height) {
        DpSize(width = bound, height = bound * height.toFloat() / width.toFloat())
    } else {
        DpSize(width = bound * width.toFloat() / height.toFloat(), height = bound)
    }
}

private const val PLAYBACK_ARTWORK_SHADOW_SIZE_FRACTION = 0.98f
private const val PLAYBACK_ARTWORK_SHADOW_VERTICAL_OFFSET_FRACTION = 0.01f
internal val PLAYBACK_ARTWORK_SHADOW_BLUR_RADIUS = 16.dp

internal data class ArtworkBitmapLoadState(val bitmap: Bitmap?, val isLoading: Boolean)

@Composable
private fun rememberRetainedArtworkBitmap(artwork: ArtworkBitmapLoadState): Bitmap? {
    return rememberRetainedArtworkValue(
        result = if (artwork.isLoading) null else ArtworkLoadResult(artwork.bitmap),
    )
}

/** Loads a cached artwork bitmap for surfaces that need their own rendering treatment. */
@Composable
internal fun rememberArtworkBitmap(
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    size: Dp,
    foreground: Boolean = false,
): Bitmap? = rememberRetainedArtworkBitmap(rememberArtworkBitmapLoadState(
    contentUri = contentUri,
    dateModifiedEpochSeconds = dateModifiedEpochSeconds,
    fileSizeBytes = fileSizeBytes,
    size = size,
    foreground = foreground,
))

@Composable
internal fun rememberArtworkBitmapLoadState(
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    size: Dp,
    foreground: Boolean = false,
): ArtworkBitmapLoadState {
    val targetSizePx = normalizeArtworkTargetSize(
        with(LocalDensity.current) { size.roundToPx() },
    )
    return rememberArtworkBitmapForTargetSize(
        contentUri = contentUri,
        dateModifiedEpochSeconds = dateModifiedEpochSeconds,
        fileSizeBytes = fileSizeBytes,
        targetSizePx = targetSizePx,
        foreground = foreground,
    )
}

/** Loads a cached artwork bitmap at a fixed pixel bucket instead of a density-derived size. */
@Composable
internal fun rememberArtworkBitmapPixels(
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    targetSizePx: Int,
    foreground: Boolean = false,
): Bitmap? = rememberRetainedArtworkBitmap(rememberArtworkBitmapForTargetSize(
    contentUri = contentUri,
    dateModifiedEpochSeconds = dateModifiedEpochSeconds,
    fileSizeBytes = fileSizeBytes,
    targetSizePx = normalizeArtworkTargetSize(targetSizePx),
    foreground = foreground,
))

@Composable
internal fun rememberFullPlayerArtworkBitmapPixels(
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    targetSizePx: Int,
    enabled: Boolean,
): Bitmap? {
    val context = LocalContext.current.applicationContext
    val normalizedTargetSizePx = fullPlayerArtworkTargetSizePx(targetSizePx)
    val cacheKey = remember(
        contentUri,
        dateModifiedEpochSeconds,
        fileSizeBytes,
        normalizedTargetSizePx,
    ) {
        "full-player|" + createArtworkCacheKey(
            contentUri = contentUri,
            dateModifiedEpochSeconds = dateModifiedEpochSeconds,
            fileSizeBytes = fileSizeBytes,
            targetSizePx = normalizedTargetSizePx,
        )
    }
    val result: ArtworkLoadResult<Bitmap?>? = if (enabled && contentUri.isNotBlank()) {
        val cached = remember(cacheKey) { getArtworkLoadResultFromMemoryCache(cacheKey) }
        cached ?: rememberArtworkLoad(cacheKey) {
            loadFullPlayerArtworkBitmap(
                context = context,
                contentUri = contentUri,
                dateModifiedEpochSeconds = dateModifiedEpochSeconds,
                fileSizeBytes = fileSizeBytes,
                targetSizePx = normalizedTargetSizePx,
            )
        }
    } else ArtworkLoadResult(null)
    return rememberRetainedArtworkValue(result, contentKey = contentUri, enabled = enabled)
}

@Composable
private fun rememberArtworkBitmapForTargetSize(
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    targetSizePx: Int,
    foreground: Boolean = false,
): ArtworkBitmapLoadState {
    val context = LocalContext.current.applicationContext
    val cacheKey = remember(contentUri, dateModifiedEpochSeconds, fileSizeBytes, targetSizePx) {
        createArtworkCacheKey(contentUri, dateModifiedEpochSeconds, fileSizeBytes, targetSizePx)
    }
    val memoryResult = remember(cacheKey) { ArtworkCache.get(cacheKey) }
    val result = memoryResult ?: rememberArtworkLoad(cacheKey) {
        ArtworkCache.getOrLoad(context, cacheKey, sourceUri = contentUri, foreground = foreground) {
            loadArtworkThumbnail(
                context = context,
                contentUri = contentUri,
                targetSizePx = targetSizePx,
            )
        }
    }?.value
    return ArtworkBitmapLoadState(
        bitmap = (result as? ArtworkResult.Loaded)?.bitmap,
        isLoading = result == null,
    )
}

internal suspend fun prefetchArtwork(
    context: Context,
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    targetSizePx: Int,
): Bitmap? = loadArtworkBitmap(
        context = context,
        contentUri = contentUri,
        dateModifiedEpochSeconds = dateModifiedEpochSeconds,
        fileSizeBytes = fileSizeBytes,
        targetSizePx = targetSizePx,
        prefetch = true,
    )

internal suspend fun loadArtworkBitmap(
    context: Context,
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    targetSizePx: Int,
    foreground: Boolean = false,
    artistImage: Boolean = false,
    prefetch: Boolean = false,
): Bitmap? {
    if (contentUri.isBlank()) return null
    val normalizedTargetSizePx = normalizeArtworkTargetSize(targetSizePx)
    val cacheKey = libraryArtworkCacheKey(
        contentUri = contentUri,
        dateModifiedEpochSeconds = dateModifiedEpochSeconds,
        fileSizeBytes = fileSizeBytes,
        targetSizePx = normalizedTargetSizePx,
        artistImage = artistImage,
    )
    return when (val result = ArtworkCache.getOrLoad(
        context.applicationContext,
        cacheKey,
        sourceUri = contentUri,
        foreground = foreground,
        prefetch = prefetch,
    ) {
        loadArtworkThumbnail(
            context = context.applicationContext,
            contentUri = contentUri,
            targetSizePx = normalizedTargetSizePx,
            artistImage = artistImage,
        )
    }) {
        is ArtworkResult.Loaded -> result.bitmap
        ArtworkResult.Missing -> null
    }
}

internal fun getCachedLibraryArtwork(
    track: MusicTrack,
    targetSizePx: Int,
    artistImage: Boolean = false,
): ArtworkLoadResult<Bitmap?>? {
    if (track.contentUri.isBlank()) return ArtworkLoadResult(null)
    return getArtworkLoadResultFromMemoryCache(
        libraryArtworkCacheKey(
            contentUri = track.contentUri,
            dateModifiedEpochSeconds = track.dateModifiedEpochSeconds,
            fileSizeBytes = track.fileSizeBytes,
            targetSizePx = normalizeArtworkTargetSize(targetSizePx),
            artistImage = artistImage,
        ),
    )
}

private fun libraryArtworkCacheKey(
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    targetSizePx: Int,
    artistImage: Boolean,
): String = (if (artistImage) "artist|" else "") + createArtworkCacheKey(
    contentUri = contentUri,
    dateModifiedEpochSeconds = dateModifiedEpochSeconds,
    fileSizeBytes = fileSizeBytes,
    targetSizePx = targetSizePx,
)

internal fun getArtworkBitmapFromMemoryCache(cacheKey: String): Bitmap? =
    (ArtworkCache.get(cacheKey) as? ArtworkResult.Loaded)?.bitmap

internal fun getArtworkLoadResultFromMemoryCache(cacheKey: String): ArtworkLoadResult<Bitmap?>? =
    when (val result = ArtworkCache.get(cacheKey)) {
        is ArtworkResult.Loaded -> ArtworkLoadResult(result.bitmap)
        ArtworkResult.Missing -> ArtworkLoadResult(null)
        null -> null
    }

internal suspend fun loadArtworkBitmapFromCache(
    context: Context,
    cacheKey: String,
    sourceUri: String,
): Bitmap? {
    val result = ArtworkCache.get(cacheKey) ?: withContext(Dispatchers.IO) {
        ArtworkCache.getCached(context.applicationContext, cacheKey, sourceUri)
    }
    return (result as? ArtworkResult.Loaded)?.bitmap
}

internal suspend fun loadFullPlayerArtworkBitmap(
    context: Context,
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    targetSizePx: Int,
): Bitmap? {
    if (contentUri.isBlank()) return null
    val normalizedTargetSizePx = fullPlayerArtworkTargetSizePx(targetSizePx)
    val cacheKey = "full-player|" + createArtworkCacheKey(
        contentUri = contentUri,
        dateModifiedEpochSeconds = dateModifiedEpochSeconds,
        fileSizeBytes = fileSizeBytes,
        targetSizePx = normalizedTargetSizePx,
    )
    return when (val result = ArtworkCache.getOrLoad(
        context = context.applicationContext,
        key = cacheKey,
        useDiskCache = false,
        foreground = true,
    ) {
        loadArtworkThumbnail(
            context = context.applicationContext,
            contentUri = contentUri,
            targetSizePx = normalizedTargetSizePx,
        )
    }) {
        is ArtworkResult.Loaded -> result.bitmap
        ArtworkResult.Missing -> null
    }
}

internal fun folderAwareArtworkLayerKey(key: String, artwork: Bitmap): String =
    if (ArtworkCache.isFolderBitmap(artwork)) "$key|folder-artwork|${System.identityHashCode(artwork)}" else key

/** Stores a derived artwork bitmap in the same bounded cache under a caller-owned key. */
internal suspend fun loadCachedArtworkDerivative(
    context: Context,
    cacheKey: String,
    sourceUri: String? = null,
    foreground: Boolean = false,
    prefetch: Boolean = false,
    createBitmap: () -> Bitmap?,
): Bitmap? = runCatching {
    when (val result = ArtworkCache.getOrLoad(
        context = context.applicationContext,
        key = cacheKey,
        useDiskCache = !cacheKey.contains("|folder-artwork|"),
        sourceUri = sourceUri,
        foreground = foreground,
        prefetch = prefetch,
    ) {
        createBitmap()
            ?.let { ArtworkExtractionResult.Loaded(it) }
            ?: ArtworkExtractionResult.Failed
    }) {
        is ArtworkResult.Loaded -> result.bitmap
        ArtworkResult.Missing -> null
    }
}.getOrNull()

@Composable
internal fun rememberPlaceholderArtworkBitmap(size: Dp): Bitmap? =
    rememberRetainedArtworkBitmap(rememberPlaceholderArtworkBitmapLoadState(size))

@Composable
internal fun rememberPlaceholderArtworkBitmapLoadState(
    size: Dp,
    palette: PlaceholderArtworkPalette = currentPlaceholderArtworkPalette(),
): ArtworkBitmapLoadState {
    val context = LocalContext.current.applicationContext
    val targetSizePx = normalizeArtworkTargetSize(
        with(LocalDensity.current) { size.roundToPx() },
    )
    val cacheKey = "${palette.cacheKey}:$targetSizePx"
    val initialResult = remember(cacheKey) {
        ArtworkCache.get(cacheKey)?.let { ArtworkLoadResult(it) }
    }
    val result = (initialResult ?: rememberArtworkLoad(cacheKey) {
        loadPlaceholderArtworkBitmap(
            context = context,
            palette = palette,
            targetSizePx = targetSizePx,
        )
            ?.let { ArtworkResult.Loaded(it) } ?: ArtworkResult.Missing
    })?.value
    return ArtworkBitmapLoadState(
        bitmap = (result as? ArtworkResult.Loaded)?.bitmap,
        isLoading = result == null,
    )
}

internal suspend fun loadPlaceholderArtworkBitmap(
    context: Context,
    palette: PlaceholderArtworkPalette,
    targetSizePx: Int,
): Bitmap? {
    val normalizedSize = normalizeArtworkTargetSize(targetSizePx)
    return loadCachedArtworkDerivative(
        context = context,
        cacheKey = "${palette.cacheKey}:$normalizedSize",
    ) {
        renderPlaceholderArtwork(context, normalizedSize, palette)
    }
}

internal fun normalizeArtworkTargetSize(targetSizePx: Int): Int {
    val requested = targetSizePx.coerceAtLeast(1)
    return ARTWORK_SIZE_BUCKETS.firstOrNull { it >= requested }
        ?: ARTWORK_SIZE_BUCKETS.last()
}

internal fun fullPlayerArtworkTargetSizePx(
    displayedSizePx: Int,
    maxMemoryBytes: Long = Runtime.getRuntime().maxMemory(),
): Int {
    val requested = displayedSizePx.coerceAtLeast(1)
    val bitmapBudgetBytes = (maxMemoryBytes / FULL_PLAYER_ARTWORK_HEAP_FRACTION)
        .coerceAtLeast(4L)
    val memoryLimitedEdge = sqrt(bitmapBudgetBytes / 4.0).toInt().coerceAtLeast(1)
    val maximumEdge = minOf(FULL_PLAYER_ARTWORK_MAX_SIZE_PX, memoryLimitedEdge)
    return minOf(requested, maximumEdge)
}

private fun loadArtworkThumbnail(
    context: Context,
    contentUri: String,
    targetSizePx: Int,
    artistImage: Boolean = false,
): ArtworkExtractionResult {
    return try {
        val read = readTrackArtwork(context, contentUri, artistImage) { open ->
            decodeSampledBitmap(open, targetSizePx.coerceAtLeast(1))
        }
        read.image?.let { ArtworkExtractionResult.Loaded(it, fromFolder = read.usedFolderLookup) }
            ?: if (read.usedFolderLookup) ArtworkExtractionResult.FolderMissing else ArtworkExtractionResult.Missing
    } catch (_: Exception) {
        ArtworkExtractionResult.Failed
    } catch (_: OutOfMemoryError) {
        ArtworkExtractionResult.Failed
    }
}

private fun Bitmap.toBoundedThumbnail(targetSizePx: Int): Bitmap {
    val (targetWidth, targetHeight) = fitArtworkDimensions(
        width = width,
        height = height,
        targetSizePx = targetSizePx,
    )
    if (width == targetWidth && height == targetHeight) return this

    return Bitmap.createScaledBitmap(
        this,
        targetWidth,
        targetHeight,
        true,
    ).also { scaled ->
        if (scaled !== this) recycle()
    }
}

internal fun fitArtworkDimensions(
    width: Int,
    height: Int,
    targetSizePx: Int,
): Pair<Int, Int> {
    val boundedTarget = targetSizePx.coerceAtLeast(1)
    val maxDimension = maxOf(width, height)
    if (maxDimension <= boundedTarget) return width to height

    val scale = boundedTarget.toFloat() / maxDimension
    return (width * scale).roundToInt().coerceAtLeast(1) to
        (height * scale).roundToInt().coerceAtLeast(1)
}

private fun decodeSampledBitmap(open: () -> InputStream, targetSizePx: Int): Bitmap? {
    val thumbnailSizePx = targetSizePx.coerceAtLeast(1)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (
        maxOf(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >=
        thumbnailSizePx
    ) {
        sampleSize *= 2
    }

    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inScaled = false
    }
    val decoded = open().use { BitmapFactory.decodeStream(it, null, options) } ?: return null

    return decoded.toBoundedThumbnail(thumbnailSizePx)
}

private sealed interface ArtworkResult {
    data class Loaded(val bitmap: Bitmap) : ArtworkResult

    data object Missing : ArtworkResult
}

private sealed interface ArtworkExtractionResult {
    data class Loaded(val bitmap: Bitmap, val fromFolder: Boolean = false) : ArtworkExtractionResult

    data object FolderMissing : ArtworkExtractionResult

    data object Missing : ArtworkExtractionResult

    data object Failed : ArtworkExtractionResult
}

internal fun createArtworkCacheKey(
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    targetSizePx: Int,
): String = buildString {
    append(ARTWORK_CACHE_SCHEMA_VERSION)
    append('|')
    append(targetSizePx.coerceAtLeast(1))
    append('|')
    append(dateModifiedEpochSeconds.coerceAtLeast(0L))
    append('|')
    append(fileSizeBytes.coerceAtLeast(0L))
    append('|')
    append(contentUri)
}

internal fun legacyArtworkCacheKey(cacheKey: String): String? {
    val prefix = if (cacheKey.startsWith("artist|")) "artist|" else ""
    val currentVersion = "$prefix$ARTWORK_CACHE_SCHEMA_VERSION|"
    if (!cacheKey.startsWith(currentVersion)) return null
    return "$prefix$LEGACY_ARTWORK_CACHE_SCHEMA_VERSION|" + cacheKey.removePrefix(currentVersion)
}

internal fun artworkCacheFileStem(cacheKey: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(cacheKey.toByteArray(Charsets.UTF_8))
    return buildString(digest.size * 2) {
        digest.forEach { byte ->
            val value = byte.toInt() and 0xff
            append(HEX_DIGITS[value ushr 4])
            append(HEX_DIGITS[value and 0x0f])
        }
    }
}

@Volatile
private var artworkCacheResumeTimeMillis = 0L

internal fun canRetainArtworkInMemory(): Boolean =
    SystemClock.uptimeMillis() >= artworkCacheResumeTimeMillis

internal fun trimArtworkMemoryCache(severe: Boolean = true) {
    if (severe) artworkCacheResumeTimeMillis = SystemClock.uptimeMillis() + 30_000L
    ArtworkCache.trim(severe)
}

private object ArtworkCache {
    private val maxSizeKilobytes = (Runtime.getRuntime().maxMemory() / 1024L / 4L)
        .coerceIn(
            minimumValue = 8L * 1024L,
            maximumValue = 64L * 1024L,
        ).toInt()

    private data class CachedBitmap(val bitmap: Bitmap, val expiresAt: Long)
    private val cache = object : LruCache<String, CachedBitmap>(maxSizeKilobytes) {
        override fun sizeOf(key: String, value: CachedBitmap): Int =
            (value.bitmap.byteCount / 1024).coerceAtLeast(1)
    }
    private val missingKeys = LruCache<String, Long>(MAX_MEMORY_MISSING_ENTRIES)
    private val folderBitmaps = java.util.WeakHashMap<Bitmap, Unit>()
    private class Request(
        val priority: ArtworkDecodeLimiter.Request,
        val result: Deferred<ArtworkResult>,
        val cacheJob: Deferred<Unit>,
    ) {
        suspend fun await(foreground: Boolean, prefetch: Boolean): ArtworkResult {
            val visible = !foreground && !prefetch
            if (foreground) priority.promote()
            if (visible) priority.attachVisible()
            try {
                cacheJob.start()
                return result.await()
            } finally {
                if (visible) priority.detachVisible()
            }
        }
    }
    private val inFlight = ConcurrentHashMap<String, Request>()
    private val loaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Decoding and encoding share the original three-worker budget. Disk hits bypass it.
    private val artworkWorkers = Dispatchers.IO.limitedParallelism(3)
    private val decodeLimiter = ArtworkDecodeLimiter()

    @Synchronized
    fun trim(severe: Boolean) {
        // Visible consumers may still own these bitmaps; never recycle them here.
        if (severe) {
            cache.evictAll()
            missingKeys.evictAll()
        } else {
            cache.trimToSize(maxSizeKilobytes / 2)
        }
    }

    @Synchronized
    fun get(key: String): ArtworkResult? {
        val now = SystemClock.elapsedRealtime()
        cache.get(key)?.let { entry ->
            if (now < entry.expiresAt) return ArtworkResult.Loaded(entry.bitmap)
            cache.remove(key)
        }
        missingKeys.get(key)?.let { expiresAt ->
            if (now < expiresAt) return ArtworkResult.Missing
            missingKeys.remove(key)
        }
        return null
    }

    @Synchronized
    fun isFolderBitmap(bitmap: Bitmap): Boolean = bitmap in folderBitmaps

    fun getCached(
        context: Context,
        key: String,
        sourceUri: String?,
    ): ArtworkResult? {
        get(key)?.let { return it }
        return ArtworkDiskCache.get(context, key, sourceUri)?.also { result ->
            remember(key, result)
        }
    }

    suspend fun getOrLoad(
        context: Context,
        key: String,
        useDiskCache: Boolean = true,
        sourceUri: String? = null,
        foreground: Boolean = false,
        prefetch: Boolean = false,
        loader: () -> ArtworkExtractionResult,
    ): ArtworkResult {
        get(key)?.let { return it }

        inFlight[key]?.let { return it.await(foreground, prefetch) }
        val priority = decodeLimiter.request(foreground, prefetch)
        val ready = CompletableDeferred<ArtworkResult>()
        val cacheJob = loaderScope.async(start = CoroutineStart.LAZY) {
            val cached = if (useDiskCache) getCached(context, key, sourceUri) else get(key)
            if (cached != null) {
                ready.complete(cached)
                if (useDiskCache) ArtworkDiskCache.maintain(context, written = false)
                return@async
            }
            withContext(artworkWorkers) {
                decodeLimiter.decodeAndWrite(priority, load = {
                    val extracted = loader()
                    val fromFolder = extracted == ArtworkExtractionResult.FolderMissing ||
                        (extracted is ArtworkExtractionResult.Loaded && extracted.fromFolder)
                    val result = when (extracted) {
                        is ArtworkExtractionResult.Loaded -> ArtworkResult.Loaded(extracted.bitmap)
                        ArtworkExtractionResult.Missing, ArtworkExtractionResult.FolderMissing -> ArtworkResult.Missing
                        ArtworkExtractionResult.Failed -> {
                            ready.complete(ArtworkResult.Missing)
                            return@decodeAndWrite null
                        }
                    }
                    remember(key, result, fromFolder)
                    ready.complete(result)
                    result.takeIf { useDiskCache && !fromFolder }
                }) { result -> ArtworkDiskCache.put(context, key, result) }
            }
        }
        val newRequest = Request(priority, ready, cacheJob)
        val request = inFlight.putIfAbsent(key, newRequest) ?: newRequest
        if (request === newRequest) {
            cacheJob.invokeOnCompletion { cause ->
                if (cause != null) ready.completeExceptionally(cause)
                inFlight.remove(key, newRequest)
            }
        } else {
            cacheJob.cancel()
        }
        return request.await(foreground, prefetch)
    }

    @Synchronized
    private fun remember(key: String, result: ArtworkResult, fromFolder: Boolean = false) {
        if (fromFolder && result is ArtworkResult.Loaded) folderBitmaps[result.bitmap] = Unit
        if (!canRetainArtworkInMemory()) return
        val expiresAt = if (fromFolder) SystemClock.elapsedRealtime() + FOLDER_ARTWORK_TTL_MS else Long.MAX_VALUE
        when (result) {
            is ArtworkResult.Loaded -> cache.put(key, CachedBitmap(result.bitmap, expiresAt))
            ArtworkResult.Missing -> missingKeys.put(key, expiresAt)
        }
    }
}

private data class ArtworkDiskCacheEntry(
    val file: File,
    val lastModifiedEpochMillis: Long,
    val sizeBytes: Long,
)

internal fun trimArtworkDiskCache(files: Array<File>, maxBytes: Long, maxEntries: Int) {
    val entries = ArrayList<ArtworkDiskCacheEntry>(files.size)
    var bytes = 0L
    for (file in files) {
        // AtomicFile owns this temporary file until the PNG is published.
        if (file.name.endsWith(".png.new")) continue
        val attributes = try {
            Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
        } catch (_: IOException) {
            continue
        }
        if (!attributes.isRegularFile) continue
        val size = attributes.size()
        entries.add(ArtworkDiskCacheEntry(file, attributes.lastModifiedTime().toMillis(), size))
        bytes += size
    }
    var count = entries.size
    if (bytes <= maxBytes && count <= maxEntries) return
    entries.sortWith(compareBy<ArtworkDiskCacheEntry> { it.lastModifiedEpochMillis }.thenBy { it.file.name })
    for (entry in entries) {
        if (entry.file.delete()) {
            bytes -= entry.sizeBytes
            count--
            if (bytes <= maxBytes && count <= maxEntries) break
        }
    }
}

private object ArtworkDiskCache {
    private val initialized = AtomicBoolean(false)
    private val writesSinceMaintenance = AtomicInteger(0)
    private val maintenanceLock = Any()

    fun get(context: Context, key: String, sourceUri: String?): ArtworkResult? {
        val directory = directory(context) ?: return null
        val fileStem = artworkCacheFileStem(key)
        val artworkFile = directory.resolve("$fileStem.png")
        artworkFile.readBitmap()?.let { return ArtworkResult.Loaded(it) }

        val missingFile = directory.resolve("$fileStem.missing")
        if (missingFile.isFile) {
            missingFile.touchIfStale()
            return ArtworkResult.Missing
        }
        if (sourceUri.isNullOrBlank()) return null
        val legacyKey = legacyArtworkCacheKey(key) ?: return null
        val legacyFile = directory.resolve("${artworkCacheFileStem(legacyKey)}.png")
        if (!legacyFile.hasBitmapFile()) return null
        // Reuse embedded images from the prior schema. Its missing markers predate folder artwork.
        val bitmap = legacyFile.readBitmap() ?: return null
        // Adopt the PNG without re-encoding it. If another reader won, keep that entry.
        runCatching { Files.move(legacyFile.toPath(), artworkFile.toPath()) }
        return ArtworkResult.Loaded(bitmap)
    }

    private fun File.hasBitmapFile(): Boolean = isFile || resolveSibling("$name.bak").isFile

    private fun File.readBitmap(): Bitmap? {
        if (!hasBitmapFile()) return null
        val atomicFile = AtomicFile(this)
        val bitmap = runCatching {
            atomicFile.openRead().use(BitmapFactory::decodeStream)
        }.getOrNull()
        if (bitmap != null) touchIfStale() else atomicFile.delete()
        return bitmap
    }

    fun put(context: Context, key: String, result: ArtworkResult) {
        val directory = directory(context) ?: return
        val fileStem = artworkCacheFileStem(key)
        val artworkFile = directory.resolve("$fileStem.png")
        val missingFile = directory.resolve("$fileStem.missing")
        val written = when (result) {
            is ArtworkResult.Loaded -> {
                val atomicFile = AtomicFile(artworkFile)
                val output = try {
                    atomicFile.startWrite()
                } catch (_: IOException) {
                    return
                }
                try {
                    if (!result.bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                        throw IOException("Unable to encode artwork thumbnail")
                    }
                    atomicFile.finishWrite(output)
                    missingFile.delete()
                    true
                } catch (_: Exception) {
                    atomicFile.failWrite(output)
                    false
                }
            }

            ArtworkResult.Missing -> runCatching {
                if (!missingFile.exists()) {
                    missingFile.createNewFile()
                }
                AtomicFile(artworkFile).delete()
                true
            }.getOrDefault(false)
        }
        if (written) maintain(context, written = true)
    }

    private fun directory(context: Context): File? {
        val directory = context.noBackupFilesDir.resolve(ARTWORK_DISK_CACHE_DIRECTORY)
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            return null
        }
        return directory
    }

    /** Scan only after publishing a hit or finishing a write, never ahead of the first read. */
    fun maintain(context: Context, written: Boolean) {
        val first = initialized.compareAndSet(false, true)
        if (!first && (!written || writesSinceMaintenance.incrementAndGet() < DISK_MAINTENANCE_INTERVAL)) return
        synchronized(maintenanceLock) {
            if (first || writesSinceMaintenance.get() >= DISK_MAINTENANCE_INTERVAL) {
                writesSinceMaintenance.set(0)
                directory(context)?.let(::trim)
            }
        }
    }

    private fun trim(directory: File) {
        val files = directory.listFiles() ?: return
        trimArtworkDiskCache(files, MAX_DISK_CACHE_BYTES, MAX_DISK_CACHE_ENTRIES)
    }

    private fun File.touchIfStale() {
        val now = System.currentTimeMillis()
        if (now - lastModified() >= DISK_ACCESS_TOUCH_INTERVAL_MILLIS) {
            setLastModified(now)
        }
    }
}

private const val ARTWORK_CACHE_SCHEMA_VERSION = 9
private const val LEGACY_ARTWORK_CACHE_SCHEMA_VERSION = 8
private const val FOLDER_ARTWORK_TTL_MS = 30_000L
private const val ARTWORK_DISK_CACHE_DIRECTORY = "artwork_thumbnails_v2"
private const val MAX_MEMORY_MISSING_ENTRIES = 10_000
private const val MAX_DISK_CACHE_ENTRIES = 20_000
private const val MAX_DISK_CACHE_BYTES = 64L * 1024L * 1024L
private const val DISK_MAINTENANCE_INTERVAL = 64
private const val DISK_ACCESS_TOUCH_INTERVAL_MILLIS = 60L * 60L * 1000L
private const val HEX_DIGITS = "0123456789abcdef"
private val ARTWORK_SIZE_BUCKETS =
    intArrayOf(64, 96, 128, 192, 256, 384, 512, 640, 768, 1024, 1280, 1536, 2048)
private const val FULL_PLAYER_ARTWORK_MAX_SIZE_PX = 8000
private const val FULL_PLAYER_ARTWORK_HEAP_FRACTION = 8L
