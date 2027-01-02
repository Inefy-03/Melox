package com.melox.player.ui.screen.settings

import top.yukonga.miuix.kmp.theme.MiuixTheme
import android.graphics.Bitmap
import androidx.compose.foundation.layout.offset
import com.melox.player.widget.barIconOffsets
import com.melox.player.widget.WidgetSkipIconDp
import com.melox.player.widget.WidgetCompactToggleIconDp
import com.melox.player.widget.WidgetToggleIconDp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.SkipNextFill
import top.yukonga.miuix.kmp.icon.symbol.PauseFill
import top.yukonga.miuix.kmp.icon.symbol.SkipPreviousFill
import com.melox.player.widget.barCoverGeometry
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.platform.LocalDensity
import top.yukonga.miuix.kmp.squircle.addSquircleRect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melox.player.R
import com.melox.player.model.AppSettings
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.library.extractArtworkColor
import com.melox.player.ui.theme.desktopCmfSeed
import com.melox.player.ui.theme.ArtworkContainerColors
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.ui.component.playback.createBlurredArtwork
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import com.melox.player.ui.theme.artworkPalette
import com.melox.player.widget.PlaybackWidgetVariant
import com.melox.player.MeloxApplication
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melox.player.widget.MediaSessionIconAlpha
import com.melox.player.widget.widgetSymbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import com.melox.player.widget.XiaomiWidgetAppearance
import com.melox.player.widget.playbackPalette
import com.melox.player.widget.composeWidgetBackground
import com.melox.player.widget.resolveXiaomiWidgetDark
import com.melox.player.widget.WidgetPalette
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

internal class WidgetPreviewFrame(
    val artwork: Bitmap?,
    val title: String,
    val artist: String,
    val classic: ArtworkContainerColors?,
    val wide: WidgetPalette,
    val playback: WidgetPalette,
    val style: PlaybackBackgroundStyle,
) {
    // All aspect ratios crop the same blurred square. Only flow frames depend on size.
    val blurred by lazy {
        if (style == PlaybackBackgroundStyle.BLURRED_ARTWORK && artwork != null) createBlurredArtwork(artwork) else null
    }
}

@Composable
internal fun rememberWidgetPreviewFrame(
    artwork: Bitmap?,
    loading: Boolean,
    hasItem: Boolean,
    title: String,
    artist: String,
    settings: AppSettings,
): WidgetPreviewFrame? {
    val context = LocalContext.current
    val palette = settings.artworkPalette()
    val appearance = XiaomiWidgetAppearance.from(settings)
    val systemDark = isSystemInDarkTheme()
    val frame by produceState<WidgetPreviewFrame?>(null, artwork, loading, hasItem, title, artist, palette, appearance, systemDark) {
        if (loading) return@produceState
        value = withContext(Dispatchers.Default) {
            val seed = artwork?.extractArtworkColor()
            val classic = seed?.let { palette.containerColors(it, systemDark) }
            val dark = resolveXiaomiWidgetDark(appearance, artwork, hasTrack = hasItem, systemDark = systemDark)
            val playback = appearance.playbackPalette(dark, seed, hasItem) { context.desktopCmfSeed() }
            val wide = if (dark == systemDark) playback else {
                appearance.playbackPalette(systemDark, seed, hasItem) { context.desktopCmfSeed() }
            }
            WidgetPreviewFrame(artwork, title, artist, classic, wide, playback, appearance.backgroundStyle)
        }
    }
    return frame
}

@Composable
internal fun WidgetPreview(
    variant: PlaybackWidgetVariant,
    frame: WidgetPreviewFrame?,
    pending: Boolean,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (frame == null) {
            InfiniteProgressIndicator(color = MiuixTheme.colorScheme.onSurface)
            return@BoxWithConstraints
        }
        val previewWidth = minOf(maxWidth, 340.dp)
        val previewHeight = previewWidth / 2.15f
        val width: Dp
        val height: Dp
        when (variant) {
            PlaybackWidgetVariant.ANDROID_WIDE,
            PlaybackWidgetVariant.XIAOMI_WIDE,
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_WIDE,
            -> {
                width = previewWidth
                height = previewHeight
            }
            PlaybackWidgetVariant.ANDROID_COMPACT,
            PlaybackWidgetVariant.XIAOMI_COMPACT,
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_COMPACT,
            -> {
                width = previewHeight
                height = previewHeight
            }
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_TITLE,
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_COVER,
            -> {
                width = previewWidth * 0.43f
                height = width / 2.54f
            }
        }
        Box(modifier.size(width, height)) {
            when (variant) {
                PlaybackWidgetVariant.XIAOMI_COMPACT ->
                    ClassicXiaomiCompactPreview(width, height, frame.artwork, frame.title, frame.artist, frame.classic)
                PlaybackWidgetVariant.XIAOMI_WIDE ->
                    ClassicXiaomiWidePreview(width, height, frame.artwork, frame.title, frame.artist, frame.classic, frame.wide)
                else -> XiaomiPreview(variant, width, height, frame.takeUnless { pending })
            }
        }
    }
}

private data class XiaomiPreviewBackground(val frame: WidgetPreviewFrame, val bitmap: Bitmap)

@Composable
private fun XiaomiPreview(
    variant: PlaybackWidgetVariant,
    width: Dp,
    height: Dp,
    frame: WidgetPreviewFrame?,
) {
    val context = LocalContext.current
    val background by produceState<XiaomiPreviewBackground?>(null, frame, width, height) {
        // Cancel an unfinished background immediately when a newer cover starts loading.
        if (frame == null) return@produceState
        value = withContext(Dispatchers.Default) {
            val bitmap = frame.blurred ?: composeWidgetBackground(
                context = context,
                cover = frame.artwork,
                wDp = width.value.roundToInt().coerceAtLeast(64),
                hDp = height.value.roundToInt().coerceAtLeast(64),
                dark = frame.playback.isDark,
                backgroundStyle = frame.style,
            )
            XiaomiPreviewBackground(frame, bitmap)
        }
    }
    val rendered = background
    if (rendered == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            InfiniteProgressIndicator(color = MiuixTheme.colorScheme.onSurface)
        }
        return
    }
    val artwork = rendered.frame.artwork
    val titleText = rendered.frame.title
    val artistText = rendered.frame.artist
    val dark = rendered.frame.playback.isDark
    val output by (context.applicationContext as MeloxApplication).playbackDevice.collectAsStateWithLifecycle()
    val audioDevice = output.kind.widgetSymbol
    val colors = rendered.frame.playback
    val iconTint = Color(colors.iconTint)
    Box(
        modifier = Modifier
            .size(width, height)
            .clip(widgetPreviewShape(height, variant == PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_TITLE || variant == PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_COVER)),
    ) {
        Image(
            bitmap = remember(rendered.bitmap) { rendered.bitmap.asImageBitmap() },
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        when (variant) {
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_COMPACT -> XiaomiCompactPreviewBody(
                height = height,
                artwork = artwork,
                titleText = titleText,
                artistText = artistText,
                titleColor = Color(colors.title),
                stateColor = Color(colors.state),
                iconTint = iconTint,
                dark = dark,
                audioDevice = audioDevice,
            )
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_WIDE -> XiaomiWidePreviewBody(
                height = height,
                artwork = artwork,
                titleText = titleText,
                titleColor = Color(colors.title),
                stateColor = Color(colors.state),
                iconTint = iconTint,
                dark = dark,
                audioDevice = audioDevice,
            )
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_TITLE -> XiaomiBarTitlePreviewBody(
                titleText = titleText,
                artistText = artistText,
                titleColor = Color(colors.title),
                stateColor = Color(colors.state),
                iconTint = iconTint,
                dark = dark,
            )
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_COVER -> XiaomiBarCoverPreviewBody(
                artwork = artwork,
                iconTint = iconTint,
            )
            else -> Unit
        }
    }
}

/** 2×2：左上小封面 + 右上打开应用按钮 + 歌名 / 艺术家 + 上一首 / 播放暂停 / 下一首。 */
@Composable
private fun XiaomiCompactPreviewBody(
    height: Dp,
    artwork: Bitmap?,
    titleText: String,
    artistText: String,
    titleColor: Color,
    stateColor: Color,
    iconTint: Color,
    dark: Boolean,
    audioDevice: VariableSymbol?,
) {
    // 以手机 2×2（146dp 卡片）为基准等比缩小，保证预览里底部三键与文字不被裁切
    val scale = (height / 146.dp).coerceIn(0.6f, 1f)
    Column(modifier = Modifier.fillMaxSize().padding(12.dp * scale)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            PreviewCover(artwork, size = 48.dp * scale, corner = 10.dp * scale, stroke = true)
            Spacer(Modifier.weight(1f))
            PreviewOpenAppButton(iconTint, dark, audioDevice, size = 28.dp * scale)
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = titleText,
            color = titleColor,
            fontSize = (15f * scale).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp * scale))
        Text(
            text = artistText,
            color = stateColor,
            fontSize = (12f * scale).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp * scale))
        Row(
            modifier = Modifier.fillMaxWidth().height(maxOf(WidgetToggleIconDp.dp, 36.dp * scale)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                PreviewControl(MiuixIcons.Symbol.SkipPreviousFill, iconTint, WidgetSkipIconDp.dp)
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                PreviewControl(MiuixIcons.Symbol.PauseFill, iconTint, WidgetToggleIconDp.dp)
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                PreviewControl(MiuixIcons.Symbol.SkipNextFill, iconTint, WidgetSkipIconDp.dp)
            }
        }
    }
}

/** 4×2：左封面 + 右文字列（状态 + 歌名）+ 上一首 / 播放暂停 / 下一首 + 右上打开应用。 */
@Composable
private fun XiaomiWidePreviewBody(
    height: Dp,
    artwork: Bitmap?,
    titleText: String,
    titleColor: Color,
    stateColor: Color,
    iconTint: Color,
    dark: Boolean,
    audioDevice: VariableSymbol?,
) {
    val coverSide = (height - 24.dp).coerceAtLeast(24.dp)
    val bottom = 4.dp + ((height - 32.dp) * .2f - WidgetToggleIconDp.dp / 2).coerceAtLeast(0.dp)
    Box(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            PreviewCover(artwork, size = coverSide, corner = 12.dp)
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight().padding(start = 12.dp, top = 4.dp, bottom = bottom),
            ) {
                Box(
                    modifier = Modifier.height(24.dp).padding(start = 8.dp, end = 24.dp, bottom = 4.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = stringResource(R.string.widget_state_playing),
                        color = stateColor,
                        style = MiuixTheme.textStyles.body2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(start = 8.dp),
                ) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = titleText,
                        color = titleColor,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.weight(2f))
                }
                Row(
                    modifier = Modifier.height(WidgetToggleIconDp.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        PreviewControl(MiuixIcons.Symbol.SkipPreviousFill, iconTint, WidgetSkipIconDp.dp)
                    }
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        PreviewControl(MiuixIcons.Symbol.PauseFill, iconTint, WidgetToggleIconDp.dp)
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        PreviewControl(MiuixIcons.Symbol.SkipNextFill, iconTint, WidgetSkipIconDp.dp)
                    }
                }
            }
        }
        Box(modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) {
            PreviewOpenAppButton(iconTint, dark, audioDevice)
        }
    }
}

/** 2×1 标题版：左侧歌名 / 艺术家 + 右侧 36dp 圆形播放暂停钮。 */
@Composable
private fun XiaomiBarTitlePreviewBody(
    titleText: String,
    artistText: String,
    titleColor: Color,
    stateColor: Color,
    iconTint: Color,
    dark: Boolean,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // 以 2×1 预览基准 145×57dp 等比缩放，窄屏下文字与圆钮同比例缩小
        val scale = minOf(maxWidth / 145.dp, maxHeight / 57.dp)
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp * scale, vertical = 8.dp * scale),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = titleText,
                    color = titleColor,
                    fontSize = (15f * scale).sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp * scale))
                Text(
                    text = artistText,
                    color = stateColor,
                    fontSize = (12f * scale).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .padding(start = 10.dp * scale)
                    .size(36.dp * scale)
                    .clip(CircleShape)
                    .background(if (dark) Color(0x1FFFFFFF) else Color(0x141A1A1A)),
                contentAlignment = Alignment.Center,
            ) {
                PreviewControl(MiuixIcons.Symbol.PauseFill, iconTint, 20.dp * scale)
            }
        }
    }
}

/** 2×1 封面版：圆角封面 + 播放暂停钮 + 最右侧下一首钮（与 2×2 控制行同尺寸比例）。 */
@Composable
private fun XiaomiBarCoverPreviewBody(
    artwork: Bitmap?,
    iconTint: Color,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val (coverPx, insetPx) = barCoverGeometry(maxHeight.value, density.density)
        val cover = with(density) { coverPx.toDp() }
        val inset = with(density) { insetPx.toDp() }
        val offsets = barIconOffsets((maxWidth - inset - cover).value, playing = true)
        Row(
            modifier = Modifier.fillMaxSize().padding(start = inset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PreviewCover(artwork, size = cover, corner = 6.dp, stroke = true)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                PreviewControl(MiuixIcons.Symbol.PauseFill, iconTint, WidgetSkipIconDp.dp, Modifier.offset(x = offsets.first.dp))
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                PreviewControl(MiuixIcons.Symbol.SkipNextFill, iconTint, WidgetSkipIconDp.dp, Modifier.offset(x = offsets.second.dp))
            }
        }
    }
}

/** 原有小米 4×2（封面取色）：容器色表面 + 左封面 + 右文字列与三键控制。 */
@Composable
private fun ClassicXiaomiWidePreview(
    width: Dp,
    height: Dp,
    artwork: Bitmap?,
    titleText: String,
    artistText: String,
    colors: ArtworkContainerColors?,
    palette: WidgetPalette,
) {
    val dark = isSystemInDarkTheme()
    val background = colors?.background ?: if (dark) Color(0xFF121417) else Color(0xFFF5F7F9)
    val foreground = Color(palette.iconTint)
    val coverSide = (height - 24.dp).coerceAtLeast(24.dp)
    Box(
        modifier = Modifier
            .size(width, height)
            .clip(widgetPreviewShape())
            .background(background),
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp)) {
                PreviewCover(artwork, size = coverSide, corner = 12.dp)
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp, vertical = 16.dp),
            ) {
                Column(
                    modifier = Modifier.weight(3f).fillMaxWidth().padding(start = 8.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = titleText,
                        color = Color(palette.title),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = artistText,
                        color = Color(palette.state),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.weight(2f).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        PreviewControl(MiuixIcons.Symbol.SkipPreviousFill, foreground, WidgetSkipIconDp.dp)
                    }
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        PreviewControl(MiuixIcons.Symbol.PauseFill, foreground, WidgetToggleIconDp.dp)
                    }
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        PreviewControl(MiuixIcons.Symbol.SkipNextFill, foreground, WidgetSkipIconDp.dp)
                    }
                }
            }
        }
    }
}

/** 原有小米 2×2（封面取色）：整张封面 + 容器色底部渐变 + 左下文字 / 右下播放暂停钮。 */
@Composable
private fun ClassicXiaomiCompactPreview(
    width: Dp,
    height: Dp,
    artwork: Bitmap?,
    titleText: String,
    artistText: String,
    colors: ArtworkContainerColors?,
) {
    val background = colors?.background ?: Color.Black
    val foreground = colors?.foreground ?: Color.White
    Box(
        modifier = Modifier
            .size(width, height)
            .clip(widgetPreviewShape())
            .background(Color(0xFF2A2D32)),
    ) {
        if (artwork != null) {
            Image(
                bitmap = remember(artwork) { artwork.asImageBitmap() },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.667f to background.copy(alpha = 0.6f),
                    1f to background.copy(alpha = 0.94f),
                ),
            ),
        )
        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(2f))
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titleText,
                        color = foreground,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = artistText,
                        color = foreground,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PreviewControl(MiuixIcons.Symbol.PauseFill, foreground, WidgetCompactToggleIconDp.dp)
            }
        }
    }
}

@Composable
private fun PreviewCover(
    artwork: Bitmap?,
    size: Dp,
    corner: Dp,
    stroke: Boolean = false,
) {
    val shape = widgetCoverShape(corner)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(Color(0xFF3A3D42)),
    ) {
        if (artwork != null) {
            Image(
                bitmap = remember(artwork) { artwork.asImageBitmap() },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        if (stroke) {
            Box(Modifier.fillMaxSize().border(1.dp, Color(0x33FFFFFF), shape))
        }
    }
}

/** 右上「打开应用」按钮：有外接音频设备 → 圆片底 + 设备图标；没有 → 透明底投屏图标。 */
@Composable
private fun PreviewOpenAppButton(
    iconTint: Color,
    dark: Boolean,
    audioDevice: VariableSymbol?,
    size: Dp = 28.dp,
) {
    val iconSize = size * (16f / 28f)
    if (audioDevice != null) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(if (dark) Color(0x1FFFFFFF) else Color(0x141A1A1A)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = rememberSymbolPainter(audioDevice, weight = SymbolWeights.Regular),
                contentDescription = null,
                modifier = Modifier.size(iconSize),
                colorFilter = ColorFilter.tint(iconTint),
            )
        }
    } else {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            PreviewIcon(R.drawable.mg_ic_widget_cast, iconTint.copy(alpha = MediaSessionIconAlpha), size * (24f / 28f))
        }
    }
}

@Composable
private fun PreviewControl(symbol: VariableSymbol, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = rememberSymbolPainter(symbol, weight = SymbolWeights.Regular),
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

@Composable
private fun PreviewIcon(
    @DrawableRes res: Int,
    tint: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Icon(
        painter = painterResource(res),
        contentDescription = null,
        modifier = modifier.size(size),
        tint = tint,
    )
}

@Composable
private fun widgetCoverShape(radius: Dp): GenericShape {
    val radiusPx = with(LocalDensity.current) { radius.toPx() }
    return remember(radiusPx) { GenericShape { size, _ -> addSquircleRect(size.width, size.height, radiusPx) } }
}


@Composable
private fun widgetPreviewShape(height: Dp? = null, bar: Boolean = false): GenericShape {
    val radius = androidx.compose.ui.res.dimensionResource(R.dimen.widget_xiaomi_corner_radius)
    return widgetCoverShape(if (bar && height != null) minOf(radius, height / 2) else radius + 2.dp)
}
