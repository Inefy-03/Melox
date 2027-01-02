package com.melox.player.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color as ComposeColor
import com.melox.player.model.DynamicColorSource
import com.melox.player.ui.theme.ArtworkPalette
import com.melox.player.ui.theme.artworkPalette
import com.melox.player.ui.theme.fixedPlaybackContentColor
import com.melox.player.ui.theme.resolveDynamicColorSeed
import com.melox.player.model.AppSettings
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.model.PlaybackColorStyle
import com.melox.player.model.ThemeMode
import com.melox.player.model.effectiveThemeMode
import com.melox.player.model.usesDarkPlaybackBackground
import com.melox.player.ui.component.playback.createBlurredArtwork
import com.melox.player.ui.component.playback.generateDynamicFlowStaticFrame
import com.melox.player.ui.component.playback.playbackArtworkBackgroundIsDark
import com.melox.player.ui.component.playback.samplePlaybackArtworkColors
import com.melox.player.ui.component.playback.withPlaybackArtworkSample
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** 小米小组件文字 / 图标色板：深色（白字）与浅色（深字）两套，与背景深浅同一口径。 */
internal data class WidgetPalette(
    val isDark: Boolean,
    val title: Int,
    val state: Int,
    val iconTint: Int,
)

/** 影响小米小组件背景与深浅的播放界面设置（观察变化后通知桌面重绘）。 */
internal data class XiaomiWidgetAppearance(
    val backgroundStyle: PlaybackBackgroundStyle = PlaybackBackgroundStyle.DYNAMIC_FLOW,
    val dynamicFlowStyle: PlaybackColorStyle = PlaybackColorStyle.ADAPTIVE,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicSource: DynamicColorSource? = null,
    val palette: ArtworkPalette = ArtworkPalette(),
) {
    companion object {
        fun from(settings: AppSettings): XiaomiWidgetAppearance = XiaomiWidgetAppearance(
            backgroundStyle = settings.playbackBackgroundStyle,
            dynamicFlowStyle = settings.dynamicFlowStyle,
            themeMode = settings.themeMode,
            dynamicSource = settings.dynamicColorSource.takeIf { settings.dynamicColorEnabled },
            palette = settings.artworkPalette(),
        )
    }
}

internal fun XiaomiWidgetAppearance.playbackPalette(
    dark: Boolean,
    seed: ComposeColor?,
    hasItem: Boolean,
    dynamicColorSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
    desktopSeed: () -> ComposeColor?,
): WidgetPalette {
    if (dark) {
        val darkSeed = if (hasItem && dynamicColorSupported && dynamicSource == DynamicColorSource.DESKTOP) {
            desktopSeed() ?: seed
        } else seed
        val tint = darkSeed?.let { palette.containerColors(it, dark = true).foreground.toArgb() }
        return WidgetPalette(
            isDark = true,
            title = tint ?: 0xFFF5F5F5.toInt(),
            state = tint ?: 0xFFB8B8B8.toInt(),
            iconTint = tint ?: 0xFFF5F5F5.toInt(),
        )
    }
    val foreground = fixedPlaybackContentColor(
        dark, hasItem, dynamicSource != null, dynamicColorSupported,
    ) ?: run {
        val key = resolveDynamicColorSeed(true, checkNotNull(dynamicSource), seed) ?: desktopSeed()
        key?.let(palette::lightPrimary) ?: ComposeColor(0xFF282828)
    }
    val softControls = dynamicSource == null
    return WidgetPalette(
        isDark = dark,
        title = foreground.toArgb(),
        state = foreground.copy(alpha = 0.6f).toArgb(),
        iconTint = if (softControls) foreground.copy(alpha = 0.9f).toArgb() else foreground.toArgb(),
    )
}

internal fun resolveXiaomiWidgetDark(
    appearance: XiaomiWidgetAppearance,
    cover: Bitmap?,
    hasTrack: Boolean,
    systemDark: Boolean,
): Boolean {
    val appDark = effectiveThemeMode(appearance.themeMode, systemDark) == ThemeMode.DARK
    val needsSample = appearance.backgroundStyle == PlaybackBackgroundStyle.DYNAMIC_FLOW &&
        appearance.dynamicFlowStyle == PlaybackColorStyle.ADAPTIVE
    val artworkDark = if (needsSample && hasTrack && cover != null) {
        withPlaybackArtworkSample(cover) { sample ->
            playbackArtworkBackgroundIsDark(null, sample.samplePlaybackArtworkColors()?.lightCoverage)
        }
    } else null
    val dynamicFlowDark = appearance.dynamicFlowStyle.isDark(
        systemDark = systemDark,
        appDark = appDark,
        artworkDark = artworkDark,
    )
    return usesDarkPlaybackBackground(
        backgroundStyle = appearance.backgroundStyle,
        dynamicFlowDark = dynamicFlowDark,
        appDark = appDark,
        hasItem = hasTrack,
    )
}

/** 位图像素上限：ARGB 8888 下 ≈1.1M 像素，给文字/图标位图留余量。 */
private const val MAX_BG_PIXELS = 1_100_000

// Use one screen of the 1.5-screen limit, shared across all RemoteViews sizes.
// Reserve a quarter for the cover and a quarter for icons and allocation overhead.
internal class WidgetImageBudget(width: Int, height: Int, count: Int) {
    private val pixels = (width.toLong() * height / count).coerceIn(1, 2_200_000).toInt()
    val backgroundPixels = (pixels / 2).coerceAtLeast(1)
    val coverEdge = sqrt(pixels / 4.0).toInt().coerceIn(1, 512)
    val iconEdge = sqrt(pixels / 8.0).toInt().coerceIn(1, 96)
}

/** 超采样系数：桌面回报的是最小尺寸，显示端放大时边缘更锐。 */
private const val RENDER_OVERSAMPLE = 1.25f

/**
 * 烘焙一张完整的小组件背景（与播放界面同源）：
 * - [PlaybackBackgroundStyle.BLURRED_ARTWORK]：复用播放页 [createBlurredArtwork]（饱和度 1.5 + 压暗薄膜）铺满；
 *   无封面时深色 `#242424` / 浅色 `#F2F2F4`。
 * - [PlaybackBackgroundStyle.DYNAMIC_FLOW]：复用播放页 [generateDynamicFlowStaticFrame] 烘焙一帧流光，
 *   再叠与播放页同口径的竖向 scrim（顶 18% → 中 0 → 底 30%）；无封面时深色 `#242424` / 浅色 `#F2F2F2`。
 *
 * 圆角不烘进位图：交给宿主 ImageView 的 outline 按真实尺寸裁（见 XiaomiWidgetRenderer）。
 */
internal fun composeWidgetBackground(
    context: Context,
    cover: Bitmap?,
    wDp: Int,
    hDp: Int,
    dark: Boolean,
    backgroundStyle: PlaybackBackgroundStyle,
    maxPixels: Int = MAX_BG_PIXELS,
): Bitmap {
    val density = context.resources.displayMetrics.density
    val w0 = (wDp * density).coerceAtLeast(64f)
    val h0 = (hDp * density).coerceAtLeast(64f)
    val renderScale = minOf(RENDER_OVERSAMPLE, sqrt(maxPixels / (w0 * h0)))
    val wPx = (w0 * renderScale).toInt().coerceIn(1, maxPixels)
    val hPx = (h0 * renderScale).toInt().coerceIn(1, maxPixels / wPx)

    val out = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val dst = RectF(0f, 0f, wPx.toFloat(), hPx.toFloat())
    val safeCover = cover?.let {
        if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it
    }
    try {
        when (backgroundStyle) {
            PlaybackBackgroundStyle.BLURRED_ARTWORK -> {
                if (safeCover != null) {
                    // createBlurredArtwork 结果进内存缓存，只读不回收。
                    val blurred = createBlurredArtwork(safeCover)
                    val scale = max(wPx.toFloat() / blurred.width, hPx.toFloat() / blurred.height)
                    val left = (wPx - blurred.width * scale) / 2f
                    val top = (hPx - blurred.height * scale) / 2f
                    canvas.save()
                    canvas.translate(left, top)
                    canvas.scale(scale, scale)
                    canvas.drawBitmap(blurred, 0f, 0f, paint)
                    canvas.restore()
                } else {
                    canvas.drawColor(if (dark) 0xFF242424.toInt() else 0xFFF2F2F4.toInt())
                }
            }
            PlaybackBackgroundStyle.DYNAMIC_FLOW -> {
                if (safeCover != null) {
                    val frame = generateDynamicFlowStaticFrame(
                        cover = safeCover,
                        dark = dark,
                        widthPx = wPx,
                        heightPx = hPx,
                        densityDpi = context.resources.displayMetrics.densityDpi,
                    )
                    canvas.drawBitmap(frame, null, dst, paint)
                    frame.recycle()
                } else {
                    canvas.drawColor(if (dark) 0xFF242424.toInt() else 0xFFF2F2F2.toInt())
                }
                drawDynamicFlowScrim(canvas, dark, wPx, hPx)
            }
        }
    } finally {
        if (safeCover != null && safeCover !== cover) safeCover.recycle()
    }
    return out
}

/** 流光 scrim：与播放页 DynamicFlowBackground 末尾的竖向渐变一致（深色黑 / 浅色白，0.18 → 0 → 0.30）。 */
private fun drawDynamicFlowScrim(canvas: Canvas, dark: Boolean, wPx: Int, hPx: Int) {
    val channel = if (dark) 0 else 255
    fun scrimColor(alpha: Float) =
        Color.argb((alpha * 255f).roundToInt().coerceIn(0, 255), channel, channel, channel)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, 0f, hPx.toFloat(),
            intArrayOf(scrimColor(0.18f), scrimColor(0f), scrimColor(0.30f)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, wPx.toFloat(), hPx.toFloat(), paint)
}

/**
 * 封面独立位图：中心裁成正方形 + 圆角（圆角取边长 11%，与播放页大封面观感一致），
 * 交给 4×2 布局里的 ImageView 按实际高度缩放。
 */
internal fun squareCoverBitmap(cover: Bitmap, sidePx: Int): Bitmap {
    val side = sidePx.coerceAtLeast(1)
    val scale = side.toFloat() / minOf(cover.width, cover.height)
    val transform = Matrix().apply {
        setScale(scale, scale)
        postTranslate((side - cover.width * scale) / 2f, (side - cover.height * scale) / 2f)
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(transform)
        }
    }
    return Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also {
        val radius = side * 0.11f
        Canvas(it).drawRoundRect(0f, 0f, side.toFloat(), side.toFloat(), radius, radius, paint)
    }
}
