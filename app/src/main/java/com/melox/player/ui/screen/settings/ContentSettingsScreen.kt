package com.melox.player.ui.screen.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.model.AppSettings
import com.melox.player.model.BottomBarTab
import com.melox.player.model.settingsEntryCandidates
import com.melox.player.model.resolveSettingsEntryPage
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.OverlayDropdownPreference
import com.melox.player.ui.component.PageCard as Card
import com.melox.player.ui.component.library.ExternalAudioAction
import com.melox.player.ui.navigationLabelRes
import com.melox.player.ui.rootNavigationItems
import sh.calvin.reorderable.ReorderableColumn
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.DrawerListHandle
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.launch

@Composable
internal fun ContentSettingsScreen(
    settings: AppSettings,
    bottomContentPadding: Dp,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onBack: () -> Unit,
    onBottomBarOrderChange: (List<BottomBarTab>) -> Unit,
    onBottomBarItemCountChange: (Int) -> Unit,
    onSettingsEntryPageChange: (BottomBarTab?) -> Unit,
    onShowMusicTagEditorChange: (Boolean) -> Unit,
    onShowLyricoEditorChange: (Boolean) -> Unit,
    onShowLunaBeatEditorChange: (Boolean) -> Unit,
    onShowSaltAudioEditorChange: (Boolean) -> Unit,
    onShowSaltAudioAnalyzerChange: (Boolean) -> Unit,
) {
    var showMusicTagEditor by remember(settings.showMusicTagEditor) {
        mutableStateOf(settings.showMusicTagEditor)
    }
    var showLyricoEditor by remember(settings.showLyricoEditor) {
        mutableStateOf(settings.showLyricoEditor)
    }
    var showLunaBeatEditor by remember(settings.showLunaBeatEditor) {
        mutableStateOf(settings.showLunaBeatEditor)
    }
    var showSaltAudioEditor by remember(settings.showSaltAudioEditor) {
        mutableStateOf(settings.showSaltAudioEditor)
    }
    var showSaltAudioAnalyzer by remember(settings.showSaltAudioAnalyzer) {
        mutableStateOf(settings.showSaltAudioAnalyzer)
    }
    PreferenceListPage(
        titleRes = R.string.settings_content_title,
        bottomContentPadding = bottomContentPadding,
        listState = listState,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
    ) {
        item(key = "bottom_bar_order_title") {
            SmallTitle(text = stringResource(R.string.settings_bottom_bar_management))
        }
        item(key = "bottom_bar_order") {
            val countOptions = (2..5).toList()
            val visibleTabs = settings.bottomBarOrder.take(settings.bottomBarItemCount)
            val settingsEntryVisible = visibleTabs.none {
                it == BottomBarTab.HOME || it == BottomBarTab.SETTINGS
            }
            val settingsEntryOptions = settingsEntryCandidates(visibleTabs)
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                OverlayDropdownPreference(
                    title = stringResource(R.string.settings_bottom_bar_item_count),
                    items = countOptions.map { stringResource(R.string.settings_bottom_bar_item_count_value, it) },
                    selectedIndex = countOptions.indexOf(settings.bottomBarItemCount),
                    onSelectedIndexChange = { countOptions.getOrNull(it)?.let(onBottomBarItemCountChange) },
                )
                if (settingsEntryVisible && settingsEntryOptions.isNotEmpty()) {
                    OverlayDropdownPreference(
                        title = stringResource(R.string.settings_bottom_bar_settings_entry),
                        items = settingsEntryOptions.map { stringResource(it.navigationLabelRes) },
                        selectedIndex = settingsEntryOptions.indexOf(
                            resolveSettingsEntryPage(settings.settingsEntryPage, visibleTabs),
                        ).coerceAtLeast(0),
                        onSelectedIndexChange = { index ->
                            settingsEntryOptions.getOrNull(index)?.let(onSettingsEntryPageChange)
                        },
                    )
                }
            }
        }
        item(key = "bottom_bar_order_list") {
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                BottomBarOrder(settings.bottomBarOrder, settings.bottomBarItemCount, onBottomBarOrderChange)
            }
        }
        item(key = "lyrics_editor_menu_title") {
            SmallTitle(
                text = stringResource(R.string.song_menu_management),
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        item(key = "lyrics_editor_menu") {
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                SwitchPreference(
                    title = stringResource(R.string.lyrics_editor_music_tag),
                    startAction = { SongMenuOptionIcon(ExternalAudioAction.MusicTagEditor) },
                    checked = showMusicTagEditor,
                    onCheckedChange = {
                        showMusicTagEditor = it
                        onShowMusicTagEditorChange(it)
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.lyrics_editor_lyrico),
                    startAction = { SongMenuOptionIcon(ExternalAudioAction.Lyrico) },
                    checked = showLyricoEditor,
                    onCheckedChange = {
                        showLyricoEditor = it
                        onShowLyricoEditorChange(it)
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.lyrics_editor_luna_beat),
                    startAction = { SongMenuOptionIcon(ExternalAudioAction.LunaBeat) },
                    checked = showLunaBeatEditor,
                    onCheckedChange = {
                        showLunaBeatEditor = it
                        onShowLunaBeatEditorChange(it)
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.lyrics_editor_salt_audio_editor),
                    startAction = { SongMenuOptionIcon(ExternalAudioAction.SaltAudioEditor) },
                    checked = showSaltAudioEditor,
                    onCheckedChange = {
                        showSaltAudioEditor = it
                        onShowSaltAudioEditorChange(it)
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.lyrics_editor_salt_audio_analyzer),
                    startAction = { SongMenuOptionIcon(ExternalAudioAction.SaltAudioAnalyzer) },
                    checked = showSaltAudioAnalyzer,
                    onCheckedChange = {
                        showSaltAudioAnalyzer = it
                        onShowSaltAudioAnalyzerChange(it)
                    },
                )
            }
        }
    }
}

@Composable
private fun SongMenuOptionIcon(action: ExternalAudioAction) {
    Icon(
        painter = painterResource(action.iconRes),
        contentDescription = null,
        tint = Color.Unspecified,
    )
}

@Composable
private fun BottomBarOrder(
    savedOrder: List<BottomBarTab>,
    visibleCount: Int,
    onOrderChange: (List<BottomBarTab>) -> Unit,
) {
    var pendingOrder by remember { mutableStateOf<List<BottomBarTab>?>(null) }
    var rejectedDrop by remember { mutableIntStateOf(0) }
    LaunchedEffect(savedOrder, pendingOrder) {
        if (savedOrder == pendingOrder) pendingOrder = null
    }
    val order = pendingOrder ?: savedOrder
    val items = rootNavigationItems(order)
    val haptics = LocalHapticFeedback.current
    val moveUp = stringResource(R.string.settings_bottom_bar_move_up)
    val moveDown = stringResource(R.string.settings_bottom_bar_move_down)
    val dragLabel = stringResource(R.string.settings_bottom_bar_reorder)
    fun move(from: Int, to: Int): Boolean {
        val next = order.toMutableList().apply { add(to, removeAt(from)) }
        pendingOrder = next
        onOrderChange(next)
        return true
    }

    key(rejectedDrop) {
        ReorderableColumn(
            list = order,
            onSettle = { from, to ->
                // A rejected drop leaves the reorder library's animated offsets intact until reset.
                if (!move(from, to)) rejectedDrop += 1
            },
            onMove = { haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) },
        ) { index, tab, isDragging ->
            key(tab) {
                ReorderableItem {
                    val item = items[index]
                    val visible = order.indexOf(tab) in 0 until visibleCount
                    val tint = if (visible) MiuixTheme.colorScheme.onSurface
                    else MiuixTheme.colorScheme.disabledOnSecondaryVariant
                    BasicComponent(
                        modifier = Modifier.longPressDraggableHandle().semantics {
                            customActions = buildList {
                                if (index > 0) add(CustomAccessibilityAction(moveUp) { move(index, index - 1) })
                                if (index < order.lastIndex) add(CustomAccessibilityAction(moveDown) { move(index, index + 1) })
                            }
                        },
                        title = item.label,
                        titleColor = if (visible) BasicComponentDefaults.titleColor() else BasicComponentDefaults.titleColor(color = tint),
                        startAction = {
                            Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                        },
                        endActions = {
                            Icon(
                                MiuixIcons.Symbol.DrawerListHandle.toImageVector(),
                                contentDescription = dragLabel,
                                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        holdDownState = isDragging,
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}
