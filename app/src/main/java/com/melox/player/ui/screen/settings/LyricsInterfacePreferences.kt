package com.melox.player.ui.screen.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.melox.player.model.JapaneseReadingStyle
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.LyricAnimationMode
import com.melox.player.R
import com.melox.player.ui.screen.playback.DEFAULT_LYRIC_FONT_SCALE
import com.melox.player.ui.screen.playback.LYRICS_FONT_WEIGHT_STEP_COUNT
import com.melox.player.ui.screen.playback.LYRIC_PRIMARY_FONT_SIZE_SP
import com.melox.player.ui.screen.playback.MAX_LYRIC_FONT_SCALE
import com.melox.player.ui.screen.playback.MAX_LYRIC_FONT_WEIGHT
import com.melox.player.ui.screen.playback.MIN_LYRIC_FONT_SCALE
import com.melox.player.ui.screen.playback.MIN_LYRIC_FONT_WEIGHT
import com.melox.player.ui.screen.playback.TappableSliderPreference
import kotlin.math.roundToInt
import com.melox.player.ui.component.PageCard as Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.preference.SwitchPreference
import com.melox.player.ui.component.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun LyricsInterfacePreferences(
    leftAlignPlayerTitle: Boolean,
    centerLyrics: Boolean,
    centerLyricsEnabled: Boolean,
    lyricFontScale: Float,
    lyricFontWeight: Int,
    lyricBlurEnabled: Boolean,
    lyricAdvanceEnabled: Boolean = false,
    lyricAnimationMode: LyricAnimationMode,
    hideControlsOnLyrics: Boolean,
    onLeftAlignPlayerTitleChange: (Boolean) -> Unit,
    onCenterLyricsChange: (Boolean) -> Unit,
    onLyricFontScalePreview: (Float) -> Unit,
    onLyricFontScaleCommit: () -> Unit,
    onLyricFontWeightPreview: (Int) -> Unit,
    onLyricFontWeightCommit: () -> Unit,
    onLyricBlurEnabledChange: (Boolean) -> Unit,
    onLyricAdvanceEnabledChange: (Boolean) -> Unit = {},
    onLyricAnimationModeChange: (LyricAnimationMode) -> Unit,
    onHideControlsOnLyricsChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    cardColor: Color = MiuixTheme.colorScheme.surfaceContainer,
    usePageMaterial: Boolean = true,
    showHideControls: Boolean = true,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.defaultColors(color = cardColor),
            usePageMaterial = usePageMaterial,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SwitchPreference(
                    title = stringResource(R.string.player_title_left_aligned),
                    checked = leftAlignPlayerTitle,
                    onCheckedChange = onLeftAlignPlayerTitleChange,
                )
                SwitchPreference(
                    title = stringResource(R.string.lyrics_center),
                    summary = if (centerLyricsEnabled) null else stringResource(R.string.lyrics_center_duet_unavailable),
                    checked = centerLyrics,
                    enabled = centerLyricsEnabled,
                    onCheckedChange = onCenterLyricsChange,
                )
                TappableSliderPreference(
                    value = lyricFontScale,
                    onValueChange = onLyricFontScalePreview,
                    title = stringResource(R.string.lyrics_size),
                    valueText = stringResource(
                        R.string.lyrics_size_value,
                        (LYRIC_PRIMARY_FONT_SIZE_SP * lyricFontScale).roundToInt(),
                    ),
                    valueRange = MIN_LYRIC_FONT_SCALE..MAX_LYRIC_FONT_SCALE,
                    onValueChangeFinished = onLyricFontScaleCommit,
                    showKeyPoints = true,
                    keyPoints = listOf(DEFAULT_LYRIC_FONT_SCALE),
                )
                TappableSliderPreference(
                    value = lyricFontWeight.toFloat(),
                    onValueChange = { onLyricFontWeightPreview(it.roundToInt()) },
                    title = stringResource(R.string.lyrics_weight),
                    valueText = stringResource(R.string.lyrics_weight_value, lyricFontWeight),
                    valueRange = MIN_LYRIC_FONT_WEIGHT.toFloat()..
                        MAX_LYRIC_FONT_WEIGHT.toFloat(),
                    steps = LYRICS_FONT_WEIGHT_STEP_COUNT,
                    onValueChangeFinished = onLyricFontWeightCommit,
                    showKeyPoints = true,
                )
                SwitchPreference(
                    title = stringResource(R.string.lyrics_blur),
                    summary = stringResource(R.string.lyrics_blur_summary),
                    checked = lyricBlurEnabled,
                    onCheckedChange = onLyricBlurEnabledChange,
                )
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.defaultColors(color = cardColor),
            usePageMaterial = usePageMaterial,
        ) {
            val modes = LyricAnimationMode.entries
            OverlayDropdownPreference(
                items = modes.map { lyricAnimationModeLabel(it) },
                selectedIndex = modes.indexOf(lyricAnimationMode).coerceAtLeast(0),
                title = stringResource(R.string.lyrics_word_animation),
                onSelectedIndexChange = { index ->
                    modes.getOrNull(index)?.let(onLyricAnimationModeChange)
                },
            )
            AnimatedVisibility(visible = lyricAnimationMode != LyricAnimationMode.NEVER) {
                SwitchPreference(
                    title = stringResource(R.string.lyrics_advance),
                    summary = stringResource(R.string.lyrics_advance_summary),
                    checked = lyricAdvanceEnabled,
                    onCheckedChange = onLyricAdvanceEnabledChange,
                )
            }
        }
        if (showHideControls) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(color = cardColor),
                usePageMaterial = usePageMaterial,
            ) {
                SwitchPreference(
                    title = stringResource(R.string.lyrics_hide_controls),
                    summary = stringResource(R.string.lyrics_hide_controls_summary),
                    checked = hideControlsOnLyrics,
                    onCheckedChange = onHideControlsOnLyricsChange,
                )
            }
        }
    }
}

@Composable
private fun lyricAnimationModeLabel(mode: LyricAnimationMode): String = stringResource(
    when (mode) {
        LyricAnimationMode.CURRENT_LINE -> R.string.lyrics_animation_current_line
        LyricAnimationMode.EXTEND_TO_ALL -> R.string.lyrics_animation_extend_to_all
        LyricAnimationMode.ALWAYS -> R.string.lyrics_animation_always
        LyricAnimationMode.NEVER -> R.string.lyrics_animation_never
    },
)

@Composable
private fun lyricsTranslationLanguageLabel(language: LyricsTranslationLanguage): String = stringResource(
    when (language) {
        LyricsTranslationLanguage.AUTO -> R.string.lyrics_translation_language_auto
        LyricsTranslationLanguage.CHINESE -> R.string.lyrics_translation_language_chinese
        LyricsTranslationLanguage.ENGLISH -> R.string.lyrics_translation_language_english
        LyricsTranslationLanguage.ALL -> R.string.lyrics_translation_language_all
    },
)

@Composable
internal fun LyricsTranslationPreferences(
    showLyricsTranslation: Boolean,
    showLyricsRomanization: Boolean,
    autoLyricsReading: Boolean,
    japaneseReadingStyle: JapaneseReadingStyle,
    lyricsTranslationLanguage: LyricsTranslationLanguage,
    onShowLyricsTranslationChange: (Boolean) -> Unit,
    onShowLyricsRomanizationChange: (Boolean) -> Unit,
    onAutoLyricsReadingChange: (Boolean) -> Unit,
    onJapaneseReadingStyleChange: (JapaneseReadingStyle) -> Unit,
    onLyricsTranslationLanguageChange: (LyricsTranslationLanguage) -> Unit,
    modifier: Modifier = Modifier,
    cardColor: Color = MiuixTheme.colorScheme.surfaceContainer,
    usePageMaterial: Boolean = true,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.defaultColors(color = cardColor),
            usePageMaterial = usePageMaterial,
        ) {
            SwitchPreference(
                title = stringResource(R.string.lyrics_translation),
                checked = showLyricsTranslation,
                onCheckedChange = onShowLyricsTranslationChange,
            )
            val translationLanguages = LyricsTranslationLanguage.entries
            OverlayDropdownPreference(
                title = stringResource(R.string.lyrics_translation_language),
                summary = stringResource(R.string.lyrics_translation_language_summary),
                items = translationLanguages.map { lyricsTranslationLanguageLabel(it) },
                selectedIndex = translationLanguages.indexOf(lyricsTranslationLanguage),
                enabled = showLyricsTranslation,
                onSelectedIndexChange = { index ->
                    translationLanguages.getOrNull(index)?.let(onLyricsTranslationLanguageChange)
                },
            )
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.defaultColors(color = cardColor),
            usePageMaterial = usePageMaterial,
        ) {
            SwitchPreference(
                title = stringResource(R.string.lyrics_reading_auto),
                summary = stringResource(R.string.lyrics_reading_summary),
                checked = autoLyricsReading,
                onCheckedChange = onAutoLyricsReadingChange,
            )
            AnimatedVisibility(visible = autoLyricsReading) {
                val styles = JapaneseReadingStyle.entries
                OverlayDropdownPreference(
                    title = stringResource(R.string.lyrics_japanese_reading_style),
                    items = styles.map { style ->
                        stringResource(when (style) {
                            JapaneseReadingStyle.ROMAJI -> R.string.lyrics_japanese_romaji
                            JapaneseReadingStyle.KANJI_ROMAJI -> R.string.lyrics_japanese_kanji_romaji
                            JapaneseReadingStyle.FURIGANA -> R.string.lyrics_japanese_furigana
                        })
                    },
                    selectedIndex = japaneseReadingStyle.ordinal,
                    onSelectedIndexChange = { index -> styles.getOrNull(index)?.let(onJapaneseReadingStyleChange) },
                )
            }
            AnimatedVisibility(visible = !autoLyricsReading) {
                SwitchPreference(
                    title = stringResource(R.string.lyrics_romanization),
                    summary = stringResource(R.string.lyrics_romanization_summary),
                    checked = showLyricsRomanization,
                    onCheckedChange = onShowLyricsRomanizationChange,
                )
            }
        }
    }
}
