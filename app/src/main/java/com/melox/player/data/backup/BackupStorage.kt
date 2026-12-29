package com.melox.player.data.backup

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.AtomicFile
import android.util.Log
import androidx.core.net.toUri
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal const val BACKUP_MIME_TYPE = "application/zip"
private const val DEFAULT_BACKUP_SUBFOLDER = "Melox"
private val defaultBackupPath = "${Environment.DIRECTORY_DOCUMENTS}/$DEFAULT_BACKUP_SUBFOLDER"

internal class BackupStorage(context: Context) {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val preferences = appContext.getSharedPreferences("backup_location", Context.MODE_PRIVATE)

    var autoBackupEnabled: Boolean
        get() = preferences.getBoolean("auto_backup", false)
        set(value) = preferences.edit().putBoolean("auto_backup", value).apply()

    fun autoBackupDue(): Boolean = autoBackupEnabled &&
        preferences.getString("auto_backup_date", null) != LocalDate.now().toString()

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

    @Synchronized
    fun save(archive: File, location: BackupLocation, automatic: Boolean) {
        if (automatic && !autoBackupDue()) return
        val now = LocalDateTime.now()
        val timestamp = now.format(DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss", Locale.ROOT))
        val kind = if (automatic) "AutoBackup" else "Backup"
        val name = "Melox-$kind-$timestamp-${UUID.randomUUID().toString().take(8)}.zip"
        val saved = writeArchive(archive, location, name)
        if (!automatic) return

        // Track only files created by this installation, scoped to the selected folder.
        val prefix = "auto_file:${location.tree ?: defaultBackupPath}:"
        val previous = preferences.all.filterKeys { it.startsWith(prefix) }
        val recorded = preferences.edit()
            .putString(prefix + name, saved.toString())
            .putString("auto_backup_date", now.toLocalDate().toString())
            .commit()
        if (!recorded) throw IOException("Could not record automatic backup")

        // Publish first. A failed cleanup is retried after the next successful backup.
        for ((key, value) in previous) {
            val uri = (value as? String)?.toUri() ?: continue
            try {
                if (uri != saved) removePreviousBackup(uri, key.removePrefix(prefix), location)
                preferences.edit().remove(key).apply()
            } catch (failure: Exception) {
                Log.w("MeloxBackup", "Could not remove previous automatic backup", failure)
            }
        }
    }

    private fun removePreviousBackup(uri: Uri, name: String, location: BackupLocation) {
        if (uri.scheme == "file") {
            val file = File(requireNotNull(uri.path))
            if (file.name == name && file.exists() && !file.delete()) throw IOException("Could not delete backup")
            return
        }
        // A provider may reuse an ID or the user may have renamed the previous file.
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME)
        val matches = resolver.query(uri, columns, null, null, null)?.use {
            it.moveToFirst() && it.getString(0) == name
        } ?: throw IOException("Could not query previous backup")
        if (!matches) return
        val removed = if (location.tree != null) {
            DocumentsContract.deleteDocument(resolver, uri)
        } else {
            resolver.delete(uri, null, null) == 1
        }
        if (!removed) throw IOException("Could not delete previous backup")
    }

    private fun writeArchive(archive: File, location: BackupLocation, name: String): Uri {
        val tree = location.tree
        if (tree != null) {
            try {
                val uri = DocumentsContract.createDocument(resolver, BackupLocation.document(tree), BACKUP_MIME_TYPE, name)
                    ?: throw IOException("Could not create backup document")
                try {
                    copyToDocument(archive, uri)
                    return uri
                } catch (failure: Exception) {
                    runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                    throw failure
                }
            } catch (failure: Exception) {
                requireLocation(location)
                throw failure
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, BACKUP_MIME_TYPE)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$defaultBackupPath/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(files, values)
                ?: throw IOException("Could not create a backup in $defaultBackupPath")
            try {
                copyToDocument(archive, uri)
                val published = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                if (resolver.update(uri, published, null, null) != 1) {
                    throw IOException("Could not publish the backup")
                }
                return uri
            } catch (failure: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw failure
            }
        } else {
            @Suppress("DEPRECATION")
            val folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                .resolve(DEFAULT_BACKUP_SUBFOLDER)
            if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Could not create the backup folder")
            val target = AtomicFile(folder.resolve(name))
            val output = target.startWrite()
            try {
                archive.inputStream().use { it.copyTo(output) }
                target.finishWrite(output)
                if (target.baseFile.length() != archive.length()) throw IOException("Incomplete backup")
                return Uri.fromFile(target.baseFile)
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
        "primary:$defaultBackupPath",
    )

    companion object {
        fun document(tree: Uri): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    }
}

internal class BackupLocationUnavailableException(cause: Throwable? = null) : IOException("The backup folder is unavailable", cause)
