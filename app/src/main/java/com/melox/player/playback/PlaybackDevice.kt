package com.melox.player.playback

import android.Manifest
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo as Device
import android.media.AudioManager
import android.media.AudioDeviceCallback
import android.media.AudioRouting
import android.media.AudioTrack
import android.media.MediaRoute2Info as Route
import android.media.MediaRouter
import android.media.MediaRouter2
import android.media.RouteDiscoveryPreference
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import com.melox.player.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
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
    BLUETOOTH(R.string.output_bluetooth, MiuixIcons.Symbol.BluetoothMediaDevice),
    WIRED(R.string.output_wired, MiuixIcons.Symbol.Earphones),
    USB(R.string.output_usb, MiuixIcons.Symbol.Usb),
    HDMI(R.string.output_hdmi, MiuixIcons.Symbol.WiredHdmi),
    CAST(R.string.output_cast, MiuixIcons.Symbol.ScreenCasting),
    WIRED_HEADSET(R.string.output_wired, MiuixIcons.Symbol.EarphonesWithMicrophone),
    SOUNDBAR(R.string.output_soundbar, MiuixIcons.Symbol.TvSoundbar),
    TV(R.string.output_tv, MiuixIcons.Symbol.Tv),
    COMPUTER(R.string.output_computer, MiuixIcons.Symbol.Computer),
    EXTERNAL_PHONE(R.string.output_phone, MiuixIcons.Symbol.PhoneBackupRestore),
    WATCH(R.string.output_watch, MiuixIcons.Symbol.XiaomiWatchRound),
    BAND(R.string.output_band, MiuixIcons.Symbol.XiaomiSmartBand),
    GLASSES(R.string.output_glasses, MiuixIcons.Symbol.Glasses),
    GAME_CONSOLE(R.string.output_console, MiuixIcons.Symbol.GameConsole),
    HEARING_AID(R.string.output_hearing_aid, MiuixIcons.Symbol.HearingAid),
    OTHER(R.string.output_other, MiuixIcons.Symbol.XiaoAiMemory),
}

internal data class PlaybackDevice(
    val kind: OutputKind,
    val name: String? = null,
    val portId: Int? = null,
    val address: String? = null,
    val routeId: String? = null,
)

internal fun outputKind(type: Int): OutputKind = when (type) {
    Device.TYPE_BUILTIN_SPEAKER, Device.TYPE_BUILTIN_SPEAKER_SAFE, Device.TYPE_BUILTIN_EARPIECE -> OutputKind.PHONE
    Device.TYPE_BLE_HEADSET -> OutputKind.HEADPHONES
    Device.TYPE_BLE_SPEAKER -> OutputKind.SPEAKER
    Device.TYPE_BLUETOOTH_A2DP, Device.TYPE_BLUETOOTH_SCO,
    Device.TYPE_BLE_BROADCAST -> OutputKind.BLUETOOTH
    Device.TYPE_WIRED_HEADPHONES -> OutputKind.WIRED
    Device.TYPE_WIRED_HEADSET -> OutputKind.WIRED_HEADSET
    Device.TYPE_HEARING_AID, Device.TYPE_BLE_HEARING_AID -> OutputKind.HEARING_AID
    Device.TYPE_USB_HEADSET, Device.TYPE_USB_ACCESSORY, Device.TYPE_USB_DEVICE -> OutputKind.USB
    Device.TYPE_HDMI -> OutputKind.HDMI
    Device.TYPE_HDMI_ARC, Device.TYPE_HDMI_EARC -> OutputKind.SOUNDBAR
    Device.TYPE_REMOTE_SUBMIX, Device.TYPE_IP -> OutputKind.CAST
    else -> OutputKind.OTHER
}

private fun CharSequence?.deviceName() = this?.toString()?.trim()?.takeUnless {
    it.isEmpty() || it.equals(Build.MODEL, true) || it.equals("unknown", true)
}

private fun Context.mediaOutput(): Device? {
    if (Build.VERSION.SDK_INT < 33) return null
    val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    return runCatching { getSystemService(AudioManager::class.java)?.getAudioDevicesForAttributes(attributes)?.firstOrNull() }.getOrNull()
}

@RequiresApi(30)
private fun systemDevice(context: Context): PlaybackDevice? {
    val route = MediaRouter2.getInstance(context).systemController.selectedRoutes.firstOrNull() ?: return null
    val kind = if (Build.VERSION.SDK_INT < 34) OutputKind.OTHER else when (route.type) {
        Route.TYPE_REMOTE_CAR -> OutputKind.CAR
        Route.TYPE_REMOTE_TV -> OutputKind.TV
        Route.TYPE_REMOTE_AUDIO_VIDEO_RECEIVER, Route.TYPE_GROUP -> OutputKind.CAST
        Route.TYPE_REMOTE_SPEAKER -> OutputKind.SPEAKER
        Route.TYPE_REMOTE_TABLET, Route.TYPE_REMOTE_TABLET_DOCKED -> OutputKind.PAD
        Route.TYPE_REMOTE_COMPUTER -> OutputKind.COMPUTER
        Route.TYPE_REMOTE_GAME_CONSOLE -> OutputKind.GAME_CONSOLE
        Route.TYPE_REMOTE_SMARTWATCH -> OutputKind.WATCH
        Route.TYPE_REMOTE_SMARTPHONE -> OutputKind.EXTERNAL_PHONE
        else -> outputKind(route.type)
    }
    return PlaybackDevice(kind, route.name.deviceName(), routeId = route.id)
}

private fun Context.legacyDevice(): PlaybackDevice? {
    val route = getSystemService(MediaRouter::class.java)?.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)
        ?: return null
    val kind = when (route.deviceType) {
        MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH -> OutputKind.BLUETOOTH
        MediaRouter.RouteInfo.DEVICE_TYPE_TV -> OutputKind.TV
        MediaRouter.RouteInfo.DEVICE_TYPE_SPEAKER -> OutputKind.SPEAKER
        else -> return null
    }
    return PlaybackDevice(kind, route.name.deviceName())
}

private fun Device.playbackDevice(context: Context): PlaybackDevice {
    val kind = outputKind(type)
    if (kind == OutputKind.PHONE) return PlaybackDevice(kind)
    val category = if (kind == OutputKind.BLUETOOTH) bluetoothKind(context, this) else kind
    return PlaybackDevice(category, productName.deviceName(), id, address.takeIf { it.isNotBlank() })
}

internal fun selectedDevice(context: Context): PlaybackDevice {
    val track = PlaybackOutput.current.value?.get()?.takeIf { it.playState == AudioTrack.PLAYSTATE_PLAYING }
        ?.routedDevice?.playbackDevice(context)
    val media = if (track == null) context.mediaOutput()?.playbackDevice(context) else null
    val output = track ?: media
    val route = if (Build.VERSION.SDK_INT >= 30 && (output == null || output.kind == OutputKind.BLUETOOTH)) {
        runCatching { systemDevice(context) }.getOrNull()
    } else null
    val legacy = if (output == null && (route == null || route.kind == OutputKind.OTHER)) {
        context.legacyDevice()
    } else null
    val connected = if (output?.name == null && output?.kind != OutputKind.PHONE && route?.kind != OutputKind.PHONE) {
        context.getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .orEmpty().filter { isExternalOutput(it.type) }.map { it.playbackDevice(context) }
    } else emptyList()
    return resolvePlaybackDevice(track, media, route, legacy, connected)
}

internal fun resolvePlaybackDevice(
    track: PlaybackDevice?,
    media: PlaybackDevice?,
    route: PlaybackDevice?,
    legacy: PlaybackDevice?,
    connected: List<PlaybackDevice> = emptyList(),
): PlaybackDevice {
    val output = track ?: media
    val selected = if (output != null) {
        // MediaRouter IDs and audio port IDs are unrelated. Never borrow a name by type alone.
        if (output.name == null && output.portId != null) {
            connected.singleOrNull { it.portId == output.portId && it.address == output.address && it.kind == output.kind }
                ?: output
        } else output
    } else {
        val typed = route?.takeUnless { it.kind == OutputKind.OTHER } ?: legacy
        val name = (typed ?: route)?.name
        val match = connected.singleOrNull { it.name != null && it.name == name }
        when {
            typed?.kind == OutputKind.BLUETOOTH && match != null && match.kind.isBluetoothOutput() -> match
            typed != null -> typed
            match != null -> match
            else -> localOutput(connected)
        }
    }
    val name = selected.name ?: return selected
    val category = if (selected.kind == OutputKind.BLUETOOTH && route?.name == name) {
        when (route.kind) {
            OutputKind.CAR, OutputKind.TV, OutputKind.SPEAKER, OutputKind.HEADPHONES -> route.kind
            else -> selected.kind
        }
    } else selected.kind
    val kind = refineBluetooth(category, name)
    return if (kind == selected.kind) selected else selected.copy(kind = kind)
}

private fun localOutput(connected: List<PlaybackDevice>): PlaybackDevice {
    // A paired wireless device can stay connected after the user selects the phone.
    val local = connected.filterNot { it.kind.isBluetoothOutput() || it.kind == OutputKind.CAST }
    return when (local.size) {
        0 -> PlaybackDevice(OutputKind.PHONE)
        1 -> local.single()
        else -> PlaybackDevice(local.map { it.kind }.distinct().singleOrNull() ?: OutputKind.OTHER)
    }
}

private fun OutputKind.isBluetoothOutput(): Boolean = when (this) {
    OutputKind.BLUETOOTH, OutputKind.HEADPHONES, OutputKind.SPEAKER, OutputKind.CAR,
    OutputKind.TV, OutputKind.WATCH, OutputKind.GLASSES, OutputKind.COMPUTER,
    OutputKind.EXTERNAL_PHONE, OutputKind.GAME_CONSOLE, OutputKind.HEARING_AID -> true
    else -> false
}

private fun isExternalOutput(type: Int): Boolean = when (type) {
    Device.TYPE_UNKNOWN,
    Device.TYPE_BUILTIN_EARPIECE,
    Device.TYPE_BUILTIN_SPEAKER,
    Device.TYPE_BUILTIN_SPEAKER_SAFE,
    Device.TYPE_BUILTIN_MIC,
    Device.TYPE_TELEPHONY,
    Device.TYPE_FM,
    Device.TYPE_FM_TUNER,
    Device.TYPE_TV_TUNER,
    Device.TYPE_REMOTE_SUBMIX,
    Device.TYPE_BLE_CENTRAL,
    Device.TYPE_BLE_CENTRAL_BROADCAST,
    Device.TYPE_MULTICHANNEL_GROUP,
    -> false
    else -> true
}

private fun bluetoothKind(context: Context, device: Device): OutputKind {
    // The device can disconnect between the route query and the Bluetooth lookup.
    val bluetoothClass = if (
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    ) {
        runCatching {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            manager?.adapter?.getRemoteDevice(device.address)?.bluetoothClass
        }.getOrNull()
    } else {
        null
    }
    val deviceClass = bluetoothClass?.deviceClass
    val majorClass = bluetoothClass?.majorDeviceClass
    val fromClass = when (deviceClass) {
        BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
        BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
        BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
        -> OutputKind.HEADPHONES
        BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
        BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
        BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
        -> OutputKind.SPEAKER
        BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> OutputKind.CAR
        BluetoothClass.Device.AUDIO_VIDEO_SET_TOP_BOX,
        BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER,
        BluetoothClass.Device.AUDIO_VIDEO_VIDEO_MONITOR,
        -> OutputKind.TV
        BluetoothClass.Device.AUDIO_VIDEO_VIDEO_GAMING_TOY -> OutputKind.GAME_CONSOLE
        BluetoothClass.Device.AUDIO_VIDEO_HEARING_AID -> OutputKind.HEARING_AID
        else -> null
    } ?: when (majorClass) {
        BluetoothClass.Device.Major.COMPUTER -> OutputKind.COMPUTER
        BluetoothClass.Device.Major.PHONE -> OutputKind.EXTERNAL_PHONE
        BluetoothClass.Device.Major.WEARABLE -> when (deviceClass) {
            BluetoothClass.Device.WEARABLE_GLASSES -> OutputKind.GLASSES
            else -> OutputKind.WATCH
        }
        else -> null
    }
    return fromClass ?: OutputKind.BLUETOOTH
}

internal fun refineBluetooth(kind: OutputKind, productName: String): OutputKind {
    val name = productName.lowercase()
    fun has(vararg keys: String) = keys.any { it in name }
    if (kind == OutputKind.WATCH && has("band", "手环")) return OutputKind.BAND
    if (kind == OutputKind.SPEAKER && has("soundbar", "回音壁")) return OutputKind.SOUNDBAR
    if (kind != OutputKind.BLUETOOTH) return kind
    return when {
        has("soundbar", "回音壁") -> OutputKind.SOUNDBAR
        has("buds", "airpods", "tws", "wf-1000x", "wh-1000x", "headphone", "headset", "耳机", "耳麦") -> OutputKind.HEADPHONES
        has("watch", "手表") -> OutputKind.WATCH
        has("band", "手环") -> OutputKind.BAND
        has("glass", "眼镜") -> OutputKind.GLASSES
        has("game console", "switch", "playstation", "xbox", "游戏机") -> OutputKind.GAME_CONSOLE
        has("car audio", "carplay", "车载", "车机") -> OutputKind.CAR
        has("电视") || name.endsWith("tv") -> OutputKind.TV
        has("speaker", "音箱", "小爱") -> OutputKind.SPEAKER
        has("macbook", "laptop", "电脑") -> OutputKind.COMPUTER
        else -> kind
    }
}

@RequiresApi(30)
private fun observeSystemRoute(context: Context, refresh: () -> Unit): () -> Unit {
    val router = MediaRouter2.getInstance(context)
    // Local routers only receive live updates after registering a route callback.
    val routes = if (Build.VERSION.SDK_INT >= 34) {
        object : MediaRouter2.RouteCallback() {
            override fun onRoutesUpdated(routes: List<Route>) = refresh()
        }
    } else {
        @Suppress("OVERRIDE_DEPRECATION")
        object : MediaRouter2.RouteCallback() {
            override fun onRoutesAdded(routes: List<Route>) = refresh()
            override fun onRoutesRemoved(routes: List<Route>) = refresh()
            override fun onRoutesChanged(routes: List<Route>) = refresh()
        }
    }
    val callback = object : MediaRouter2.ControllerCallback() {
        override fun onControllerUpdated(controller: MediaRouter2.RoutingController) = refresh()
    }
    val preference = RouteDiscoveryPreference.Builder(listOf(Route.FEATURE_LIVE_AUDIO), false).build()
    router.registerRouteCallback(context.mainExecutor, routes, preference)
    router.registerControllerCallback(context.mainExecutor, callback)
    return {
        router.unregisterControllerCallback(callback)
        router.unregisterRouteCallback(routes)
    }
}

internal fun playbackDevices(context: Context): Flow<PlaybackDevice> = channelFlow {
    val handler = Handler(Looper.getMainLooper())
    val manager = context.getSystemService(AudioManager::class.java)
    fun refresh() { trySend(Unit) }
    val listener = AudioRouting.OnRoutingChangedListener { refresh() }
    val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<Device>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<Device>) = refresh()
    }
    // Some devices only report a new A2DP name through the legacy router.
    val router = context.getSystemService(MediaRouter::class.java)
    val callback = object : MediaRouter.SimpleCallback() {
        override fun onRouteSelected(r: MediaRouter, type: Int, info: MediaRouter.RouteInfo) = refresh()
        override fun onRouteUnselected(r: MediaRouter, type: Int, info: MediaRouter.RouteInfo) = refresh()
        override fun onRouteChanged(r: MediaRouter, info: MediaRouter.RouteInfo) = refresh()
    }
    val stop = if (Build.VERSION.SDK_INT >= 30) {
        runCatching { observeSystemRoute(context, ::refresh) }.getOrNull()
    } else null
    var track: AudioTrack? = null
    try {
        router?.addCallback(MediaRouter.ROUTE_TYPE_LIVE_AUDIO, callback)
        manager?.registerAudioDeviceCallback(devices, handler)
        launch { PlaybackOutput.refreshes.collect { refresh() } }
        PlaybackOutput.current.collect { output ->
            track?.removeOnRoutingChangedListener(listener)
            track = output?.get()
            track?.addOnRoutingChangedListener(listener, handler)
            refresh()
        }
    } finally {
        track?.removeOnRoutingChangedListener(listener)
        manager?.unregisterAudioDeviceCallback(devices)
        router?.removeCallback(callback)
        stop?.invoke()
    }
}.conflate().map { selectedDevice(context) }.distinctUntilChanged().flowOn(Dispatchers.Main.immediate)
