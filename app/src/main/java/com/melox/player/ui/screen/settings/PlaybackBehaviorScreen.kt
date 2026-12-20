package com.melox.player.ui.screen.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.model.AppSettings
import com.melox.player.ui.component.TopAppBar
import com.melox.player.ui.component.TopBarBackdrop
import com.melox.player.ui.component.PageCard
import com.melox.player.ui.component.PageScaffold
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import com.melox.player.ui.component.navigationBackIcon
import com.melox.player.ui.component.topBarIconSize
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.basic.SmallTitle
import com.melox.player.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
internal fun PlaybackBehaviorScreen(
    settings: AppSettings,
    bottomContentPadding: Dp,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onBack: () -> Unit,
    onAutoPlayOnStartChange: (Boolean) -> Unit,
    onPreviousTrackRestartsChange: (Boolean) -> Unit,
    onStartPlaybackFromBeginningChange: (Boolean) -> Unit,
    onTerminateOnTaskRemovedChange: (Boolean) -> Unit,
    onShowNotificationPlaybackModeButtonChange: (Boolean) -> Unit,
    onShowNotificationCloseButtonChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var autoPlay by remember(settings.autoPlayOnStart) { mutableStateOf(settings.autoPlayOnStart) }
    var terminate by remember(settings.terminateOnTaskRemoved) {
        mutableStateOf(settings.terminateOnTaskRemoved)
    }
    var previousTrackRestarts by remember(settings.previousTrackRestarts) {
        mutableStateOf(settings.previousTrackRestarts)
    }
    var startPlaybackFromBeginning by remember(settings.startPlaybackFromBeginning) {
        mutableStateOf(settings.startPlaybackFromBeginning)
    }
    var showNotificationPlaybackModeButton by remember(
        settings.showNotificationPlaybackModeButton,
    ) {
        mutableStateOf(settings.showNotificationPlaybackModeButton)
    }
    var showNotificationCloseButton by remember(settings.showNotificationCloseButton) {
        mutableStateOf(settings.showNotificationCloseButton)
    }
    PageScaffold(
        modifier = modifier,
        topBar = {
            TopBarBackdrop {
                TopAppBar(
                    title = stringResource(R.string.settings_playback_behavior_title),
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
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize()
                    .scrollEndHaptic()
                    .overScrollVertical(scrollBehavior = scrollBehavior)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                state = listState,
                contentPadding = padding.adjustPadding(
                    top = { it + 12.dp },
                    bottom = { maxOf(it, bottomContentPadding) + 16.dp },
                ),
                overscrollEffect = null,
            ) {
                item(key = "auto_play") {
                    SmallTitle(text = stringResource(R.string.settings_playback_controls_section))
                }
                item(key = "auto_play_card") {
                    PageCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        SwitchPreference(
                            title = stringResource(R.string.settings_auto_play_title),
                            summary = stringResource(R.string.settings_auto_play_summary),
                            checked = autoPlay,
                            onCheckedChange = {
                                autoPlay = it
                                onAutoPlayOnStartChange(it)
                            },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.settings_previous_track_restarts_title),
                            summary = stringResource(R.string.settings_previous_track_restarts_summary),
                            checked = previousTrackRestarts,
                            onCheckedChange = {
                                previousTrackRestarts = it
                                onPreviousTrackRestartsChange(it)
                            },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.settings_start_from_beginning_title),
                            summary = stringResource(R.string.settings_start_from_beginning_summary),
                            checked = startPlaybackFromBeginning,
                            onCheckedChange = {
                                startPlaybackFromBeginning = it
                                onStartPlaybackFromBeginningChange(it)
                            },
                        )
                    }
                }
                item(key = "terminate_on_task_removed") {
                    PageCard(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(top = 12.dp),
                    ) {
                        SwitchPreference(
                            title = stringResource(R.string.settings_terminate_on_task_removed_title),
                            summary = stringResource(R.string.settings_terminate_on_task_removed_summary),
                            checked = terminate,
                            onCheckedChange = {
                                terminate = it
                                onTerminateOnTaskRemovedChange(it)
                            },
                        )
                    }
                }
                item(key = "notification_buttons") {
                    SmallTitle(
                        text = stringResource(R.string.settings_notification_buttons_section),
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                item(key = "notification_buttons_card") {
                    PageCard(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    ) {
                        SwitchPreference(
                            title = stringResource(R.string.settings_notification_playback_mode_button_title),
                            summary = stringResource(R.string.settings_notification_playback_mode_button_summary),
                            checked = showNotificationPlaybackModeButton,
                            onCheckedChange = {
                                showNotificationPlaybackModeButton = it
                                onShowNotificationPlaybackModeButtonChange(it)
                            },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.settings_notification_close_button_title),
                            summary = stringResource(R.string.settings_notification_close_button_summary),
                            checked = showNotificationCloseButton,
                            onCheckedChange = {
                                showNotificationCloseButton = it
                                onShowNotificationCloseButtonChange(it)
                            },
                        )
                    }
                }
            }
        }
    }
}
