package com.melox.player.ui.screen.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import com.melox.player.ui.component.showToast
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.melox.player.model.JapaneseReadingStyle
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.LyricAnimationMode
import com.melox.player.R
import com.melox.player.model.AppSettings
import com.melox.player.model.ArtworkLyricTextSizeRange
import com.melox.player.model.DesktopLyricsDisplay
import com.melox.player.model.LyricsFormatPriority
import com.melox.player.model.LyricsSourcePriority
import com.melox.player.ui.component.PageCard as Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import com.melox.player.ui.component.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import com.melox.player.ui.screen.playback.TappableSliderPreference
import kotlin.math.roundToInt

@Composable
internal fun LyricsSettingsScreen(
    settings: AppSettings,
    bottomContentPadding: Dp,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onBack: () -> Unit,
    onLyricsSourcePriorityChange: (LyricsSourcePriority) -> Unit,
    onLyricsFormatPriorityChange: (LyricsFormatPriority) -> Unit,
    onOpenLyricsInterface: () -> Unit,
    onShowMiniPlayerLyricsChange: (Boolean) -> Unit,
    onShowArtworkLyricsChange: (Boolean) -> Unit,
    onArtworkLyricTextSizeChange: (Int) -> Unit,
    onShowNotificationLyricsChange: (Boolean) -> Unit,
    onLsposedLyricsEnabledChange: (Boolean) -> Unit,
    onShowDesktopLyricsChange: (Boolean) -> Unit,
    onDesktopLyricsDisplayChange: (DesktopLyricsDisplay) -> Unit,
    onHideDesktopLyricsWhenPausedChange: (Boolean) -> Unit,
    onHideDesktopLyricsWithoutLyricsChange: (Boolean) -> Unit,
    onDesktopLyricsLockedChange: (Boolean) -> Unit,
) {
    var sourcePriority by remember(settings.lyricsSourcePriority) {
        mutableStateOf(settings.lyricsSourcePriority)
    }
    var formatPriority by remember(settings.lyricsFormatPriority) {
        mutableStateOf(settings.lyricsFormatPriority)
    }
    var showMiniPlayerLyrics by remember(settings.showMiniPlayerLyrics) {
        mutableStateOf(settings.showMiniPlayerLyrics)
    }
    var showArtworkLyrics by remember(settings.showArtworkLyrics) {
        mutableStateOf(settings.showArtworkLyrics)
    }
    var artworkLyricTextSizeSp by remember(settings.artworkLyricTextSizeSp) {
        mutableIntStateOf(settings.artworkLyricTextSizeSp)
    }
    val context = LocalContext.current
    var canDrawOverlays by remember(context) { mutableStateOf(Settings.canDrawOverlays(context)) }
    LifecycleResumeEffect(context) {
        canDrawOverlays = Settings.canDrawOverlays(context)
        onPauseOrDispose {}
    }
    val overlayPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        canDrawOverlays = Settings.canDrawOverlays(context)
        if (canDrawOverlays) onShowDesktopLyricsChange(true)
    }
    PreferenceListPage(
        titleRes = R.string.settings_lyrics_title,
        bottomContentPadding = bottomContentPadding,
        listState = listState,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
    ) {
        item(key = "lyrics_priorities_title") {
            SmallTitle(text = stringResource(R.string.lyrics_priority_section))
        }
        item(key = "lyrics_priorities") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            ) {
                OverlayDropdownPreference(
                    items = listOf(
                        stringResource(R.string.lyrics_source_embedded),
                        stringResource(R.string.lyrics_source_external),
                    ),
                    selectedIndex = when (sourcePriority) {
                        LyricsSourcePriority.EMBEDDED -> 0
                        LyricsSourcePriority.SIDECAR -> 1
                    },
                    title = stringResource(R.string.lyrics_source_priority),
                    onSelectedIndexChange = { index ->
                        val priority = if (index == 0) {
                            LyricsSourcePriority.EMBEDDED
                        } else {
                            LyricsSourcePriority.SIDECAR
                        }
                        if (priority != sourcePriority) {
                            sourcePriority = priority
                            onLyricsSourcePriorityChange(priority)
                        }
                    },
                )
                OverlayDropdownPreference(
                    items = listOf(
                        stringResource(R.string.lyrics_format_lrc),
                        stringResource(R.string.lyrics_format_ttml),
                    ),
                    selectedIndex = when (formatPriority) {
                        LyricsFormatPriority.LRC -> 0
                        LyricsFormatPriority.TTML -> 1
                    },
                    title = stringResource(R.string.lyrics_format_priority),
                    onSelectedIndexChange = { index ->
                        val priority = if (index == 0) {
                            LyricsFormatPriority.LRC
                        } else {
                            LyricsFormatPriority.TTML
                        }
                        if (priority != formatPriority) {
                            formatPriority = priority
                            onLyricsFormatPriorityChange(priority)
                        }
                    },
                )
            }
        }
        item(key = "lyrics_display_title") {
            SmallTitle(
                text = stringResource(R.string.lyrics_display_section),
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        item(key = "lyrics_interface") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            ) {
                ArrowPreference(
                    title = stringResource(R.string.settings_lyrics_interface_title),
                    onClick = onOpenLyricsInterface,
                )
                SwitchPreference(
                    title = stringResource(R.string.lyrics_mini_player),
                    checked = showMiniPlayerLyrics,
                    onCheckedChange = {
                        showMiniPlayerLyrics = it
                        onShowMiniPlayerLyricsChange(it)
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.lyrics_artwork_page),
                    summary = stringResource(R.string.lyrics_artwork_page_summary),
                    checked = showArtworkLyrics,
                    onCheckedChange = {
                        showArtworkLyrics = it
                        onShowArtworkLyricsChange(it)
                    },
                )
                AnimatedVisibility(visible = showArtworkLyrics) {
                    val sizes = ArtworkLyricTextSizeRange
                    TappableSliderPreference(
                        title = stringResource(R.string.lyrics_artwork_text_size),
                        valueText = stringResource(R.string.lyrics_size_value, artworkLyricTextSizeSp),
                        value = artworkLyricTextSizeSp.toFloat(),
                        valueRange = sizes.first.toFloat()..sizes.last.toFloat(),
                        steps = sizes.last - sizes.first - 1,
                        onValueChange = { artworkLyricTextSizeSp = it.roundToInt() },
                        onValueChangeFinished = { onArtworkLyricTextSizeChange(artworkLyricTextSizeSp) },
                    )
                }
                SwitchPreference(
                    title = stringResource(R.string.lyrics_notification),
                    checked = settings.showNotificationLyrics,
                    onCheckedChange = onShowNotificationLyricsChange,
                )
            }
        }
        item(key = "desktop_lyrics_title") {
            SmallTitle(
                text = stringResource(R.string.lyrics_desktop),
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        item(key = "desktop_lyrics") {
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                SwitchPreference(
                    title = stringResource(R.string.lyrics_desktop),
                    checked = settings.showDesktopLyrics && canDrawOverlays,
                    onCheckedChange = { enabled ->
                        if (!enabled || Settings.canDrawOverlays(context)) {
                            canDrawOverlays = Settings.canDrawOverlays(context)
                            onShowDesktopLyricsChange(enabled)
                        } else {
                            try {
                                overlayPermission.launch(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()),
                                )
                            } catch (_: ActivityNotFoundException) {
                                showToast(context, R.string.lyrics_desktop_permission_unavailable, Toast.LENGTH_SHORT)
                            }
                        }
                    },
                )
                AnimatedVisibility(settings.showDesktopLyrics && canDrawOverlays) {
                    Column {
                        val displayModes = DesktopLyricsDisplay.entries
                        OverlayDropdownPreference(
                            title = stringResource(R.string.lyrics_desktop_display),
                            items = displayModes.map { mode ->
                                stringResource(
                                    when (mode) {
                                        DesktopLyricsDisplay.ALWAYS -> R.string.lyrics_desktop_display_always
                                        DesktopLyricsDisplay.HIDE_ON_PLAYER -> R.string.lyrics_desktop_hide_on_player
                                        DesktopLyricsDisplay.HIDE_IN_APP -> R.string.lyrics_desktop_hide_in_app
                                    },
                                )
                            },
                            selectedIndex = settings.desktopLyricsDisplay.ordinal,
                            onSelectedIndexChange = { index -> displayModes.getOrNull(index)?.let(onDesktopLyricsDisplayChange) },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.lyrics_desktop_hide_when_paused),
                            checked = settings.hideDesktopLyricsWhenPaused,
                            onCheckedChange = onHideDesktopLyricsWhenPausedChange,
                        )
                        SwitchPreference(
                            title = stringResource(R.string.lyrics_desktop_hide_without_lyrics),
                            checked = settings.hideDesktopLyricsWithoutLyrics,
                            onCheckedChange = onHideDesktopLyricsWithoutLyricsChange,
                        )
                        SwitchPreference(
                            title = stringResource(R.string.lyrics_desktop_lock),
                            checked = settings.desktopLyricsLocked,
                            onCheckedChange = onDesktopLyricsLockedChange,
                        )
                    }
                }
            }
        }
        item(key = "lsposed_lyrics_title") {
            SmallTitle(
                text = stringResource(R.string.lyrics_lsposed_section),
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        item(key = "lsposed_lyrics") {
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                SwitchPreference(
                    title = stringResource(R.string.lyrics_lsposed),
                    summary = stringResource(R.string.lyrics_lsposed_summary),
                    checked = settings.lsposedLyricsEnabled,
                    onCheckedChange = onLsposedLyricsEnabledChange,
                )
            }
        }
    }
}

@Composable
internal fun LyricsInterfaceSettingsScreen(
    settings: AppSettings,
    centerLyricsEnabled: Boolean,
    bottomContentPadding: Dp,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onBack: () -> Unit,
    onLeftAlignPlayerTitleChange: (Boolean) -> Unit,
    onCenterLyricsChange: (Boolean) -> Unit,
    onShowLyricsTranslationChange: (Boolean) -> Unit,
    onShowLyricsRomanizationChange: (Boolean) -> Unit,
    onAutoLyricsReadingChange: (Boolean) -> Unit,
    onJapaneseReadingStyleChange: (JapaneseReadingStyle) -> Unit,
    onLyricsTranslationLanguageChange: (LyricsTranslationLanguage) -> Unit,
    onLyricFontScaleChange: (Float) -> Unit,
    onLyricFontWeightChange: (Int) -> Unit,
    onLyricBlurEnabledChange: (Boolean) -> Unit,
    onLyricAdvanceEnabledChange: (Boolean) -> Unit = {},
    onLyricAnimationModeChange: (LyricAnimationMode) -> Unit,
    onHideControlsOnLyricsChange: (Boolean) -> Unit,
) {
    var leftAlignTitle by remember(settings.leftAlignPlayerTitle) {
        mutableStateOf(settings.leftAlignPlayerTitle)
    }
    var centerLyrics by remember(settings.centerLyrics) { mutableStateOf(settings.centerLyrics) }
    var translation by remember(settings.showLyricsTranslation) {
        mutableStateOf(settings.showLyricsTranslation)
    }
    var translationLanguage by remember(settings.lyricsTranslationLanguage) {
        mutableStateOf(settings.lyricsTranslationLanguage)
    }
    var romanization by remember(settings.showLyricsRomanization) {
        mutableStateOf(settings.showLyricsRomanization)
    }
    var fontScale by remember(settings.lyricFontScale) { mutableFloatStateOf(settings.lyricFontScale) }
    var fontWeight by remember(settings.lyricFontWeight) { mutableIntStateOf(settings.lyricFontWeight) }
    var blur by remember(settings.lyricBlurEnabled) { mutableStateOf(settings.lyricBlurEnabled) }
    var advance by remember(settings.lyricAdvanceEnabled) { mutableStateOf(settings.lyricAdvanceEnabled) }
    var animationMode by remember(settings.lyricAnimationMode) {
        mutableStateOf(settings.lyricAnimationMode)
    }
    var hideControls by remember(settings.hideControlsOnLyrics) {
        mutableStateOf(settings.hideControlsOnLyrics)
    }
    PreferenceListPage(
        titleRes = R.string.settings_lyrics_interface_title,
        bottomContentPadding = bottomContentPadding,
        listState = listState,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
    ) {
        item(key = "lyrics_interface_title") {
            SmallTitle(text = stringResource(R.string.lyrics_settings_section))
        }
        item(key = "lyrics_interface_preferences") {
            LyricsInterfacePreferences(
                leftAlignPlayerTitle = leftAlignTitle,
                centerLyrics = centerLyrics,
                centerLyricsEnabled = centerLyricsEnabled,
                lyricFontScale = fontScale,
                lyricFontWeight = fontWeight,
                lyricBlurEnabled = blur,
                lyricAdvanceEnabled = advance,
                lyricAnimationMode = animationMode,
                hideControlsOnLyrics = hideControls,
                onLeftAlignPlayerTitleChange = {
                    leftAlignTitle = it
                    onLeftAlignPlayerTitleChange(it)
                },
                onCenterLyricsChange = {
                    centerLyrics = it
                    onCenterLyricsChange(it)
                },
                onLyricFontScalePreview = { fontScale = it },
                onLyricFontScaleCommit = { onLyricFontScaleChange(fontScale) },
                onLyricFontWeightPreview = { fontWeight = it },
                onLyricFontWeightCommit = { onLyricFontWeightChange(fontWeight) },
                onLyricBlurEnabledChange = {
                    blur = it
                    onLyricBlurEnabledChange(it)
                },
                onLyricAdvanceEnabledChange = {
                    advance = it
                    onLyricAdvanceEnabledChange(it)
                },
                onLyricAnimationModeChange = {
                    animationMode = it
                    onLyricAnimationModeChange(it)
                },
                onHideControlsOnLyricsChange = {
                    hideControls = it
                    onHideControlsOnLyricsChange(it)
                },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        item(key = "lyrics_translation_title") {
            SmallTitle(text = stringResource(R.string.lyrics_translation), modifier = Modifier.padding(top = 12.dp))
        }
        item(key = "lyrics_translation_preferences") {
            LyricsTranslationPreferences(
                showLyricsTranslation = translation,
                showLyricsRomanization = romanization,
                autoLyricsReading = settings.autoLyricsReading,
                japaneseReadingStyle = settings.japaneseReadingStyle,
                lyricsTranslationLanguage = translationLanguage,
                onShowLyricsTranslationChange = {
                    translation = it
                    onShowLyricsTranslationChange(it)
                },
                onAutoLyricsReadingChange = onAutoLyricsReadingChange,
                onJapaneseReadingStyleChange = onJapaneseReadingStyleChange,
                onLyricsTranslationLanguageChange = {
                    translationLanguage = it
                    onLyricsTranslationLanguageChange(it)
                },
                onShowLyricsRomanizationChange = {
                    romanization = it
                    onShowLyricsRomanizationChange(it)
                },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
}
