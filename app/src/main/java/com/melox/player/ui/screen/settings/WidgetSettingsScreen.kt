package com.melox.player.ui.screen.settings

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Alignment
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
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
import com.melox.player.ui.PlayerPagerNavigationSpringSpec
import com.melox.player.model.AppSettings
import com.melox.player.model.PlaybackQueueItem
import com.melox.player.ui.component.library.rememberArtworkBitmapLoadState
import com.melox.player.ui.component.library.rememberPlaceholderArtworkBitmapLoadState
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

    val trackCover = artworkItem?.let {
        rememberArtworkBitmapLoadState(
            contentUri = it.contentUri,
            dateModifiedEpochSeconds = it.dateModifiedEpochSeconds,
            fileSizeBytes = it.fileSizeBytes,
            size = 240.dp,
            foreground = true,
        )
    }
    val cover = if (trackCover == null || (!trackCover.isLoading && trackCover.bitmap == null)) {
        rememberPlaceholderArtworkBitmapLoadState(240.dp)
    } else trackCover
    val previewTitle = artworkItem?.title?.takeIf(String::isNotBlank)
        ?: stringResource(R.string.music_unknown_title)
    val previewArtist = artworkItem?.artist?.takeIf(String::isNotBlank)
        ?: stringResource(R.string.music_unknown_artist)

    val preview = rememberWidgetPreviewFrame(cover.bitmap, cover.isLoading, artworkItem != null, previewTitle, previewArtist, settings)
    val pending = cover.isLoading || preview?.artwork !== cover.bitmap
    val pager = rememberPagerState { WidgetPreviewOrder.size }
    val scope = rememberCoroutineScope()
    PreferenceListPage(
        titleRes = R.string.settings_widgets_title,
        bottomContentPadding = bottomContentPadding,
        listState = listState,
        scrollBehavior = scrollBehavior,
        onBack = onBack,
    ) {
        item {
            val variant = WidgetPreviewOrder[pager.currentPage]
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                WidgetGallery(
                    pager = pager,
                    onSelect = { index -> scope.launch { pager.animateScrollToPage(index, animationSpec = PlayerPagerNavigationSpringSpec) } },
                ) { index, tilt ->
                    WidgetPreview(WidgetPreviewOrder[index], preview, pending, tilt)
                }
                AddWidgetButton { addWidget(variant) }
            }
        }
    }
}

@Composable
private fun AddWidgetButton(onClick: () -> Unit) {
    Button(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColorsPrimary(),
        onClick = onClick,
    ) {
        Text(stringResource(R.string.widget_add_to_home), color = MiuixTheme.colorScheme.onPrimary)
    }
}
