package com.melox.player.ui.component

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.Image
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorPath
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Next
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.symbol.toImageVector

internal val filledMusic1: ImageVector by lazy {
    val original = MiuixIcons.Symbol.Music1.toImageVector()
    val originalPath = original.root[0] as VectorPath
    val outerContour = originalPath.pathData.takeWhile { it != PathNode.Close } + PathNode.Close
    ImageVector.Builder(
        name = "Music1Filled",
        defaultWidth = original.defaultWidth,
        defaultHeight = original.defaultHeight,
        viewportWidth = original.viewportWidth,
        viewportHeight = original.viewportHeight,
    ).apply {
        addPath(pathData = outerContour, fill = SolidColor(Color.Black))
    }.build()
}

@Composable
internal fun PreferenceArrow(
    tint: Color,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val flip = LocalLayoutDirection.current == LayoutDirection.Rtl
    Image(
        painter = rememberSymbolPainter(MiuixIcons.Symbol.Next, weight = SymbolWeights.Light),
        contentDescription = contentDescription,
        modifier = modifier.size(width = 10.dp, height = 16.dp)
            .wrapContentSize(unbounded = true)
            .size(width = 12.dp, height = 32.dp)
            .graphicsLayer { scaleX = if (flip) -1f else 1f },
        colorFilter = ColorFilter.tint(tint),
    )
}

@Composable
internal fun Icon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = MiuixIcon(
    imageVector,
    contentDescription,
    if (LocalTopBarButtonHaptics.current) Modifier.size(28.dp).then(modifier) else modifier,
    tint,
)

@Composable
internal fun Icon(
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = MiuixIcon(painter, contentDescription, modifier, tint)

@Composable
internal fun Icon(
    bitmap: ImageBitmap,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = MiuixIcon(bitmap, contentDescription, modifier, tint)
