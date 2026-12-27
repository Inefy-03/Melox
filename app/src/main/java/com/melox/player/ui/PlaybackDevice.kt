package com.melox.player.ui

import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowMetricsCalculator
import kotlinx.coroutines.flow.map
import android.media.AudioDeviceInfo as Device
import android.media.AudioManager
import android.media.AudioDeviceCallback
import android.media.AudioRouting
import android.media.MediaRoute2Info as Route
import android.media.MediaRouter
import android.media.MediaRouter2
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melox.player.R
import com.melox.player.playback.PlaybackOutput
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.VariableSymbol

internal enum class OutputKind(val fallback: Int, val icon: VariableSymbol) {
    PHONE(R.string.output_phone, MiuixIcons.Symbol.MyDevice),
    FOLD(R.string.output_fold, MiuixIcons.Symbol.FoldingScreenMyDevice),
    PAD(R.string.output_pad, MiuixIcons.Symbol.PadMyDevice),
    HEADPHONES(R.string.output_headphones, MiuixIcons.Symbol.BluetoothHeadphones),
    SPEAKER(R.string.output_speaker, MiuixIcons.Symbol.StereoSpeaker),
    CAR(R.string.output_car, MiuixIcons.Symbol.Car),
    BLUETOOTH(R.string.output_bluetooth, MiuixIcons.Symbol.Bluetooth),
    WIRED(R.string.output_wired, MiuixIcons.Symbol.Earphones),
    USB(R.string.output_usb, MiuixIcons.Symbol.Usb),
    HDMI(R.string.output_hdmi, MiuixIcons.Symbol.WiredHdmi),
    CAST(R.string.output_cast, MiuixIcons.Symbol.ScreenCasting),
    OTHER(R.string.output_other, MiuixIcons.Symbol.XiaoaiMemory),
}

internal data class PlaybackDevice(val kind: OutputKind, val name: String? = null)

internal fun outputKind(type: Int): OutputKind = when (type) {
    Device.TYPE_BUILTIN_SPEAKER, Device.TYPE_BUILTIN_SPEAKER_SAFE, Device.TYPE_BUILTIN_EARPIECE -> OutputKind.PHONE
    Device.TYPE_BLE_HEADSET -> OutputKind.HEADPHONES
    Device.TYPE_BLE_SPEAKER -> OutputKind.SPEAKER
    Device.TYPE_BLUETOOTH_A2DP, Device.TYPE_BLUETOOTH_SCO, Device.TYPE_HEARING_AID,
    Device.TYPE_BLE_BROADCAST -> OutputKind.BLUETOOTH
    Device.TYPE_WIRED_HEADPHONES, Device.TYPE_WIRED_HEADSET -> OutputKind.WIRED
    Device.TYPE_USB_HEADSET, Device.TYPE_USB_ACCESSORY, Device.TYPE_USB_DEVICE -> OutputKind.USB
    Device.TYPE_HDMI, Device.TYPE_HDMI_ARC, Device.TYPE_HDMI_EARC -> OutputKind.HDMI
    Device.TYPE_REMOTE_SUBMIX, Device.TYPE_IP -> OutputKind.CAST
    else -> OutputKind.OTHER
}

private fun CharSequence?.deviceName() = this?.toString()?.trim()?.takeUnless {
    it.isEmpty() || it.equals(Build.MODEL, true) || it.equals("unknown", true)
}

@RequiresApi(30)
private fun systemDevice(context: Context): PlaybackDevice? {
    val route = MediaRouter2.getInstance(context).systemController.selectedRoutes.firstOrNull() ?: return null
    val kind = when (route.type) {
        Route.TYPE_REMOTE_CAR -> OutputKind.CAR
        Route.TYPE_REMOTE_TV, Route.TYPE_REMOTE_AUDIO_VIDEO_RECEIVER -> OutputKind.CAST
        Route.TYPE_REMOTE_SPEAKER -> OutputKind.SPEAKER
        else -> outputKind(route.type)
    }
    return PlaybackDevice(kind, route.name.deviceName())
}

private fun selectedDevice(context: Context, routed: Device?): PlaybackDevice {
    val legacy = context.getSystemService(MediaRouter::class.java)?.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)
    val route = if (Build.VERSION.SDK_INT >= 30) systemDevice(context) else null
    val kind = when {
        routed == null && route != null -> route.kind
        routed != null -> {
            val actual = outputKind(routed.type)
            if (actual == OutputKind.BLUETOOTH && route?.kind == OutputKind.CAR) OutputKind.CAR else actual
        }
        else -> when (legacy?.deviceType) {
            MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH -> OutputKind.BLUETOOTH
            MediaRouter.RouteInfo.DEVICE_TYPE_TV -> OutputKind.CAST
            else -> OutputKind.PHONE
        }
    }
    if (kind == OutputKind.PHONE) return PlaybackDevice(kind)
    val bluetooth = kind == OutputKind.BLUETOOTH || kind == OutputKind.HEADPHONES || kind == OutputKind.SPEAKER
    val legacyName = legacy?.takeIf { bluetooth && it.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH }
        ?.name.deviceName()
    val routeName = route?.takeIf { it.kind == kind }?.name
    val name = if (bluetooth) {
        legacyName ?: routeName ?: routed?.productName.deviceName()
    } else {
        routed?.productName.deviceName() ?: routeName
    }
    return PlaybackDevice(kind, name)
}

@RequiresApi(30)
private fun observeSystemRoute(context: Context, refresh: () -> Unit): () -> Unit {
    val router = MediaRouter2.getInstance(context)
    val callback = object : MediaRouter2.ControllerCallback() {
        override fun onControllerUpdated(controller: MediaRouter2.RoutingController) = refresh()
    }
    router.registerControllerCallback(context.mainExecutor, callback)
    return { router.unregisterControllerCallback(callback) }
}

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
    val context = LocalContext.current.applicationContext
    val output by PlaybackOutput.current.collectAsStateWithLifecycle()
    val track = output?.get()
    var device by remember { mutableStateOf(selectedDevice(context, track?.routedDevice)) }
    DisposableEffect(context, track) {
        val handler = Handler(Looper.getMainLooper())
        val manager = context.getSystemService(AudioManager::class.java)
        fun refresh() { device = selectedDevice(context, track?.routedDevice) }
        val listener = AudioRouting.OnRoutingChangedListener { refresh() }
        val devices = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<Device>) = refresh()
            override fun onAudioDevicesRemoved(removedDevices: Array<Device>) = refresh()
        }
        val stop = if (Build.VERSION.SDK_INT >= 30) {
            observeSystemRoute(context, ::refresh)
        } else {
            val router = context.getSystemService(MediaRouter::class.java)
            val callback = object : MediaRouter.SimpleCallback() {
                override fun onRouteSelected(r: MediaRouter, type: Int, info: MediaRouter.RouteInfo) = refresh()
                override fun onRouteChanged(r: MediaRouter, info: MediaRouter.RouteInfo) = refresh()
            }
            router?.addCallback(MediaRouter.ROUTE_TYPE_LIVE_AUDIO, callback)
            val unregister: () -> Unit = { router?.removeCallback(callback) }
            unregister
        }
        manager?.registerAudioDeviceCallback(devices, handler)
        track?.addOnRoutingChangedListener(listener, handler)
        refresh()
        onDispose {
            stop()
            manager?.unregisterAudioDeviceCallback(devices)
            track?.removeOnRoutingChangedListener(listener)
        }
    }
    val builtIn = rememberBuiltInOutput()
    return if (device.kind == OutputKind.PHONE) PlaybackDevice(builtIn) else device
}
