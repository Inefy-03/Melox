package com.melox.player.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.AtomicFile
import android.util.Log
import androidx.core.net.toUri
import com.melox.player.data.playback.ListeningStatisticsStore
import com.melox.player.data.repository.PlaylistRepository
import com.melox.player.data.repository.SettingsRepository
import com.melox.player.model.AppSettings
import com.melox.player.model.LocalPlaylist
import com.melox.player.model.MusicTrack
import com.melox.player.ui.locale.AppLanguage
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal const val RESTORE_JOURNAL_DIRECTORY = "pending-local-restore"

internal class BackupRollbackException(cause: Throwable) : IOException("Could not roll back the restore", cause)

internal data class RestorePreview(val scopes: Set<BackupScope>, val folders: Set<String>)
internal data class RestoredBackup(
    val playlists: List<LocalPlaylist>?,
    val settings: AppSettings?,
    val language: AppLanguage?,
    val unmatchedSongs: Int,
)
internal data class MissingSongs(val playlistEntries: Set<Pair<String, String>>, val history: Set<String>) {
    val isEmpty: Boolean get() = playlistEntries.isEmpty() && history.isEmpty()
}

internal class BackupRepository(
    context: Context,
    private val playlistRepository: PlaylistRepository,
    private val settingsRepository: SettingsRepository,
    private val listeningStatistics: () -> ListeningStatisticsStore,
) {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val storage = BackupStorage(appContext)
    private val journal = appContext.noBackupFilesDir.resolve(RESTORE_JOURNAL_DIRECTORY)

    fun location(): BackupLocation = storage.location()

    var autoBackupEnabled: Boolean
        get() = storage.autoBackupEnabled
        set(value) { storage.autoBackupEnabled = value }

    fun autoBackupDue(): Boolean = storage.autoBackupDue()

    suspend fun checkLocation(location: BackupLocation) = withContext(Dispatchers.IO) {
        storage.requireLocation(location)
    }

    suspend fun isLocationAvailable(location: BackupLocation): Boolean = try {
        checkLocation(location)
        true
    } catch (_: BackupLocationUnavailableException) {
        false
    }

    suspend fun setLocation(tree: Uri?): BackupLocation = withContext(Dispatchers.IO) {
        storage.setLocation(tree)
    }

    suspend fun save(
        playlists: List<LocalPlaylist>,
        tracks: List<MusicTrack>,
        language: AppLanguage,
        location: BackupLocation,
        automatic: Boolean = false,
    ) = withWorkingDirectory { workspace ->
        storage.requireLocation(location)
        val songs = BackupSongs(tracks)
        val payload = workspace.resolve("payload").apply { mkdir() }
        playlistRepository.writeBackup(payload, playlists)
        settingsRepository.writePlaylistSortBackup(payload, playlists.mapTo(HashSet(), LocalPlaylist::id))
        listeningStatistics().writeBackup(payload.resolve(BackupArchive.LISTENING), songs::export)
        settingsRepository.writeBackup(payload) { songs.export(it) }
        payload.resolve(BackupArchive.LANGUAGE).writeText(language.languageTag)
        val archive = workspace.resolve("backup.zip")
        BackupArchive.write(payload, archive)
        storage.save(archive, location, automatic)
    }

    suspend fun preview(uri: Uri): RestorePreview = withWorkingDirectory { workspace ->
        val scopes = extract(uri, workspace, null)
        val folders = if (BackupScope.SETTINGS in scopes) {
            readPayload { settingsRepository.unavailableFolders(settingsRepository.readBackup(workspace)) }
        } else emptySet()
        RestorePreview(scopes, folders)
    }

    fun grantFolder(uri: Uri) {
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    suspend fun restore(
        scope: BackupScope,
        uri: Uri,
        currentPlaylists: List<LocalPlaylist>,
        tracks: List<MusicTrack>,
        folderReplacements: Map<String, String>,
    ): RestoredBackup = withWorkingDirectory { workspace ->
        val incoming = workspace.resolve("incoming").apply { mkdir() }
        extract(uri, incoming, scope)
        val original = if (scope.includes(BackupScope.PLAYLISTS)) readPayload { playlistRepository.readBackup(incoming) } else null
        val legacySnapshots = original.orEmpty().flatMap { it.entries }.map { it.trackSnapshot }
            .groupBy(MusicTrack::contentUri)
        val songs = BackupSongs(tracks)
        val unmatched = HashSet<String>()
        val historyResolutions = HashMap<Pair<String, BackupSongTags>, String>()
        val playlists = original?.map { playlist ->
            val used = HashSet<String>()
            playlist.copy(entries = playlist.entries.map { entry ->
                val track = entry.trackSnapshot
                val match = songs.resolve(track.contentUri, track)
                val resolved = if (match != null && used.add(match.contentUri)) match else {
                    unmatched += originalSongUri(track.contentUri)
                    val unavailable = portableSongUri(track.contentUri)
                    val uri = if (used.add(unavailable)) unavailable else {
                        val distinct = unavailable.toUri().buildUpon().appendQueryParameter("entry", entry.id).build().toString()
                        used.add(distinct)
                        distinct
                    }
                    track.copy(contentUri = uri)
                }
                entry.copy(trackSnapshot = resolved)
            })
        }
        val playlistIds = playlists.orEmpty().mapTo(HashSet(), LocalPlaylist::id)
        val sorts = if (playlists != null) {
            readPayload { settingsRepository.readPlaylistSortBackup(incoming, playlistIds) }
        } else null
        val settings = if (scope.includes(BackupScope.SETTINGS)) {
            val raw = readPayload { settingsRepository.readBackup(incoming) }
            settingsRepository.prepareBackupSettings(
                raw, settingsRepository.loadSettings(), folderReplacements,
                resolveSong = { old ->
                    val snapshot = legacySnapshots[old]?.distinct()?.singleOrNull()
                    songs.resolve(old, snapshot)?.contentUri ?: portableSongUri(old, snapshot)
                },
                restorePlaylists = playlists != null,
                playlistSorts = sorts,
            )
        } else null
        val history = incoming.resolve(BackupArchive.LISTENING)
        if (scope.includes(BackupScope.LISTENING)) listeningStatistics().validateBackup(history)
        val language = settings?.let { readLanguage(incoming.resolve(BackupArchive.LANGUAGE)) }

        val apply: suspend (File) -> RestoredBackup = { previous ->
            if (playlists != null) {
                playlistRepository.replaceFromBackup(incoming, playlists)
                if (settings == null && sorts != null) settingsRepository.replacePlaylistSorts(sorts)
            }
            if (scope.includes(BackupScope.LISTENING)) {
                listeningStatistics().replaceFromBackup(history, beforeReplace = previous.resolve(BackupArchive.LISTENING)) { old, title, artist, album ->
                    val tags = BackupSongTags(title, artist, album)
                    historyResolutions.getOrPut(old to tags) {
                        val legacy = legacySnapshots[old].orEmpty()
                            .filter { it.matchesTags(title, artist, album) }.distinct().singleOrNull()
                        songs.resolve(old, legacy, tags)?.contentUri ?: portableSongUri(old, legacy, tags).also {
                            unmatched += originalSongUri(old)
                        }
                    }
                }
            }
            val restoredSettings = settings?.let { settingsRepository.replaceFromBackup(incoming, it) }
            RestoredBackup(playlists, restoredSettings, language, unmatched.size)
        }
        val restore = suspend {
            transaction(currentPlaylists, playlists != null, settings != null || sorts != null, language, apply)
        }
        val result = if (settings != null) settingsRepository.withFrozenPlaybackExclusions(restore) else restore()
        if (playlists != null) deleteObsoleteCovers(currentPlaylists, playlists)
        result
    }

    suspend fun findMissingSongs(
        playlists: List<LocalPlaylist>,
        tracks: List<MusicTrack>,
        completeScan: Boolean,
    ): MissingSongs = withContext(Dispatchers.IO) {
        val songs = BackupSongs(tracks)
        val known = tracks.mapTo(HashSet(), MusicTrack::contentUri)
        val playlistEntries = buildSet {
            for (playlist in playlists) for (entry in playlist.entries) {
                val uri = entry.trackSnapshot.contentUri
                if (uri !in known && isMissingBackupSong(appContext, uri, songs, completeScan, entry.trackSnapshot)) add(playlist.id to entry.id)
            }
        }
        val history = listeningStatistics().songReferences().entries.filter { (uri, tags) ->
            uri !in known && tags.all { isMissingBackupSong(appContext, uri, songs, completeScan, tags = it) }
        }.mapTo(HashSet()) { it.key }
        MissingSongs(playlistEntries, history)
    }

    suspend fun clearMissingSongs(current: List<LocalPlaylist>, missing: MissingSongs): List<LocalPlaylist> =
        withWorkingDirectory { workspace ->
            val updated = current.map { playlist ->
                playlist.copy(entries = playlist.entries.filterNot { (playlist.id to it.id) in missing.playlistEntries })
            }
            transaction(current, updated != current, saveSettings = false, language = null) { previous ->
                if (updated != current) playlistRepository.save(updated)
                if (missing.history.isNotEmpty()) {
                    listeningStatistics().removeSongs(missing.history, previous.resolve(BackupArchive.LISTENING))
                }
                updated
            }
        }

    /** Runs before the first Activity or playback service opens the stores. */
    suspend fun recoverInterruptedRestore(): AppLanguage? = withContext(Dispatchers.IO) {
        if (!journal.isDirectory) return@withContext null
        if (!journal.resolve("committed").isFile) {
            rollback(journal)
            discardJournal()
            return@withContext null
        }
        journal.resolve(BackupArchive.LANGUAGE).takeIf(File::isFile)?.let(::readLanguage)
            ?: run {
                discardJournal()
                null
            }
    }

    suspend fun finishRestoreLanguage() = withContext(Dispatchers.IO) { cleanCommittedJournal() }

    private fun cleanCommittedJournal() {
        try {
            discardJournal()
        } catch (failure: IOException) {
            Log.w("MeloxBackup", "Committed restore journal will be cleaned on startup", failure)
        }
    }

    private fun discardJournal() {
        val discarded = journal.resolveSibling("finished-local-restore")
        discarded.deleteRecursively()
        if (!journal.renameTo(discarded)) throw IOException("Could not close restore journal")
        discarded.deleteRecursively()
    }

    private suspend fun <T> transaction(
        current: List<LocalPlaylist>,
        savePlaylists: Boolean,
        saveSettings: Boolean,
        language: AppLanguage?,
        apply: suspend (File) -> T,
    ): T = withContext(NonCancellable) {
        if (journal.exists()) throw IOException("Previous restore requires recovery")
        val staged = Files.createTempDirectory(journal.parentFile!!.toPath(), "local-restore-").toFile()
        try {
            if (savePlaylists) playlistRepository.writeBackup(staged, current)
            if (saveSettings) settingsRepository.writeBackup(staged)
            if (language != null) staged.resolve(BackupArchive.LANGUAGE).writeText(language.languageTag)
            if (!staged.renameTo(journal)) throw IOException("Could not prepare restore journal")
        } finally {
            staged.deleteRecursively()
        }
        try {
            val result = apply(journal)
            val marker = AtomicFile(journal.resolve("committed"))
            val output = marker.startWrite()
            try {
                output.write(1)
                marker.finishWrite(output)
                if (!marker.baseFile.isFile) throw IOException("Could not commit restore")
            } catch (failure: Exception) {
                marker.failWrite(output)
                throw failure
            }
            result
        } catch (failure: Exception) {
            try {
                rollback(journal)
                discardJournal()
            } catch (rollbackFailure: Exception) {
                failure.addSuppressed(rollbackFailure)
                throw BackupRollbackException(failure)
            }
            throw failure
        }.also {
            if (language == null) cleanCommittedJournal()
        }
    }

    private suspend fun rollback(directory: File) {
        if (directory.resolve(BackupArchive.PLAYLISTS).isFile) {
            playlistRepository.replaceFromBackup(directory, playlistRepository.readBackup(directory))
        }
        if (directory.resolve(BackupArchive.SETTINGS).isFile) {
            settingsRepository.replaceFromBackup(directory, settingsRepository.readBackup(directory))
        }
        val history = directory.resolve(BackupArchive.LISTENING)
        if (history.isFile) listeningStatistics().replaceFromBackup(history)
    }

    private fun readLanguage(file: File): AppLanguage {
        val tag = file.readText()
        return AppLanguage.entries.firstOrNull { it.languageTag == tag } ?: throw InvalidBackupException()
    }

    private suspend fun deleteObsoleteCovers(previous: List<LocalPlaylist>, current: List<LocalPlaylist>) {
        val remaining = current.mapTo(HashSet(), LocalPlaylist::id)
        for (playlist in previous) {
            if (playlist.id !in remaining) runCatching { playlistRepository.deleteCustomCover(playlist.id) }
        }
    }

    private fun extract(uri: Uri, directory: File, scope: BackupScope?): Set<BackupScope> {
        val archive = directory.resolve("incoming.zip")
        val input = resolver.openInputStream(uri) ?: throw IOException("Could not open backup")
        try {
            return input.use { BackupArchive.read(it, archive, directory, scope) }
        } finally {
            archive.delete()
        }
    }

    private suspend fun <T> withWorkingDirectory(action: suspend (File) -> T): T = withContext(Dispatchers.IO) {
        val workspace = Files.createTempDirectory(appContext.cacheDir.toPath(), "melox-backup-").toFile()
        try {
            action(workspace)
        } finally {
            workspace.deleteRecursively()
        }
    }

    private suspend fun <T> readPayload(read: suspend () -> T): T = try {
        read()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (failure: Exception) {
        throw InvalidBackupException(failure)
    }
}
