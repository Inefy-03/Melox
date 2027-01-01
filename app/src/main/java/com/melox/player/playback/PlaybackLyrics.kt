package com.melox.player.playback

import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.melox.player.data.lyrics.LyricReadings
import com.melox.player.data.repository.LyricsRepository
import com.melox.player.data.repository.LyricsRequest
import com.melox.player.model.AppSettings
import com.melox.player.model.DesktopLyricsDisplay
import com.melox.player.model.LyricLine
import com.melox.player.model.LyricsDocument
import java.io.IOException
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class PlaybackUiVisibility {
    BACKGROUND,
    APP,
    PLAYER,
}

internal fun AppSettings.allowsDesktopLyrics(
    visibility: PlaybackUiVisibility,
    playbackRequested: Boolean,
    hasLyrics: Boolean,
): Boolean = showDesktopLyrics &&
    (when (desktopLyricsDisplay) {
        DesktopLyricsDisplay.ALWAYS -> true
        DesktopLyricsDisplay.HIDE_ON_PLAYER -> visibility != PlaybackUiVisibility.PLAYER
        DesktopLyricsDisplay.HIDE_IN_APP -> visibility == PlaybackUiVisibility.BACKGROUND
    }) && (!hideDesktopLyricsWhenPaused || playbackRequested) &&
    (!hideDesktopLyricsWithoutLyrics || hasLyrics)

internal fun LyricsDocument.activePlaybackLyric(positionMs: Long, advance: Boolean = false): LyricLine? =
    playbackFrame(positionMs, advance).activeLineIndices.firstNotNullOfOrNull { index ->
        lines[index].takeIf { !it.isBackground && it.displayText.isNotBlank() }
    }

internal fun LyricsDocument.hasReadablePlaybackLyrics(): Boolean =
    metadata["instrumental"].orEmpty().none { it.equals("true", ignoreCase = true) } &&
        lines.any { !it.isBackground && it.displayText.isNotBlank() }

internal fun LyricLine.forDesktopLyrics(showReadings: Boolean): LyricLine = copy(
    readings = if (showReadings) readings else emptyList(),
    romanizations = emptyList(),
    words = if (words.any { it.ruby.isNotEmpty() }) words.map { it.copy(ruby = emptyList()) } else words,
)

internal data class NotificationLyricText(
    val primary: String,
    val translation: String?,
    val preserveTrackMetadata: Boolean = false,
)

private val notificationLineBreaks = Regex("[\\r\\n]+")

internal fun LyricLine.forNotification(settings: AppSettings, appLanguageTag: String): NotificationLyricText {
    val translation = if (settings.showLyricsTranslation) {
        translationFor(settings.lyricsTranslationLanguage, appLanguageTag)?.trim()?.replace(notificationLineBreaks, " ")
    } else null
    return NotificationLyricText(
        displayText.trim().replace(notificationLineBreaks, " "), translation,
        preserveTrackMetadata = settings.lsposedLyricsEnabled,
    )
}

/** Shares the service-side lyric document and schedules updates at lyric boundaries. */
internal class PlaybackLyrics(
    private val scope: CoroutineScope,
    private val repository: LyricsRepository,
    private val readings: LyricReadings,
    private val onDesktopLyrics: (Player?, LyricsDocument?) -> Unit,
    private val appLanguageTag: () -> String,
    private val onNotificationLyric: (MediaItem?, NotificationLyricText?) -> Unit,
    private val lsposedLyrics: LsposedLyrics,
) {
    private var player: Player? = null
    private var settings = AppSettings()
    private var desktopEnabled = false
    private var request: LyricsRequest? = null
    private var document: LyricsDocument? = null
    private var annotatedDocument: LyricsDocument? = null
    private var loading = false
    private var loadJob: Job? = null
    private var annotationJob: Job? = null
    private var boundaryJob: Job? = null

    fun update(player: Player?, settings: AppSettings, desktopEnabled: Boolean, refreshContentUri: String? = null) {
        this.player = player
        this.settings = settings
        this.desktopEnabled = desktopEnabled
        val target = if (desktopEnabled || settings.showNotificationLyrics || settings.lsposedLyricsEnabled) {
            player?.currentMediaItem?.toPlaybackQueueItem()?.takeIf { it.contentUri.isNotEmpty() }?.let { item ->
                LyricsRequest(
                    mediaId = item.mediaId,
                    contentUri = item.contentUri,
                    fileName = null,
                    folderPath = null,
                    durationMs = item.durationMs.takeIf { it > 0 } ?: player.duration.coerceAtLeast(0L),
                    order = settings.lyricsOrder,
                )
            }
        } else null
        val refresh = refreshContentUri != null && refreshContentUri == target?.contentUri
        if (refresh || target != request) {
            if (target?.mediaId != request?.mediaId || target?.contentUri != request?.contentUri) {
                setDocument(null)
            }
            request = target
            loadJob?.cancel()
            loading = target != null
            loadJob = target?.let {
                scope.launch {
                    val loaded = try {
                        withContext(Dispatchers.IO) { repository.loadForPlayback(target, refresh) }
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (exception: Exception) {
                        Log.w("PlaybackLyrics", "Unable to load playback lyrics", exception)
                        null
                    }
                    loading = false
                    setDocument(loaded?.takeIf(LyricsDocument::hasReadablePlaybackLyrics))
                    annotateForDesktop()
                    updateDisplay()
                }
            }
        }
        annotateForDesktop()
        updateDisplay()
    }

    private fun setDocument(value: LyricsDocument?) {
        if (document === value) return
        annotationJob?.cancel()
        annotationJob = null
        annotatedDocument = null
        document = value
    }

    private fun annotateForDesktop() {
        val source = document ?: return
        if (!desktopEnabled || !settings.autoDesktopLyricsReading) {
            annotationJob?.cancel()
            annotationJob = null
            return
        }
        if (annotatedDocument != null || annotationJob?.isActive == true) return
        annotationJob = scope.launch {
            annotatedDocument = try {
                withContext(Dispatchers.IO) { readings.annotate(source, preferSourcePronunciation = false) }
            } catch (_: IOException) {
                source
            }
            updateDisplay()
        }
    }

    private fun updateDisplay() {
        boundaryJob?.cancel()
        val active = player
        val current = document
        lsposedLyrics.update(active, current, loading, settings, appLanguageTag)
        render(active, current)
        boundaryJob = if (active?.isPlaying == true && current != null) scope.launch {
            while (isActive && active.isPlaying) {
                val position = active.currentPosition
                val notificationBoundary = if (settings.showNotificationLyrics) {
                    current.nextPlaybackBoundary(position, advance = false)
                } else Long.MAX_VALUE
                val desktopBoundary = if (desktopEnabled) {
                    current.nextPlaybackBoundary(position, settings.lyricAdvanceEnabled)
                } else Long.MAX_VALUE
                val nextBoundary = minOf(notificationBoundary, desktopBoundary)
                if (nextBoundary == Long.MAX_VALUE) break
                val waitMillis = ceil((nextBoundary - position) / active.playbackParameters.speed.toDouble())
                delay(waitMillis.toLong().coerceAtLeast(1L))
                render(active, current)
            }
        } else null
    }

    private fun render(player: Player?, document: LyricsDocument?) {
        val desktopDocument = annotatedDocument.takeIf { settings.autoDesktopLyricsReading } ?: document
        if (desktopEnabled) onDesktopLyrics(player, desktopDocument)
        else onDesktopLyrics(null, null)
        val item = player?.currentMediaItem
        val lyric = if (settings.showNotificationLyrics && item != null) {
            document?.activePlaybackLyric(player.currentPosition)?.forNotification(settings, appLanguageTag())
        } else null
        onNotificationLyric(item, lyric)
    }
}
