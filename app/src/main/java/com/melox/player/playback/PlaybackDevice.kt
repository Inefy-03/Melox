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
import android.media.MediaRoute2Info as Route
import android.media.MediaRouter
import android.media.MediaRouter2
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import com.melox.player.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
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

internal data class PlaybackDevice(val kind: OutputKind, val name: String? = null)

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
    val kind = when (route.type) {
        Route.TYPE_REMOTE_CAR -> OutputKind.CAR
        Route.TYPE_REMOTE_TV -> OutputKind.TV
        Route.TYPE_REMOTE_AUDIO_VIDEO_RECEIVER -> OutputKind.CAST
        Route.TYPE_REMOTE_SPEAKER -> OutputKind.SPEAKER
        Route.TYPE_UNKNOWN -> return null
        else -> outputKind(route.type)
    }
    return PlaybackDevice(kind, route.name.deviceName())
}

internal fun selectedDevice(context: Context): PlaybackDevice {
    val actual = PlaybackOutput.current.value?.get()?.routedDevice
    val route = if (Build.VERSION.SDK_INT >= 30) runCatching {
        systemDevice(context)
    }.getOrNull() else null
    val routed = actual ?: if (route == null) context.mediaOutput() else null
    val legacy = if ((routed == null && route == null) || routed?.type == Device.TYPE_BLUETOOTH_A2DP) {
        context.getSystemService(MediaRouter::class.java)?.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)
    } else null
    val fallback = if (legacy == null && routed == null && route == null) {
        context.getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.filter { isExternalOutput(it.type) }?.minByOrNull { outputPriority(it.type) }
    } else null
    val device = routed ?: fallback
    val routeKind = route?.kind
    val kind = device?.let { outputKind(it.type) } ?: routeKind ?: when (legacy?.deviceType) {
        MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH -> OutputKind.BLUETOOTH
        MediaRouter.RouteInfo.DEVICE_TYPE_TV -> OutputKind.TV
        else -> OutputKind.PHONE
    }
    if (kind == OutputKind.PHONE) return PlaybackDevice(kind)
    val legacyName = legacy?.takeIf { it.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH }?.name.deviceName()
    val routeName = route?.takeIf { it.kind == kind }?.name
    val name = if (kind == OutputKind.BLUETOOTH) {
        routeName ?: legacyName ?: device?.productName.deviceName()
    } else {
        device?.productName.deviceName() ?: routeName ?: legacy?.name.deviceName()
    }
    if (kind != OutputKind.BLUETOOTH) return PlaybackDevice(kind, name)
    val match = device ?: context.getSystemService(AudioManager::class.java)
        ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.filter { outputKind(it.type) == kind }
        ?.singleOrNull { it.productName.deviceName() == name }
    val category = when {
        routeKind in setOf(OutputKind.CAR, OutputKind.TV, OutputKind.SPEAKER, OutputKind.HEADPHONES) -> requireNotNull(routeKind)
        match != null -> bluetoothKind(context, match)
        else -> kind
    }
    return PlaybackDevice(refineBluetooth(category, name.orEmpty()), name)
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

/** 多个外接输出同时存在时的优先顺序（越小越优先；API 33+ 已路由设备优先，这里只做兜底）。 */
private fun outputPriority(type: Int): Int = when (type) {
    Device.TYPE_WIRED_HEADSET -> 0
    Device.TYPE_WIRED_HEADPHONES -> 1
    Device.TYPE_USB_HEADSET -> 2
    Device.TYPE_USB_DEVICE -> 3
    Device.TYPE_BLUETOOTH_A2DP -> 4
    Device.TYPE_BLE_HEADSET -> 5
    Device.TYPE_BLUETOOTH_SCO -> 6
    Device.TYPE_BLE_SPEAKER -> 7
    Device.TYPE_HDMI -> 8
    Device.TYPE_HDMI_ARC -> 9
    Device.TYPE_HDMI_EARC -> 9
    Device.TYPE_HEARING_AID -> 10
    Device.TYPE_BLE_HEARING_AID -> 10
    Device.TYPE_LINE_ANALOG -> 11
    Device.TYPE_LINE_DIGITAL -> 11
    Device.TYPE_AUX_LINE -> 11
    Device.TYPE_DOCK -> 12
    Device.TYPE_DOCK_ANALOG -> 12
    Device.TYPE_BLE_BROADCAST -> 13
    else -> 20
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
    val callback = object : MediaRouter2.ControllerCallback() {
        override fun onControllerUpdated(controller: MediaRouter2.RoutingController) = refresh()
    }
    router.registerControllerCallback(context.mainExecutor, callback)
    return { router.unregisterControllerCallback(callback) }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal fun playbackDevices(context: Context): Flow<PlaybackDevice> =
    PlaybackOutput.current.flatMapLatest { output ->
        callbackFlow {
            val track = output?.get()
            val handler = Handler(Looper.getMainLooper())
            val manager = context.getSystemService(AudioManager::class.java)
            fun refresh() { trySend(selectedDevice(context)) }
            val listener = AudioRouting.OnRoutingChangedListener { refresh() }
            val devices = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<Device>) = refresh()
                override fun onAudioDevicesRemoved(removedDevices: Array<Device>) = refresh()
            }
            val stop = if (Build.VERSION.SDK_INT >= 30) {
                runCatching { observeSystemRoute(context, ::refresh) }.getOrDefault({})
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
            awaitClose {
                stop()
                manager?.unregisterAudioDeviceCallback(devices)
                track?.removeOnRoutingChangedListener(listener)
            }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Main.immediate)
