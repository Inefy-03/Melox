package com.melox.player.ui.screen.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.model.AppSettings
import com.melox.player.model.SpectrumStyle
import com.melox.player.model.ProgressInfo
import com.melox.player.model.DynamicColorSource
import com.melox.player.model.MIN_INTERFACE_SCALE_PERCENT
import com.melox.player.model.MAX_INTERFACE_SCALE_PERCENT
import com.melox.player.model.normalizeInterfaceScalePercent
import com.melox.player.model.NavigationTransitionStyle
import com.melox.player.model.ThemeMode
import com.melox.player.ui.component.TopAppBar
import com.melox.player.ui.component.TopBarBackdrop
import com.melox.player.ui.component.PageScaffold
import com.melox.player.ui.component.PageCard as Card
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import com.melox.player.ui.component.OverlayTextFieldDialog
import com.melox.player.ui.theme.desktopCmfSupported
import com.melox.player.ui.theme.monetColorSpecOptions
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.melox.player.ui.component.navigationBackIcon
import com.melox.player.ui.component.topBarIconSize
import com.melox.player.ui.component.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import com.melox.player.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import kotlin.math.roundToInt

@Composable
fun ThemeSettingsScreen(
    settings: AppSettings,
    bottomContentPadding: Dp,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onBack: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onImmersiveModeChange: (Boolean) -> Unit,
    onHideStatusBarChange: (Boolean) -> Unit,
    onPureBlackBackgroundChange: (Boolean) -> Unit,
    onInterfaceScaleChange: (Int) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onDynamicColorPaletteStyleChange: (ThemePaletteStyle) -> Unit,
    onDynamicColorSpecChange: (ThemeColorSpec) -> Unit,
    onDynamicColorSourceChange: (DynamicColorSource) -> Unit,
    onOpenPlaybackStyle: () -> Unit,
    onSpectrumStyleChange: (SpectrumStyle) -> Unit,
    onProgressInfoChange: (ProgressInfo) -> Unit,
    onBarProgressChange: (Boolean) -> Unit,
    onKeepPlayerScreenOnChange: (Boolean) -> Unit,
    onShowSongListArtworkChange: (Boolean) -> Unit,
    onAllowRectangularSongListArtworkChange: (Boolean) -> Unit,
    onShowSongListFileNameChange: (Boolean) -> Unit,
    onShowSongListDurationChange: (Boolean) -> Unit,
    onPredictiveBackChange: (Boolean) -> Unit,
    onNavigationTransitionStyleChange: (NavigationTransitionStyle) -> Unit,
    onHapticFeedbackEnabledChange: (Boolean) -> Unit,
    onOpenMainBackground: () -> Unit,
    liquidGlassSupported: Boolean,
    onBlurChange: (Boolean) -> Unit,
    onOpenNavigationStyle: () -> Unit,
) {
    var blurChecked by remember(settings.blurEnabled) { mutableStateOf(settings.blurEnabled) }
    val dynamicColorSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var immersiveModeChecked by remember(settings.immersiveMode) {
        mutableStateOf(settings.immersiveMode)
    }
    var hideStatusBarChecked by remember(settings.hideStatusBar) {
        mutableStateOf(settings.hideStatusBar)
    }
    var dynamicColorChecked by remember(settings.dynamicColorEnabled) {
        mutableStateOf(settings.dynamicColorEnabled)
    }
    var dynamicColorSource by remember(settings.dynamicColorSource) {
        mutableStateOf(settings.dynamicColorSource)
    }
    var dynamicColorPaletteStyle by remember(settings.dynamicColorPaletteStyle) {
        mutableStateOf(settings.dynamicColorPaletteStyle)
    }
    var dynamicColorSpec by remember(settings.dynamicColorSpec) {
        mutableStateOf(settings.dynamicColorSpec)
    }
    var songListArtworkChecked by remember(settings.showSongListArtwork) {
        mutableStateOf(settings.showSongListArtwork)
    }
    var allowRectangularSongListArtwork by remember(settings.allowRectangularSongListArtwork) {
        mutableStateOf(settings.allowRectangularSongListArtwork)
    }
    var songListFileNameChecked by remember(settings.showSongListFileName) {
        mutableStateOf(settings.showSongListFileName)
    }
    var songListDurationChecked by remember(settings.showSongListDuration) {
        mutableStateOf(settings.showSongListDuration)
    }
    var predictiveBackChecked by remember(settings.predictiveBackEnabled) {
        mutableStateOf(settings.predictiveBackEnabled)
    }
    var hapticFeedbackChecked by remember(settings.hapticFeedbackEnabled) {
        mutableStateOf(settings.hapticFeedbackEnabled)
    }
    var navigationTransitionStyle by remember(settings.navigationTransitionStyle) {
        mutableStateOf(settings.navigationTransitionStyle)
    }
    var selectedThemeMode by remember(settings.themeMode) {
        mutableStateOf(settings.themeMode)
    }
    val systemDark = isSystemInDarkTheme()
    PageScaffold(
            topBar = {
            TopBarBackdrop {
                TopAppBar(
                    title = stringResource(R.string.settings_theme_settings_title),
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
        Box(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .scrollEndHaptic()
                    .overScrollVertical(scrollBehavior = scrollBehavior)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                state = listState,
                contentPadding = padding.adjustPadding(
                    bottom = { maxOf(it, bottomContentPadding) },
                ),
                overscrollEffect = null,
            ) {
                item {
                    ThemeModeSelector(
                        themeMode = selectedThemeMode,
                        systemDark = systemDark,
                        onThemeModeChange = { mode ->
                            if (mode != selectedThemeMode) {
                                selectedThemeMode = mode
                                onThemeModeChange(mode)
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                    )
                }
                item {
                    ThemeCard {
                        SwitchPreference(
                            title = stringResource(R.string.theme_mode_system),
                            checked = selectedThemeMode == ThemeMode.SYSTEM,
                            onCheckedChange = { checked ->
                                val mode = themeModeFollowingSystem(checked, systemDark)
                                selectedThemeMode = mode
                                onThemeModeChange(mode)
                            },
                        )
                        SwitchPreference(
                            checked = dynamicColorChecked && dynamicColorSupported,
                            onCheckedChange = { checked ->
                                dynamicColorChecked = checked
                                onDynamicColorChange(checked)
                            },
                            title = stringResource(R.string.settings_dynamic_color_title),
                            enabled = dynamicColorSupported,
                        )
                        AnimatedVisibility(
                            visible = dynamicColorChecked && dynamicColorSupported,
                            enter = fadeIn(animationSpec = tween(200)) +
                                expandVertically(animationSpec = tween(250)),
                            exit = fadeOut(animationSpec = tween(150)) +
                                shrinkVertically(animationSpec = tween(200)),
                            label = "monetOptionsVisibility",
                        ) {
                            Column {
                                val followsDesktopPalette = dynamicColorSource == DynamicColorSource.DESKTOP &&
                                    !desktopCmfSupported(Build.VERSION.SDK_INT)
                                val systemOption = listOf(stringResource(R.string.theme_mode_system))
                                val styles = ThemePaletteStyle.entries
                                OverlayDropdownPreference(
                                    title = stringResource(R.string.settings_monet_palette_style),
                                    items = if (followsDesktopPalette) systemOption else styles.map { it.name },
                                    selectedIndex = if (followsDesktopPalette) 0 else dynamicColorPaletteStyle.ordinal,
                                    enabled = !followsDesktopPalette,
                                    onSelectedIndexChange = { index ->
                                        val style = styles[index]
                                        dynamicColorPaletteStyle = style
                                        onDynamicColorPaletteStyleChange(style)
                                    },
                                )
                                val specs = monetColorSpecOptions(dynamicColorPaletteStyle)
                                val specLabels = when {
                                    followsDesktopPalette -> systemOption
                                    specs.isEmpty() -> listOf(stringResource(R.string.settings_monet_spec_2026))
                                    else -> specs.map { it.name }
                                }
                                OverlayDropdownPreference(
                                    title = stringResource(R.string.settings_monet_color_spec),
                                    items = specLabels,
                                    selectedIndex = if (followsDesktopPalette) 0 else specs.indexOf(dynamicColorSpec).coerceAtLeast(0),
                                    enabled = !followsDesktopPalette && specs.size > 1,
                                    onSelectedIndexChange = { index ->
                                        val spec = specs[index]
                                        dynamicColorSpec = spec
                                        onDynamicColorSpecChange(spec)
                                    },
                                )
                                val sources = listOf(
                                    DynamicColorSource.PLAYBACK_ARTWORK to
                                        stringResource(R.string.settings_dynamic_color_source_artwork),
                                    DynamicColorSource.DESKTOP to
                                        stringResource(R.string.settings_dynamic_color_source_desktop),
                                )
                                OverlayDropdownPreference(
                                    items = sources.map { it.second },
                                    selectedIndex = sources.indexOfFirst { it.first == dynamicColorSource }.coerceAtLeast(0),
                                    title = stringResource(R.string.settings_dynamic_color_source_title),
                                    onSelectedIndexChange = { index ->
                                        val source = sources[index].first
                                        dynamicColorSource = source
                                        onDynamicColorSourceChange(source)
                                    },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.settings_theme_pure_black),
                                    summary = stringResource(R.string.settings_theme_pure_black_summary),
                                    checked = settings.pureBlackBackground,
                                    onCheckedChange = onPureBlackBackgroundChange,
                                )
                            }
                        }
                    }
                }
                item {
                    SmallTitle(text = stringResource(R.string.settings_section_appearance))
                }
                item {
                    ThemeCard {
                        ArrowPreference(
                            title = stringResource(R.string.settings_custom_background_title),
                            onClick = onOpenMainBackground,
                        )
                        SwitchPreference(
                            title = stringResource(R.string.settings_blur_title),
                            summary = stringResource(
                                if (liquidGlassSupported) R.string.settings_blur_summary else R.string.settings_blur_unsupported,
                            ),
                            checked = blurChecked && liquidGlassSupported,
                            enabled = liquidGlassSupported,
                            onCheckedChange = { checked ->
                                blurChecked = checked
                                onBlurChange(checked)
                            },
                        )
                        ArrowPreference(
                            title = stringResource(R.string.settings_navigation_style_title),
                            endActions = {
                                StylePreferenceValue(stringResource(settings.bottomBarStyle.navigationStyleLabelRes))
                            },
                            onClick = onOpenNavigationStyle,
                        )
                        SwitchPreference(
                            title = stringResource(R.string.settings_immersive_mode_title),
                            summary = stringResource(R.string.settings_immersive_mode_summary),
                            checked = immersiveModeChecked,
                            onCheckedChange = { checked ->
                                immersiveModeChecked = checked
                                onImmersiveModeChange(checked)
                            },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.settings_hide_status_bar_title),
                            checked = hideStatusBarChecked,
                            onCheckedChange = { checked ->
                                hideStatusBarChecked = checked
                                onHideStatusBarChange(checked)
                            },
                        )
                        InterfaceScalePreference(
                            percent = settings.interfaceScalePercent,
                            onPercentChange = onInterfaceScaleChange,
                        )
                    }
                }
                item {
                    SmallTitle(text = stringResource(R.string.settings_section_playback_interface))
                }
                item {
                    ThemeCard {
                        ArrowPreference(
                            title = stringResource(R.string.settings_playback_style_title),
                            endActions = {
                                StylePreferenceValue(stringResource(settings.coverShape.playbackStyleLabelRes))
                            },
                            onClick = onOpenPlaybackStyle,
                        )
                        SwitchPreference(
                            title = stringResource(R.string.feature_barprogress),
                            checked = settings.barProgress,
                            onCheckedChange = onBarProgressChange,
                        )
                        OverlayDropdownPreference(
                            title = stringResource(R.string.feature_spectrum),
                            items = listOf(
                                stringResource(R.string.spectrum_off),
                                stringResource(R.string.spectrum_bars),
                                stringResource(R.string.spectrum_wave),
                            ),
                            selectedIndex = settings.spectrumStyle.ordinal,
                            onSelectedIndexChange = { onSpectrumStyleChange(SpectrumStyle.entries[it]) },
                        )
                        OverlayDropdownPreference(
                            title = stringResource(R.string.progress_info_title),
                            items = listOf(
                                stringResource(R.string.spectrum_off),
                                stringResource(R.string.progress_info_device),
                                stringResource(R.string.progress_info_quality),
                                stringResource(R.string.progress_info_format),
                                stringResource(R.string.song_info_bitrate),
                                stringResource(R.string.song_info_sample_rate),
                            ),
                            selectedIndex = settings.progressInfo.ordinal,
                            onSelectedIndexChange = { onProgressInfoChange(ProgressInfo.entries[it]) },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.settings_keep_player_screen_on),
                            checked = settings.keepPlayerScreenOn,
                            onCheckedChange = onKeepPlayerScreenOnChange,
                        )
                    }
                }
                item {
                    SmallTitle(text = stringResource(R.string.settings_section_song_list))
                }
                item {
                    ThemeCard {
                        SwitchPreference(
                            title = stringResource(R.string.settings_song_list_artwork_title),
                            checked = songListArtworkChecked,
                            onCheckedChange = { checked ->
                                songListArtworkChecked = checked
                                onShowSongListArtworkChange(checked)
                            },
                        )
                        AnimatedVisibility(
                            visible = songListArtworkChecked,
                            enter = fadeIn(tween(200)) + expandVertically(tween(250)),
                            exit = fadeOut(tween(150)) + shrinkVertically(tween(200)),
                        ) {
                            SwitchPreference(
                                title = stringResource(R.string.settings_allow_rectangular_artwork),
                                checked = allowRectangularSongListArtwork,
                                onCheckedChange = { allowed ->
                                    allowRectangularSongListArtwork = allowed
                                    onAllowRectangularSongListArtworkChange(allowed)
                                },
                            )
                        }
                        SwitchPreference(
                            title = stringResource(R.string.settings_song_list_file_name_title),
                            checked = songListFileNameChecked,
                            onCheckedChange = { checked ->
                                songListFileNameChecked = checked
                                onShowSongListFileNameChange(checked)
                            },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.settings_song_list_duration_title),
                            checked = songListDurationChecked,
                            onCheckedChange = { checked ->
                                songListDurationChecked = checked
                                onShowSongListDurationChange(checked)
                            },
                        )
                    }
                }
                item {
                    SmallTitle(text = stringResource(R.string.settings_section_navigation))
                }
                item {
                    ThemeCard {
                        SwitchPreference(
                            checked = predictiveBackChecked,
                            onCheckedChange = { checked ->
                                predictiveBackChecked = checked
                                onPredictiveBackChange(checked)
                            },
                            title = stringResource(R.string.settings_predictive_back_title),
                        )
                        AnimatedVisibility(
                            visible = predictiveBackChecked,
                            enter = fadeIn(animationSpec = tween(200)) +
                                expandVertically(animationSpec = tween(250)),
                            exit = fadeOut(animationSpec = tween(150)) +
                                shrinkVertically(animationSpec = tween(200)),
                            label = "navigationTransitionStyleVisibility",
                        ) {
                            val transitionStyles = listOf(
                                NavigationTransitionStyle.MIUIX to stringResource(
                                    R.string.settings_navigation_transition_style_miuix,
                                ),
                                NavigationTransitionStyle.AOSP to stringResource(
                                    R.string.settings_navigation_transition_style_aosp,
                                ),
                            )
                            OverlayDropdownPreference(
                                title = stringResource(
                                    R.string.settings_navigation_transition_style_title,
                                ),
                                items = transitionStyles.map { it.second },
                                selectedIndex = transitionStyles.indexOfFirst {
                                    it.first == navigationTransitionStyle
                                }.coerceAtLeast(0),
                                onSelectedIndexChange = { index ->
                                    transitionStyles.getOrNull(index)?.first?.let { style ->
                                        navigationTransitionStyle = style
                                        onNavigationTransitionStyleChange(style)
                                    }
                                },
                            )
                        }
                        SwitchPreference(
                            title = stringResource(R.string.settings_haptic_feedback_title),
                            summary = stringResource(R.string.settings_haptic_feedback_summary),
                            checked = hapticFeedbackChecked,
                            onCheckedChange = { checked ->
                                hapticFeedbackChecked = checked
                                onHapticFeedbackEnabledChange(checked)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InterfaceScalePreference(percent: Int, onPercentChange: (Int) -> Unit) {
    var draft by remember(percent) { mutableFloatStateOf(percent.toFloat()) }
    var showEditor by remember { mutableStateOf(false) }
    val editor = rememberTextFieldState()
    val title = stringResource(R.string.settings_interface_scale)
    val summary = stringResource(
        R.string.settings_interface_scale_summary, MIN_INTERFACE_SCALE_PERCENT, MAX_INTERFACE_SCALE_PERCENT,
    )
    fun commit(value: Int) {
        val normalized = normalizeInterfaceScalePercent(value)
        draft = normalized.toFloat()
        if (normalized != percent) onPercentChange(normalized)
    }
    ArrowPreference(
        title = title,
        summary = summary,
        endActions = { StylePreferenceValue(stringResource(R.string.settings_interface_scale_percent, draft.roundToInt())) },
        bottomAction = {
            Slider(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth(),
                valueRange = MIN_INTERFACE_SCALE_PERCENT.toFloat()..MAX_INTERFACE_SCALE_PERCENT.toFloat(),
                onValueChangeFinished = { commit(draft.roundToInt()) },
                showKeyPoints = true,
                keyPoints = listOf(80f, 90f, 100f, 110f),
                magnetThreshold = 0.01f,
                hapticEffect = SliderDefaults.SliderHapticEffect.Step,
            )
        },
        onClick = {
            editor.setTextAndPlaceCursorAtEnd(draft.roundToInt().toString())
            showEditor = true
        },
        holdDownState = showEditor,
    )
    OverlayTextFieldDialog(
        show = showEditor,
        title = title,
        state = editor,
        label = summary,
        onDismiss = { showEditor = false },
        onConfirm = {
            commit(editor.text.toString().toIntOrNull() ?: draft.roundToInt())
            showEditor = false
        },
        inputTransformation = InputTransformation {
            if (length > 3 || !asCharSequence().all(Char::isDigit)) revertAllChanges()
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        trailingIcon = {
            Text(
                text = "%",
                modifier = Modifier.padding(horizontal = GlassTextFieldDefaults.InsideMargin.width),
                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
        },
    )
}

@Composable
private fun StylePreferenceValue(text: String) {
    Text(
        text = text,
        fontSize = MiuixTheme.textStyles.body2.fontSize,
        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ThemeCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        content = { content() },
    )
}
