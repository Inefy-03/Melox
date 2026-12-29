package com.melox.player.ui.screen.settings

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import com.melox.player.ui.PlayerPagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.overScrollHorizontal
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

private const val WidgetPreviewMaxTiltDegrees = 30f

@Composable
internal fun WidgetGallery(
    pager: PagerState,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable (Int, Modifier) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = minOf(maxWidth, 340.dp)
        val height = width / 2.15f
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalPager(
                state = pager,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxWidth().height(height + 32.dp).overScrollHorizontal(),
                overscrollEffect = null,
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pager,
                    snapAnimationSpec = PlayerPagerNavigationSpringSpec,
                ),
            ) { page ->
                preview(page, Modifier.graphicsLayer {
                    val offset = pager.currentPage - page + pager.currentPageOffsetFraction
                    // Both pages press in together, then release as the next page settles.
                    val progress = (1f - abs(pager.currentPageOffsetFraction) * 2f).coerceIn(0f, 1f)
                    val press = 1f - progress * progress * (3f - 2f * progress)
                    val tilt = if (offset >= 0f) press else -press
                    // Anchor the outer edge while the edge facing the viewport center recedes.
                    val ratio = (size.maxDimension / 160.dp.toPx()).coerceAtLeast(1f)
                    transformOrigin = TransformOrigin(if (offset >= 0f) 0f else 1f, .5f)
                    cameraDistance = 12f * density * ratio
                    rotationY = WidgetPreviewMaxTiltDegrees * tilt * 2f / (1f + ratio)
                })
            }
            val last = pager.pageCount - 1
            val color = MiuixTheme.colorScheme.onSurface
            val selected = pager.targetPage
            Slider(
                value = selected.toFloat(),
                valueRange = 0f..last.toFloat(),
                steps = last - 1,
                hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                onValueChange = { value ->
                    val index = value.roundToInt()
                    if (index != pager.targetPage) onSelect(index)
                },
                // Keep the thumb hit radius below half the dot pitch for adjacent taps.
                height = 10.dp,
                modifier = Modifier.padding(vertical = 11.dp).width(10.dp + 14.dp * last).drawWithContent {
                    // Match the slider's track endpoints, inset by the thumb radius.
                    val radius = size.height / 2f
                    val step = (size.width - size.height) / last
                    for (index in 0..last) {
                        val slot = if (layoutDirection == LayoutDirection.Rtl) last - index else index
                        drawCircle(
                            color = if (index == selected) color else color.copy(alpha = .25f),
                            radius = 3.dp.toPx(),
                            center = Offset(radius + slot * step, center.y),
                        )
                    }
                },
            )
        }
    }
}
