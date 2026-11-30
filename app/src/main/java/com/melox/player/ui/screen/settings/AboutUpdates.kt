package com.melox.player.ui.screen.settings

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melox.player.BuildConfig
import com.melox.player.MeloxApplication
import com.melox.player.R
import com.melox.player.data.update.AppRelease
import com.melox.player.data.update.AppUpdates
import com.melox.player.data.update.InstallResult
import com.melox.player.data.update.installUpdate
import com.melox.player.data.update.isNewerThan
import com.melox.player.ui.component.OverlayDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.time.LocalDate

@Composable
internal fun AboutUpdates(
    isCurrentPage: Boolean,
    isNavigationSettled: () -> Boolean,
    content: @Composable (available: Boolean, checking: Boolean, onCheck: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val updates = remember(context.applicationContext) {
        (context.applicationContext as MeloxApplication).appUpdates
    }
    val downloadState by updates.downloadState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val navigationSettled by rememberUpdatedState(isNavigationSettled)
    var available by remember(updates, isCurrentPage) {
        mutableStateOf(updates.cachedUpdateAvailable(LocalDate.now()))
    }
    var checking by remember(updates, isCurrentPage) { mutableStateOf(false) }
    var dialogOpen by remember { mutableStateOf(false) }
    var dialogRelease by remember { mutableStateOf<AppRelease?>(null) }
    var installing by remember { mutableStateOf(false) }

    fun toast(message: Int) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun toast(message: Int, error: Exception) {
        val detail = error.message ?: error.javaClass.simpleName
        Toast.makeText(context, context.getString(message, detail), Toast.LENGTH_LONG).show()
    }

    suspend fun check(manual: Boolean, date: LocalDate = LocalDate.now()) {
        if (checking) return
        checking = true
        try {
            val release = updates.check()?.takeIf { it.isNewerThan(BuildConfig.VERSION_NAME) }
            available = release != null
            updates.cacheAvailability(date, available)
            if (manual) {
                if (release == null) {
                    toast(R.string.about_update_none)
                } else {
                    dialogRelease = release
                    dialogOpen = true
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            available = false
            updates.cacheAvailability(date, available = false)
            if (manual) toast(R.string.about_update_request_failed)
        } finally {
            checking = false
        }
    }

    LaunchedEffect(updates, isCurrentPage) {
        if (!isCurrentPage) return@LaunchedEffect
        snapshotFlow { navigationSettled() }.first { it }
        val date = LocalDate.now()
        if (updates.claimAutomaticCheck(date)) check(manual = false, date = date)
    }
    content(available, isCurrentPage && checking) {
        if (isCurrentPage) scope.launch { check(manual = true) }
    }

    dialogRelease?.let { release ->
        val download = downloadState?.takeIf { it.tag == release.tag }
        val ready = download?.file?.takeIf(File::isFile)
        val downloading = downloadState?.downloading == true
        OverlayDialog(
            show = dialogOpen,
            title = stringResource(R.string.about_update_title, release.tag),
            onDismissRequest = { dialogOpen = false },
            onDismissFinished = { if (!dialogOpen) dialogRelease = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AnimatedVisibility(
                    visible = !downloading,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    ReleaseNotes(
                        notes = release.notes,
                        modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                    )
                }
                AnimatedVisibility(
                    visible = downloading,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    LinearProgressIndicator(
                        progress = download?.progress,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    )
                }
                val label = when {
                    installing -> stringResource(R.string.about_update_installing)
                    downloading -> downloadState?.progress?.let { "${(it * 100).toInt()}%" }
                        ?: stringResource(R.string.about_update_downloading)
                    ready != null -> stringResource(R.string.about_update_install)
                    else -> stringResource(R.string.about_update_download)
                }
                GlassDialogButton(
                    onClick = {
                        if (ready == null) {
                            updates.startDownload(release)
                        } else {
                            installing = true
                            scope.launch {
                                try {
                                    when (installUpdate(context, ready)) {
                                        InstallResult.PermissionRequired -> toast(R.string.about_update_install_permission)
                                        InstallResult.Installed, InstallResult.InstallerOpened -> dialogOpen = false
                                    }
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    toast(R.string.about_update_install_failed, error)
                                } finally {
                                    installing = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !downloading && !installing,
                    role = GlassDialogButtonRole.Primary,
                ) {
                    Text(label, style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}
