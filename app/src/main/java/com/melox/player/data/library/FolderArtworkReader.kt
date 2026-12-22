package com.melox.player.data.library

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.LruCache
import androidx.core.net.toUri
import com.melox.player.data.repository.LocalMusicFolder
import com.melox.player.data.repository.customFolderScope
import com.melox.player.data.repository.isSupportedAudioDocument
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Locale

internal data class TrackArtworkRead<T>(val image: T?, val usedFolderLookup: Boolean)

/** Keep the same source ordering for library, player, widget and session artwork. */
internal fun <T : Any> readTrackArtwork(
    context: Context,
    contentUri: String,
    artistImage: Boolean = false,
    decode: (() -> InputStream) -> T?,
): TrackArtworkRead<T> {
    val embedded = readEmbeddedArtwork(context, contentUri, artistImage, decode)
    if (embedded != null || artistImage) return TrackArtworkRead(embedded, usedFolderLookup = false)
    val artwork = FolderArtworkReader.findCovers(context.contentResolver, contentUri).firstNotNullOfOrNull { cover ->
        runCatching {
            decode {
                context.contentResolver.openInputStream(cover) ?: throw IOException("Unable to open folder artwork")
            }
        }.getOrNull()
    }
    return TrackArtworkRead(artwork, usedFolderLookup = true)
}

internal fun folderArtworkCandidateNames(names: Collection<String>): List<String> =
    FOLDER_COVER_NAMES.mapNotNull { preferred ->
        names.singleOrNull { it.equals(preferred, ignoreCase = true) }
    }

internal fun canUseSharedFolderArtwork(albums: Sequence<Pair<String, String>?>): Boolean {
    val candidates = albums.iterator()
    if (!candidates.hasNext()) return false
    val first = candidates.next()
    if (!candidates.hasNext()) return true
    if (first == null) return false
    return candidates.asSequence().all { it == first }
}

private val FOLDER_COVER_NAMES = listOf(
    "cover.jpg", "cover.jpeg", "cover.png", "cover.webp",
    "folder.jpg", "folder.jpeg", "folder.png", "folder.webp",
    "front.jpg", "front.jpeg", "front.png", "front.webp",
)

private object FolderArtworkReader {
    private const val FOLDER_CACHE_TTL_MS = 30_000L

    private data class FileEntry(val uri: Uri, val name: String, val audio: Boolean)
    private data class Source(val directory: File, val audioName: String, val tree: Uri? = null)
    private data class AlbumFiles(val audioNames: Set<String>, val covers: List<Uri>, val verifiedAt: Long)

    private val verifiedFolders = LruCache<Pair<File, Uri?>, AlbumFiles>(96)

    fun findCovers(resolver: ContentResolver, contentUri: String): List<Uri> {
        return try {
            val source = locateSource(resolver, contentUri.toUri()) ?: return emptyList()
            val key = source.directory to source.tree
            val now = SystemClock.elapsedRealtime()
            val files = verifiedFolders.get(key)?.takeIf { now - it.verifiedAt < FOLDER_CACHE_TTL_MS }
                ?: inspectFolder(resolver, source, now).also { verifiedFolders.put(key, it) }
            files.covers.takeIf { source.audioName in files.audioNames }.orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun locateSource(resolver: ContentResolver, uri: Uri): Source? {
        val sdk = Build.VERSION.SDK_INT
        val source = if (uri.authority == "com.android.externalstorage.documents") {
            val id = DocumentsContract.getDocumentId(uri)
            val volume = id.substringBefore(':')
            val relative = id.substringAfter(':', "")
            val root = if (volume.equals("primary", ignoreCase = true)) "/storage/emulated/0" else "/storage/$volume"
            val file = File(root, relative)
            if (relative.isBlank() || relative.split('/').any { it == ".." || it == "." }) return null
            val directory = file.parentFile ?: return null
            Source(directory, file.name, uri.takeIf(DocumentsContract::isTreeUri))
        } else when {
            uri.scheme == ContentResolver.SCHEME_FILE -> {
                val file = uri.path?.let(::File) ?: return null
                Source(file.parentFile ?: return null, file.name)
            }
            uri.authority == MediaStore.AUTHORITY -> locateMediaSource(resolver, uri)
            else -> null
        } ?: return null
        if (source.tree != null) return source
        val folder = LocalMusicFolder.fromPath(source.directory.absolutePath, sdk) ?: return source
        val grant = resolver.persistedUriPermissions.firstOrNull { permission ->
            permission.isReadPermission &&
                customFolderScope(permission.uri.toString())?.let(folder::isWithin) == true
        }
        return source.copy(tree = grant?.uri)
    }

    @Suppress("DEPRECATION")
    private fun locateMediaSource(resolver: ContentResolver, uri: Uri): Source? {
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val pathColumn = if (modern) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA
        return resolver.query(uri, arrayOf(pathColumn, MediaStore.Audio.Media.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val path = cursor.getString(0) ?: return@use null
                val audioName = cursor.getString(1) ?: return@use null
                val directory = if (modern) {
                    val volume = uri.pathSegments.firstOrNull() ?: return@use null
                    val root = when (volume) {
                        "external", "external_primary" -> "/storage/emulated/0"
                        "internal" -> return@use null
                        else -> "/storage/${volume.uppercase(Locale.ROOT)}"
                    }
                    File(root, path.trim('/'))
                } else {
                    File(path).parentFile ?: return@use null
                }
                Source(directory, audioName)
            }
    }

    private fun inspectFolder(resolver: ContentResolver, source: Source, now: Long): AlbumFiles {
        val entries = if (source.tree != null) readGrantedFiles(resolver, source) else readLocalFiles(source.directory)
        val audio = entries.filter(FileEntry::audio)
        val names = audio.mapTo(HashSet(), FileEntry::name)
        val images = entries.filterNot(FileEntry::audio).groupBy(FileEntry::name)
        val candidates = folderArtworkCandidateNames(images.keys).mapNotNull { name ->
            images[name]?.singleOrNull()?.uri
        }
        if (candidates.isEmpty() || audio.isEmpty()) return AlbumFiles(names, emptyList(), now)
        val reader = AudioPropertiesReader(resolver)
        val safeToShare = audio.size == 1 || canUseSharedFolderArtwork(audio.asSequence().map {
            reader.readTags(it.uri.toString()).sharedAlbum()
        })
        return AlbumFiles(names, candidates.takeIf { safeToShare }.orEmpty(), now)
    }

    private fun readGrantedFiles(resolver: ContentResolver, source: Source): List<FileEntry> {
        val tree = checkNotNull(source.tree)
        val folder = LocalMusicFolder.fromPath(source.directory.absolutePath, Build.VERSION.SDK_INT) ?: return emptyList()
        val id = folder.documentId
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
        val cursor = resolver.query(
            children, arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            ), null, null, null,
        ) ?: throw IOException("Unable to read artwork folder")
        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    val name = it.getString(1) ?: continue
                    val mime = it.getString(2)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0) ?: continue)
                    add(FileEntry(uri, name, isSupportedAudioDocument(name, mime)))
                }
            }
        }
    }

    private fun readLocalFiles(directory: File): List<FileEntry> {
        val parent = directory.canonicalFile
        return parent.listFiles().orEmpty().mapNotNull { file ->
            if (!file.isFile || file.canonicalFile.parentFile != parent) return@mapNotNull null
            FileEntry(Uri.fromFile(file), file.name, isSupportedAudioDocument(file.name, null))
        }
    }

    private fun LocalAudioTags?.sharedAlbum(): Pair<String, String>? {
        val tags = this ?: return null
        val album = tags.album?.takeIf(String::isNotBlank) ?: return null
        val artist = tags.albumArtist?.takeIf(String::isNotBlank) ?: tags.artist?.takeIf(String::isNotBlank) ?: return null
        return album.lowercase(Locale.ROOT) to artist.lowercase(Locale.ROOT)
    }
}
