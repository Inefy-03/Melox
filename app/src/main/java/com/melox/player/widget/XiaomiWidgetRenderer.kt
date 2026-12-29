package com.melox.player.widget

import android.app.PendingIntent
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.util.LruCache
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import com.melox.player.R
import com.melox.player.data.library.renderPlaceholderArtwork
import com.melox.player.model.PlaybackBackgroundStyle
import kotlin.math.roundToInt

/**
 * 背景跟随小米小组件渲染（2×2 / 4×2 / 2×1 标题版 / 2×1 封面版）。
 *
 * - 版式与交互对齐小米桌面音乐小组件：2×2 对齐小米控制中心音乐卡（13dp 内边距、40dp 封面、
 *   28dp 圆钮、28/34/28dp 控制键），4×2 左封面 + 右文字列，两个 2×1 分别为标题版与封面版；
 * - 外观不提供自定义：字号固定默认（15sp / 12sp / 18sp），背景与深浅模式跟随播放界面设置
 *   （[PlaybackBackgroundStyle] 与 [XiaomiWidgetAppearance]），由 [composeWidgetBackground] 合成；
 * - 状态与封面来自 [PlaybackWidgetProvider] 的实时 / 落盘快照，控制按钮发往
 *   [PlaybackWidgetProvider] 既有广播动作（TOGGLE / PREVIOUS / NEXT）。
 */
internal class XiaomiWidgetRenderer(private val budget: WidgetImageBudget) {
    private data class BackgroundKey(
        val source: Bitmap?, val generation: Int, val width: Int, val height: Int,
        val dark: Boolean, val style: PlaybackBackgroundStyle, val density: Int, val pixels: Int,
    )

    companion object {
        private val backgrounds = object : LruCache<BackgroundKey, Bitmap>(8 * 1024 * 1024) {
            override fun sizeOf(key: BackgroundKey, value: Bitmap) = value.allocationByteCount
        }
    }


    private data class ArtworkGeometry(val width: Int, val height: Int, val radius: Float)

    private val artworkEdge = budget.coverEdge
    private var preparedArtworkSource: Bitmap? = null
    private val preparedArtwork = LruCache<ArtworkGeometry, Bitmap>(8)
    private var placeholder: Pair<Int, Bitmap>? = null

    fun viewsForSize(
        context: Context,
        variant: PlaybackWidgetVariant,
        state: WidgetState,
        artwork: Bitmap?,
        dark: Boolean,
        backgroundStyle: PlaybackBackgroundStyle,
        audioDevice: VariableSymbol?,
        launch: PendingIntent,
        width: Float,
        height: Float,
    ): RemoteViews = when (variant) {
        PlaybackWidgetVariant.XIAOMI_DYNAMIC_COMPACT ->
            compactViews(context, state, artwork, dark, backgroundStyle, audioDevice, launch, width, height)
        PlaybackWidgetVariant.XIAOMI_DYNAMIC_WIDE ->
            wideViews(context, state, artwork, dark, backgroundStyle, audioDevice, launch, width, height)
        PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_TITLE ->
            barTitleViews(context, state, artwork, dark, backgroundStyle, launch, width, height)
        PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_COVER ->
            barCoverViews(context, state, artwork, dark, backgroundStyle, launch, width, height)
        else -> error("Not a Xiaomi widget variant: $variant")
    }

    /** 平板小网格（API 31+）等比缩放：字号之外的内边距、封面、按钮与间距全部按 [scale] 缩小。 */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun RemoteViews.applyCompactScale(
        density: Float,
        scale: Float,
        insetDp: Float,
        coverBaseDp: Float,
    ): Float {
        val scaled = { dp: Float -> (dp * scale * density).roundToInt() }
        val insetPx = scaled(insetDp)
        setViewPadding(R.id.widget_compact_content, insetPx, insetPx, insetPx, insetPx)
        val coverPx = scaled(coverBaseDp)
        setViewLayoutWidth(R.id.widget_cover, coverPx.toFloat(), TypedValue.COMPLEX_UNIT_PX)
        setViewLayoutHeight(R.id.widget_cover, coverPx.toFloat(), TypedValue.COMPLEX_UNIT_PX)
        setViewLayoutMargin(
            R.id.widget_artist,
            RemoteViews.MARGIN_TOP,
            scaled(2f).toFloat(),
            TypedValue.COMPLEX_UNIT_PX,
        )
        setViewLayoutMargin(
            R.id.widget_compact_controls,
            RemoteViews.MARGIN_TOP,
            scaled(3f).toFloat(),
            TypedValue.COMPLEX_UNIT_PX,
        )
        val playPx = scaled(34f)
        setViewLayoutHeight(R.id.widget_compact_play_slot, playPx.toFloat(), TypedValue.COMPLEX_UNIT_PX)
        setViewLayoutWidth(R.id.widget_play_pause, playPx.toFloat(), TypedValue.COMPLEX_UNIT_PX)
        setViewLayoutHeight(R.id.widget_play_pause, playPx.toFloat(), TypedValue.COMPLEX_UNIT_PX)
        val sidePx = scaled(28f)
        for (id in intArrayOf(R.id.widget_previous, R.id.widget_next)) {
            setViewLayoutWidth(id, sidePx.toFloat(), TypedValue.COMPLEX_UNIT_PX)
            setViewLayoutHeight(id, sidePx.toFloat(), TypedValue.COMPLEX_UNIT_PX)
        }
        val openPx = scaled(28f)
        setViewLayoutWidth(R.id.widget_open_app, openPx.toFloat(), TypedValue.COMPLEX_UNIT_PX)
        setViewLayoutHeight(R.id.widget_open_app, openPx.toFloat(), TypedValue.COMPLEX_UNIT_PX)
        val openPadPx = scaled(6f)
        setViewPadding(R.id.widget_open_app, openPadPx, openPadPx, openPadPx, openPadPx)
        return coverBaseDp * scale
    }

    /** 2×2：左上小封面 + 右上打开应用按钮 + 歌名 / 艺术家 + 上一首 / 播放暂停 / 下一首。 */
    private fun compactViews(
        context: Context,
        state: WidgetState,
        artwork: Bitmap?,
        dark: Boolean,
        backgroundStyle: PlaybackBackgroundStyle,
        audioDevice: VariableSymbol?,
        launch: PendingIntent,
        width: Float,
        height: Float,
    ): RemoteViews {
        val palette = widgetPalette(dark)
        return RemoteViews(context.packageName, PlaybackWidgetVariant.XIAOMI_DYNAMIC_COMPACT.layout).apply {
            applyXiaomiBackground(context, artwork, width, height, dark, backgroundStyle)
            setTextViewText(R.id.widget_title, widgetTitleText(context, state))
            setTextViewText(R.id.widget_artist, widgetArtistText(context, state))
            // 以手机 2×2（146dp 卡片）为设计基准，平板小网格按实际卡片高度「完全等比缩小」：
            // scale = height / 146dp（上限 1，不放大）。手机（>=144dp，正常 146dp+）scale=1，
            // 只设 DIP 字号 15f / 12f，不调用任何尺寸覆盖 API，观感与原始设计一致；
            // 平板小网格（实测约 107dp）scale≈0.73，字号 / 内边距 / 封面 / 按钮 / 右上钮 / 间距
            // 全部同比例缩放，保证各元素比例与手机版一致且底部三键不被裁切。
            val res = context.resources
            val density = res.displayMetrics.density
            val insetDp = res.getDimension(R.dimen.widget_xiaomi_compact_inset) / density
            val coverBaseDp = res.getDimension(R.dimen.widget_xiaomi_compact_cover_size) / density
            val scale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && height < 144f) {
                (height / 146f).coerceIn(0.6f, 1f)
            } else {
                1f
            }
            setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_DIP, 15f * scale)
            setTextViewTextSize(R.id.widget_artist, TypedValue.COMPLEX_UNIT_DIP, 12f * scale)
            val coverDp = if (scale < 1f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                applyCompactScale(density, scale, insetDp, coverBaseDp)
            } else {
                coverBaseDp
            }
            // 左上角小封面：API 31+ 原图交给 ImageView 圆角背景 + outline；低版本烘圆角方图
            val thumb = compactCoverThumb(context, artwork, coverDp)
            if (thumb == null) setImageViewResource(R.id.widget_cover, R.drawable.ic_album_placeholder)
            else setImageViewBitmap(R.id.widget_cover, thumb)

            setOnClickPendingIntent(R.id.widget_cover, launch)
            setOnClickPendingIntent(R.id.widget_title, launch)
            setOnClickPendingIntent(R.id.widget_artist, launch)
            setOnClickPendingIntent(R.id.widget_open_app, launch)
            setImageViewResource(
                R.id.widget_play_pause,
                if (state.playing) R.drawable.mg_ic_widget_pause else R.drawable.mg_ic_widget_play,
            )
            setContentDescription(R.id.widget_play_pause, context.getString(R.string.widget_play_pause_desc))
            bindWidgetControl(context, R.id.widget_previous, PlaybackWidgetProvider.ACTION_PREVIOUS, state.hasTrack)
            bindWidgetControl(context, R.id.widget_play_pause, PlaybackWidgetProvider.ACTION_TOGGLE, state.hasTrack)
            bindWidgetControl(context, R.id.widget_next, PlaybackWidgetProvider.ACTION_NEXT, state.hasTrack)
            setTextColor(R.id.widget_title, palette.title)
            setTextColor(R.id.widget_artist, palette.state)
            for (id in intArrayOf(R.id.widget_previous, R.id.widget_play_pause, R.id.widget_next)) {
                setInt(id, "setColorFilter", palette.iconTint)
            }
            // 右上角按钮：有外接音频设备 → 套圆片底并显示设备图标；没设备 → 不套圈（投屏图标）。
            bindOpenAppButton(context, palette, audioDevice, budget.iconEdge, scale)
        }
    }

    /** 4×2：左封面 + 右文字列（状态 + 歌名）+ 上一首 / 播放暂停 / 下一首 + 右上打开应用。 */
    private fun wideViews(
        context: Context,
        state: WidgetState,
        artwork: Bitmap?,
        dark: Boolean,
        backgroundStyle: PlaybackBackgroundStyle,
        audioDevice: VariableSymbol?,
        launch: PendingIntent,
        width: Float,
        height: Float,
    ): RemoteViews {
        val palette = widgetPalette(dark)
        return RemoteViews(context.packageName, PlaybackWidgetVariant.XIAOMI_DYNAMIC_WIDE.layout).apply {
            applyXiaomiBackground(context, artwork, width, height, dark, backgroundStyle)
            val density = context.resources.displayMetrics.density
            val marginPx = (10f * density).roundToInt()
            setViewPadding(R.id.widget_root, marginPx, marginPx, marginPx, marginPx)
            // 显式写 VISIBLE / GONE：RemoteViews 增量 apply，不写可见性会残留上一次的 GONE。
            if (artwork != null) {
                setViewVisibility(R.id.widget_cover, View.VISIBLE)
                val coverPx = ((height - 20f) * density).roundToInt().coerceAtLeast(32)
                val safeCover = if (artwork.config == Bitmap.Config.HARDWARE) {
                    artwork.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    artwork
                }
                val coverArt = squareCoverBitmap(safeCover, minOf(coverPx, artworkEdge))
                if (safeCover !== artwork) safeCover.recycle()
                setImageViewBitmap(R.id.widget_cover, coverArt)
            } else {
                setViewVisibility(R.id.widget_cover, View.GONE)
            }
            setTextViewText(
                R.id.widget_title,
                if (state.hasTrack) {
                    state.title?.takeIf(String::isNotBlank) ?: context.getString(R.string.widget_xiaomi_unknown_title)
                } else {
                    context.getString(R.string.widget_xiaomi_empty)
                },
            )
            setTextViewText(
                R.id.widget_state_label,
                context.getString(if (state.playing) R.string.widget_state_playing else R.string.widget_state_continue),
            )
            setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextViewTextSize(R.id.widget_state_label, TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(R.id.widget_title, palette.title)
            setTextColor(R.id.widget_state_label, palette.state)
            setImageViewResource(
                R.id.widget_play_pause,
                if (state.playing) R.drawable.mg_ic_widget_pause else R.drawable.mg_ic_widget_play,
            )
            setContentDescription(R.id.widget_play_pause, context.getString(R.string.widget_play_pause_desc))
            for (id in intArrayOf(R.id.widget_prev, R.id.widget_play_pause, R.id.widget_next)) {
                setInt(id, "setColorFilter", palette.iconTint)
            }
            setOnClickPendingIntent(R.id.widget_background, launch)
            setOnClickPendingIntent(R.id.widget_title, launch)
            setOnClickPendingIntent(R.id.widget_state_label, launch)
            setOnClickPendingIntent(R.id.widget_open_app, launch)
            bindWidgetControl(context, R.id.widget_prev, PlaybackWidgetProvider.ACTION_PREVIOUS, state.hasTrack)
            bindWidgetControl(context, R.id.widget_play_pause, PlaybackWidgetProvider.ACTION_TOGGLE, state.hasTrack)
            bindWidgetControl(context, R.id.widget_next, PlaybackWidgetProvider.ACTION_NEXT, state.hasTrack)
            bindOpenAppButton(context, palette, audioDevice, budget.iconEdge)
        }
    }

    /** 2×1 标题版：左侧歌名 / 艺术家 + 右侧圆形播放暂停钮。 */
    private fun barTitleViews(
        context: Context,
        state: WidgetState,
        artwork: Bitmap?,
        dark: Boolean,
        backgroundStyle: PlaybackBackgroundStyle,
        launch: PendingIntent,
        width: Float,
        height: Float,
    ): RemoteViews {
        val palette = widgetPalette(dark)
        return RemoteViews(context.packageName, PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_TITLE.layout).apply {
            applyXiaomiBackground(context, artwork, width, height, dark, backgroundStyle)
            setTextViewText(R.id.widget_title, widgetTitleText(context, state))
            setTextViewText(R.id.widget_artist, widgetArtistText(context, state))
            setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextViewTextSize(R.id.widget_artist, TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(R.id.widget_title, palette.title)
            setTextColor(R.id.widget_artist, palette.state)
            setOnClickPendingIntent(R.id.widget_background, launch)
            setOnClickPendingIntent(R.id.widget_title, launch)
            setOnClickPendingIntent(R.id.widget_artist, launch)
            bindBarCircleButton(
                R.id.widget_play_pause,
                palette,
                if (state.playing) R.drawable.mg_ic_widget_pause else R.drawable.mg_ic_widget_play,
            )
            setContentDescription(R.id.widget_play_pause, context.getString(R.string.widget_play_pause_desc))
            bindWidgetControl(context, R.id.widget_play_pause, PlaybackWidgetProvider.ACTION_TOGGLE, state.hasTrack)
        }
    }

    /** 2×1 封面版：圆角专辑封面 + 播放暂停钮 + 最右侧下一首钮。 */
    private fun barCoverViews(
        context: Context,
        state: WidgetState,
        artwork: Bitmap?,
        dark: Boolean,
        backgroundStyle: PlaybackBackgroundStyle,
        launch: PendingIntent,
        width: Float,
        height: Float,
    ): RemoteViews {
        val palette = widgetPalette(dark)
        return RemoteViews(context.packageName, PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_COVER.layout).apply {
            applyXiaomiBackground(context, artwork, width, height, dark, backgroundStyle)
            // 容器自适应（不裁图片）：内容行上下 padding 保持 0、由 center_vertical 按实际卡片高度
            // 自动均分上下留白，避免上下 padding 过大把 40dp 封面容器挤出/裁切；
            // 左右 padding 设为与理论上下留白相同的 inset，封面容器固定正方形 coverPx，
            // 播放键间距随 coverPx / inset 联动，保持距卡左 63dp。
            val res = context.resources
            val density = res.displayMetrics.density
            val minInsetPx = 6f * density
            val heightPx = height * density
            val coverPx = minOf(
                res.getDimension(R.dimen.widget_xiaomi_compact_cover_size),
                heightPx - 2f * minInsetPx,
            ).roundToInt().coerceAtLeast(1)
            val insetPx = ((heightPx - coverPx) / 2f).roundToInt().coerceAtLeast(minInsetPx.roundToInt())
            val contentId = R.id.widget_bar_cover_content
            val coverId = R.id.widget_cover
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setViewPadding(contentId, insetPx, 0, insetPx, 0)
                setViewLayoutWidth(coverId, coverPx.toFloat(), TypedValue.COMPLEX_UNIT_PX)
                setViewLayoutHeight(coverId, coverPx.toFloat(), TypedValue.COMPLEX_UNIT_PX)
                val playScreenPx = 63f * density
                val gapPx = (playScreenPx - insetPx - coverPx).roundToInt()
                setViewLayoutMargin(
                    R.id.widget_play_pause,
                    RemoteViews.MARGIN_START,
                    gapPx.toFloat(),
                    TypedValue.COMPLEX_UNIT_PX,
                )
            }
            // 图片显示方式与 2×2 / 4×2 一致：API 31+ 原图交给 ImageView centerCrop + 圆角 outline，
            // 低版本由 compactCoverThumb 烘圆角。
            val thumb = compactCoverThumb(context, artwork, coverPx / density)
            if (thumb == null) setImageViewResource(coverId, R.drawable.ic_album_placeholder)
            else setImageViewBitmap(coverId, thumb)
            setOnClickPendingIntent(R.id.widget_background, launch)
            setOnClickPendingIntent(coverId, launch)
            setImageViewResource(
                R.id.widget_play_pause,
                if (state.playing) R.drawable.mg_ic_widget_pause else R.drawable.mg_ic_widget_play,
            )
            setContentDescription(R.id.widget_play_pause, context.getString(R.string.widget_play_pause_desc))
            bindWidgetControl(context, R.id.widget_play_pause, PlaybackWidgetProvider.ACTION_TOGGLE, state.hasTrack)
            setImageViewResource(R.id.widget_next, R.drawable.mg_ic_widget_skip_next)
            setContentDescription(R.id.widget_next, context.getString(R.string.widget_next_desc))
            bindWidgetControl(context, R.id.widget_next, PlaybackWidgetProvider.ACTION_NEXT, state.hasTrack)
            for (id in intArrayOf(R.id.widget_play_pause, R.id.widget_next)) {
                setInt(id, "setColorFilter", palette.iconTint)
            }
        }
    }

    private fun RemoteViews.applyXiaomiBackground(
        context: Context,
        artwork: Bitmap?,
        width: Float,
        height: Float,
        dark: Boolean,
        backgroundStyle: PlaybackBackgroundStyle,
    ) {
        val key = BackgroundKey(
            artwork, artwork?.generationId ?: 0, width.roundToInt().coerceAtLeast(64),
            height.roundToInt().coerceAtLeast(64), dark, backgroundStyle,
            context.resources.displayMetrics.densityDpi, budget.backgroundPixels,
        )
        val image = backgrounds.get(key) ?: composeWidgetBackground(
            context, artwork, key.width, key.height, dark, backgroundStyle, key.pixels,
        ).also { backgrounds.put(key, it) }
        setImageViewBitmap(R.id.widget_background, image)
        // 圆角不烘进位图：交给宿主按真实尺寸裁（与 4×2 同口径）
        setInt(R.id.widget_background, "setBackgroundResource", R.drawable.widget_background_clip_xiaomi)
        setBoolean(R.id.widget_background, "setClipToOutline", true)
    }

    private fun RemoteViews.bindWidgetControl(
        context: Context,
        id: Int,
        action: String,
        enabled: Boolean,
    ) {
        setBoolean(id, "setEnabled", enabled)
        setInt(id, "setImageAlpha", if (enabled) 255 else 90)
        setOnClickPendingIntent(
            id,
            if (enabled) PlaybackWidgetProvider.controlIntent(context, action) else null,
        )
    }

    /** 2×1 圆形按钮：深浅圆片底（12% 白 / 8% 墨）+ 图标 + 色板着色，与 2×2 右上圆钮同款底。 */
    private fun RemoteViews.bindBarCircleButton(id: Int, palette: WidgetPalette, iconRes: Int) {
        setInt(
            id,
            "setBackgroundResource",
            if (palette.isDark) R.drawable.widget_xiaomi_compact_circle_button_dark
            else R.drawable.widget_xiaomi_compact_circle_button,
        )
        setImageViewResource(id, iconRes)
        setInt(id, "setColorFilter", palette.iconTint)
    }

    private fun widgetTitleText(context: Context, state: WidgetState): String =
        if (state.hasTrack) {
            state.title?.takeIf(String::isNotBlank) ?: context.getString(R.string.widget_xiaomi_unknown_title)
        } else {
            context.getString(R.string.app_name)
        }

    private fun widgetArtistText(context: Context, state: WidgetState): String =
        if (state.hasTrack) {
            state.artist?.takeIf(String::isNotBlank) ?: context.getString(R.string.widget_xiaomi_unknown_artist)
        } else {
            context.getString(R.string.widget_xiaomi_empty)
        }

    /** 2×2 / 2×1 封面版小封面：API 31+ 原图交给 ImageView 圆角背景 + outline；低版本烘圆角方图。 */
    private fun compactCoverThumb(
        context: Context,
        artwork: Bitmap?,
        coverSizeDp: Float = context.resources.getDimension(R.dimen.widget_xiaomi_compact_cover_size) /
            context.resources.displayMetrics.density,
    ): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (artwork == null) return null
            val size = (coverSizeDp * context.resources.displayMetrics.density).roundToInt()
            return squareCoverBitmap(artwork, size.coerceIn(1, artworkEdge))
        }
        val resources = context.resources
        val density = resources.displayMetrics.density
        val cornerDp = resources.getDimension(R.dimen.widget_xiaomi_compact_cover_corner) / density
        return roundedArtwork(context, coverSizeDp, coverSizeDp, cornerDp, artwork)
    }

    private fun roundedArtwork(
        context: Context,
        width: Float,
        height: Float,
        radiusDp: Float,
        artwork: Bitmap?,
    ): Bitmap? {
        val source = artwork ?: run {
            val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            placeholder?.takeIf { it.first == nightMode }?.second
                ?: renderPlaceholderArtwork(context, artworkEdge)
                    ?.also { placeholder = nightMode to it }
        } ?: return null
        if (preparedArtworkSource !== source) {
            preparedArtworkSource = source
            preparedArtwork.evictAll()
        }
        val outputEdge = minOf(artworkEdge, maxOf(source.width, source.height))
        val outputScale = outputEdge / maxOf(width, height)
        val bitmapWidth = (width * outputScale).roundToInt().coerceAtLeast(1)
        val bitmapHeight = (height * outputScale).roundToInt().coerceAtLeast(1)
        val radius = radiusDp * outputScale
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
