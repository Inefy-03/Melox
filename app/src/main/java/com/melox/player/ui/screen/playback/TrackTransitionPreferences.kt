package com.melox.player.ui.screen.playback

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.melox.player.R
import com.melox.player.model.TrackTransitionMode
import com.melox.player.model.TrackTransitionSettings
import com.melox.player.ui.component.LocalBottomSheetBlurBackdrop
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.preference.SwitchPreference
import kotlin.math.roundToInt

@Composable
internal fun TrackTransitionPreferences(
    settings: TrackTransitionSettings,
    onModeChange: (TrackTransitionMode) -> Unit,
    onCrossfadeSecondsChange: (Int) -> Unit,
    onSmartTransitionOnRepeatOneChange: (Boolean) -> Unit,
) {
    GlassDropdownPreference(
        title = stringResource(R.string.track_transition_mode),
        backdrop = LocalBottomSheetBlurBackdrop.current,
        entry = DropdownEntry(TrackTransitionMode.entries.map { mode ->
            DropdownItem(
                text = stringResource(when (mode) {
                    TrackTransitionMode.DEFAULT -> R.string.track_transition_default
                    TrackTransitionMode.CROSSFADE -> R.string.track_transition_crossfade
                    TrackTransitionMode.SMART -> R.string.track_transition_smart
                }),
                summary = if (mode == TrackTransitionMode.SMART) stringResource(R.string.track_transition_experimental) else null,
                selected = settings.mode == mode,
                onClick = { onModeChange(mode) },
            )
        }),
    )
    CapturedAnimatedVisibility(
        visible = settings.mode != TrackTransitionMode.DEFAULT,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        AnimatedContent(
            targetState = settings.mode,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "trackTransitionOptions",
        ) { mode ->
            when (mode) {
                TrackTransitionMode.DEFAULT -> Unit
                TrackTransitionMode.CROSSFADE -> {
                    var seconds by remember(settings.crossfadeSeconds) {
                        mutableFloatStateOf(settings.crossfadeSeconds.toFloat())
                    }
                    TappableSliderPreference(
                        title = stringResource(R.string.track_transition_duration),
                        valueText = stringResource(R.string.track_transition_seconds, seconds.roundToInt()),
                        value = seconds,
                        onValueChange = { seconds = it },
                        onValueChangeFinished = { onCrossfadeSecondsChange(seconds.roundToInt()) },
                        valueRange = 3f..10f,
                        steps = 6,
                        enabled = mode == settings.mode,
                    )
                }
                TrackTransitionMode.SMART -> SwitchPreference(
                    title = stringResource(R.string.track_transition_smart_repeat_one),
                    checked = settings.smartTransitionOnRepeatOne,
                    onCheckedChange = onSmartTransitionOnRepeatOneChange,
                    enabled = mode == settings.mode,
                )
            }
        }
    }
}
