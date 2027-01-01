package com.melox.player.playback

import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

private const val METADATA_KEY_LYRIC = "android.media.metadata.LYRIC"

internal fun MediaMetadata.withNotificationLyric(text: NotificationLyricText): MediaMetadata = buildUpon()
    // SuperLyric validates the published song against the session's track metadata.
    .apply {
        if (!text.preserveTrackMetadata) {
            setTitle(text.primary)
            setArtist(text.translation ?: artist)
        }
    }
    .setDisplayTitle(text.primary)
    .setSubtitle(text.translation ?: subtitle ?: artist)
    .build()

@OptIn(UnstableApi::class)
internal class PlaybackSessionPlayer(
    player: Player,
    private val packageName: String,
    val publishColorOsMetadata: Boolean,
    private val previousTrackRestarts: () -> Boolean,
) :
    ForwardingSimpleBasePlayer(player) {
    private var lyrics: TrackLyrics? = null
    private var omitExtras = false
    private var notificationLyric: NotificationLyric? = null

    fun setPlaybackPlayer(player: Player) = setPlayer(player)

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (seekCommand == Player.COMMAND_SEEK_TO_PREVIOUS ||
            seekCommand == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
        ) {
            getPlayer().seekSystemPrevious(previousTrackRestarts())
            return Futures.immediateVoidFuture()
        }
        return super.handleSeek(mediaItemIndex, positionMs, seekCommand)
    }

    fun publishNotificationLyric(item: MediaItem?, text: NotificationLyricText?): Boolean {
        val next = if (item != null && text != null) {
            NotificationLyric(item.mediaId, item.localConfiguration?.uri, text)
        } else null
        if (next == notificationLyric) return false
        notificationLyric = next
        invalidateState()
        return true
    }

    fun publishSessionLyrics(item: MediaItem?, payload: SessionLyrics?) {
        val previous = lyrics
        if (item == null && previous == null) return
        if (previous != null && item != null && previous.matches(item) && previous.payload == payload) return
        lyrics = item?.let { TrackLyrics(it.mediaId, it.localConfiguration?.uri, payload) }

        if (publishColorOsMetadata) {
            // Media3 ignores changes inside extras. Preserve the ColorOS extras refresh.
            omitExtras = true
            invalidateState()
            omitExtras = false
        }
        invalidateState()
    }

    override fun getState(): State {
        val state = super.getState()
        val base = state.currentMetadata
        val item = getPlayer().currentMediaItem ?: return state
        val currentLyrics = lyrics?.takeIf { it.matches(item) }
        val metadata = when {
            omitExtras -> base.buildUpon().setExtras(null).build()
            currentLyrics != null -> currentLyrics.metadata(base, packageName, publishColorOsMetadata)
            else -> base
        }
        val lyric = notificationLyric?.takeIf {
            it.mediaId == item.mediaId && it.uri == item.localConfiguration?.uri
        }
        val displayedMetadata = lyric?.let { metadata.withNotificationLyric(it.text) } ?: metadata
        if (displayedMetadata === base) return state
        return state.buildUpon().setPlaylist(state.timeline, state.currentTracks, displayedMetadata).build()
    }

    private data class NotificationLyric(val mediaId: String, val uri: Uri?, val text: NotificationLyricText)

    private class TrackLyrics(
        private val mediaId: String,
        private val uri: Uri?,
        val payload: SessionLyrics?,
    ) {
        private var baseMetadata: MediaMetadata? = null
        private lateinit var lyricsMetadata: MediaMetadata

        fun matches(item: MediaItem): Boolean =
            mediaId == item.mediaId && uri == item.localConfiguration?.uri

        fun metadata(base: MediaMetadata, packageName: String, publishColorOsMetadata: Boolean): MediaMetadata {
            val lineLrc = payload?.lineLrc
            if (lineLrc == null && !publishColorOsMetadata) return base
            if (baseMetadata === base) return lyricsMetadata
            val extras = (base.extras?.let(::Bundle) ?: Bundle()).apply {
                if (lineLrc != null) putString(METADATA_KEY_LYRIC, lineLrc)
                if (publishColorOsMetadata) {
                    val info = payload.colorOsLyricInfo(
                        title = base.title?.toString().orEmpty(),
                        artist = base.artist?.toString().orEmpty(),
                        id = mediaId,
                        provider = packageName,
                    )
                    putString("lyricInfo", info)
                    putString("oplus.media.config", "1")
                    putString("ucar.media.metadata.LYRICS_WHOLE", lineLrc.orEmpty())
                    putLong("ucar.media.metadata.LYRICS_STATUS", if (lineLrc == null) 102L else 101L)
                }
            }
            lyricsMetadata = base.buildUpon()
                .setDescription(lineLrc ?: base.description)
                .setExtras(extras)
                .build()
            baseMetadata = base
            return lyricsMetadata
        }
    }
}
