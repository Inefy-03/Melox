package com.melox.player.ui.screen.settings

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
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
import com.melox.player.model.AppSettings
import com.melox.player.model.PlaybackQueueItem
import com.melox.player.ui.component.library.rememberArtworkBitmap
import com.melox.player.ui.component.library.rememberPlaceholderArtworkBitmap
import com.melox.player.ui.component.showToast
import com.melox.player.widget.PlaybackWidgetVariant
import com.melox.player.widget.WidgetPinResult
import com.melox.player.widget.requestPlaybackWidget
import com.melox.player.widget.widgetAppDetailsIntent
import com.melox.player.widget.xiaomiWidgetPermissionIntent
import top.yukonga.miuix.kmp.basic.ScrollBehavior

private val WidgetPreviewOrder = listOf(
    PlaybackWidgetVariant.XIAOMI_COMPACT,
    PlaybackWidgetVariant.XIAOMI_WIDE,
    PlaybackWidgetVariant.XIAOMI_DYNAMIC_COMPACT,
    PlaybackWidgetVariant.XIAOMI_DYNAMIC_WIDE,
    PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_TITLE,
    PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_COVER,
)

@get:StringRes
private val PlaybackWidgetVariant.titleRes: Int
    get() = when (this) {
        PlaybackWidgetVariant.ANDROID_WIDE -> R.string.playback_widget_wide_name
        PlaybackWidgetVariant.ANDROID_COMPACT -> R.string.playback_widget_compact_name
        PlaybackWidgetVariant.XIAOMI_COMPACT -> R.string.xiaomi_playback_widget_compact_name
        PlaybackWidgetVariant.XIAOMI_WIDE -> R.string.xiaomi_playback_widget_wide_name
        PlaybackWidgetVariant.XIAOMI_DYNAMIC_COMPACT -> R.string.xiaomi_dynamic_playback_widget_compact_name
        PlaybackWidgetVariant.XIAOMI_DYNAMIC_WIDE -> R.string.xiaomi_dynamic_playback_widget_wide_name
        PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_TITLE -> R.string.xiaomi_dynamic_playback_widget_bar_title_name
        PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_COVER -> R.string.xiaomi_dynamic_playback_widget_bar_cover_name
    }

private val PlaybackWidgetVariant.sizeCells: Pair<Int, Int>
    get() = when (this) {
        PlaybackWidgetVariant.ANDROID_WIDE,
        PlaybackWidgetVariant.XIAOMI_WIDE,
        PlaybackWidgetVariant.XIAOMI_DYNAMIC_WIDE,
        -> 4 to 2
        PlaybackWidgetVariant.ANDROID_COMPACT,
        PlaybackWidgetVariant.XIAOMI_COMPACT,
        PlaybackWidgetVariant.XIAOMI_DYNAMIC_COMPACT,
        -> 2 to 2
        PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_TITLE,
        PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_COVER,
        -> 2 to 1
    }

@Composable
internal fun WidgetSettingsScreen(
    settings: AppSettings,
    artworkItem: PlaybackQueueItem?,
    bottomContentPadding: Dp,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var pendingVariant by rememberSaveable { mutableStateOf<PlaybackWidgetVariant?>(null) }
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
        val variant = pendingVariant ?: return@rememberLauncherForActivityResult
        pendingVariant = null
        showRequestResult(requestPlaybackWidget(context, variant))
    }
    fun addWidget(variant: PlaybackWidgetVariant) {
        val result = requestPlaybackWidget(context, variant)
        if (result != WidgetPinResult.SHORTCUT_PERMISSION_REQUIRED) {
            showRequestResult(result)
            return
        }
        pendingVariant = variant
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
        pendingVariant = null
        showRequestResult(result)
    }

    val artwork = artworkItem?.let {
        rememberArtworkBitmap(
            contentUri = it.contentUri,
            dateModifiedEpochSeconds = it.dateModifiedEpochSeconds,
            fileSizeBytes = it.fileSizeBytes,
            size = 240.dp,
            foreground = true,
        )
    } ?: rememberPlaceholderArtworkBitmap(240.dp)
    val previewTitle = artworkItem?.title?.takeIf(String::isNotBlank)
        ?: stringResource(R.string.music_unknown_title)
    val previewArtist = artworkItem?.artist?.takeIf(String::isNotBlank)
        ?: stringResource(R.string.music_unknown_artist)

    PreferenceListPage(
        titleRes = R.string.settings_widgets_title,
        bottomContentPadding = bottomContentPadding,
        listState = listState,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
    ) {
        items(WidgetPreviewOrder, key = { it.name }) { variant ->
            val (columns, rows) = variant.sizeCells
            WidgetPreviewCard(
                variant = variant,
                title = stringResource(variant.titleRes),
                subtitle = stringResource(R.string.widget_size_cells, columns, rows),
                titleText = previewTitle,
                artistText = previewArtist,
                artwork = artwork,
                settings = settings,
                onAdd = { addWidget(variant) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}
