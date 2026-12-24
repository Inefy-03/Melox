package com.melox.player.ui.screen.playlist

import android.app.Activity
import android.content.Intent
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import com.melox.player.ui.component.showToast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.melox.player.R
import com.melox.player.data.playlist.ImportedPlaylist
import com.melox.player.data.playlist.PlaylistFileFormat
import com.melox.player.data.playlist.playlistTrackPath
import com.melox.player.data.playlist.readPlaylistFile
import com.melox.player.data.playlist.writePlaylistFile
import com.melox.player.model.LocalPlaylist
import com.melox.player.model.MusicTrack
import com.melox.player.ui.component.OverlayDialog
import com.melox.player.ui.component.OverlayDialogActions
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun rememberPlaylistImport(
    tracks: List<MusicTrack>,
    playlists: List<LocalPlaylist>,
    onImport: (String, List<MusicTrack>, LocalPlaylist?) -> Boolean,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<Pair<ImportedPlaylist, LocalPlaylist>?>(null) }
    var showConfirmation by remember { mutableStateOf(false) }
    val currentPlaylists by rememberUpdatedState(playlists)
    val currentOnImport by rememberUpdatedState(onImport)

    fun report(playlist: ImportedPlaylist) {
        showToast(
            context,
            context.resources.getString(
                R.string.playlist_import_result, playlist.tracks.size, playlist.ambiguousCount, playlist.missingCount,
            ),
            Toast.LENGTH_SHORT,
        )
    }

    fun import(playlist: ImportedPlaylist, replacing: LocalPlaylist? = null) {
        if (currentOnImport(playlist.name, playlist.tracks, replacing)) report(playlist)
        else showToast(context, R.string.playlist_import_failed, Toast.LENGTH_SHORT)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                val playlist = withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }
                        ?: uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
                        ?: error("Playlist file name is unavailable")
                    val directory = if (uri.authority == "com.android.externalstorage.documents" &&
                        DocumentsContract.isDocumentUri(context, uri)
                    ) {
                        val id = DocumentsContract.getDocumentId(uri)
                        val volume = id.substringBefore(':')
                        val root = if (volume.equals("primary", ignoreCase = true)) "/storage/emulated/0" else "/storage/$volume"
                        "$root/${id.substringAfter(':')}".substringBeforeLast('/')
                    } else null
                    checkNotNull(resolver.openInputStream(uri)).use { readPlaylistFile(it, name, tracks, directory) }
                }
                val existing = currentPlaylists.singleOrNull { it.name.equals(playlist.name, ignoreCase = true) }
                when {
                    playlist.referenceCount > 0 && playlist.tracks.isEmpty() -> report(playlist)
                    existing != null -> {
                        confirmation = playlist to existing
                        showConfirmation = true
                    }
                    else -> import(playlist)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showToast(context, R.string.playlist_import_failed, Toast.LENGTH_SHORT)
            } finally {
                busy = false
            }
        }
    }
    val (imported, existing) = confirmation ?: (null to null)
    OverlayDialog(
        show = showConfirmation,
        title = stringResource(R.string.playlist_import_replace_title),
        summary = if (imported != null && existing != null) {
            stringResource(R.string.playlist_import_replace_summary, existing.name, existing.entries.size, imported.tracks.size)
        } else null,
        onDismissRequest = { showConfirmation = false },
        onDismissFinished = { confirmation = null },
    ) {
        OverlayDialogActions(
            dismissText = stringResource(R.string.clear_queue_confirm_cancel),
            confirmText = stringResource(R.string.playlist_import_replace),
            onDismiss = { showConfirmation = false },
            confirmRole = GlassDialogButtonRole.Destructive,
            onConfirm = {
                if (showConfirmation && imported != null && existing != null) {
                    showConfirmation = false
                    import(imported, existing)
                }
            },
        )
    }

    return {
        if (!busy && !showConfirmation) runCatching { picker.launch(arrayOf("*/*")) }.onFailure {
            showToast(context, R.string.playlist_import_failed, Toast.LENGTH_SHORT)
        }
    }
}

@Composable
internal fun rememberPlaylistExport(
    playlistId: String,
    name: String,
    tracks: List<MusicTrack>,
): (PlaylistFileFormat) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingFormat by rememberSaveable(playlistId) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val format = pendingFormat?.let(PlaylistFileFormat::valueOf)
        pendingFormat = null
        if (result.resultCode != Activity.RESULT_OK || format == null) return@rememberLauncherForActivityResult
        val uri = result.data?.data
        busy = true
        scope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    val references = if (format == PlaylistFileFormat.TXT_DETAILS) emptyList() else tracks.map { track ->
                        playlistTrackPath(track) ?: track.contentUri.takeIf { it.startsWith("content://") }
                        ?: error("Song path is unavailable")
                    }
                    require(references.all { it.isNotBlank() && '\n' !in it && '\r' !in it })
                    checkNotNull(context.contentResolver.openOutputStream(checkNotNull(uri), "wt"))
                        .bufferedWriter(Charsets.UTF_8).use { writePlaylistFile(it, format, tracks, references) }
                }
                R.string.playlist_export_success
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                R.string.playlist_export_failed
            } finally {
                busy = false
            }
            showToast(context, message, Toast.LENGTH_SHORT)
        }
    }
    return { format ->
        if (!busy && pendingFormat == null) {
            pendingFormat = format.name
            val safeName = name.replace('/', '_').replace('\\', '_').replace('\n', ' ').replace('\r', ' ')
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(format.mimeType)
                .putExtra(Intent.EXTRA_TITLE, "$safeName.${format.extension}")
            runCatching { picker.launch(intent) }.onFailure {
                pendingFormat = null
                showToast(context, R.string.playlist_export_failed, Toast.LENGTH_SHORT)
            }
        }
    }
}
