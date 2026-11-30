package com.melox.player.ui.screen.playback

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.playback.equalizerFrequencies
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import com.melox.player.ui.component.LazyColumn
import com.melox.player.ui.component.PageScaffold
import com.melox.player.ui.component.TopAppBar
import com.melox.player.ui.component.TopBarBackdrop
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.miuixBarColor
import com.melox.player.ui.component.navigationBackIcon
import com.melox.player.ui.component.overScrollVertical
import com.melox.player.ui.component.rememberBlurBackdrop
import com.melox.player.ui.component.topBarIconSize
import kotlin.math.abs
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.VerticalSlider
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private val bandLabels = listOf("141", "234", "469", "844", "1.3k", "2.2k", "3.7k", "5.8k", "9k", "13.8k")

@Composable
internal fun EqualizerScreen(
    gains: List<Float>,
    onGainChange: (Int, Float) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val currentOnReset by rememberUpdatedState(onReset)
    val scrollBehavior = MiuixScrollBehavior()
    var captureCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val backdrop = rememberBlurBackdrop(captureCoordinates = { captureCoordinates })
    PageScaffold(
        modifier = modifier,
        topBar = {
            TopBarBackdrop(backdrop = backdrop) {
                TopAppBar(
                    title = stringResource(R.string.playback_melox_equalizer),
                    color = backdrop.miuixBarColor(),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = navigationBackIcon(),
                                contentDescription = stringResource(R.string.back),
                                modifier = Modifier.topBarIconSize(),
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize()
                .then(backdrop?.let {
                    Modifier.onGloballyPositioned { captureCoordinates = it }.layerBackdrop(it)
                } ?: Modifier)
                .scrollEndHaptic()
                .overScrollVertical(scrollBehavior = scrollBehavior)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = padding.adjustPadding(
                bottom = { maxOf(it, bottomContentPadding) + 16.dp },
            ),
            overscrollEffect = null,
        ) {
            item(key = "equalizer_title") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SmallTitle(
                        text = stringResource(R.string.playback_equalizer_adjustment),
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(vertical = 8.dp),
                    )
                    Text(
                        text = stringResource(R.string.playback_equalizer_reset),
                        style = MiuixTheme.textStyles.subtitle,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.pointerInput(Unit) {
                            detectTapGestures { position ->
                                if (position.x >= 0f && position.x < size.width &&
                                    position.y >= 0f && position.y < size.height
                                ) {
                                    currentOnReset()
                                }
                            }
                        }.semantics {
                            role = Role.Button
                            onClick {
                                currentOnReset()
                                true
                            }
                        },
                    )
                }
            }
            item(key = "equalizer_bands") {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Box(Modifier.padding(horizontal = 12.dp, vertical = 16.dp)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                                equalizerFrequencies.forEachIndexed { band, frequency ->
                                    val gain = gains[band]
                                    val frequencyLabel = stringResource(R.string.playback_equalizer_frequency, frequency)
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        EqualizerBandSlider(
                                            gain = gain,
                                            frequency = frequencyLabel,
                                            onGainChange = { onGainChange(band, it) },
                                            modifier = Modifier.fillMaxWidth().height(224.dp),
                                        )
                                        Text(
                                            text = bandLabels[band],
                                            modifier = Modifier.padding(top = 4.dp),
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            textAlign = TextAlign.Center,
                                            style = MiuixTheme.textStyles.footnote2,
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = gainLabel(gain),
                                            modifier = Modifier.padding(top = 4.dp),
                                            style = MiuixTheme.textStyles.footnote2,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EqualizerBandSlider(
    gain: Float,
    frequency: String,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val gainDescription = stringResource(R.string.playback_equalizer_gain, gainLabel(gain))
    val railWidth = 18.dp
    Box(
        modifier = modifier.drawBehind {
            val trackWidth = railWidth.toPx().coerceAtMost(size.width)
            val radius = trackWidth / 2
            val travel = (size.height - trackWidth).coerceAtLeast(0f)
            val position = center.y - gain / 12f * travel
            val left = center.x - radius
            val corners = CornerRadius(radius)
            drawRoundRect(
                color = colors.sliderBackground,
                topLeft = Offset(left, 0f),
                size = Size(trackWidth, size.height),
                cornerRadius = corners,
            )
            drawRoundRect(
                color = colors.primary,
                topLeft = Offset(left, minOf(position, center.y) - radius),
                size = Size(trackWidth, abs(position - center.y) + trackWidth),
                cornerRadius = corners,
            )
            if (gain != 0f) {
                drawCircle(colors.onPrimary.copy(alpha = 0.45f), 1.5.dp.toPx(), center)
            }
            drawCircle(
                colors.onPrimary,
                radius * 0.72f,
                Offset(center.x, position),
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        VerticalSlider(
            value = gain,
            onValueChange = onGainChange,
            modifier = Modifier.fillMaxSize().semantics {
                contentDescription = frequency
                stateDescription = gainDescription
            },
            valueRange = -6f..6f,
            width = railWidth,
            steps = 23,
            hapticEffect = SliderDefaults.SliderHapticEffect.Step,
            colors = SliderDefaults.sliderColors(
                foregroundColor = Color.Transparent,
                backgroundColor = Color.Transparent,
                thumbColor = Color.Transparent,
            ),
        )
    }
}

private fun gainLabel(gain: Float): String {
    val halfSteps = (gain * 2).roundToInt()
    val decibels = if (halfSteps % 2 == 0) (halfSteps / 2).toString() else (halfSteps / 2f).toString()
    return if (halfSteps > 0) "+$decibels" else decibels
}
