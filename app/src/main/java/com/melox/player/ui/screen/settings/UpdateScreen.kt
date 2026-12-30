package com.melox.player.ui.screen.settings

import android.content.Intent
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melox.player.BuildConfig
import com.melox.player.R
import com.melox.player.data.update.RELEASES_URL
import com.melox.player.ui.PlayerPage
import com.melox.player.ui.rememberFloatingBottomBarClearance
import com.melox.player.ui.component.*
import com.melox.player.ui.component.effect.AboutEffectBackground
import com.melox.player.ui.viewmodel.UpdateStep
import com.melox.player.ui.viewmodel.UpdateViewModel
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
internal fun UpdateReminder(model: UpdateViewModel, visible: Boolean, open: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val release = state.release ?: return
    val show = state.prompt && visible
    val closeButtonSize = GlassTopAppBarDefaults.ButtonSize
    OverlayDialog(
        show = show,
        onDismissRequest = { model.dismiss() },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.update_found, release.fullVersion),
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = closeButtonSize),
                    fontSize = MiuixTheme.textStyles.title4.fontSize,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(
                    modifier = Modifier.align(Alignment.CenterStart),
                    minWidth = closeButtonSize,
                    minHeight = closeButtonSize,
                    enabled = show,
                    onClick = { model.dismiss() },
                ) {
                    Icon(glassCloseIcon, stringResource(R.string.close), Modifier.size(28.dp))
                }
            }
            if (release.notes.isNotBlank()) {
                key(release.tag) {
                    Column(
                        Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = 240.dp)
                            .scrollEndHaptic().overScrollVertical()
                            .verticalScroll(rememberScrollState(), overscrollEffect = null),
                    ) {
                        ReleaseNotes(release.notes, Modifier.fillMaxWidth())
                    }
                }
            }
            OverlayDialogActions(
                dismissText = stringResource(R.string.update_ignore),
                confirmText = stringResource(R.string.update_view),
                dismissEnabled = show,
                confirmEnabled = show,
                onDismiss = { model.dismiss(ignore = true) },
                onConfirm = { model.dismiss(); open() },
            )
        }
    }
}

@Composable
internal fun UpdateScreen(model: UpdateViewModel, onBack: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var options by rememberSaveable { mutableStateOf(false) }
    val release = state.release
    val step = state.step
    fun browser() {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, RELEASES_URL.toUri())) }
            .onFailure { showToast(context, R.string.update_open_error, Toast.LENGTH_SHORT) }
    }
    fun install() {
        scope.launch {
            val file = model.verifiedApk() ?: return@launch
            runCatching {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
            }.onFailure { showToast(context, R.string.update_open_error, Toast.LENGTH_SHORT) }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (context.packageManager.canRequestPackageInstalls()) install()
        else showToast(context, R.string.update_permission, Toast.LENGTH_SHORT)
    }
    LaunchedEffect(model) { model.openPage() }
    val checking = step == UpdateStep.IDLE || step == UpdateStep.CHECKING
    val status = when (step) {
        UpdateStep.IDLE, UpdateStep.CHECKING -> stringResource(R.string.update_checking)
        UpdateStep.CURRENT -> stringResource(R.string.update_latest, BuildConfig.VERSION_NAME)
        UpdateStep.CHECK_FAILED -> stringResource(R.string.update_failure)
        else -> stringResource(R.string.update_found, release?.fullVersion.orEmpty())
    }
    val downloading = step == UpdateStep.DOWNLOADING
    val action = when (step) {
        UpdateStep.IDLE, UpdateStep.CHECKING -> R.string.update_checking
        UpdateStep.AVAILABLE, UpdateStep.DOWNLOAD_FAILED, UpdateStep.INVALID ->
            if (BuildConfig.DEBUG) R.string.update_browser else R.string.update_download
        UpdateStep.DOWNLOADING -> R.string.update_downloading
        UpdateStep.VERIFYING -> R.string.update_verifying
        UpdateStep.READY -> R.string.update_install
        else -> R.string.update_check
    }
    val barClearance by rememberFloatingBottomBarClearance()
    val bottomGap = barClearance + 24.dp
    val buttonHeight = 50.dp
    PlayerPage(
        title = stringResource(R.string.update_check),
        outerPadding = PaddingValues(0.dp),
        scrollBehavior = MiuixScrollBehavior(),
        useSmallTopAppBar = false,
        isRootPage = false,
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(navigationBackIcon(), stringResource(R.string.back), Modifier.topBarIconSize())
            }
        },
        actions = {
            OverlayIconDropdownMenu(
                entry = DropdownEntry(
                    items = listOf(
                        DropdownItem(text = stringResource(R.string.update_options), onClick = { options = true }),
                        DropdownItem(text = stringResource(R.string.update_browser), onClick = ::browser),
                    ),
                ),
            ) {
                Icon(MiuixIcons.Symbol.More.toImageVector(), stringResource(R.string.update_more), Modifier.topBarIconSize())
            }
        },
    ) { padding, behavior ->
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().scrollEndHaptic()
                    .overScrollVertical(scrollBehavior = behavior).nestedScroll(behavior.nestedScrollConnection),
                contentPadding = padding.adjustPadding(bottom = { bottomGap + buttonHeight + 28.dp }),
                overscrollEffect = null,
            ) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        UpdateAppName()
                        Text(
                            text = status,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (state.refreshFailed) {
                    item {
                        Text(
                            stringResource(R.string.update_cached),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                val notes = when {
                    step == UpdateStep.CURRENT -> state.currentNotes
                    !checking -> release?.notes
                    else -> null
                }
                if (notes != null) {
                    item {
                        PageCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                            val summary = release?.let {
                                val channel = stringResource(if (it.prerelease) R.string.update_beta else R.string.update_stable)
                                val size = it.size.takeIf { bytes -> bytes > 0 }?.let { bytes -> Formatter.formatFileSize(context, bytes) }
                                listOfNotNull(channel, it.date.takeIf(String::isNotBlank), size).joinToString(" · ")
                            }
                            BasicComponent(
                                title = stringResource(R.string.update_notes),
                                summary = summary,
                                bottomAction = {
                                    ReleaseNotes(notes, Modifier.fillMaxWidth().padding(top = 8.dp))
                                },
                            )
                        }
                    }
                }
                if (step == UpdateStep.CHECK_FAILED || step == UpdateStep.DOWNLOAD_FAILED || step == UpdateStep.INVALID) {
                    item {
                        PageCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)) {
                            val reason = when (step) {
                                UpdateStep.DOWNLOAD_FAILED -> stringResource(R.string.update_download_error)
                                UpdateStep.INVALID -> stringResource(R.string.update_invalid)
                                else -> null
                            }
                            ArrowPreference(title = stringResource(R.string.update_browser), summary = reason, onClick = ::browser)
                        }
                    }
                }
            }
            val cancelLabel = stringResource(R.string.update_cancel)
            Button(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .padding(start = 32.dp, end = 32.dp, bottom = bottomGap)
                    .widthIn(max = 400.dp).fillMaxWidth().height(buttonHeight)
                    .semantics { if (downloading) onClick(label = cancelLabel, action = null) },
                insideMargin = PaddingValues(0.dp),
                colors = ButtonDefaults.buttonColorsPrimary(
                    color = if (downloading) MiuixTheme.colorScheme.disabledPrimaryButton else MiuixTheme.colorScheme.primary,
                ),
                enabled = !checking && (!state.busy || downloading),
                onClick = {
                    when (step) {
                        UpdateStep.AVAILABLE, UpdateStep.DOWNLOAD_FAILED, UpdateStep.INVALID ->
                            if (BuildConfig.DEBUG) browser() else model.download()
                        UpdateStep.DOWNLOADING -> model.cancelDownload()
                        UpdateStep.READY -> {
                            if (context.packageManager.canRequestPackageInstalls()) install()
                            else runCatching {
                                permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
                            }.onFailure { showToast(context, R.string.update_permission, Toast.LENGTH_SHORT) }
                        }
                        else -> model.check()
                    }
                },
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (downloading) {
                        val fraction by animateFloatAsState(
                            targetValue = state.progress.coerceIn(0, 100) / 100f,
                            animationSpec = tween(200, easing = LinearEasing),
                            label = "updateDownloadProgress",
                        )
                        Spacer(
                            Modifier.align(AbsoluteAlignment.CenterLeft)
                                .fillMaxHeight().fillMaxWidth(fraction)
                                .background(MiuixTheme.colorScheme.primary),
                        )
                    }
                    Text(
                        if (downloading) stringResource(action, state.progress) else stringResource(action),
                        modifier = Modifier.padding(horizontal = 12.dp),
                        style = MiuixTheme.textStyles.button,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        OverlayDialog(show = options, title = stringResource(R.string.update_options), onDismissRequest = { options = false }) {
            val scroll = rememberScrollState()
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier.weight(1f, fill = false)
                        .scrollEndHaptic()
                        .overScrollVertical(isEnabled = { scroll.maxValue > 0 })
                        .verticalScroll(scroll, overscrollEffect = null),
                ) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            title = stringResource(R.string.update_auto),
                            summary = stringResource(R.string.update_auto_desc),
                            checked = state.automatic,
                            onCheckedChange = model::setAutomatic,
                        )
                        SwitchPreference(
                            title = stringResource(R.string.update_remind),
                            enabled = state.automatic,
                            checked = state.reminders,
                            onCheckedChange = model::setReminders,
                        )
                        SwitchPreference(
                            title = stringResource(R.string.update_prerelease),
                            enabled = !state.busy,
                            checked = state.beta,
                            onCheckedChange = model::setBeta,
                        )
                    }
                }
                GlassDialogButton(onClick = { options = false }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.close), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

@Composable
private fun UpdateAppName() {
    val wallpaper = LocalPageSurfaceBackdrop.current
    val effect = if (LocalCustomPageBackground.current == null) rememberBlurBackdrop(includeCustomBackground = false) else null
    Box(contentAlignment = Alignment.Center) {
        if (effect != null) {
            // Sample the About effect through the title mask only.
            AboutEffectBackground(
                modifier = Modifier.matchParentSize(),
                backgroundModifier = Modifier.layerBackdrop(effect),
            ) {}
            Spacer(Modifier.matchParentSize().background(MiuixTheme.colorScheme.surface))
        }
        AboutAppName(wallpaper ?: effect)
    }
}
