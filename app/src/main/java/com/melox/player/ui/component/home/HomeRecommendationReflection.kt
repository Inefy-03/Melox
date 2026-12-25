package com.melox.player.ui.component.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.melox.player.util.blurBitmapWithBoxPasses
import com.melox.player.ui.component.library.createArtworkCacheKey
import com.melox.player.ui.component.library.ARTWORK_COLOR_SAMPLE_SIZE_PX
import com.melox.player.ui.component.library.getArtworkLoadResultFromMemoryCache
import com.melox.player.ui.component.library.loadCachedArtworkDerivative
import com.melox.player.ui.component.library.rememberArtworkLoad

@Composable
internal fun rememberHomeRecommendationReflection(
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    sourceBitmap: Bitmap?,
    enabled: Boolean,
): Bitmap? {
    val context = LocalContext.current.applicationContext
    if (!enabled || sourceBitmap == null) return null
    val cacheKey = remember(contentUri, dateModifiedEpochSeconds, fileSizeBytes) {
        createHomeRecommendationReflectionCacheKey(contentUri, dateModifiedEpochSeconds, fileSizeBytes)
    }
    val cached = remember(cacheKey, sourceBitmap) { getArtworkLoadResultFromMemoryCache(cacheKey) }
    return (cached ?: rememberArtworkLoad(cacheKey to sourceBitmap) {
        loadHomeRecommendationReflection(
            context = context,
            contentUri = contentUri,
            dateModifiedEpochSeconds = dateModifiedEpochSeconds,
            fileSizeBytes = fileSizeBytes,
            sourceBitmap = sourceBitmap,
        )
    })?.value
}

internal suspend fun loadHomeRecommendationReflection(
    context: Context,
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
    sourceBitmap: Bitmap,
): Bitmap? = loadCachedArtworkDerivative(
    context = context,
    cacheKey = createHomeRecommendationReflectionCacheKey(contentUri, dateModifiedEpochSeconds, fileSizeBytes),
    sourceUri = contentUri,
) {
    createHomeRecommendationReflectionBitmap(sourceBitmap)
}

internal fun createHomeRecommendationReflectionCacheKey(
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
): String = createArtworkCacheKey(
    contentUri = "home-recommendation-reflection-v3|$contentUri",
    dateModifiedEpochSeconds = dateModifiedEpochSeconds,
    fileSizeBytes = fileSizeBytes,
    targetSizePx = HOME_RECOMMENDATION_REFLECTION_SIZE_PX,
)

private fun createHomeRecommendationReflectionBitmap(sourceBitmap: Bitmap): Bitmap {
    val smallBitmap = sourceBitmap.centerCropAndScale(HOME_RECOMMENDATION_REFLECTION_SIZE_PX)
    val processedBitmap = smallBitmap.copy(Bitmap.Config.ARGB_8888, true)
        ?: Bitmap.createBitmap(
            HOME_RECOMMENDATION_REFLECTION_SIZE_PX,
            HOME_RECOMMENDATION_REFLECTION_SIZE_PX,
            Bitmap.Config.ARGB_8888,
        )
    val paint = Paint(
        Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG,
    ).apply {
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix().apply {
                setSaturation(HOME_RECOMMENDATION_REFLECTION_SATURATION)
            },
        )
    }
    Canvas(processedBitmap).apply {
        drawBitmap(smallBitmap, 0f, 0f, paint)
        drawColor(HOME_RECOMMENDATION_REFLECTION_OVERLAY_COLOR, PorterDuff.Mode.OVERLAY)
        drawColor(HOME_RECOMMENDATION_REFLECTION_DARKEN_COLOR)
    }
    if (smallBitmap !== sourceBitmap && smallBitmap !== processedBitmap) smallBitmap.recycle()
    try {
        return blurBitmapWithBoxPasses(
            processedBitmap,
            HOME_RECOMMENDATION_REFLECTION_BLUR_RADIUS,
        )
    } finally {
        processedBitmap.recycle()
    }
}

private fun Bitmap.centerCropAndScale(sizePx: Int): Bitmap {
    val cropSize = minOf(width, height)
    val croppedBitmap = Bitmap.createBitmap(
        this,
        (width - cropSize) / 2,
        (height - cropSize) / 2,
        cropSize,
        cropSize,
    )
    val scaledBitmap = Bitmap.createScaledBitmap(
        croppedBitmap,
        sizePx,
        sizePx,
        true,
    )
    if (croppedBitmap !== this && croppedBitmap !== scaledBitmap) {
        croppedBitmap.recycle()
    }
    return scaledBitmap
}

internal const val HOME_RECOMMENDATION_ARTWORK_SIZE_PX = ARTWORK_COLOR_SAMPLE_SIZE_PX
internal const val HOME_RECOMMENDATION_REFLECTION_SIZE_PX = 96
private const val HOME_RECOMMENDATION_REFLECTION_SATURATION = 1.5f
private const val HOME_RECOMMENDATION_REFLECTION_BLUR_RADIUS = 25
private const val HOME_RECOMMENDATION_REFLECTION_OVERLAY_COLOR = 0x4D000000
private const val HOME_RECOMMENDATION_REFLECTION_DARKEN_COLOR = 0x4D000000
