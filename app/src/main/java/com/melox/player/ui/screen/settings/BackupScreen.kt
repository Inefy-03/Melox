package com.melox.player.ui.screen.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.widget.Toast
import com.melox.player.ui.component.showToast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.melox.player.R
import com.melox.player.data.backup.BACKUP_MIME_TYPE
import com.melox.player.data.backup.BackupScope
import com.melox.player.ui.PlayerPage
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import com.melox.player.ui.component.LazyColumn
import com.melox.player.ui.component.OverlayDialog
import com.melox.player.ui.component.OverlayDialogActions
import com.melox.player.ui.component.OverlayIconDropdownMenu
import com.melox.player.ui.component.PageCard
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.navigationBackIcon
import com.melox.player.ui.component.overScrollVertical
import com.melox.player.ui.component.topBarIconSize
import com.melox.player.ui.viewmodel.BackupUiState
import top.yukonga.miuix.kmp.basic.DropdownDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Backup
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
internal fun BackupScreen(
    state: BackupUiState,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onSetLocation: (Uri?) -> Unit,
    onCheckLocation: () -> Unit,
    onAutoBackupChange: (Boolean) -> Unit,
    onBackup: () -> Unit,
    onPreviewRestore: (Uri) -> Unit,
    onRestore: (BackupScope) -> Unit,
    onShareScanFolder: (String, Uri) -> Unit,
    onPreviewCleanup: () -> Unit,
    onCleanup: () -> Unit,
    onDismissDialog: () -> Unit,
) {
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()
    var folderToAuthorize by rememberSaveable { mutableStateOf<String?>(null) }
    var closingRestoreState by remember { mutableStateOf<BackupUiState?>(null) }
    val restoreState = state.takeIf { it.restorePreview != null } ?: closingRestoreState
    val preview = restoreState?.restorePreview
    var restoreScope by rememberSaveable(restoreState?.restoreUri) {
        mutableStateOf(preview?.scopes?.let { scopes -> BackupScope.ALL.takeIf(scopes::contains) ?: scopes.firstOrNull() })
    }
    SideEffect {
        if (state.restorePreview != null) closingRestoreState = state
    }
    val filePicker = rememberLauncherForActivityResult(remember { OpenBackupDocument() }) { uri ->
        if (uri != null) onPreviewRestore(uri)
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onSetLocation(uri)
    }
    val scanFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val original = folderToAuthorize
        folderToAuthorize = null
        if (uri != null && original != null) onShareScanFolder(original, uri)
    }
    var enableAfterPermission by rememberSaveable { mutableStateOf(false) }
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        when {
            !granted -> showToast(context, R.string.backup_permission_denied, Toast.LENGTH_SHORT)
            enableAfterPermission -> onAutoBackupChange(true)
            else -> onBackup()
        }
        enableAfterPermission = false
    }
    fun requestStorageIfNeeded(automatic: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && state.location.tree == null &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            enableAfterPermission = automatic
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else if (automatic) onAutoBackupChange(true) else onBackup()
    }
    LaunchedEffect(state.location) {
        onCheckLocation()
    }

    PlayerPage(
        title = stringResource(R.string.backup_title),
        outerPadding = PaddingValues(bottom = bottomContentPadding),
        scrollBehavior = scrollBehavior,
        useSmallTopAppBar = false,
        isRootPage = false,
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(navigationBackIcon(), stringResource(R.string.back), Modifier.topBarIconSize())
            }
        },
        actions = {
            val savedLocation = state.location.name
            val location = when {
                savedLocation == null -> stringResource(R.string.backup_default_location)
                savedLocation.startsWith("primary:") -> stringResource(
                    R.string.backup_internal_location, savedLocation.removePrefix("primary:"),
                )
                else -> savedLocation
            }
            OverlayIconDropdownMenu(
                entry = DropdownEntry(buildList {
                    add(DropdownItem(
                        text = stringResource(R.string.backup_change_location),
                        summary = if (state.locationUnavailable) stringResource(R.string.backup_location_inaccessible, location)
                        else location,
                        onClick = {
                            folderPicker.launch(state.location.pickerStart(includeCustom = !state.locationUnavailable))
                        },
                    ))
                    add(DropdownItem(
                        text = stringResource(R.string.backup_cleanup_title),
                        onClick = onPreviewCleanup,
                    ))
                    if (state.location.tree != null) {
                        add(DropdownItem(
                            text = stringResource(R.string.backup_use_default_location),
                            onClick = { onSetLocation(null) },
                        ))
                    }
                }),
                enabled = !state.busy,
            ) {
                Icon(
                    MiuixIcons.Symbol.Backup.toImageVector(),
                    stringResource(R.string.backup_location),
                    Modifier.topBarIconSize(),
                )
            }
        },
    ) { contentPadding, behavior ->
        LazyColumn(
            modifier = Modifier.fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(scrollBehavior = behavior)
                .nestedScroll(behavior.nestedScrollConnection),
            contentPadding = contentPadding.adjustPadding(
                top = { it + 12.dp },
                bottom = { it + 12.dp },
            ),
            overscrollEffect = null,
        ) {
            item(key = "auto_backup") {
                PageCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                    SwitchPreference(
                        title = stringResource(R.string.auto_backup),
                        summary = stringResource(R.string.auto_backup_summary),
                        checked = state.autoBackupEnabled,
                        enabled = !state.busy,
                        onCheckedChange = { enabled ->
                            if (enabled) requestStorageIfNeeded(automatic = true) else onAutoBackupChange(false)
                        },
                    )
                }
            }
            item(key = "actions") {
                PageCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    ArrowPreference(
                        title = stringResource(R.string.backup_section),
                        summary = stringResource(R.string.backup_summary),
                        enabled = !state.busy,
                        onClick = { requestStorageIfNeeded(automatic = false) },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.backup_restore_section),
                        enabled = !state.busy,
                        onClick = {
                            filePicker.launch(state.location.pickerStart(includeCustom = !state.locationUnavailable))
                        },
                    )
                }
            }
        }
        val folders = preview?.folders.orEmpty().takeIf { restoreScope?.includes(BackupScope.SETTINGS) == true }.orEmpty()
        val folderReplacements = restoreState?.folderReplacements.orEmpty()
        val skipFolders = folders.any { it !in folderReplacements }
        val dialogMargin = DialogDefaults.insideMargin
        OverlayDialog(
            show = state.restorePreview != null,
            insideMargin = DpSize(0.dp, dialogMargin.height),
            onDismissRequest = onDismissDialog,
            onDismissFinished = { closingRestoreState = null },
        ) {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.backup_restore_scope_title),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = dialogMargin.width)
                        .semantics { heading() },
                    fontSize = MiuixTheme.textStyles.title4.fontSize,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    color = DialogDefaults.titleColor(),
                )
                Text(
                    text = stringResource(R.string.backup_restore_confirm_message),
                    modifier = Modifier.fillMaxWidth().padding(
                        start = dialogMargin.width,
                        end = dialogMargin.width,
                        bottom = TopAppBarDefaults.SubtitleBottomPadding,
                    ),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    val scopes = BackupScope.entries.filter { it in preview?.scopes.orEmpty() }
                    val colors = DropdownDefaults.dialogDropdownColors()
                    Column(Modifier.selectableGroup()) {
                        scopes.forEachIndexed { index, scope ->
                            DropdownImpl(
                                item = DropdownItem(text = stringResource(scope.label)),
                                optionSize = scopes.size,
                                isSelected = restoreScope == scope,
                                index = index,
                                dropdownColors = colors,
                                enabled = state.restorePreview != null && !state.busy,
                                dialogMode = true,
                                onSelectedIndexChange = { restoreScope = scope },
                            )
                        }
                    }
                    if (folders.isNotEmpty()) {
                        SmallTitle(text = stringResource(R.string.backup_restore_folders_title))
                        for (folder in folders.sorted()) {
                            ArrowPreference(
                                title = folderLabel(folder),
                                summary = folderReplacements[folder]?.let(::folderLabel)
                                    ?: stringResource(R.string.backup_authorize_folder),
                                enabled = state.restorePreview != null && !state.busy,
                                onClick = {
                                    folderToAuthorize = folder
                                    scanFolderPicker.launch(null)
                                },
                            )
                        }
                        if (skipFolders) {
                            Text(
                                text = stringResource(R.string.backup_restore_folders_message),
                                modifier = Modifier.padding(horizontal = dialogMargin.width).padding(top = 8.dp),
                                style = MiuixTheme.textStyles.body2,
                                color = DialogDefaults.summaryColor(),
                            )
                        }
                    }
                }
                OverlayDialogActions(
                    dismissText = stringResource(R.string.clear_queue_confirm_cancel),
                    confirmText = stringResource(
                        if (skipFolders) R.string.backup_restore_skip_folders else R.string.backup_restore_section,
                    ),
                    onDismiss = onDismissDialog,
                    onConfirm = { restoreScope?.let(onRestore) },
                    modifier = Modifier.padding(horizontal = dialogMargin.width).padding(top = 16.dp),
                    confirmEnabled = restoreScope != null && state.restorePreview != null && !state.busy,
                )
            }
        }
        val missing = state.missingSongs
        OverlayDialog(
            show = missing != null,
            title = stringResource(R.string.backup_cleanup_title),
            summary = missing?.let { stringResource(R.string.backup_cleanup_confirm, it.playlistEntries.size, it.history.size) },
            onDismissRequest = onDismissDialog,
        ) {
            OverlayDialogActions(
                dismissText = stringResource(R.string.clear_queue_confirm_cancel),
                confirmText = stringResource(R.string.backup_cleanup_action),
                onDismiss = onDismissDialog,
                onConfirm = onCleanup,
                confirmRole = GlassDialogButtonRole.Destructive,
            )
        }
    }
}

private fun folderLabel(value: String): String {
    val uri = value.toUri()
    return if (uri.authority == "com.android.externalstorage.documents") {
        runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrDefault(value)
    } else uri.lastPathSegment ?: value
}

private val BackupScope.label: Int get() = when (this) {
    BackupScope.PLAYLISTS -> R.string.home_playlists_title
    BackupScope.LISTENING -> R.string.listening_statistics_title
    BackupScope.SETTINGS -> R.string.backup_settings
    BackupScope.ALL -> R.string.backup_all
}

private class OpenBackupDocument : ActivityResultContract<Uri, Uri?>() {
    private val delegate = ActivityResultContracts.OpenDocument()

    override fun createIntent(context: Context, input: Uri): Intent =
        delegate.createIntent(context, arrayOf(BACKUP_MIME_TYPE, "application/x-zip-compressed", "application/octet-stream"))
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(DocumentsContract.EXTRA_INITIAL_URI, input)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = delegate.parseResult(resultCode, intent)
}
