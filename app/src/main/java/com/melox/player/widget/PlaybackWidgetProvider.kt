package com.melox.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentCallbacks
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import top.yukonga.miuix.kmp.squircle.addSquircleRect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.melox.player.MainActivity
import com.melox.player.MeloxApplication
import com.melox.player.R
import com.melox.player.data.library.renderPlaceholderArtwork
import com.melox.player.data.playback.MiniPlaybackSnapshotStore
import com.melox.player.playback.PlaybackArtworkKey
import com.melox.player.playback.WidgetPlaybackCommand
import com.melox.player.playback.acceptTrackSkip
import com.melox.player.playback.toPlaybackArtworkKey
import com.melox.player.playback.toPlaybackQueueItem
import com.melox.player.ui.component.library.ARTWORK_COLOR_SAMPLE_SIZE_PX
import com.melox.player.ui.component.library.extractArtworkColor
import com.melox.player.ui.component.library.loadArtworkBitmap
import com.melox.player.ui.theme.desktopCmfSeed
import com.melox.player.ui.theme.ArtworkContainerColors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal suspend fun awaitWidgetRenders(renders: Map<Int, Job>) {
    // A cover or appearance update can replace a render while it is being awaited.
    while (renders.values.any { !it.isCompleted }) renders.values.toList().joinAll()
}

@OptIn(UnstableApi::class)
open class PlaybackWidgetProvider : AppWidgetProvider() {
    internal open val variant = PlaybackWidgetVariant.ANDROID_WIDE

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (variant.xiaomi) confirmXiaomiWidgetPin(context, manager, variant, ids)
        val live = liveState
        if (live != null) {
            selectLiveArtwork(context.applicationContext, live.artworkKey)
            runAsync { render(context, manager, ids, variant, live).joinAll() }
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
            if (liveState != null) return@runAsync
            val cover = preview.artworkKey?.let { key ->
                withTimeoutOrNull(2_500L) { loadWidgetCover(context, key) }
            }
            if (liveState == null) {
                render(context, manager, ids, variant, preview, previewCover = cover).joinAll()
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
        if (intent.action == ACTION_PLAYBACK_WIDGET_PINNED) {
            showWidgetPinSuccess(context)
            return
        }
        if (variant.xiaomi && intent.action == ACTION_XIAOMI_UPDATE) {
            val manager = AppWidgetManager.getInstance(context)
            val installedIds = manager.getAppWidgetIds(ComponentName(context, variant.provider))
            val requestedIds = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)
            val ids = if (requestedIds == null) installedIds else installedIds.filter { it in requestedIds }.toIntArray()
            if (ids.isNotEmpty()) onUpdate(context, manager, ids)
            return
        }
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
        runAsync { WidgetPlaybackCommand.start(context, command) }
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
        internal const val ACTION_XIAOMI_UPDATE = "miui.appwidget.action.APPWIDGET_UPDATE"
        internal const val ACTION_TOGGLE = "com.melox.player.widget.TOGGLE"
        private const val ACTION_PLAY = "com.melox.player.widget.PLAY"
        private const val ACTION_PAUSE = "com.melox.player.widget.PAUSE"
        internal const val ACTION_PREVIOUS = "com.melox.player.widget.PREVIOUS"
        internal const val ACTION_NEXT = "com.melox.player.widget.NEXT"
        private const val ARTWORK_SIZE_PX = ARTWORK_COLOR_SAMPLE_SIZE_PX
        private val lastSkipTap = AtomicLong(Long.MIN_VALUE)
        private val artworkScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private val liveArtwork = WidgetArtworkSelection<PlaybackArtworkKey, Bitmap>()
        private var artworkLoadJob: Job? = null
        private var liveState: WidgetState? = null
        private var preparedArtworkSource: Bitmap? = null
        private val preparedArtwork = LruCache<ArtworkGeometry, Bitmap>(8)
        private var placeholder: Pair<Int, Bitmap>? = null
        private var colorSource: Bitmap? = null
        private var sourceColor: Color? = null
        private var artworkTint: Pair<ColorStateList, ColorStateList>? = null
        private var containerColors: Pair<ArtworkContainerColors, ArtworkContainerColors>? = null
        @Volatile private var xiaomiAppearance = XiaomiWidgetAppearance()

        internal fun observeWidgetAppearance(application: MeloxApplication) {
            artworkScope.launch {
                application.playbackDevice.map { it.kind.widgetSymbol }.distinctUntilChanged().drop(1).collect {
                    notifyXiaomiWidgets(application, dynamic = true, deviceOnly = true)
                }
            }
            application.registerComponentCallbacks(object : ComponentCallbacks {
                private var nightMode = application.resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK

                override fun onConfigurationChanged(newConfig: Configuration) {
                    val next = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
                    if (next == nightMode) return
                    nightMode = next
                    notifyXiaomiWidgets(application, dynamic = true)
                }

                override fun onLowMemory() = Unit
            })
            artworkScope.launch {
                application.settingsRepository.settings.map(XiaomiWidgetAppearance::from)
                    .distinctUntilChanged().collect { appearance ->
                        if (appearance == xiaomiAppearance) return@collect
                        val previous = xiaomiAppearance
                        xiaomiAppearance = appearance
                        if (previous.palette != appearance.palette || previous.dynamicSource != appearance.dynamicSource) {
                            containerColors = null
                            notifyXiaomiWidgets(application, dynamic = false)
                        }
                        notifyXiaomiWidgets(application, dynamic = true)
                    }
            }
        }

        private fun notifyXiaomiWidgets(application: MeloxApplication, dynamic: Boolean, deviceOnly: Boolean = false) {
            val manager = AppWidgetManager.getInstance(application)
            for (variant in PlaybackWidgetVariant.entries) {
                if (!variant.xiaomi || variant.dynamic != dynamic) continue
                if (deviceOnly && variant != PlaybackWidgetVariant.XIAOMI_DYNAMIC_WIDE &&
                    variant != PlaybackWidgetVariant.XIAOMI_DYNAMIC_COMPACT
                ) continue
                if (manager.getAppWidgetIds(ComponentName(application, variant.provider)).isNotEmpty()) {
                    application.sendBroadcast(Intent(application, variant.provider).setAction(ACTION_XIAOMI_UPDATE))
                }
            }
        }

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

        internal suspend fun publishPausedAndAwait(context: Context) {
            publishPaused(context)
            awaitWidgetRenders(pendingRenders)
        }

        private fun publish(context: Context, state: WidgetState) {
            if (state == liveState) return
            liveState = state
            renderLiveWidgets(context, state)
        }

        private fun renderLiveWidgets(context: Context, state: WidgetState) {
            val manager = AppWidgetManager.getInstance(context)
            val installed = PlaybackWidgetVariant.entries.map { variant ->
                variant to manager.getAppWidgetIds(ComponentName(context, variant.provider))
            }
            selectLiveArtwork(context.applicationContext, state.artworkKey.takeIf { installed.any { it.second.isNotEmpty() } })
            for ((variant, ids) in installed) render(context, manager, ids, variant, state)
        }

        private fun selectLiveArtwork(context: Context, key: PlaybackArtworkKey?) {
            if (liveArtwork.key == key) return
            pendingRenders.values.toList().forEach { it.cancel() }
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

        private val widgetWorker = Dispatchers.Default.limitedParallelism(1)
        private val pendingRenders = mutableMapOf<Int, Job>()

        private fun render(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            variant: PlaybackWidgetVariant,
            state: WidgetState,
            previewCover: Bitmap? = null,
        ): List<Job> {
            if (ids.isEmpty() || (liveArtwork.loading && state.playing)) return emptyList()
            val launch = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
            val compact = variant.layout == R.layout.playback_widget_compact
            val source = previewCover ?: liveArtwork.visible ?: placeholderCover(context)
            if (variant.dynamic) {
                val appearance = xiaomiAppearance
                val seed = colorForArtwork(source)
                return ids.map { id ->
                    pendingRenders.remove(id)?.cancel()
                    val job = artworkScope.launch {
                        try {
                            val palette = withContext(widgetWorker) {
                                val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                                val dark = resolveXiaomiWidgetDark(appearance, source, state.hasTrack, night == Configuration.UI_MODE_NIGHT_YES)
                                appearance.playbackPalette(dark, seed, state.hasTrack) { context.desktopCmfSeed() }
                            }
                            val views = withContext(widgetWorker) {
                                val options = manager.getAppWidgetOptions(id)
                                buildDynamicViews(context, variant, state, source, appearance, launch, options, palette)
                            }
                            ensureActive()
                            try {
                                manager.updateAppWidget(id, views)
                            } catch (rejected: IllegalArgumentException) {
                                Log.w(TAG, "Retrying widget with one small layout", rejected)
                                val fallback = withContext(widgetWorker) {
                                    XiaomiWidgetRenderer(WidgetImageBudget(256, 256, 1), palette).viewsForSize(
                                        context, variant, state, source, palette.isDark, appearance.backgroundStyle,
                                        null, launch, variant.minWidthDp, variant.minHeightDp,
                                    )
                                }
                                ensureActive()
                                manager.updateAppWidget(id, fallback)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            Log.w(TAG, "Could not render dynamic widget", failure)
                        } finally {
                            if (pendingRenders[id] === coroutineContext[Job]) pendingRenders.remove(id)
                        }
                    }
                    pendingRenders[id] = job
                    job
                }
            }
            val useAndroidTint = !variant.xiaomi && !compact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val classicXiaomi = variant.xiaomi && !variant.dynamic
            val accent = if (useAndroidTint) colorForArtwork(source) else null
            val palette = if (classicXiaomi) colorsForArtwork(source) else null
            val wideColors = if (classicXiaomi && !compact) {
                val appearance = xiaomiAppearance
                val seed = colorForArtwork(source)
                fun colors(dark: Boolean) = appearance.playbackPalette(dark, seed, state.hasTrack) {
                    context.desktopCmfSeed()
                }
                colors(false) to colors(true)
            } else null
            fun viewsForSize(width: Float, height: Float): RemoteViews {
                return RemoteViews(context.packageName, variant.layout).apply {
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
                    if (useAndroidTint) {
                        val tint = backdropTint(context, accent)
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
                    bindPlaybackIcons(context, state.playing)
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
                    if (classicXiaomi) applyArtworkPalette(context, palette, wideColors)
                }
            }
            for (id in ids) {
                val options = manager.getAppWidgetOptions(id)
                try {
                    val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                        .takeIf { it > 0 }?.toFloat() ?: variant.minWidthDp
                    val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                        .takeIf { it > 0 }?.toFloat() ?: variant.minHeightDp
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
            return emptyList()
        }

        private suspend fun buildDynamicViews(
            context: Context, variant: PlaybackWidgetVariant, state: WidgetState, source: Bitmap?,
            appearance: XiaomiWidgetAppearance, launch: PendingIntent, options: Bundle, palette: WidgetPalette,
        ): RemoteViews {
            val metrics = context.resources.displayMetrics
            val device = (context.applicationContext as MeloxApplication).playbackDevice.value.kind.widgetSymbol
            val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 }
                ?.toFloat() ?: variant.minWidthDp
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).takeIf { it > 0 }
                ?.toFloat() ?: variant.minHeightDp
            val sizes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                @Suppress("DEPRECATION")
                options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                    .orEmpty().filter { it.width > 0 && it.height > 0 }.distinct().take(16)
            } else emptyList()
            val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH).toFloat().coerceAtLeast(minWidth)
            val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat().coerceAtLeast(minHeight)
            val dual = Build.VERSION.SDK_INT < Build.VERSION_CODES.S && (maxWidth != minWidth || maxHeight != minHeight)
            val count = if (dual) 2 else sizes.size.coerceAtLeast(1)
            val renderer = XiaomiWidgetRenderer(WidgetImageBudget(metrics.widthPixels, metrics.heightPixels, count), palette)
            val job = kotlinx.coroutines.currentCoroutineContext()[Job]
            fun views(width: Float, height: Float): RemoteViews {
                job?.ensureActive()
                return renderer.viewsForSize(
                    context, variant, state, source, palette.isDark, appearance.backgroundStyle, device, launch, width, height,
                )
            }
            return when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && sizes.isNotEmpty() ->
                    RemoteViews(sizes.associateWith { views(it.width, it.height) })
                dual -> RemoteViews(views(maxWidth, minHeight), views(minWidth, maxHeight))
                else -> views(minWidth, minHeight)
            }
        }

        internal fun controlIntent(context: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, PlaybackWidgetProvider::class.java)
                    .setAction(action)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                PendingIntent.FLAG_IMMUTABLE,
            )

        private fun colorsForArtwork(source: Bitmap?): Pair<ArtworkContainerColors, ArtworkContainerColors>? {
            val accent = colorForArtwork(source) ?: return null
            val artworkPalette = xiaomiAppearance.palette
            return containerColors ?: (artworkPalette.containerColors(accent, dark = false) to
                artworkPalette.containerColors(accent, dark = true)).also { containerColors = it }
        }

        private fun colorForArtwork(artwork: Bitmap?): Color? {
            if (colorSource !== artwork) {
                colorSource = artwork
                sourceColor = artwork?.extractArtworkColor()
                artworkTint = null
                containerColors = null
            }
            return sourceColor
        }

        private fun backdropTint(context: Context, color: Color?): Pair<ColorStateList, ColorStateList>? {
            artworkTint?.let { return it }
            artworkTint = color?.toArgb()?.let { accent ->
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

        private fun RemoteViews.applyArtworkPalette(
            context: Context,
            palette: Pair<ArtworkContainerColors, ArtworkContainerColors>?,
            wideColors: Pair<WidgetPalette, WidgetPalette>?,
        ) {
            val background = palette?.let { it.first.background.toArgb() to it.second.background.toArgb() }
            val foreground = palette?.let { it.first.foreground.toArgb() to it.second.foreground.toArgb() }
            if (wideColors == null) {
                // SRC_ATOP recolors the existing gradient while preserving its alpha and shape.
                setArtworkColor(context, R.id.widget_artwork_fade, "setColorFilter", background, android.R.color.black)
                setArtworkColor(context, R.id.widget_title, "setTextColor", foreground, android.R.color.white)
                setArtworkColor(context, R.id.widget_artist, "setTextColor", foreground, R.color.playback_widget_compact_fallback_artist)
                setArtworkColor(context, R.id.widget_play_pause, "setColorFilter", foreground, android.R.color.white)
            } else {
                val (light, dark) = wideColors
                // Color a child so the original rounded root still supplies the clipping outline.
                setArtworkColor(context, R.id.widget_dynamic_background, "setBackgroundColor", background, android.R.color.transparent)
                setArtworkColor(context, R.id.widget_title, "setTextColor", light.title to dark.title, R.color.playback_widget_content)
                setArtworkColor(context, R.id.widget_artist, "setTextColor", light.state to dark.state, R.color.playback_widget_secondary)
                for (id in intArrayOf(R.id.widget_previous, R.id.widget_play_pause, R.id.widget_next)) {
                    setArtworkColor(context, id, "setColorFilter", light.iconTint to dark.iconTint, R.color.playback_widget_content)
                }
            }
        }

        private fun RemoteViews.setArtworkColor(context: Context, id: Int, method: String, colors: Pair<Int, Int>?, fallback: Int) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (colors == null) setColor(id, method, fallback)
                else setColorInt(id, method, colors.first, colors.second)
            } else {
                val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
                val color = colors?.let { if (dark) it.second else it.first } ?: context.getColor(fallback)
                setInt(id, method, color)
            }
        }

        private fun placeholderCover(context: Context): Bitmap? {
            val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            return placeholder?.takeIf { it.first == nightMode }?.second
                ?: renderPlaceholderArtwork(context, ARTWORK_SIZE_PX)?.also { placeholder = nightMode to it }
        }

        private fun coverForLayout(
            context: Context,
            compact: Boolean,
            width: Float,
            height: Float,
            artwork: Bitmap?,
        ): Bitmap? {
            val source = artwork ?: placeholderCover(context) ?: return null
            if (preparedArtworkSource !== source) {
                preparedArtworkSource = source
                preparedArtwork.evictAll()
            }
            val resources = context.resources
            val density = resources.displayMetrics.density
            val coverHeight = if (compact) height else {
                val marginDp = resources.getDimension(R.dimen.playback_widget_wide_artwork_margin) / density
                (height - 2f * marginDp).coerceAtLeast(1f)
            }
            val coverWidth = if (compact) width else coverHeight
            val outputEdge = minOf(ARTWORK_SIZE_PX, maxOf(source.width, source.height))
            val outputScale = outputEdge / maxOf(coverWidth, coverHeight)
            val bitmapWidth = (coverWidth * outputScale).roundToInt().coerceAtLeast(1)
            val bitmapHeight = (coverHeight * outputScale).roundToInt().coerceAtLeast(1)
            val radius = when {
                compact -> resources.getDimension(R.dimen.playback_widget_corner_radius) / density * outputScale
                else -> resources.getDimension(R.dimen.playback_widget_wide_artwork_corner_radius) / density * outputScale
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
                Canvas(it).drawPath(Path().apply {
                    addSquircleRect(bitmapWidth.toFloat(), bitmapHeight.toFloat(), radius)
                }.asAndroidPath(), paint)
                preparedArtwork.put(geometry, it)
            }
        }

    }
}

private data class ArtworkGeometry(val width: Int, val height: Int, val radius: Float)

class CompactPlaybackWidgetProvider : PlaybackWidgetProvider() {
    override val variant = PlaybackWidgetVariant.ANDROID_COMPACT
}

class XiaomiCompactPlaybackWidgetProvider : PlaybackWidgetProvider() {
    override val variant = PlaybackWidgetVariant.XIAOMI_COMPACT
}

class XiaomiWidePlaybackWidgetProvider : PlaybackWidgetProvider() {
    override val variant = PlaybackWidgetVariant.XIAOMI_WIDE
}

class XiaomiDynamicCompactPlaybackWidgetProvider : PlaybackWidgetProvider() {
    override val variant = PlaybackWidgetVariant.XIAOMI_DYNAMIC_COMPACT
}

class XiaomiDynamicWidePlaybackWidgetProvider : PlaybackWidgetProvider() {
    override val variant = PlaybackWidgetVariant.XIAOMI_DYNAMIC_WIDE
}

class XiaomiDynamicBarTitlePlaybackWidgetProvider : PlaybackWidgetProvider() {
    override val variant = PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_TITLE
}

class XiaomiDynamicBarCoverPlaybackWidgetProvider : PlaybackWidgetProvider() {
    override val variant = PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_COVER
}

internal enum class PlaybackWidgetVariant(
    val provider: Class<out PlaybackWidgetProvider>,
    val layout: Int,
    val minWidthDp: Float,
    val minHeightDp: Float,
    val xiaomi: Boolean = false,
    val dynamic: Boolean = false,
) {
    ANDROID_WIDE(PlaybackWidgetProvider::class.java, R.layout.playback_widget, 232f, 108f),
    ANDROID_COMPACT(CompactPlaybackWidgetProvider::class.java, R.layout.playback_widget_compact, 108f, 100f),
    XIAOMI_WIDE(XiaomiWidePlaybackWidgetProvider::class.java, R.layout.playback_widget, 300f, 110f, xiaomi = true),
    XIAOMI_COMPACT(XiaomiCompactPlaybackWidgetProvider::class.java, R.layout.playback_widget_compact, 110f, 110f, xiaomi = true),
    XIAOMI_DYNAMIC_WIDE(
        XiaomiDynamicWidePlaybackWidgetProvider::class.java,
        R.layout.widget_xiaomi_player_wide,
        300f,
        110f,
        xiaomi = true,
        dynamic = true,
    ),
    XIAOMI_DYNAMIC_COMPACT(
        XiaomiDynamicCompactPlaybackWidgetProvider::class.java,
        R.layout.widget_xiaomi_player_compact,
        110f,
        110f,
        xiaomi = true,
        dynamic = true,
    ),
    XIAOMI_DYNAMIC_BAR_TITLE(
        XiaomiDynamicBarTitlePlaybackWidgetProvider::class.java,
        R.layout.widget_xiaomi_player_bar_title,
        110f,
        55f,
        xiaomi = true,
        dynamic = true,
    ),
    XIAOMI_DYNAMIC_BAR_COVER(
        XiaomiDynamicBarCoverPlaybackWidgetProvider::class.java,
        R.layout.widget_xiaomi_player_bar_cover,
        110f,
        55f,
        xiaomi = true,
        dynamic = true,
    ),
}

internal data class WidgetState(
    val title: String? = null,
    val artist: String? = null,
    val hasTrack: Boolean = false,
    val playing: Boolean = false,
    val artworkKey: PlaybackArtworkKey? = null,
)
