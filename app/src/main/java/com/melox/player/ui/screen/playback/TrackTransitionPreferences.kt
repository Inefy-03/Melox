package com.melox.player.ui.screen.playback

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
import com.melox.player.ui.glass.GlassDropdownPreference
import kotlin.math.roundToInt

@Composable
internal fun TrackTransitionPreferences(
    settings: TrackTransitionSettings,
    onModeChange: (TrackTransitionMode) -> Unit,
    onCrossfadeSecondsChange: (Int) -> Unit,
) {
    GlassDropdownPreference(
        title = stringResource(R.string.track_transition_mode),
        backdrop = LocalBottomSheetBlurBackdrop.current,
        items = listOf(
            stringResource(R.string.track_transition_default),
            stringResource(R.string.track_transition_crossfade),
            stringResource(R.string.track_transition_smart),
        ),
        itemSummaries = listOf(null, null, stringResource(R.string.track_transition_experimental)),
        selectedIndex = settings.mode.ordinal,
        onSelectedIndexChange = { index -> TrackTransitionMode.entries.getOrNull(index)?.let(onModeChange) },
    )
    if (settings.mode == TrackTransitionMode.CROSSFADE) {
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
        )
    }
}
