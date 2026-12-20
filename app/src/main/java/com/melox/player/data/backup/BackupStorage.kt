package com.melox.player.data.backup

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.AtomicFile
import androidx.core.net.toUri
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal const val BACKUP_MIME_TYPE = "application/zip"

internal class BackupStorage(context: Context) {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val preferences = appContext.getSharedPreferences("backup_location", Context.MODE_PRIVATE)

    fun location(): BackupLocation {
        val uri = preferences.getString("tree", null)?.toUri()
        return BackupLocation(uri, preferences.getString("name", null).takeIf { uri != null })
    }

    fun requireLocation(location: BackupLocation) {
        val tree = location.tree ?: return
        try {
            if (resolver.persistedUriPermissions.none { it.uri == tree && it.isReadPermission && it.isWritePermission }) {
                throw IOException("The backup folder grant is unavailable")
            }
            folderName(tree)
        } catch (failure: Exception) {
            throw BackupLocationUnavailableException(failure)
        }
    }

    private fun folderName(tree: Uri): String {
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_FLAGS)
        return resolver.query(BackupLocation.document(tree), columns, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst() || cursor.getInt(1) and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE == 0) {
                throw IOException("The backup folder is read-only")
            }
            cursor.getString(0)
        } ?: throw IOException("The backup folder is unavailable")
    }

    fun setLocation(tree: Uri?): BackupLocation {
        val name = tree?.let {
            val label = folderName(it)
            resolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            if (it.authority == "com.android.externalstorage.documents") {
                DocumentsContract.getTreeDocumentId(it)
            } else label
        }
        if (!preferences.edit().putString("tree", tree?.toString()).putString("name", name).commit()) {
            throw IOException("Could not save the backup folder")
        }
        return BackupLocation(tree, name)
    }

    fun save(archive: File, location: BackupLocation) {
        val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss", Locale.ROOT))
        val name = "Melox-backup-$timestamp-${UUID.randomUUID().toString().take(8)}.zip"
        val tree = location.tree
        if (tree != null) {
            try {
                val uri = DocumentsContract.createDocument(resolver, BackupLocation.document(tree), BACKUP_MIME_TYPE, name)
                    ?: throw IOException("Could not create backup document")
                try {
                    copyToDocument(archive, uri)
                } catch (failure: Exception) {
                    runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                    throw failure
                }
            } catch (failure: Exception) {
                requireLocation(location)
                throw failure
            }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, BACKUP_MIME_TYPE)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Melox/")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val downloads = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(downloads, values)
                ?: throw IOException("Could not create a backup in Downloads")
            try {
                copyToDocument(archive, uri)
                val published = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                if (resolver.update(uri, published, null, null) != 1) {
                    throw IOException("Could not publish the backup")
                }
            } catch (failure: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw failure
            }
        } else {
            @Suppress("DEPRECATION")
            val folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).resolve("Melox")
            if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Could not create the backup folder")
            val target = AtomicFile(folder.resolve(name))
            val output = target.startWrite()
            try {
                archive.inputStream().use { it.copyTo(output) }
                target.finishWrite(output)
            } catch (failure: Exception) {
                target.failWrite(output)
                throw failure
            }
        }
    }

    private fun copyToDocument(archive: File, uri: Uri) {
        val output = resolver.openOutputStream(uri, "w") ?: throw IOException("Could not open backup document")
        output.use { archive.inputStream().use { input -> input.copyTo(it) } }
    }
}

internal data class BackupLocation(val tree: Uri?, val name: String?) {
    fun pickerStart(includeCustom: Boolean = true): Uri = tree?.takeIf { includeCustom }?.let(::document) ?: DocumentsContract.buildDocumentUri(
        "com.android.externalstorage.documents",
        "primary:${Environment.DIRECTORY_DOWNLOADS}/Melox",
    )

    companion object {
        fun document(tree: Uri): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    }
}

internal class BackupLocationUnavailableException(cause: Throwable? = null) : IOException("The backup folder is unavailable", cause)
