package com.melox.player.widget

import android.app.AppOpsManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import com.melox.player.R
import com.melox.player.ui.component.showToast

internal enum class WidgetPinResult {
    REQUESTED,
    SHORTCUT_PERMISSION_REQUIRED,
    UNAVAILABLE,
}

private const val XIAOMI_HOME = "com.miui.home"
private const val XIAOMI_INSTALL_WIDGET = "com.miui.home.launcher.action.INSTALL_WIDGET"
private const val XIAOMI_INSTALL_WIDGET_RECEIVER = "com.miui.home.launcher.InstallWidgetReceiver"
private const val XIAOMI_INSTALL_SHORTCUT_OP = 10017
private const val XIAOMI_PIN_CONFIRMATION_WINDOW_MS = 60_000L
internal const val ACTION_PLAYBACK_WIDGET_PINNED = "com.melox.player.widget.PINNED"

private data class PendingXiaomiWidgetPin(val existingIds: IntArray, val expiresAt: Long)

private val pendingXiaomiWidgetPins = mutableMapOf<PlaybackWidgetVariant, PendingXiaomiWidgetPin>()

internal fun requestPlaybackWidget(context: Context, variant: PlaybackWidgetVariant): WidgetPinResult {
    return try {
        if (variant.xiaomi) {
            val xiaomi = requestXiaomiWidget(context, variant)
            if (xiaomi != null) return xiaomi
        }
        val fallback = when (variant) {
            PlaybackWidgetVariant.ANDROID_WIDE,
            PlaybackWidgetVariant.ANDROID_COMPACT -> variant
            PlaybackWidgetVariant.XIAOMI_WIDE -> PlaybackWidgetVariant.ANDROID_WIDE
            PlaybackWidgetVariant.XIAOMI_COMPACT -> PlaybackWidgetVariant.ANDROID_COMPACT
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_WIDE,
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_COMPACT,
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_TITLE,
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_COVER -> return WidgetPinResult.UNAVAILABLE
        }
        requestPinnedWidget(context, fallback)
    } catch (_: SecurityException) {
        WidgetPinResult.UNAVAILABLE
    } catch (_: IllegalStateException) {
        WidgetPinResult.UNAVAILABLE
    }
}

/** 返回 null 表示当前桌面不是小米桌面（未找到安装广播接收器），由调用方走标准固定流程。 */
private fun requestXiaomiWidget(context: Context, variant: PlaybackWidgetVariant): WidgetPinResult? {
    val provider = ComponentName(context, variant.provider)
    val install = Intent(XIAOMI_INSTALL_WIDGET).setClassName(XIAOMI_HOME, XIAOMI_INSTALL_WIDGET_RECEIVER)
        .putExtra("miui.intent.extra.provider_component_name", provider)
        .putExtra(Intent.EXTRA_UID, Process.myUid())
        .putExtra("packageName", provider.packageName)
        .putExtra("className", provider.className)
        .putExtra("install-widget", true)
    val receiver = context.packageManager.queryBroadcastReceivers(install, 0)
        .mapNotNull { it.activityInfo }
        .firstOrNull { it.exported && it.enabled }
        ?: return null
    val mode = xiaomiShortcutPermissionMode(context)
    val permission = receiver.permission
    return when {
        permission != null && context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED ->
            WidgetPinResult.SHORTCUT_PERMISSION_REQUIRED
        mode == null -> WidgetPinResult.UNAVAILABLE
        mode != AppOpsManager.MODE_ALLOWED -> WidgetPinResult.SHORTCUT_PERMISSION_REQUIRED
        else -> {
            // The Xiaomi install broadcast has no success callback. Capture the existing
            // IDs so a subsequent update can confirm a new binding for this request.
            val manager = AppWidgetManager.getInstance(context)
            pendingXiaomiWidgetPins[variant] = PendingXiaomiWidgetPin(
                existingIds = manager.getAppWidgetIds(provider),
                expiresAt = SystemClock.elapsedRealtime() + XIAOMI_PIN_CONFIRMATION_WINDOW_MS,
            )
            try {
                context.sendBroadcast(install)
            } catch (exception: RuntimeException) {
                pendingXiaomiWidgetPins.remove(variant)
                throw exception
            }
            WidgetPinResult.REQUESTED
        }
    }
}

private fun requestPinnedWidget(context: Context, variant: PlaybackWidgetVariant): WidgetPinResult {
    val manager = AppWidgetManager.getInstance(context)
    if (!manager.isRequestPinAppWidgetSupported) return WidgetPinResult.UNAVAILABLE
    val callback = PendingIntent.getBroadcast(
        context,
        variant.ordinal,
        Intent(context, PlaybackWidgetProvider::class.java).setAction(ACTION_PLAYBACK_WIDGET_PINNED),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_CANCEL_CURRENT,
    )
    var requested = false
    try {
        requested = manager.requestPinAppWidget(ComponentName(context, variant.provider), null, callback)
    } finally {
        if (!requested) callback.cancel()
    }
    return if (requested) WidgetPinResult.REQUESTED else WidgetPinResult.UNAVAILABLE
}

internal fun xiaomiWidgetPermissionIntent(context: Context): Intent =
    Intent("miui.intent.action.APP_PERM_EDITOR")
        .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
        .putExtra("extra_pkgname", context.packageName)

internal fun widgetAppDetailsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

internal fun confirmXiaomiWidgetPin(
    context: Context,
    manager: AppWidgetManager,
    variant: PlaybackWidgetVariant,
    updatedIds: IntArray,
) {
    val request = pendingXiaomiWidgetPins[variant] ?: return
    if (SystemClock.elapsedRealtime() >= request.expiresAt) {
        pendingXiaomiWidgetPins.remove(variant)
        return
    }
    val installedIds = manager.getAppWidgetIds(ComponentName(context, variant.provider))
    if (updatedIds.any { it in installedIds && it !in request.existingIds }) {
        pendingXiaomiWidgetPins.remove(variant)
        showWidgetPinSuccess(context)
    }
}

internal fun showWidgetPinSuccess(context: Context) {
    showToast(context, R.string.widget_add_success, Toast.LENGTH_SHORT)
}

private fun xiaomiShortcutPermissionMode(context: Context): Int? {
    val appOps = context.getSystemService(AppOpsManager::class.java) ?: return null
    return runCatching {
        // Xiaomi uses a vendor app-op with no public string constant.
        AppOpsManager::class.java.getMethod(
            "checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java,
        ).invoke(appOps, XIAOMI_INSTALL_SHORTCUT_OP, Process.myUid(), context.packageName) as? Int
    }.getOrNull()
}
