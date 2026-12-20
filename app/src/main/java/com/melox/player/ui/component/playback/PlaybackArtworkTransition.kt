package com.melox.player.ui.component.playback

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import com.melox.player.R
import com.melox.player.model.PlaybackQueueItem
import com.melox.player.ui.component.library.currentPlaceholderArtworkPalette
import com.melox.player.ui.component.library.normalizeArtworkTargetSize
import com.melox.player.ui.component.library.rememberArtworkBitmapLoadState
import com.melox.player.ui.component.library.rememberFullPlayerArtworkBitmapPixels
import com.melox.player.ui.component.library.rememberPlaceholderArtworkBitmapLoadState
import com.melox.player.ui.screen.playback.ImmersiveArtworkBackdrops

private val samePlaybackArtwork: (Bitmap, Bitmap) -> Boolean = { first, second -> first === second }

internal fun <T> playbackArtworkTarget(
    contentUri: String?,
    artwork: T?,
    placeholder: T?,
    placeholderArtworkResId: Int,
): ArtworkTarget<T> {
    val value = if (contentUri == null) placeholder else artwork ?: placeholder
    val key = when {
        contentUri == null -> "empty|placeholder-$placeholderArtworkResId"
        artwork == null && placeholder != null -> "$contentUri|placeholder-$placeholderArtworkResId"
        else -> contentUri
    }
    return ArtworkTarget(value, key)
}

@Composable
internal fun rememberPlaybackArtworkTransitions(
    item: PlaybackQueueItem?,
    direction: Int,
    flipAnimationEnabled: Boolean,
    fullPlayerTargetSizePx: Int,
    fullPlayerMounted: Boolean,
    fullPlayerActive: Boolean,
    animateMiniArtwork: Boolean,
    immersiveBackdrops: ImmersiveArtworkBackdrops?,
): Pair<ArtworkTransitionState<Bitmap>, ArtworkTransitionState<Bitmap>> {
    val artwork = rememberArtworkBitmapLoadState(
        contentUri = item?.contentUri.orEmpty(),
        dateModifiedEpochSeconds = item?.dateModifiedEpochSeconds ?: 0L,
        fileSizeBytes = item?.fileSizeBytes ?: 0L,
        size = PLAYER_FULL_ARTWORK_REQUEST_SIZE,
        foreground = true,
    )
    val thumbnail = artwork.bitmap
    val thumbnailBackdropReady = rememberImmersiveThumbnailReady(thumbnail, immersiveBackdrops)
    val thumbnailSize = with(LocalDensity.current) {
        normalizeArtworkTargetSize(PLAYER_FULL_ARTWORK_REQUEST_SIZE.roundToPx())
    }
    val fullPlayerArtwork = rememberFullPlayerArtworkBitmapPixels(
        contentUri = item?.contentUri.orEmpty(),
        dateModifiedEpochSeconds = item?.dateModifiedEpochSeconds ?: 0L,
        fileSizeBytes = item?.fileSizeBytes ?: 0L,
        targetSizePx = fullPlayerTargetSizePx,
        enabled = item != null && fullPlayerMounted && fullPlayerTargetSizePx > 0 &&
            fullPlayerTargetSizePx != thumbnailSize &&
            (immersiveBackdrops == null || fullPlayerActive),
    )
    val placeholderPalette = currentPlaceholderArtworkPalette()
    val placeholder = if (item == null || artwork.bitmap == null) {
        rememberPlaceholderArtworkBitmapLoadState(
            PLAYER_FULL_ARTWORK_REQUEST_SIZE,
            palette = placeholderPalette,
        )
    } else null
    val thumbnailReady = if (item == null) placeholder?.isLoading == false
    else !artwork.isLoading && (artwork.bitmap != null || placeholder?.isLoading == false)
    val miniArtwork = if (immersiveBackdrops != null) {
        // The mini player can present its decoded image before the full player has a backdrop.
        rememberPlaybackArtworkState(
            contentUri = item?.contentUri,
            artwork = artwork.bitmap,
            placeholder = placeholder?.bitmap,
            ready = thumbnailReady,
            flipAnimationEnabled = false,
            direction = direction,
            animate = animateMiniArtwork,
        )
    } else null
    if (miniArtwork != null && !fullPlayerMounted) return miniArtwork to miniArtwork

    // Seed the first frame with the thumbnail and its already prepared backdrop.
    val initialFullArtwork = thumbnail?.takeIf {
        immersiveBackdrops != null && thumbnailBackdropReady && item != null
    }?.let { ArtworkTarget(it, item?.contentUri) }
    val fullArtwork = rememberPlaybackArtworkState(
        contentUri = item?.contentUri,
        artwork = fullPlayerArtwork ?: thumbnail,
        placeholder = placeholder?.bitmap,
        ready = fullPlayerArtwork != null || thumbnailReady && thumbnailBackdropReady,
        flipAnimationEnabled = flipAnimationEnabled,
        direction = direction,
        animate = immersiveBackdrops == null || fullPlayerActive,
        prepareFullResolutionBackdrop = immersiveBackdrops.takeIf { fullPlayerArtwork != null },
        initialTarget = initialFullArtwork,
    )
    return (miniArtwork ?: fullArtwork) to fullArtwork
}

@Composable
internal fun rememberImmersiveThumbnailReady(
    bitmap: Bitmap?,
    backdrops: ImmersiveArtworkBackdrops?,
): Boolean {
    if (bitmap == null || backdrops == null) return true

    // Prepare the palette and small texture while the mini player is on screen.
    LaunchedEffect(bitmap, backdrops) { backdrops.prepare(bitmap, waitForRaster = false) }
    return backdrops.preparedPalette(bitmap) != null
}

@Composable
private fun rememberPlaybackArtworkState(
    contentUri: String?,
    artwork: Bitmap?,
    placeholder: Bitmap?,
    ready: Boolean,
    flipAnimationEnabled: Boolean,
    direction: Int,
    animate: Boolean = true,
    prepareFullResolutionBackdrop: ImmersiveArtworkBackdrops? = null,
    initialTarget: ArtworkTarget<Bitmap>? = null,
): ArtworkTransitionState<Bitmap> {
    val usesPlaceholder = contentUri == null || artwork == null && placeholder != null
    val target = playbackArtworkTarget(contentUri, artwork, placeholder, R.drawable.ic_album_placeholder)
    val source = target.value
    val readyToPublish = if (ready && !usesPlaceholder && source != null && prepareFullResolutionBackdrop != null) {
        key(source, prepareFullResolutionBackdrop) {
            val prepared by produceState(false) {
                prepareFullResolutionBackdrop.prepare(source)
                value = true
            }
            prepared
        }
    } else {
        ready
    }
    return rememberArtworkTransitionState(
        target = rememberReadyArtworkTarget(target.value, target.contentKey, readyToPublish, initialTarget),
        requestedContentKey = target.contentKey,
        targetReady = readyToPublish,
        targetIsPlaceholder = contentUri == null || ready && usesPlaceholder,
        animate = animate,
        flipAnimationEnabled = flipAnimationEnabled,
        direction = direction,
        durationMillis = PLAYER_TRACK_ARTWORK_CROSSFADE_DURATION_MILLIS,
        sameContentDurationMillis = PLAYER_ARTWORK_RESOLUTION_CROSSFADE_DURATION_MILLIS,
        easing = PLAYER_TRACK_ARTWORK_CROSSFADE_EASING,
        sameValue = samePlaybackArtwork,
    )
}
