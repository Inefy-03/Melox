package com.melox.player.ui.screen.settings

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.ui.component.PageCard
import com.melox.player.ui.component.showToast
import com.melox.player.widget.WidgetPinResult
import com.melox.player.widget.requestPlaybackWidget
import com.melox.player.widget.widgetAppDetailsIntent
import com.melox.player.widget.xiaomiWidgetPermissionIntent
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
internal fun WidgetSettingsScreen(
    bottomContentPadding: Dp,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var pendingCompact by rememberSaveable { mutableStateOf<Boolean?>(null) }
    fun showRequestResult(result: WidgetPinResult) {
        val message = when (result) {
            WidgetPinResult.REQUESTED -> return
            WidgetPinResult.SHORTCUT_PERMISSION_REQUIRED -> R.string.widget_shortcut_permission_required
            WidgetPinResult.UNAVAILABLE -> R.string.widget_add_unavailable
        }
        showToast(context, message, Toast.LENGTH_LONG)
    }
    val permissionEditor = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // Permission editors do not have to return RESULT_OK after a change.
        val compact = pendingCompact ?: return@rememberLauncherForActivityResult
        pendingCompact = null
        showRequestResult(requestPlaybackWidget(context, compact))
    }
    fun addWidget(compact: Boolean) {
        val result = requestPlaybackWidget(context, compact)
        if (result != WidgetPinResult.SHORTCUT_PERMISSION_REQUIRED) {
            showRequestResult(result)
            return
        }
        pendingCompact = compact
        for (intent in listOf(xiaomiWidgetPermissionIntent(context), widgetAppDetailsIntent(context))) {
            try {
                permissionEditor.launch(intent)
                showToast(context, R.string.widget_shortcut_permission_required, Toast.LENGTH_LONG)
                return
            } catch (_: ActivityNotFoundException) {
                // Continue to the next permission screen.
            } catch (_: SecurityException) {
                // Some Xiaomi versions restrict access to the permission editor.
            }
        }
        pendingCompact = null
        showRequestResult(result)
    }

    PreferenceListPage(
        titleRes = R.string.settings_widgets_title,
        bottomContentPadding = bottomContentPadding,
        listState = listState,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
    ) {
        item(key = "playback_widgets") {
            PageCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                ArrowPreference(
                    title = stringResource(R.string.widget_add_size, 2, 2),
                    onClick = { addWidget(compact = true) },
                )
                ArrowPreference(
                    title = stringResource(R.string.widget_add_size, 4, 2),
                    onClick = { addWidget(compact = false) },
                )
            }
        }
    }
}
