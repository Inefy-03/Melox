package com.melox.player.ui.screen.playback

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.model.EqualizerEditSession
import com.melox.player.model.EqualizerPreset
import com.melox.player.model.EqualizerSettings
import com.melox.player.playback.equalizerFrequencies
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import com.melox.player.ui.component.LazyColumn
import com.melox.player.ui.component.LocalPageSurfaceBackdrop
import com.melox.player.ui.component.PageCard
import com.melox.player.ui.component.PageScaffold
import com.melox.player.ui.component.TopAppBar
import com.melox.player.ui.component.TopBarBackdrop
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.navigationBackIcon
import com.melox.player.ui.component.overScrollVertical
import com.melox.player.ui.component.topBarIconSize
import kotlin.math.abs
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTitleDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.VerticalSlider
import top.yukonga.miuix.kmp.glass.GlassScrollableTabRow
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private val bandLabels = listOf("141", "234", "469", "844", "1.3k", "2.2k", "3.7k", "5.8k", "9k", "13.8k")
private val equalizerRailWidth = 18.dp
private val cardOuterSpacing = 12.dp

@Composable
internal fun EqualizerScreen(
    settings: EqualizerSettings,
    onEdit: ((EqualizerEditSession) -> EqualizerEditSession) -> Unit,
    onBack: () -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
) {
    var resetGeneration by remember { mutableIntStateOf(0) }
    val scrollBehavior = MiuixScrollBehavior()
    PageScaffold(
        modifier = modifier,
        topBar = {
            TopBarBackdrop {
                TopAppBar(
                    title = stringResource(R.string.playback_melox_equalizer),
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
                .scrollEndHaptic()
                .overScrollVertical(scrollBehavior = scrollBehavior)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = padding.adjustPadding(
                bottom = { maxOf(it, bottomContentPadding) + 16.dp },
            ),
            overscrollEffect = null,
        ) {
            item(key = "equalizer_toggle") {
                PageCard(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = cardOuterSpacing)
                        .padding(top = cardOuterSpacing),
                ) {
                    SwitchPreference(
                        title = stringResource(R.string.playback_equalizer),
                        checked = settings.enabled,
                        onCheckedChange = { enabled -> onEdit { it.setEnabled(enabled) } },
                    )
                }
            }
            item(key = "equalizer_title") {
                val colors = MiuixTheme.colorScheme
                val titleMargin = SmallTitleDefaults.InsideMargin
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    SmallTitle(
                        text = stringResource(R.string.playback_equalizer_adjustment),
                        modifier = Modifier.weight(1f).padding(top = cardOuterSpacing),
                    )
                    Box(
                        modifier = Modifier
                            .padding(end = titleMargin.calculateEndPadding(LocalLayoutDirection.current))
                            .widthIn(min = 48.dp)
                            .clickable(
                                enabled = settings.enabled,
                                role = Role.Button,
                                interactionSource = null,
                                indication = null,
                            ) {
                                onEdit(EqualizerEditSession::reset)
                                resetGeneration++
                            }
                            .padding(
                                top = cardOuterSpacing + titleMargin.calculateTopPadding(),
                                bottom = titleMargin.calculateBottomPadding(),
                            ),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Text(
                            text = stringResource(R.string.playback_equalizer_reset),
                            style = MiuixTheme.textStyles.subtitle,
                            color = if (settings.enabled) colors.primary else colors.disabledOnSecondaryVariant,
                        )
                    }
                }
            }
            item(key = "equalizer_bands") {
                // Reveal Custom and cancel any in-flight band gesture when applying a reset.
                key(resetGeneration) {
                    Card(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = cardOuterSpacing)
                            .padding(bottom = cardOuterSpacing),
                    ) {
                        EqualizerPresetTabs(
                            settings = settings,
                            onSelect = { preset -> onEdit { it.selectPreset(preset) } },
                        )
                        EqualizerBands(settings, onEdit)
                    }
                }
            }
        }
    }
}

@Composable
private fun EqualizerBands(
    settings: EqualizerSettings,
    onEdit: ((EqualizerEditSession) -> EqualizerEditSession) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        // Align the outer rails to the card, including the space around each touch target.
        val outerBandCenter = 16.dp + equalizerRailWidth / 2
        val bandSpacing = (maxWidth - outerBandCenter * 2) / equalizerFrequencies.lastIndex
        val bandWidth = bandSpacing.coerceIn(0.dp, outerBandCenter * 2)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = outerBandCenter - bandWidth / 2),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val gains = settings.gains
                equalizerFrequencies.forEachIndexed { band, frequency ->
                    val gain = gains[band]
                    val frequencyLabel = stringResource(R.string.playback_equalizer_frequency, frequency)
                    Column(
                        modifier = Modifier.width(bandWidth),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        EqualizerBandSlider(
                            gain = gain,
                            frequency = frequencyLabel,
                            enabled = settings.enabled,
                            onGainChange = { gain -> onEdit { it.changeGain(band, gain) } },
                            modifier = Modifier.fillMaxWidth().height(224.dp),
                        )
                        Text(
                            text = bandLabels[band],
                            modifier = Modifier.padding(top = 4.dp),
                            color = if (settings.enabled) colors.onSurfaceVariantSummary
                                else colors.disabledOnSecondaryVariant,
                            textAlign = TextAlign.Center,
                            style = MiuixTheme.textStyles.footnote2,
                            maxLines = 1,
                        )
                        Text(
                            text = gainLabel(gain),
                            modifier = Modifier.padding(top = 4.dp),
                            color = if (settings.enabled) Color.Unspecified else colors.disabledOnSecondaryVariant,
                            style = MiuixTheme.textStyles.footnote2,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EqualizerPresetTabs(
    settings: EqualizerSettings,
    onSelect: (EqualizerPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = EqualizerPreset.entries.map { stringResource(it.labelResource) }
    val selectedIndex = settings.preset.ordinal
    val disabledModifier = if (settings.enabled) Modifier else Modifier
        .alpha(0.5f)
        .focusProperties { canFocus = false }
        .clearAndSetSemantics {
            contentDescription = tabs[selectedIndex]
            disabled()
        }
    // GlassScrollableTabRow extends its scroll layer upwards to draw shadows.
    Box(modifier.fillMaxWidth().clipToBounds()) {
        GlassScrollableTabRow(
            tabs = tabs,
            selectedIndex = selectedIndex,
            onSelect = { index -> if (settings.enabled) onSelect(EqualizerPreset.entries[index]) },
            backdrop = LocalPageSurfaceBackdrop.current,
            modifier = Modifier.fillMaxWidth().then(disabledModifier),
            contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 16.dp),
        )
        if (!settings.enabled) {
            // Take the tab row out of the pointer hit path without consuming page scroll gestures.
            Box(Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent() }
            })
        }
    }
}

@Composable
private fun EqualizerBandSlider(
    gain: Float,
    frequency: String,
    enabled: Boolean,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val trackColor = if (enabled) colors.sliderBackground else colors.disabledSecondary
    val fillColor = if (enabled) colors.primary else colors.disabledPrimarySlider
    val thumbColor = if (enabled) colors.onPrimary else colors.disabledOnPrimary
    val gainDescription = stringResource(R.string.playback_equalizer_gain, gainLabel(gain))
    Box(
        modifier = modifier.drawBehind {
            val trackWidth = equalizerRailWidth.toPx().coerceAtMost(size.width)
            val radius = trackWidth / 2
            val travel = (size.height - trackWidth).coerceAtLeast(0f)
            val position = center.y - gain / 12f * travel
            val left = center.x - radius
            val corners = CornerRadius(radius)
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(left, 0f),
                size = Size(trackWidth, size.height),
                cornerRadius = corners,
            )
            drawRoundRect(
                color = fillColor,
                topLeft = Offset(left, minOf(position, center.y) - radius),
                size = Size(trackWidth, abs(position - center.y) + trackWidth),
                cornerRadius = corners,
            )
            if (gain != 0f) {
                drawCircle(thumbColor.copy(alpha = 0.45f), 1.5.dp.toPx(), center)
            }
            drawCircle(
                thumbColor,
                radius * 0.72f,
                Offset(center.x, position),
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        VerticalSlider(
            value = gain,
            onValueChange = onGainChange,
            enabled = enabled,
            modifier = Modifier.fillMaxSize().semantics {
                contentDescription = frequency
                stateDescription = gainDescription
            },
            valueRange = -6f..6f,
            width = equalizerRailWidth,
            steps = 23,
            hapticEffect = SliderDefaults.SliderHapticEffect.Step,
            colors = SliderDefaults.sliderColors(
                foregroundColor = Color.Transparent,
                backgroundColor = Color.Transparent,
                thumbColor = Color.Transparent,
                disabledForegroundColor = Color.Transparent,
                disabledBackgroundColor = Color.Transparent,
                disabledThumbColor = Color.Transparent,
            ),
        )
    }
}

private fun gainLabel(gain: Float): String {
    if (gain == 0f) return "0"
    val decibels = gain.toString().removeSuffix(".0")
    return if (gain > 0f) "+$decibels" else decibels
}

private val EqualizerPreset.labelResource: Int
    get() = when (this) {
        EqualizerPreset.CUSTOM -> R.string.playback_equalizer_custom
        EqualizerPreset.ROCK -> R.string.playback_equalizer_rock
        EqualizerPreset.JAZZ -> R.string.playback_equalizer_jazz
        EqualizerPreset.POP -> R.string.playback_equalizer_pop
        EqualizerPreset.CLASSICAL -> R.string.playback_equalizer_classical
        EqualizerPreset.HIP_HOP -> R.string.playback_equalizer_hip_hop
        EqualizerPreset.BLUES -> R.string.playback_equalizer_blues
        EqualizerPreset.ELECTRONIC -> R.string.playback_equalizer_electronic
        EqualizerPreset.METAL -> R.string.playback_equalizer_metal
    }
