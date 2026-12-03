package com.melox.player.data.backup

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

internal enum class BackupScope(internal val requiredEntries: Set<String>) {
    PLAYLISTS(setOf(BackupArchive.PLAYLISTS)),
    LISTENING(setOf(BackupArchive.LISTENING)),
    SETTINGS(setOf(BackupArchive.SETTINGS, BackupArchive.LANGUAGE)),
    ALL(PLAYLISTS.requiredEntries + LISTENING.requiredEntries + SETTINGS.requiredEntries);

    fun includes(scope: BackupScope): Boolean = this == ALL || this == scope
}

internal class InvalidBackupException(cause: Throwable? = null) : IOException("Invalid Melox backup", cause)
internal class MissingBackupDataException : IOException("The backup is missing the selected data")

internal object BackupArchive {
    const val PLAYLISTS = "playlists.bin"
    const val COVERS = "playlist-covers"
    const val PLAYLIST_SORT = "playlist-sort.txt"
    const val LISTENING = "listening.bin"
    const val SETTINGS = "settings.preferences_pb"
    const val LANGUAGE = "language.txt"
    const val BACKGROUND = "background.png"
    private const val FORMAT = "melox-backup"
    private const val VERSION = '2'
    private val readableVersions = setOf('1'.code, VERSION.code)
    private const val MIB = 1024L * 1024L
    private const val MAX_BYTES = 1024L * MIB
    private const val MAX_ENTRIES = 10_007
    private val coverName = Regex("$COVERS/[0-9a-f-]{36}\\.png")

    fun write(directory: File, archive: File) {
        directory.resolve(FORMAT).writeText(VERSION.toString())
        val entries = directory.walkTopDown().filter(File::isFile).associateBy { it.relativeTo(directory).invariantSeparatorsPath }
        checkSizes(entries.mapValues { it.value.length() })
        ZipOutputStream(archive.outputStream().buffered()).use { zip ->
            for ((name, file) in entries) {
                zip.putNextEntry(ZipEntry(name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    fun read(input: InputStream, archive: File, directory: File, scope: BackupScope?): Set<BackupScope> {
        archive.outputStream().buffered().use { input.copyBoundedTo(it, MAX_BYTES + MIB) }
        try {
            ZipFile(archive).use { zip ->
                if (zip.size() > MAX_ENTRIES) throw InvalidBackupException()
                val entries = zip.entries().toList()
                val byName = entries.associateBy(ZipEntry::getName)
                if (entries.size != byName.size) throw InvalidBackupException()
                checkSizes(byName.mapValues { it.value.size })
                val marker = byName[FORMAT] ?: throw InvalidBackupException()
                val version = zip.getInputStream(marker).use { input ->
                    val value = input.read()
                    if (input.read() != -1) throw InvalidBackupException()
                    value
                }
                val checksum = CRC32().apply { update(version) }
                if (marker.size != 1L || marker.crc != checksum.value || version !in readableVersions) {
                    throw InvalidBackupException()
                }
                val scopes = BackupScope.entries.filterTo(linkedSetOf()) { byName.keys.containsAll(it.requiredEntries) }
                if (scopes.isEmpty()) throw InvalidBackupException()
                if (scope != null && scope !in scopes) throw MissingBackupDataException()
                val extractionScope = scope ?: BackupScope.SETTINGS.takeIf { it in scopes }
                for (entry in entries) {
                    val legacyPlaylistSort = version == '1'.code && extractionScope == BackupScope.PLAYLISTS &&
                        entry.name == SETTINGS
                    if (extractionScope?.wants(entry.name) != true && !legacyPlaylistSort) continue
                    val file = directory.resolve(entry.name)
                    file.parentFile?.mkdirs()
                    val dataChecksum = CRC32()
                    val size = CheckedInputStream(zip.getInputStream(entry), dataChecksum).use { data ->
                        file.outputStream().buffered().use { data.copyBoundedTo(it, entry.size) }
                    }
                    if (size != entry.size || dataChecksum.value != entry.crc) throw InvalidBackupException()
                }
                return scopes
            }
        } catch (failure: java.util.zip.ZipException) {
            throw InvalidBackupException(failure)
        }
    }

    private fun checkSizes(sizes: Map<String, Long>) {
        if (sizes.size > MAX_ENTRIES) throw InvalidBackupException()
        for ((name, size) in sizes) {
            val limit = when (name) {
                FORMAT, LANGUAGE -> 32L
                SETTINGS, PLAYLIST_SORT -> 16 * MIB
                BACKGROUND, PLAYLISTS -> 64 * MIB
                LISTENING -> MAX_BYTES
                else -> if (coverName.matches(name)) 8 * MIB else throw InvalidBackupException()
            }
            if (size !in 0L..limit) throw InvalidBackupException()
        }
        if (sizes.values.sum() > MAX_BYTES) throw InvalidBackupException()
    }

    private fun BackupScope.wants(name: String): Boolean = name in requiredEntries ||
        (includes(BackupScope.PLAYLISTS) && (coverName.matches(name) || name == PLAYLIST_SORT)) ||
        (includes(BackupScope.SETTINGS) && name == BACKGROUND)

    private fun InputStream.copyBoundedTo(output: OutputStream, limit: Long): Long {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val size = read(buffer)
            if (size == -1) return total
            total += size
            if (total > limit) throw InvalidBackupException()
            output.write(buffer, 0, size)
        }
    }
}
