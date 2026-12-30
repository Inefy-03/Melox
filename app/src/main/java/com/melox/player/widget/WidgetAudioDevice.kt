package com.melox.player.widget

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import android.widget.RemoteViews
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.melox.player.R
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.icon.MiuixIcons
import com.melox.player.playback.OutputKind
import top.yukonga.miuix.kmp.icon.symbol.SkipPreviousFill
import top.yukonga.miuix.kmp.icon.symbol.PlayFill
import top.yukonga.miuix.kmp.icon.symbol.PauseFill
import top.yukonga.miuix.kmp.icon.symbol.SkipNextFill
import top.yukonga.miuix.kmp.icon.symbol.Speaker
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.VariableSymbolPainter

internal val OutputKind.widgetSymbol: VariableSymbol?
    get() = when (this) {
        OutputKind.PHONE, OutputKind.FOLD, OutputKind.PAD -> null
        OutputKind.SPEAKER -> MiuixIcons.Symbol.Speaker
        else -> icon
    }

internal const val MediaSessionIconAlpha = 0.6f

internal fun RemoteViews.bindOpenAppButton(
    context: Context,
    palette: WidgetPalette,
    audioDevice: VariableSymbol?,
    maxIconEdge: Int,
    scale: Float = 1f,
) {
    val density = context.resources.displayMetrics.density
    val icon = audioDevice?.let {
        WidgetIcons.bitmap(it, (16f * scale * density).roundToInt().coerceIn(1, maxIconEdge))
    }
    val padding = ((if (icon == null) 2f else 6f) * scale * density).roundToInt()
    setViewPadding(R.id.widget_open_app, padding, padding, padding, padding)
    setInt(R.id.widget_open_app, "setColorFilter", palette.iconTint)
    if (icon == null) {
        setInt(R.id.widget_open_app, "setBackgroundResource", 0)
        setInt(R.id.widget_open_app, "setImageAlpha", (MediaSessionIconAlpha * 255).roundToInt())
        setImageViewResource(R.id.widget_open_app, R.drawable.mg_ic_widget_cast)
    } else {
        setInt(
            R.id.widget_open_app,
            "setBackgroundResource",
            if (palette.isDark) R.drawable.widget_xiaomi_compact_circle_button_dark
            else R.drawable.widget_xiaomi_compact_circle_button,
        )
        setInt(R.id.widget_open_app, "setImageAlpha", 230)
        setImageViewBitmap(R.id.widget_open_app, icon)
    }
}

internal const val WidgetSkipIconDp = 28
internal const val WidgetToggleIconDp = 32
internal const val WidgetCompactToggleIconDp = 28

internal fun RemoteViews.bindPlaybackIcons(context: Context, playing: Boolean) {
    val density = context.resources.displayMetrics.density
    fun bind(id: Int, symbol: VariableSymbol, dp: Int) {
        WidgetIcons.bitmap(symbol, (dp * density).roundToInt())?.let { setImageViewBitmap(id, it) }
    }
    val bar = layoutId == R.layout.widget_xiaomi_player_bar_cover
    val compact = layoutId == R.layout.playback_widget_compact
    val barTitle = layoutId == R.layout.widget_xiaomi_player_bar_title
    val toggle = if (playing) MiuixIcons.Symbol.PauseFill else MiuixIcons.Symbol.PlayFill
    bind(R.id.widget_play_pause, toggle, when {
        bar -> WidgetSkipIconDp
        compact -> WidgetCompactToggleIconDp
        barTitle -> 26
        else -> WidgetToggleIconDp
    })
    if (compact || barTitle) return
    if (!bar) bind(R.id.widget_previous, MiuixIcons.Symbol.SkipPreviousFill, WidgetSkipIconDp)
    bind(R.id.widget_next, MiuixIcons.Symbol.SkipNextFill, WidgetSkipIconDp)
}

internal object WidgetIcons {
    private fun horizontalBounds(symbol: VariableSymbol): Pair<Float, Float> {
        val edge = 128
        val icon = bitmap(symbol, edge) ?: return -WidgetSkipIconDp / 2f to WidgetSkipIconDp / 2f
        val pixels = IntArray(edge * edge)
        icon.getPixels(pixels, 0, edge, 0, 0, edge, edge)
        fun visible(x: Int) = (0 until edge).any { y -> pixels[y * edge + x] ushr 24 >= 128 }
        fun dp(x: Int) = (x.toFloat() / edge - .5f) * WidgetSkipIconDp
        val left = (0 until edge).firstOrNull(::visible) ?: return -WidgetSkipIconDp / 2f to WidgetSkipIconDp / 2f
        return dp(left) to dp((left until edge).last(::visible) + 1)
    }

    val pauseBounds by lazy { horizontalBounds(MiuixIcons.Symbol.PauseFill) }
    val playBounds by lazy { horizontalBounds(MiuixIcons.Symbol.PlayFill) }
    val nextBounds by lazy { horizontalBounds(MiuixIcons.Symbol.SkipNextFill) }


    private const val TAG = "PlaybackWidget"
    private val cache = LruCache<String, Bitmap>(8)

    fun bitmap(kind: VariableSymbol, sizePx: Int): Bitmap? {
        val key = "${kind.name}:$sizePx"
        cache.get(key)?.let { return it }
        val bitmap = runCatching { rasterize(kind, sizePx) }
            .onFailure { Log.w(TAG, "Could not rasterize widget icon ${kind.name}", it) }
            .getOrNull()
            ?: return null
        cache.put(key, bitmap)
        return bitmap
    }

    private fun rasterize(kind: VariableSymbol, sizePx: Int): Bitmap {
        val weight = SymbolWeights.Regular
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = androidx.compose.ui.graphics.Canvas(bitmap.asImageBitmap())
        val size = Size(sizePx.toFloat(), sizePx.toFloat())
        val painter = VariableSymbolPainter(kind, sizePx.toFloat(), weight, null)
        CanvasDrawScope().draw(
            density = Density(1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = canvas,
            size = size,
        ) {
            with(painter) {
                draw(size = size, alpha = 1f, colorFilter = ColorFilter.tint(Color.White))
            }
        }
        return bitmap
    }
}
