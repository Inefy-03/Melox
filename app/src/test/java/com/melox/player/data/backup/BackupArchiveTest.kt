package com.melox.player.data.backup

import com.melox.player.model.MusicTrack
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupArchiveTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun combinedBackupCanRestoreAllOrOnlyTheSelectedData() {
        val cover = "${BackupArchive.COVERS}/f47ac10b-58cc-4372-a567-0e02b2c3d479.png"
        val files = mapOf(
            BackupArchive.PLAYLISTS to "playlists",
            BackupArchive.PLAYLIST_SORT to "sort",
            BackupArchive.LISTENING to "history",
            BackupArchive.SETTINGS to "settings",
            BackupArchive.LANGUAGE to "zh-CN",
            BackupArchive.BACKGROUND to "background",
            cover to "cover",
        )
        val payload = temporary.newFolder()
        for ((name, data) in files) {
            payload.resolve(name).apply { parentFile?.mkdirs() }.writeText(data)
        }
        val archive = temporary.newFile()
        BackupArchive.write(payload, archive)

        val combined = restore(archive.readBytes(), BackupScope.ALL)
        for ((name, data) in files) assertEquals(data, combined.resolve(name).readText())

        val selected = restore(archive.readBytes(), BackupScope.PLAYLISTS)
        assertEquals("playlists", selected.resolve(BackupArchive.PLAYLISTS).readText())
        assertEquals("cover", selected.resolve(cover).readText())
        assertEquals("sort", selected.resolve(BackupArchive.PLAYLIST_SORT).readText())
        val preview = temporary.newFolder()
        assertEquals(BackupScope.entries.toSet(), archive.inputStream().use {
            BackupArchive.read(it, temporary.newFile(), preview, null)
        })
        assertFalse(preview.resolve(BackupArchive.PLAYLISTS).exists())
        assertFalse(selected.resolve(BackupArchive.SETTINGS).exists())
        assertFalse(selected.resolve(BackupArchive.LISTENING).exists())
    }

    @Test
    fun independentBackupsCannotOverwriteMissingData() {
        val backup = storedZip("melox-backup" to "1", BackupArchive.LISTENING to "history")
        assertEquals("history", restore(backup, BackupScope.LISTENING).resolve(BackupArchive.LISTENING).readText())
        assertThrows(MissingBackupDataException::class.java) { restore(backup, BackupScope.PLAYLISTS) }
        assertThrows(MissingBackupDataException::class.java) { restore(backup, BackupScope.ALL) }
    }

    @Test
    fun rejectsUnsupportedVersionsTruncatedDownloadsAndCorruptEntries() {
        val supported = storedZip("melox-backup" to "1", BackupArchive.LISTENING to "history")
        val unsupported = storedZip("melox-backup" to "9", BackupArchive.LISTENING to "history")
        val corrupt = supported.copyOf()
        val history = "history".encodeToByteArray()
        val start = corrupt.indices.first { corrupt.copyOfRange(it, minOf(it + history.size, corrupt.size)).contentEquals(history) }
        corrupt[start] = 'X'.code.toByte()
        for (backup in listOf(unsupported, supported.copyOf(supported.size - 8), corrupt)) {
            assertThrows(InvalidBackupException::class.java) { restore(backup, BackupScope.LISTENING) }
        }
    }

    @Test
    fun rejectsPathsOutsideTheBackupFormat() {
        val backup = storedZip("melox-backup" to "1", BackupArchive.PLAYLISTS to "playlists", "../unexpected" to "data")
        assertThrows(InvalidBackupException::class.java) { restore(backup, BackupScope.PLAYLISTS) }
    }

    @Test
    fun resolvesTheSameFileAcrossDevicesWithoutTrustingAReusedMediaStoreId() {
        val old = song("content://media/external/audio/media/43", "/storage/emulated/0/Music")
        val unrelated = song(old.contentUri, "/Music").copy(fileSizeBytes = 11)
        val relocated = song("content://media/external_primary/audio/media/85", "/Music")
        val songs = BackupSongs(listOf(unrelated, relocated))
        assertSame(relocated, songs.resolve(old.contentUri, old))
        assertNull(BackupSongs(listOf(unrelated)).resolve(old.contentUri, old))
    }

    @Test
    fun findsAMovedSongWhenTheUnchangedFileNameAndPropertiesAreUnique() {
        val old = song("content://media/external/audio/media/43", "/Music")
        val moved = song("content://media/external_primary/audio/media/85", "/Other")
        val copy = song("content://media/external_primary/audio/media/86", "/Copy")
        assertSame(moved, BackupSongs(listOf(moved)).resolve(old.contentUri, old))
        val ambiguous = BackupSongs(listOf(moved, copy))
        assertNull(ambiguous.resolve(old.contentUri, old))
        assertTrue(ambiguous.hasMatchingFile(old.contentUri, old, null))
    }

    @Test
    fun findsARenamedFileOnlyWithUniqueMatchingPropertiesAndTags() {
        val old = song("content://media/external/audio/media/43", "/Music").copy(artist = "Artist")
        val renamed = song("content://media/external_primary/audio/media/85", "/Other")
            .copy(fileName = "renamed.flac", artist = "Artist")
        val differentSong = renamed.copy(contentUri = "content://media/external_primary/audio/media/86", artist = "Other")
        val identicalTags = renamed.copy(contentUri = "content://media/external_primary/audio/media/87", folderPath = "/Copy")
        assertSame(renamed, BackupSongs(listOf(differentSong, renamed)).resolve(old.contentUri, old))
        assertNull(BackupSongs(listOf(renamed, identicalTags)).resolve(old.contentUri, old))
        assertNull(BackupSongs(listOf(renamed)).resolve(old.contentUri, old.copy(artist = null)))
    }

    private fun song(uri: String, folder: String) = MusicTrack(
        id = 0, title = "Song", artist = null, album = null, durationMs = 42_000,
        dateAddedEpochSeconds = 0, dateModifiedEpochSeconds = 0, fileName = "song.flac",
        fileSizeBytes = 10, contentUri = uri, titleSectionKey = "", titleSortKey = "", folderPath = folder,
    )

    private fun restore(bytes: ByteArray, scope: BackupScope): File = temporary.newFolder().also { directory ->
        BackupArchive.read(bytes.inputStream(), temporary.newFile(), directory, scope)
    }

    private fun storedZip(vararg files: Pair<String, String>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            for ((name, data) in files) {
                val bytes = data.encodeToByteArray()
                val entry = ZipEntry(name).apply {
                    method = ZipEntry.STORED
                    size = bytes.size.toLong()
                    crc = CRC32().apply { update(bytes) }.value
                }
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }
}
