package com.melox.player.data.backup

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.net.toUri
import com.melox.player.model.MusicTrack
import java.io.File
import java.nio.file.Files
import java.util.UUID

/** The old provider ID is retained as provenance and is never used as a cross-device lookup key. */
internal class BackupSongs(tracks: List<MusicTrack>) {
    private val byUri = tracks.associateBy(MusicTrack::contentUri)
    private val identified = tracks.mapNotNull { track -> track.fileIdentity()?.let { it to track } }
    private val byFile = identified.groupBy({ it.first }, { it.second })
    private val byNameAndSize = identified.groupBy({ it.first.withoutFolder() }, { it.second })
    private val bySizeAndDuration = identified.groupBy({ it.first.size to it.first.duration }, { it.second })

    fun export(uri: String, title: String? = null, artist: String? = null, album: String? = null): String {
        if (isUnmatchedBackupSong(uri)) return uri
        val track = byUri[uri]?.takeIf { title == null || it.matchesTags(title, artist, album) }
        val identity = if (title == null) null else BackupSongTags(title, artist, album)
        return portableSongUri(uri, track, identity)
    }

    fun resolve(uri: String, snapshot: MusicTrack? = null, tags: BackupSongTags? = null): MusicTrack? {
        val file = fileIdentity(uri, snapshot) ?: return null
        return candidates(file, tags ?: snapshot?.backupTags())?.singleOrNull()
    }

    fun hasMatchingFile(uri: String, snapshot: MusicTrack?, tags: BackupSongTags?): Boolean {
        val file = fileIdentity(uri, snapshot) ?: return false
        return !candidates(file, tags ?: snapshot?.backupTags()).isNullOrEmpty()
    }

    private fun candidates(file: BackupFileIdentity, tags: BackupSongTags?): List<MusicTrack>? {
        byFile[file]?.let { return it }
        val sameName = byNameAndSize[file.withoutFolder()]
        if (tags == null) return sameName
        sameName?.filter(tags::matches)?.takeIf(List<MusicTrack>::isNotEmpty)?.let { return it }

        // A rename drops the file-name check, so require identifying audio tags as well.
        if (tags.artist.isNullOrBlank() && tags.album.isNullOrBlank()) return null
        return bySizeAndDuration[file.size to file.duration]?.filter(tags::matches)
    }

    private fun fileIdentity(uri: String, snapshot: MusicTrack?): BackupFileIdentity? =
        if (isUnmatchedBackupSong(uri)) uri.toUri().fileIdentity() ?: snapshot?.fileIdentity()
        else snapshot?.fileIdentity()
}

internal fun isUnmatchedBackupSong(uri: String): Boolean = uri.startsWith("melox-missing:")

internal fun originalSongUri(uri: String): String {
    if (!isUnmatchedBackupSong(uri)) return uri
    val parsed = uri.toUri()
    return if (parsed.isHierarchical) parsed.getQueryParameter("source") ?: uri else uri
}

internal data class BackupSongTags(val title: String, val artist: String?, val album: String?) {
    fun matches(track: MusicTrack): Boolean = track.matchesTags(title, artist, album)
}

private fun MusicTrack.backupTags(): BackupSongTags? =
    title?.takeIf(String::isNotBlank)?.let { BackupSongTags(it, artist, album) }

internal fun portableSongUri(uri: String, track: MusicTrack? = null, tags: BackupSongTags? = null): String {
    if (isUnmatchedBackupSong(uri)) return uri
    val builder = Uri.Builder().scheme("melox-missing").authority("song")
        .appendQueryParameter("source", uri)
    val file = track?.fileIdentity()
    if (file != null) {
        builder.appendQueryParameter("folder", file.folder)
            .appendQueryParameter("name", file.name)
            .appendQueryParameter("size", file.size.toString())
            .appendQueryParameter("time", file.duration.toString())
    } else if (tags != null) {
        val data = listOf(tags.title, tags.artist, tags.album).joinToString("\u0000")
        builder.appendQueryParameter("tags", UUID.nameUUIDFromBytes(data.encodeToByteArray()).toString())
    }
    return builder.build().toString()
}

private data class BackupFileIdentity(val folder: String, val name: String, val size: Long, val duration: Long) {
    fun withoutFolder(): BackupFileIdentity = copy(folder = "")
}

private fun MusicTrack.fileIdentity(): BackupFileIdentity? {
    val folder = folderPath ?: return null
    val name = fileName?.takeIf(String::isNotBlank) ?: return null
    if (fileSizeBytes <= 0L || durationMs <= 0L) return null
    val relativeFolder = folder.trim('/').let {
        when {
            it.startsWith("storage/emulated/") -> it.split('/', limit = 4).getOrNull(3).orEmpty()
            it.startsWith("storage/") -> it.split('/', limit = 3).getOrNull(2).orEmpty()
            it == "sdcard" || it.startsWith("sdcard/") -> it.removePrefix("sdcard").trimStart('/')
            else -> it
        }
    }
    return BackupFileIdentity(relativeFolder, name, fileSizeBytes, durationMs)
}

private fun Uri.fileIdentity(): BackupFileIdentity? {
    if (!isHierarchical || authority != "song") return null
    return BackupFileIdentity(
        getQueryParameter("folder") ?: return null,
        getQueryParameter("name") ?: return null,
        getQueryParameter("size")?.toLongOrNull() ?: return null,
        getQueryParameter("time")?.toLongOrNull() ?: return null,
    )
}

internal fun MusicTrack.matchesTags(title: String, artist: String?, album: String?): Boolean =
    this.title == title && this.artist == artist && this.album == album

/**
 * A missing index entry is only evidence on a mounted, readable volume. Unmatched imports
 * require a file identity and a complete scan of the relevant local collections.
 */
internal fun isMissingBackupSong(
    context: Context,
    uriString: String,
    songs: BackupSongs,
    completeScan: Boolean,
    snapshot: MusicTrack? = null,
    tags: BackupSongTags? = null,
): Boolean {
    if (songs.hasMatchingFile(uriString, snapshot, tags)) return false
    val portable = isUnmatchedBackupSong(uriString)
    val reference = uriString.toUri()
    val portableFile = if (portable) reference.fileIdentity() ?: snapshot?.fileIdentity() else null
    val uri = if (portable) {
        if (!completeScan || !reference.isHierarchical || portableFile == null) return false
        reference.getQueryParameter("source")?.let(String::toUri) ?: return false
    } else reference
    if (uri.scheme != "content") return false
    val resolver = context.contentResolver
    return runCatching {
        when (uri.authority) {
            MediaStore.AUTHORITY -> {
                val volume = uri.pathSegments.firstOrNull() ?: return false
                val primary = volume == "external" || volume == "external_primary"
                val mounted = if (primary) Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED
                else Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && volume in MediaStore.getExternalVolumeNames(context)
                if (!mounted || uri.pathSegments.getOrNull(1) != "audio" ||
                    uri.pathSegments.getOrNull(2) != "media" || uri.lastPathSegment?.toLongOrNull() == null
                ) return false
                if (portable) {
                    val file = portableFile ?: return false
                    val root = storageRoot(context, volume) ?: return false
                    storageFileIsMissing(root, file.folder, file.name)
                } else resolver.query(uri, arrayOf("_id"), null, null, null)
                    ?.use { cursor -> !cursor.moveToFirst() } == true
            }
            "com.android.externalstorage.documents" -> {
                if (!DocumentsContract.isDocumentUri(context, uri)) return false
                val documentId = DocumentsContract.getDocumentId(uri)
                val volume = documentId.substringBefore(':')
                val relative = documentId.substringAfter(':', missingDelimiterValue = "")
                if (relative.isBlank()) return false
                val root = storageRoot(context, volume)
                if (portable) {
                    val file = portableFile ?: return false
                    return root != null && storageFileIsMissing(root, file.folder, file.name)
                }
                val treeId = DocumentsContract.getTreeDocumentId(uri)
                val tree = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", treeId)
                if (resolver.persistedUriPermissions.none { it.uri == tree && it.isReadPermission }) return false
                val folder = relative.substringBeforeLast('/', missingDelimiterValue = "")
                val name = relative.substringAfterLast('/')
                if (root != null && storageFileIsMissing(root, folder, name)) return true
                if (root == null && (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                        MediaStore.getExternalVolumeNames(context).none { it.equals(volume, ignoreCase = true) })
                ) return false
                resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
                    ?.use { cursor -> !cursor.moveToFirst() } == true
            }
            else -> false
        }
    }.getOrDefault(false)
}

private fun storageRoot(context: Context, volume: String): File? {
    if (volume.equals("primary", ignoreCase = true) || volume == "external" || volume == "external_primary") {
        if (Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED) return null
        @Suppress("DEPRECATION")
        return Environment.getExternalStorageDirectory()
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    return context.getSystemService(StorageManager::class.java)?.storageVolumes?.firstOrNull {
        it.uuid.equals(volume, ignoreCase = true) && it.state == Environment.MEDIA_MOUNTED
    }?.directory
}

private fun storageFileIsMissing(root: File, folder: String, fileName: String): Boolean {
    val directories = folder.split('/').filter(String::isNotEmpty)
    if (directories.any { it == "." || it == ".." } ||
        fileName.isBlank() || fileName == "." || fileName == ".." || '/' in fileName
    ) return false
    val parent = directories.fold(root) { directory, name -> File(directory, name) }
    return Files.notExists(parent.resolve(fileName).toPath()) && Files.isReadable(root.toPath())
}
