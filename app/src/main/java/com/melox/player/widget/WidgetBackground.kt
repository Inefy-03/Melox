package com.melox.player.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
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

internal fun widgetPalette(dark: Boolean): WidgetPalette = if (dark) {
    WidgetPalette(
        isDark = true,
        title = 0xFFFFFFFF.toInt(),
        state = 0xD9FFFFFF.toInt(),
        iconTint = 0xFFFFFFFF.toInt(),
    )
} else {
    WidgetPalette(
        isDark = false,
        title = 0xFF1A1A1A.toInt(),
        state = 0xB31A1A1A.toInt(),
        iconTint = 0xFF1A1A1A.toInt(),
    )
}

/** 影响小米小组件背景与深浅的播放界面设置（观察变化后通知桌面重绘）。 */
internal data class XiaomiWidgetAppearance(
    val backgroundStyle: PlaybackBackgroundStyle = PlaybackBackgroundStyle.DYNAMIC_FLOW,
    val dynamicFlowStyle: PlaybackColorStyle = PlaybackColorStyle.ADAPTIVE,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
) {
    companion object {
        fun from(settings: AppSettings): XiaomiWidgetAppearance = XiaomiWidgetAppearance(
            backgroundStyle = settings.playbackBackgroundStyle,
            dynamicFlowStyle = settings.dynamicFlowStyle,
            themeMode = settings.themeMode,
        )
    }
}

/**
 * 小米小组件深浅模式：与播放界面 [com.melox.player.ui.MeloxApp] 的 playerBackgroundDark 同一套判定——
 * 背景档位（模糊封面 / 动态流光）、流光深浅档（跟随系统 / 浅色 / 深色 / 跟随封面）与应用主题模式。
 */
internal fun resolveXiaomiWidgetDark(
    appearance: XiaomiWidgetAppearance,
    cover: Bitmap?,
    hasTrack: Boolean,
    systemDark: Boolean,
): Boolean {
    val appDark = effectiveThemeMode(appearance.themeMode, systemDark) == ThemeMode.DARK
    val artworkDark = if (hasTrack && cover != null) {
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
private const val MAX_BG_PIXELS = 1_100_000f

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
): Bitmap {
    val density = context.resources.displayMetrics.density
    val w0 = (wDp * density).coerceAtLeast(64f)
    val h0 = (hDp * density).coerceAtLeast(64f)
    val renderScale = minOf(RENDER_OVERSAMPLE, sqrt(MAX_BG_PIXELS / (w0 * h0)))
    val wPx = (w0 * renderScale).toInt().coerceAtLeast(64)
    val hPx = (h0 * renderScale).toInt().coerceAtLeast(64)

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
    val side = sidePx.coerceAtLeast(32)
    val srcScale = max(side.toFloat() / cover.width, side.toFloat() / cover.height)
    val srcW = (cover.width * srcScale).toInt().coerceAtLeast(side)
    val srcH = (cover.height * srcScale).toInt().coerceAtLeast(side)
    val scaled = Bitmap.createScaledBitmap(cover, srcW, srcH, true)
    val cropped = Bitmap.createBitmap(scaled, (srcW - side) / 2, (srcH - side) / 2, side, side)
    val out = roundedBitmap(cropped, side * 0.11f)
    if (cropped !== scaled) cropped.recycle()
    if (scaled !== cover) scaled.recycle()
    return out
}

/** 把 src 按圆角矩形裁出透明角（ARGB_8888 输出），用于 API 31 以下的小封面。 */
internal fun roundedBitmap(src: Bitmap, radiusPx: Float): Bitmap {
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val rect = RectF(0f, 0f, src.width.toFloat(), src.height.toFloat())
    canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    paint.shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)
    paint.xfermode = null
    paint.shader = null
    return out
}
