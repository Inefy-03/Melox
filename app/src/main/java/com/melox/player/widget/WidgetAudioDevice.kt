package com.melox.player.widget

import android.Manifest
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import android.util.LruCache
import android.widget.RemoteViews
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.melox.player.R
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Audio
import top.yukonga.miuix.kmp.icon.symbol.BluetoothHeadphones
import top.yukonga.miuix.kmp.icon.symbol.BluetoothMediaDevice
import top.yukonga.miuix.kmp.icon.symbol.Car
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.Earphones
import top.yukonga.miuix.kmp.icon.symbol.EarphonesWithMicrophone
import top.yukonga.miuix.kmp.icon.symbol.GameConsole
import top.yukonga.miuix.kmp.icon.symbol.Glasses
import top.yukonga.miuix.kmp.icon.symbol.HearingAid
import top.yukonga.miuix.kmp.icon.symbol.PhoneIcon
import top.yukonga.miuix.kmp.icon.symbol.Speaker
import top.yukonga.miuix.kmp.icon.symbol.Tv
import top.yukonga.miuix.kmp.icon.symbol.TvSoundbar
import top.yukonga.miuix.kmp.icon.symbol.Usb
import top.yukonga.miuix.kmp.icon.symbol.XiaomiSmartBand
import top.yukonga.miuix.kmp.icon.symbol.XiaomiWatchRound
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.VariableSymbolPainter

/**
 * 小米小组件（2×2 与 4×2）右上角「打开应用」按钮的音频输出设备识别与图标映射。
 *
 * - 小米音乐卡右上角按钮是「有设备时才套圈，没设备不用套」；
 * - 有外接音频输出设备时，把图标换成对应设备图标，图标直接用 miuix 的 symbol 库。
 *
 * 识别数据源（全部来自系统公开 API，不依赖厂商私有接口）：
 * 1. [AudioManager.getDevices]`(GET_DEVICES_OUTPUTS)`：当前所有音频输出设备及其 [AudioDeviceInfo.type]；
 *    过滤掉内置听筒 / 本机扬声器 / 电话 / FM / 远程混音等非外接类型，剩下的才算「有设备」。
 * 2. API 33+ 先用 [AudioManager.getAudioDevicesForAttributes]（USAGE_MEDIA + CONTENT_TYPE_MUSIC）
 *    取系统当前为媒体播放实际路由到的设备，优先采信它；取不到或低版本时按外接输出类型优先级挑一个。
 * 3. 蓝牙类输出（A2DP / SCO / BLE）进一步读 [BluetoothClass]：
 *    `BluetoothManager.adapter.getRemoteDevice(address).bluetoothClass` 的 deviceClass / majorDeviceClass
 *    细分耳机、音箱、车载音响、电视/机顶盒、游戏机、助听器、电脑、手机、手表/手环、眼镜等；
 *    读取需要 BLUETOOTH_CONNECT（清单已声明），未授权或读不到时 runCatching 兜底。
 * 4. 读不到 BluetoothClass 或类别仍是泛蓝牙时，用 [AudioDeviceInfo.productName] 关键词兜底细分
 *    （如 buds / airpods / tws → 真无线耳机，soundbar → 回音壁，car/车机 → 车载等）。
 *
 * 图标：每个类别映射到一个 miuix `VariableSymbol`（见 [WidgetAudioDeviceKind]），
 * 由 [WidgetAudioDeviceIcons] 用 `VariableSymbolPainter` + `CanvasDrawScope` 光栅化成白色 Bitmap，
 * 交给 RemoteViews `setImageViewBitmap`；颜色仍由 Provider 的 `setColorFilter(palette.iconTint)` 统一上色。
 */
internal enum class WidgetAudioDeviceKind(val symbol: VariableSymbol) {
    /** 蓝牙头戴 / 颈挂 / 通用蓝牙耳机（A2DP、SCO、HFP 未细分出头戴式） */
    HEADPHONES(MiuixIcons.Symbol.BluetoothHeadphones),

    /** 真无线耳机（TWS）：蓝牙类别为耳机且名称命中 buds / airpods / tws 等 */
    EARBUDS(MiuixIcons.Symbol.Earphones),

    /** 有线耳麦（带麦）：TYPE_WIRED_HEADSET */
    WIRED_HEADSET(MiuixIcons.Symbol.EarphonesWithMicrophone),

    /** 有线耳机：TYPE_WIRED_HEADPHONES */
    WIRED_HEADPHONES(MiuixIcons.Symbol.Earphones),

    /** 音箱 / 智能音箱：蓝牙 loudspeaker / portable audio / hi-fi 或名称命中音箱关键词 */
    SPEAKER(MiuixIcons.Symbol.Speaker),

    /** 回音壁：HDMI ARC / eARC，或名称命中 soundbar / 回音壁 */
    SOUNDBAR(MiuixIcons.Symbol.TvSoundbar),

    /** 电视 / 机顶盒 / 显示器：TYPE_HDMI 或蓝牙机顶盒 / 电视类 */
    TV(MiuixIcons.Symbol.Tv),

    /** 车载音响：蓝牙 CAR_AUDIO 或名称命中车机关键词 */
    CAR(MiuixIcons.Symbol.Car),

    /** 电脑：蓝牙 major=COMPUTER 或名称命中电脑关键词 */
    COMPUTER(MiuixIcons.Symbol.Computer),

    /** 手机：蓝牙 major=PHONE */
    PHONE(MiuixIcons.Symbol.PhoneIcon),

    /** 手表：蓝牙 wearable wrist watch 或名称命中 watch */
    WATCH(MiuixIcons.Symbol.XiaomiWatchRound),

    /** 手环：蓝牙穿戴设备且名称命中 band / 手环 */
    BAND(MiuixIcons.Symbol.XiaomiSmartBand),

    /** 智能眼镜：蓝牙 wearable glasses 或名称命中 glasses */
    GLASSES(MiuixIcons.Symbol.Glasses),

    /** 游戏机：蓝牙 VIDEO_GAMING_TOY 或名称命中游戏机关键词 */
    GAME_CONSOLE(MiuixIcons.Symbol.GameConsole),

    /** 助听器：TYPE_HEARING_AID / TYPE_BLE_HEARING_AID / 蓝牙 AUDIO_VIDEO_HEARING_AID */
    HEARING_AID(MiuixIcons.Symbol.HearingAid),

    /** USB 音频：USB_HEADSET / USB_DEVICE / USB_ACCESSORY */
    USB(MiuixIcons.Symbol.Usb),

    /** 其他蓝牙媒体设备：BluetoothClass 读不到或类别未细分时的蓝牙兜底 */
    BLUETOOTH(MiuixIcons.Symbol.BluetoothMediaDevice),

    /** 其他外接音频：线路输出 / AUX / Dock / IP / BUS 等兜底 */
    AUDIO(MiuixIcons.Symbol.Audio),
}

internal object WidgetAudioDeviceDetector {

    private const val TAG = "PlaybackWidget"

    /** 当前是否有外接音频输出设备；有则返回识别出的类别，没有（只剩本机扬声器/听筒）返回 null。 */
    fun current(context: Context): WidgetAudioDeviceKind? {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        val outputs = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }
            .getOrNull()
            ?.filter { isExternalOutput(it.type) }
            .orEmpty()
        if (outputs.isEmpty()) return null
        // API 33+ 优先采信系统给媒体播放实际路由的设备（真正在出声的那个出口）
        val routed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                audioManager.getAudioDevicesForAttributes(attributes).filter { isExternalOutput(it.type) }
            }.getOrNull().orEmpty()
        } else {
            emptyList()
        }
        val chosen = routed.firstOrNull()
            ?: outputs.minByOrNull { outputPriority(it.type) }
            ?: return null
        return classify(context, chosen)
    }

    /** 排除内置出声单元与虚拟/调谐类输出，只把真正的外接音频设备算作「有设备」。 */
    private fun isExternalOutput(type: Int): Boolean = when (type) {
        AudioDeviceInfo.TYPE_UNKNOWN,
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE,
        AudioDeviceInfo.TYPE_BUILTIN_MIC,
        AudioDeviceInfo.TYPE_TELEPHONY,
        AudioDeviceInfo.TYPE_FM,
        AudioDeviceInfo.TYPE_FM_TUNER,
        AudioDeviceInfo.TYPE_TV_TUNER,
        AudioDeviceInfo.TYPE_REMOTE_SUBMIX,
        AudioDeviceInfo.TYPE_BLE_CENTRAL,
        AudioDeviceInfo.TYPE_BLE_CENTRAL_BROADCAST,
        AudioDeviceInfo.TYPE_MULTICHANNEL_GROUP,
        -> false
        else -> true
    }

    /** 多个外接输出同时存在时的优先顺序（越小越优先；API 33+ 已路由设备优先，这里只做兜底）。 */
    private fun outputPriority(type: Int): Int = when (type) {
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> 0
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> 1
        AudioDeviceInfo.TYPE_USB_HEADSET -> 2
        AudioDeviceInfo.TYPE_USB_DEVICE -> 3
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> 4
        AudioDeviceInfo.TYPE_BLE_HEADSET -> 5
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> 6
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> 7
        AudioDeviceInfo.TYPE_HDMI -> 8
        AudioDeviceInfo.TYPE_HDMI_ARC -> 9
        AudioDeviceInfo.TYPE_HDMI_EARC -> 9
        AudioDeviceInfo.TYPE_HEARING_AID -> 10
        AudioDeviceInfo.TYPE_BLE_HEARING_AID -> 10
        AudioDeviceInfo.TYPE_LINE_ANALOG -> 11
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> 11
        AudioDeviceInfo.TYPE_AUX_LINE -> 11
        AudioDeviceInfo.TYPE_DOCK -> 12
        AudioDeviceInfo.TYPE_DOCK_ANALOG -> 12
        AudioDeviceInfo.TYPE_BLE_BROADCAST -> 13
        else -> 20
    }

    private fun classify(context: Context, device: AudioDeviceInfo): WidgetAudioDeviceKind = when (device.type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST,
        -> classifyBluetooth(context, device)
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> WidgetAudioDeviceKind.WIRED_HEADSET
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> WidgetAudioDeviceKind.WIRED_HEADPHONES
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> WidgetAudioDeviceKind.USB
        AudioDeviceInfo.TYPE_HDMI -> WidgetAudioDeviceKind.TV
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_HDMI_EARC -> WidgetAudioDeviceKind.SOUNDBAR
        AudioDeviceInfo.TYPE_HEARING_AID,
        AudioDeviceInfo.TYPE_BLE_HEARING_AID -> WidgetAudioDeviceKind.HEARING_AID
        else -> WidgetAudioDeviceKind.AUDIO
    }

    private fun classifyBluetooth(context: Context, device: AudioDeviceInfo): WidgetAudioDeviceKind {
        val productName = runCatching { device.productName?.toString().orEmpty() }.getOrDefault("")
        // BluetoothClass 读取需要 BLUETOOTH_CONNECT（S+）；未授权时不读，读不到/设备已断开由 runCatching 兜底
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
            -> WidgetAudioDeviceKind.HEADPHONES
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
            -> WidgetAudioDeviceKind.SPEAKER
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> WidgetAudioDeviceKind.CAR
            BluetoothClass.Device.AUDIO_VIDEO_SET_TOP_BOX,
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_MONITOR,
            -> WidgetAudioDeviceKind.TV
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_GAMING_TOY -> WidgetAudioDeviceKind.GAME_CONSOLE
            BluetoothClass.Device.AUDIO_VIDEO_HEARING_AID -> WidgetAudioDeviceKind.HEARING_AID
            else -> null
        } ?: when (majorClass) {
            BluetoothClass.Device.Major.COMPUTER -> WidgetAudioDeviceKind.COMPUTER
            BluetoothClass.Device.Major.PHONE -> WidgetAudioDeviceKind.PHONE
            BluetoothClass.Device.Major.WEARABLE -> when (deviceClass) {
                BluetoothClass.Device.WEARABLE_GLASSES -> WidgetAudioDeviceKind.GLASSES
                else -> WidgetAudioDeviceKind.WATCH
            }
            else -> null
        }
        val byType = when (device.type) {
            AudioDeviceInfo.TYPE_BLE_SPEAKER -> WidgetAudioDeviceKind.SPEAKER
            AudioDeviceInfo.TYPE_BLE_HEADSET -> WidgetAudioDeviceKind.HEADPHONES
            else -> null
        }
        return refineByName(fromClass ?: byType ?: WidgetAudioDeviceKind.BLUETOOTH, productName)
    }

    /** 名称关键词兜底：只对「泛类别 / 大类」生效，避免把已明确识别出的车机、电视等改错。 */
    private fun refineByName(kind: WidgetAudioDeviceKind, productName: String): WidgetAudioDeviceKind {
        val name = productName.lowercase()
        if (name.isBlank()) return kind
        fun has(vararg keys: String) = keys.any { it in name }
        val hinted = when {
            has("soundbar", "回音壁") -> WidgetAudioDeviceKind.SOUNDBAR
            has("buds", "airpods", "earbuds", "freebuds", "tws", "pods") -> WidgetAudioDeviceKind.EARBUDS
            has("watch", "手表") -> WidgetAudioDeviceKind.WATCH
            has("band", "手环") -> WidgetAudioDeviceKind.BAND
            has("glass", "眼镜") -> WidgetAudioDeviceKind.GLASSES
            has("game", "switch", "playstation", "xbox", "游戏") -> WidgetAudioDeviceKind.GAME_CONSOLE
            has("car", "车载", "车机") -> WidgetAudioDeviceKind.CAR
            has("tv", "电视") -> WidgetAudioDeviceKind.TV
            has("speaker", "音箱", "sound", "小爱") -> WidgetAudioDeviceKind.SPEAKER
            has("headphone", "headset", "耳机", "耳麦") -> WidgetAudioDeviceKind.HEADPHONES
            has("mac", "book", "laptop", "pc", "电脑") -> WidgetAudioDeviceKind.COMPUTER
            else -> kind
        }
        return when (kind) {
            WidgetAudioDeviceKind.BLUETOOTH,
            WidgetAudioDeviceKind.HEADPHONES,
            WidgetAudioDeviceKind.SPEAKER,
            WidgetAudioDeviceKind.AUDIO,
            -> hinted
            else -> kind
        }
    }
}

/**
 * 小米 2×2 与 4×2 小组件共用的右上角「打开应用」按钮（`@id/widget_open_app`）绑定：
 * - 有外接音频输出设备：套圆片底（深色板 12% 白 / 浅色板 8% 墨，对应小米音乐卡 ~10% 白圆）
 *   并显示识别到的设备图标（miuix symbol 光栅化位图，16dp 内容区）；
 * - 没设备：不套圈（清掉圆片底），恢复默认投屏图标；
 * - 颜色统一走 `palette.iconTint`（与其余控制图标同口径，`setColorFilter` 对位图/矢量都生效）。
 */
internal fun RemoteViews.bindOpenAppButton(
    context: Context,
    palette: WidgetPalette,
    audioDevice: WidgetAudioDeviceKind?,
    maxIconEdge: Int,
) {
    val density = context.resources.displayMetrics.density
    val deviceIconPx = (16f * density).roundToInt().coerceIn(1, maxIconEdge)
    setInt(R.id.widget_open_app, "setColorFilter", palette.iconTint)
    if (audioDevice != null) {
        setInt(
            R.id.widget_open_app,
            "setBackgroundResource",
            if (palette.isDark) R.drawable.widget_xiaomi_compact_circle_button_dark
            else R.drawable.widget_xiaomi_compact_circle_button,
        )
        val deviceIcon = WidgetAudioDeviceIcons.bitmap(audioDevice, deviceIconPx)
        if (deviceIcon != null) setImageViewBitmap(R.id.widget_open_app, deviceIcon)
        else setImageViewResource(R.id.widget_open_app, R.drawable.mg_ic_widget_cast)
        setInt(R.id.widget_open_app, "setImageAlpha", 230)
    } else {
        setInt(R.id.widget_open_app, "setBackgroundResource", 0)
        setImageViewResource(R.id.widget_open_app, R.drawable.mg_ic_widget_cast)
        setInt(R.id.widget_open_app, "setImageAlpha", 255)
    }
}

/**
 * 把 miuix `VariableSymbol` 光栅化成白色 Bitmap（供 RemoteViews `setImageViewBitmap`）。
 *
 * 为什么不用 `toImageVector()`：ImageVector 需要 Compose 的 VectorPainter/组合环境才能画；
 * 这里直接走 `VariableSymbolPainter`（miuix 自带的 Painter，内部用 SymbolOutline.writeToPath
 * 生成 Path）＋ `CanvasDrawScope.draw` 画到 Android Bitmap 上，纯代码路径、不依赖 Compose 组合。
 * 颜色统一画成白色，再由 Provider 的 `setColorFilter(palette.iconTint)` 按深浅色板上色。
 * 结果按「类别 + 像素尺寸」进 LruCache，避免每次刷新都重画。
 */
internal object WidgetAudioDeviceIcons {

    private const val TAG = "PlaybackWidget"
    private val cache = LruCache<String, Bitmap>(8)

    fun bitmap(kind: WidgetAudioDeviceKind, sizePx: Int): Bitmap? {
        val key = "${kind.name}:$sizePx"
        cache.get(key)?.let { return it }
        val bitmap = runCatching { rasterize(kind.symbol, sizePx) }
            .onFailure { Log.w(TAG, "Could not rasterize audio device icon ${kind.name}", it) }
            .getOrNull()
            ?: return null
        cache.put(key, bitmap)
        return bitmap
    }

    private fun rasterize(symbol: VariableSymbol, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = androidx.compose.ui.graphics.Canvas(bitmap.asImageBitmap())
        val size = Size(sizePx.toFloat(), sizePx.toFloat())
        val painter = VariableSymbolPainter(symbol, sizePx.toFloat(), SymbolWeights.Regular, null)
        CanvasDrawScope().draw(
            density = Density(1f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = canvas,
            size = size,
        ) {
            with(painter) {
                draw(size = size, alpha = 1f, colorFilter = ColorFilter.tint(Color.White))
            }
        }
        return bitmap
    }
}
