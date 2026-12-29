package com.melox.player.ui

import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowMetricsCalculator
import kotlinx.coroutines.flow.map
import android.os.Build
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melox.player.playback.OutputKind
import com.melox.player.playback.PlaybackDevice
import com.melox.player.MeloxApplication

// The outer display may stop reporting the hinge when the device closes.
private var foldObserved by mutableStateOf(false)

internal fun builtInOutputKind(fold: Boolean, smallestWidthDp: Int, displayShortSideDp: Int): OutputKind =
    when {
        fold -> OutputKind.FOLD
        maxOf(smallestWidthDp, displayShortSideDp) >= 600 -> OutputKind.PAD
        else -> OutputKind.PHONE
    }

@Composable
private fun rememberBuiltInOutput(): OutputKind {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val configuration = LocalConfiguration.current
    val hinge = remember(context) {
        Build.VERSION.SDK_INT >= 30 &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE)
    }
    if (hinge || foldObserved) return OutputKind.FOLD
    val folding = if (activity != null) {
        val features = remember(activity) {
            WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).map { layout ->
                layout.displayFeatures.any { it is FoldingFeature }
            }
        }
        features.collectAsStateWithLifecycle(initialValue = false).value
    } else false
    if (folding) SideEffect { foldObserved = true }
    val shortSide = remember(activity, configuration) {
        if (activity == null) 0 else {
            val metrics = WindowMetricsCalculator.getOrCreate().computeMaximumWindowMetrics(activity)
            val bounds = metrics.bounds
            (minOf(bounds.width(), bounds.height()) / metrics.density).toInt()
        }
    }
    return builtInOutputKind(folding, configuration.smallestScreenWidthDp, shortSide)
}

@Composable
internal fun rememberPlaybackDevice(): PlaybackDevice {
    val application = LocalContext.current.applicationContext as MeloxApplication
    val device by application.playbackDevice.collectAsStateWithLifecycle()
    val builtIn = rememberBuiltInOutput()
    return if (device.kind == OutputKind.PHONE) PlaybackDevice(builtIn) else device
}
