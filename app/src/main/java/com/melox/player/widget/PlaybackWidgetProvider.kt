package com.melox.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import android.util.SizeF
import android.widget.RemoteViews
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.melox.player.MainActivity
import com.melox.player.R
import com.melox.player.data.library.renderPlaceholderArtwork
import com.melox.player.data.playback.MiniPlaybackSnapshotStore
import com.melox.player.playback.PlaybackArtworkKey
import com.melox.player.playback.WidgetPlaybackCommand
import com.melox.player.playback.acceptTrackSkip
import com.melox.player.playback.toPlaybackArtworkKey
import com.melox.player.playback.toPlaybackQueueItem
import com.melox.player.ui.component.library.loadArtworkBitmap
import com.melox.player.ui.component.library.extractArtworkColor
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(UnstableApi::class)
open class PlaybackWidgetProvider : AppWidgetProvider() {
    protected open val widgetLayout = R.layout.playback_widget

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val live = liveState
        if (live != null) {
            selectLiveArtwork(context.applicationContext, live.artworkKey)
            render(context, manager, ids, widgetLayout, live)
            return
        }
        runAsync {
            val saved = withContext(Dispatchers.IO) { MiniPlaybackSnapshotStore(context).loadCommitted() }
            val track = saved?.queue?.getOrNull(saved.currentIndex)
            val preview = if (track == null) WidgetState() else WidgetState(
                title = track.title,
                artist = track.artist,
                hasTrack = true,
                artworkKey = track.toPlaybackArtworkKey(),
            )
            render(context, manager, ids, widgetLayout, liveState ?: preview)
            if (track != null && liveState == null) {
                val cover = withTimeoutOrNull(2_500L) {
                    loadWidgetCover(context, track.toPlaybackArtworkKey())
                }
                if (cover != null && liveState == null) {
                    render(context, manager, ids, widgetLayout, preview, previewCover = cover)
                }
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) = onUpdate(context, manager, intArrayOf(appWidgetId))

    override fun onReceive(context: Context, intent: Intent) {
        val command = when (intent.action) {
            ACTION_TOGGLE -> WidgetPlaybackCommand.TOGGLE
            ACTION_PLAY -> WidgetPlaybackCommand.PLAY
            ACTION_PAUSE -> WidgetPlaybackCommand.PAUSE
            ACTION_PREVIOUS -> WidgetPlaybackCommand.PREVIOUS
            ACTION_NEXT -> WidgetPlaybackCommand.NEXT
            else -> {
                super.onReceive(context, intent)
                return
            }
        }
        if (command.skipsTrack && !acceptTrackSkip(lastSkipTap, SystemClock.elapsedRealtime())) return
        try {
            WidgetPlaybackCommand.start(context, command)
        } catch (failure: RuntimeException) {
            Log.w(TAG, "Could not start playback for a widget action", failure)
        }
    }

    private fun runAsync(block: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                Log.w(TAG, "Could not update playback widget", exception)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "PlaybackWidget"
        private const val ACTION_TOGGLE = "com.melox.player.widget.TOGGLE"
        private const val ACTION_PLAY = "com.melox.player.widget.PLAY"
        private const val ACTION_PAUSE = "com.melox.player.widget.PAUSE"
        private const val ACTION_PREVIOUS = "com.melox.player.widget.PREVIOUS"
        private const val ACTION_NEXT = "com.melox.player.widget.NEXT"
        private const val ARTWORK_SIZE_PX = 512
        private val lastSkipTap = AtomicLong(Long.MIN_VALUE)
        private val artworkScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private val liveArtwork = WidgetArtworkSelection<PlaybackArtworkKey, Bitmap>()
        private var artworkLoadJob: Job? = null
        private var liveState: WidgetState? = null
        private var preparedArtworkSource: Bitmap? = null
        private val preparedArtwork = LruCache<ArtworkGeometry, Bitmap>(8)
        private var placeholder: Pair<Int, Bitmap>? = null
        private var tintSource: Bitmap? = null
        private var artworkTint: Pair<ColorStateList, ColorStateList>? = null

        internal fun publish(context: Context, player: Player) {
            val item = player.currentMediaItem
            val next = if (item == null) WidgetState() else WidgetState(
                // Use the player's track metadata, before notification lyrics can replace the title.
                title = item.mediaMetadata.title?.toString(),
                artist = item.mediaMetadata.artist?.toString(),
                hasTrack = true,
                playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED,
                artworkKey = item.toPlaybackQueueItem().toPlaybackArtworkKey()
                    .takeIf { it.contentUri.isNotBlank() },
            )
            publish(context, next)
        }

        internal fun publishPaused(context: Context) {
            liveState?.let { publish(context, it.copy(playing = false)) }
        }

        private fun publish(context: Context, state: WidgetState) {
            if (state == liveState) return
            liveState = state
            renderLiveWidgets(context, state)
        }

        private fun renderLiveWidgets(context: Context, state: WidgetState) {
            val manager = AppWidgetManager.getInstance(context)
            val wide = manager.getAppWidgetIds(ComponentName(context, PlaybackWidgetProvider::class.java))
            val compact = manager.getAppWidgetIds(ComponentName(context, CompactPlaybackWidgetProvider::class.java))
            selectLiveArtwork(
                context.applicationContext,
                state.artworkKey.takeIf { wide.isNotEmpty() || compact.isNotEmpty() },
            )
            render(context, manager, wide, R.layout.playback_widget, state)
            render(context, manager, compact, R.layout.playback_widget_compact, state)
        }

        private fun selectLiveArtwork(context: Context, key: PlaybackArtworkKey?) {
            if (liveArtwork.key == key) return
            artworkLoadJob?.cancel()
            artworkLoadJob = null
            val request = liveArtwork.select(key) ?: return
            artworkLoadJob = artworkScope.launch {
                val cover = loadWidgetCover(context, request.key)
                ensureActive()
                if (liveArtwork.complete(request, cover)) {
                    liveState?.let { renderLiveWidgets(context, it) }
                }
            }
        }

        private suspend fun loadWidgetCover(context: Context, key: PlaybackArtworkKey): Bitmap? = try {
            loadArtworkBitmap(
                context = context,
                contentUri = key.contentUri,
                dateModifiedEpochSeconds = key.dateModifiedEpochSeconds,
                fileSizeBytes = key.fileSizeBytes,
                targetSizePx = ARTWORK_SIZE_PX,
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            Log.w(TAG, "Could not load playback widget artwork", failure)
            null
        }

        private fun render(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            layout: Int,
            state: WidgetState,
            previewCover: Bitmap? = null,
        ) {
            if (ids.isEmpty()) return
            val launch = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
            val compact = layout == R.layout.playback_widget_compact
            val defaultWidth = if (compact) 108f else 232f
            val defaultHeight = if (compact) 100f else 108f
            fun viewsForSize(width: Float, height: Float) = RemoteViews(context.packageName, layout).apply {
                setTextViewText(
                    R.id.widget_title,
                    if (state.hasTrack) state.title?.takeIf(String::isNotBlank)
                        ?: context.getString(R.string.music_unknown_title)
                    else context.getString(R.string.app_name),
                )
                setTextViewText(
                    R.id.widget_artist,
                    if (state.hasTrack) state.artist?.takeIf(String::isNotBlank)
                        ?: context.getString(R.string.music_unknown_artist)
                    else context.getString(R.string.queue_empty),
                )
                val source = previewCover ?: liveArtwork.visible
                if (!compact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val tint = backdropTint(context, source)
                    setColorStateList(
                        android.R.id.background,
                        "setBackgroundTintList",
                        tint?.first,
                        tint?.second,
                    )
                }
                val cover = coverForLayout(context, compact, width, height, source)
                if (cover == null) setImageViewResource(R.id.widget_artwork, R.drawable.ic_album_placeholder)
                else setImageViewBitmap(R.id.widget_artwork, cover)

                setOnClickPendingIntent(R.id.widget_track, launch)
                setOnClickPendingIntent(if (compact) R.id.widget_track_labels else R.id.widget_artwork, launch)
                setImageViewResource(
                    R.id.widget_play_pause,
                    if (state.playing) R.drawable.ic_widget_pause else R.drawable.ic_player_play,
                )
                setContentDescription(
                    R.id.widget_play_pause,
                    context.getString(if (state.playing) R.string.pause else R.string.play),
                )
                fun bindControl(id: Int, action: String) {
                    setBoolean(id, "setEnabled", state.hasTrack)
                    setInt(id, "setImageAlpha", if (state.hasTrack) 255 else 90)
                    setOnClickPendingIntent(id, if (state.hasTrack) controlIntent(context, action) else null)
                }
                bindControl(R.id.widget_play_pause, ACTION_TOGGLE)
                if (!compact) {
                    bindControl(R.id.widget_previous, ACTION_PREVIOUS)
                    bindControl(R.id.widget_next, ACTION_NEXT)
                }
            }
            for (id in ids) {
                val options = manager.getAppWidgetOptions(id)
                try {
                    val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                        .takeIf { it > 0 }?.toFloat() ?: defaultWidth
                    val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                        .takeIf { it > 0 }?.toFloat() ?: defaultHeight
                    val views = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        @Suppress("DEPRECATION")
                        val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                        val valid = sizes.orEmpty().filter { it.height > 0f && it.width > 0f }.distinct().take(16)
                        if (valid.isNotEmpty()) RemoteViews(valid.associateWith { viewsForSize(it.width, it.height) })
                        else viewsForSize(minWidth, minHeight)
                    } else {
                        val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
                            .takeIf { it > 0 }?.toFloat() ?: minWidth
                        val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                            .takeIf { it > 0 }?.toFloat() ?: minHeight
                        if (minWidth == maxWidth && minHeight == maxHeight) viewsForSize(minWidth, minHeight)
                        else RemoteViews(viewsForSize(maxWidth, minHeight), viewsForSize(minWidth, maxHeight))
                    }
                    manager.updateAppWidget(id, views)
                } catch (exception: RuntimeException) {
                    Log.w(TAG, "Could not deliver playback widget", exception)
                }
            }
        }

        private fun controlIntent(context: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, PlaybackWidgetProvider::class.java)
                    .setAction(action)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                PendingIntent.FLAG_IMMUTABLE,
            )

        private fun backdropTint(context: Context, artwork: Bitmap?): Pair<ColorStateList, ColorStateList>? {
            if (tintSource === artwork) return artworkTint
            tintSource = artwork
            artworkTint = artwork?.extractArtworkColor()?.toArgb()?.let { accent ->
                fun tintedSurface(nightMode: Int, fraction: Float): ColorStateList {
                    val configuration = Configuration(context.resources.configuration).apply {
                        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
                    }
                    val base = context.createConfigurationContext(configuration)
                        .getColor(R.color.playback_widget_surface)
                    return ColorStateList.valueOf(ColorUtils.blendARGB(base, accent, fraction))
                }
                tintedSurface(Configuration.UI_MODE_NIGHT_NO, 0.10f) to
                    tintedSurface(Configuration.UI_MODE_NIGHT_YES, 0.18f)
            }
            return artworkTint
        }

        private fun coverForLayout(
            context: Context,
            compact: Boolean,
            width: Float,
            height: Float,
            artwork: Bitmap?,
        ): Bitmap? {
            val nativeClip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            if (nativeClip && (compact || artwork == null || artwork.width == artwork.height)) return artwork
            // Legacy hosts need rounded pixels. The wide layout also needs a square intrinsic aspect ratio.
            val source = artwork ?: run {
                val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                placeholder?.takeIf { it.first == nightMode }?.second
                    ?: renderPlaceholderArtwork(context, ARTWORK_SIZE_PX)
                        ?.also { placeholder = nightMode to it }
            } ?: return null
            if (preparedArtworkSource !== source) {
                preparedArtworkSource = source
                preparedArtwork.evictAll()
            }
            val coverHeight = if (compact) height else (height - 32f).coerceAtLeast(1f)
            val coverWidth = if (compact) width else coverHeight
            val outputEdge = minOf(ARTWORK_SIZE_PX, maxOf(source.width, source.height))
            val outputScale = outputEdge / maxOf(coverWidth, coverHeight)
            val bitmapWidth = (coverWidth * outputScale).roundToInt().coerceAtLeast(1)
            val bitmapHeight = (coverHeight * outputScale).roundToInt().coerceAtLeast(1)
            val radius = when {
                nativeClip -> 0f
                compact -> 16f * outputScale
                else -> 8f * outputScale
            }
            val geometry = ArtworkGeometry(bitmapWidth, bitmapHeight, radius)
            preparedArtwork.get(geometry)?.let { return it }
            val scale = maxOf(bitmapWidth.toFloat() / source.width, bitmapHeight.toFloat() / source.height)
            val transform = Matrix().apply {
                setScale(scale, scale)
                postTranslate((bitmapWidth - source.width * scale) / 2f, (bitmapHeight - source.height * scale) / 2f)
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    .apply { setLocalMatrix(transform) }
            }
            return createBitmap(bitmapWidth, bitmapHeight).also {
                Canvas(it).drawRoundRect(0f, 0f, bitmapWidth.toFloat(), bitmapHeight.toFloat(), radius, radius, paint)
                preparedArtwork.put(geometry, it)
            }
        }

    }
}

private data class ArtworkGeometry(val width: Int, val height: Int, val radius: Float)

class CompactPlaybackWidgetProvider : PlaybackWidgetProvider() {
    override val widgetLayout = R.layout.playback_widget_compact
}

private data class WidgetState(
    val title: String? = null,
    val artist: String? = null,
    val hasTrack: Boolean = false,
    val playing: Boolean = false,
    val artworkKey: PlaybackArtworkKey? = null,
)
