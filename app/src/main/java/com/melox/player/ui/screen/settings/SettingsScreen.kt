package com.melox.player.ui.screen.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.melox.player.ui.component.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.ui.rememberTaskListState
import com.melox.player.model.BottomBarTab
import com.melox.player.model.defaultHomePageChoices
import com.melox.player.ui.rootNavigationItems
import com.melox.player.ui.locale.AppLanguage
import com.melox.player.ui.locale.currentAppLanguage
import com.melox.player.ui.locale.orderedLanguagePreferences
import com.melox.player.ui.locale.selectAppLanguage
import com.melox.player.ui.component.PageCard as Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import com.melox.player.ui.component.OverlayDropdownPreference
import com.melox.player.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun SettingsScreen(
    defaultHomePage: BottomBarTab,
    bottomBarOrder: List<BottomBarTab>,
    bottomBarItemCount: Int,
    trackCount: Int,
    onDefaultHomePageChange: (BottomBarTab) -> Unit,
    onOpenThemeSettings: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
    onOpenContentSettings: () -> Unit,
    onOpenWidgetSettings: () -> Unit,
    onOpenPlaybackBehavior: () -> Unit,
    onOpenAudioOutput: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenScanSettings: () -> Unit,
    onOpenStatistics: () -> Unit,
    onOpenListeningStatistics: () -> Unit,
    scrollBehavior: ScrollBehavior,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    LazyColumn(
        state = rememberTaskListState("settings"),
        modifier = modifier
            .fillMaxSize()
            .scrollEndHaptic()
            .overScrollVertical(scrollBehavior = scrollBehavior)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = contentPadding,
        overscrollEffect = null,
    ) {
        item(key = "personalization_title") {
            SmallTitle(text = stringResource(R.string.settings_section_personalization))
        }
        item(key = "personalization") {
            SettingsCard {
                LanguagePreference()
                DefaultHomePagePreference(
                    selectedPage = defaultHomePage,
                    availablePages = bottomBarOrder.defaultHomePageChoices(bottomBarItemCount),
                    onSelectedPageChange = onDefaultHomePageChange,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_theme_settings_title),
                    onClick = onOpenThemeSettings,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_lyrics_entry_title),
                    onClick = onOpenLyricsSettings,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_content_title),
                    onClick = onOpenContentSettings,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_widgets_title),
                    onClick = onOpenWidgetSettings,
                )
            }
        }
        item(key = "music_library_title") {
            SmallTitle(text = stringResource(R.string.settings_section_music_library))
        }
        item(key = "music_library") {
            SettingsCard {
                ArrowPreference(
                    title = stringResource(R.string.settings_scan_local_music_title),
                    summary = if (trackCount > 0) {
                        pluralStringResource(
                            R.plurals.settings_scan_music_song_count,
                            trackCount,
                            trackCount,
                        )
                    } else {
                        stringResource(R.string.settings_scan_music_empty_summary)
                    },
                    onClick = onOpenScanSettings,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_music_statistics_title),
                    onClick = onOpenStatistics,
                )
                ArrowPreference(
                    title = stringResource(R.string.listening_statistics_title),
                    onClick = onOpenListeningStatistics,
                )
            }
        }
        item(key = "playback_title") {
            SmallTitle(text = stringResource(R.string.settings_section_playback))
        }
        item(key = "playback") {
            SettingsCard {
                ArrowPreference(
                    title = stringResource(R.string.settings_audio_output_title),
                    onClick = onOpenAudioOutput,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_playback_behavior_title),
                    onClick = onOpenPlaybackBehavior,
                )
            }
        }
        item(key = "other_title") {
            SmallTitle(text = stringResource(R.string.settings_section_other))
        }
        item(key = "other") {
            SettingsCard {
                ArrowPreference(
                    title = stringResource(R.string.backup_title),
                    onClick = onOpenBackup,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_about_title),
                    onClick = onOpenAbout,
                )
            }
        }
    }
}

@Composable
private fun DefaultHomePagePreference(
    selectedPage: BottomBarTab,
    availablePages: List<BottomBarTab>,
    onSelectedPageChange: (BottomBarTab) -> Unit,
) {
    val pageItems = rootNavigationItems(availablePages)
    OverlayDropdownPreference(
        items = pageItems.map { it.label },
        selectedIndex = availablePages.indexOf(selectedPage).coerceAtLeast(0),
        title = stringResource(R.string.settings_default_home_title),
        onSelectedIndexChange = { index ->
            availablePages.getOrNull(index)?.let(onSelectedPageChange)
        },
    )
}

@Composable
private fun LanguagePreference() {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val languages = listOf(
        AppLanguage.FOLLOW_SYSTEM to stringResource(R.string.language_follow_system),
        AppLanguage.SIMPLIFIED_CHINESE to stringResource(R.string.language_simplified_chinese),
        AppLanguage.TRADITIONAL_CHINESE to stringResource(R.string.language_traditional_chinese),
        AppLanguage.ENGLISH to stringResource(R.string.language_english),
        AppLanguage.JAPANESE to stringResource(R.string.language_japanese),
        AppLanguage.KOREAN to stringResource(R.string.language_korean),
        AppLanguage.INDONESIAN to stringResource(R.string.language_indonesian),
        AppLanguage.GERMAN to stringResource(R.string.language_german),
        AppLanguage.SPANISH to stringResource(R.string.language_spanish),
        AppLanguage.FRENCH to stringResource(R.string.language_french),
        AppLanguage.BRAZILIAN_PORTUGUESE to stringResource(R.string.language_brazilian_portuguese),
        AppLanguage.VIETNAMESE to stringResource(R.string.language_vietnamese),
        AppLanguage.TURKISH to stringResource(R.string.language_turkish),
        AppLanguage.RUSSIAN to stringResource(R.string.language_russian),
    )
    var selectedLanguage by remember {
        mutableStateOf(currentAppLanguage(context))
    }
    LaunchedEffect(context, configuration) {
        selectedLanguage = currentAppLanguage(context)
    }
    val orderedLanguages = remember(languages, selectedLanguage, configuration) {
        orderedLanguagePreferences(languages, selectedLanguage, configuration.locales[0])
    }
    OverlayDropdownPreference(
        items = orderedLanguages.map { it.second },
        selectedIndex = orderedLanguages.indexOfFirst {
            it.first == selectedLanguage
        }.coerceAtLeast(0),
        title = stringResource(R.string.language_title),
        onSelectedIndexChange = { index ->
            orderedLanguages.getOrNull(index)?.first?.let { language ->
                if (language != selectedLanguage) {
                    selectedLanguage = language
                    selectAppLanguage(language)
                }
            }
        },
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        content = { content() },
    )
}
