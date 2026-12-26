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
import com.melox.player.model.LyricLine
import org.json.JSONObject

private const val MAX_LRC_CHARS = 32_000
private const val METADATA_KEY_LYRIC = "android.media.metadata.LYRIC"
private val lineBreaks = Regex("[\\r\\n]+")

internal fun MediaMetadata.withNotificationLyric(text: NotificationLyricText): MediaMetadata = buildUpon()
    .setTitle(text.primary)
    .setDisplayTitle(text.primary)
    .setArtist(text.translation ?: artist)
    .setSubtitle(text.translation ?: subtitle ?: artist)
    .build()

internal fun sessionLineLrc(lines: List<LyricLine>): String? {
    val lrc = StringBuilder()
    for (line in lines) {
        if (line.isBackground) continue
        val text = line.displayText.trim()
        if (text.isEmpty()) continue
        val timeMs = line.startTimeMs.coerceAtLeast(0L)
        val minutes = (timeMs / 60_000).toString().padStart(2, '0')
        val seconds = (timeMs / 1_000 % 60).toString().padStart(2, '0')
        val milliseconds = (timeMs % 1_000).toString().padStart(3, '0')
        val timestamp = "[$minutes:$seconds.$milliseconds]"
        // The framework session sends copies of the LRC alongside artwork over Binder.
        if (text.length > MAX_LRC_CHARS - lrc.length - timestamp.length - 1) break
        lrc.append(timestamp).append(lineBreaks.replace(text, " ")).append('\n')
    }
    return lrc.takeIf { it.isNotEmpty() }?.toString()
}

@OptIn(UnstableApi::class)
internal class PlaybackSessionPlayer(
    player: Player,
    private val packageName: String,
    private val publishColorOsMetadata: Boolean,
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

    fun publishSessionLyrics(item: MediaItem?, lineLrc: String?) {
        val previous = lyrics
        if (item == null && previous == null) return
        if (previous != null && item != null && previous.matches(item) && previous.lineLrc == lineLrc) return
        lyrics = item?.let { TrackLyrics(it.mediaId, it.localConfiguration?.uri, lineLrc) }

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
        // Some system media panels read TITLE while others prefer DISPLAY_TITLE.
        // The timeline still carries each track's original title for the in-app queue and player.
        val displayedMetadata = lyric?.let { metadata.withNotificationLyric(it.text) } ?: metadata
        if (displayedMetadata === base) return state
        return state.buildUpon().setPlaylist(state.timeline, state.currentTracks, displayedMetadata).build()
    }

    private data class NotificationLyric(val mediaId: String, val uri: Uri?, val text: NotificationLyricText)

    private class TrackLyrics(
        private val mediaId: String,
        private val uri: Uri?,
        val lineLrc: String?,
    ) {
        private var baseMetadata: MediaMetadata? = null
        private lateinit var lyricsMetadata: MediaMetadata

        fun matches(item: MediaItem): Boolean =
            mediaId == item.mediaId && uri == item.localConfiguration?.uri

        fun metadata(base: MediaMetadata, packageName: String, publishColorOsMetadata: Boolean): MediaMetadata {
            if (lineLrc == null && !publishColorOsMetadata) return base
            if (baseMetadata === base) return lyricsMetadata
            val extras = (base.extras?.let(::Bundle) ?: Bundle()).apply {
                if (lineLrc != null) putString(METADATA_KEY_LYRIC, lineLrc)
                if (publishColorOsMetadata) {
                    val info = JSONObject().apply {
                        put("songName", base.title?.toString().orEmpty())
                        put("artist", base.artist?.toString().orEmpty())
                        put("songId", mediaId)
                        put("lyricType", 0)
                        if (lineLrc != null) put("lyric", lineLrc)
                        put("noLyric", lineLrc == null)
                        put("provider", packageName)
                    }
                    putString("lyricInfo", info.toString())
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
