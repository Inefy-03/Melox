package com.melox.player

import com.melox.player.data.repository.LocalMusicFolder
import com.melox.player.data.repository.customFolderPrefixForDocumentId
import com.melox.player.data.repository.enrichSortedTracks
import com.melox.player.data.repository.discoverDocumentTracks
import com.melox.player.model.MusicTrack
import com.melox.player.model.AudioQuality
import com.melox.player.model.resolveAudioQuality
import com.melox.player.data.library.MusicLibrarySnapshotCodec
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import com.melox.player.data.repository.customFolderScopeForDocumentId
import com.melox.player.data.repository.customFolderScopeMatches
import com.melox.player.data.repository.exactLyricsSidecarCandidates
import com.melox.player.data.repository.folderMatchesPrefix
import com.melox.player.data.repository.isSupportedAudioDocument
import com.melox.player.data.repository.stableDocumentTrackId
import com.melox.player.data.repository.stableMediaStoreTrackId
import com.melox.player.model.LyricsFormat
import com.melox.player.model.LyricsOrder
import com.melox.player.model.LyricsSource
import com.melox.player.model.ScanStatus
import com.melox.player.ui.screen.library.shouldKeepMusicPullRefreshing
import com.melox.player.ui.viewmodel.shouldEmitScanCompletion
import com.melox.player.ui.viewmodel.shouldEmitScanNoChanges
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yukonga.miuix.kmp.basic.RefreshState

class MusicScanLogicTest {
    @Test
    fun folderRefreshReplacesOnlyDirectMembersAndDeduplicatesMovedUris() {
        fun track(id: Long, path: String, volume: String = "external_primary") = MusicTrack(
            id = id, title = "Track $id", artist = null, album = null,
            durationMs = 120_000, dateAddedEpochSeconds = 1, dateModifiedEpochSeconds = 2,
            fileName = "$id.flac", fileSizeBytes = 100, contentUri = "content://media/$volume/audio/media/$id",
            titleSectionKey = "T", titleSortKey = "$id", folderPath = path,
        )
        val removed = track(1, "/Music/A")
        val edited = track(2, "/Music/A")
        val child = track(3, "/Music/A/Child")
        val sibling = track(4, "/Music/AB")
        val otherVolume = track(5, "/Music/A", volume = "abcd-0000")
        val moved = track(6, "/Music/B")
        val added = track(7, "/Music/A")
        val folder = checkNotNull(LocalMusicFolder.fromPath("/sdcard/Music/A", sdkInt = 37))
        val library = listOf(removed, edited, child, sibling, otherVolume, moved)
        val updated = edited.copy(dateModifiedEpochSeconds = 3)
        val movedIntoFolder = moved.copy(folderPath = "/Music/A")
        assertEquals(
            listOf(updated, child, sibling, otherVolume, movedIntoFolder, added),
            folder.merge(library, listOf(added, movedIntoFolder, updated)),
        )
        assertEquals(listOf(child, sibling, otherVolume, moved), folder.merge(library, emptyList()))
        assertTrue(folder.isWithin(checkNotNull(customFolderScopeForDocumentId("primary:Music", 37))))
        assertFalse(folder.isWithin(checkNotNull(customFolderScopeForDocumentId("primary:Music/AB", 37))))
        assertFalse(folder.isWithin(checkNotNull(customFolderScopeForDocumentId("ABCD-0000:Music", 37))))
    }

    @Test
    fun scanReadsOnlyPendingFilesAndKeepsPreviewStableWhenTagsReorderSongs() = runBlocking {
        val preview = List(24) { i ->
            val title = ('A' + i).toString()
            MusicTrack(i.toLong(), title, null, null, durationMs = 1000L, dateAddedEpochSeconds = 1L,
                dateModifiedEpochSeconds = 2L, fileName = null, fileSizeBytes = 100L,
                contentUri = "media/$i", titleSectionKey = title, titleSortKey = title,
                audioPropertiesScanned = i % 3 == 0)
        }
        val reads = java.util.concurrent.ConcurrentLinkedQueue<Long>()
        val pending = preview[1].copy(durationMs = 0L)
        val documents = listOf(pending)
        assertEquals(documents, documents.discoverDocumentTracks(false) { error("Premature metadata read") })
        assertTrue(documents.discoverDocumentTracks(true) { it.copy(durationMs = 59_999L) }.isEmpty())
        val minute = pending.copy(durationMs = 60_000L, audioPropertiesScanned = true)
        assertEquals(listOf(minute), documents.discoverDocumentTracks(true) { minute })
        assertEquals(listOf(minute), listOf(minute).discoverDocumentTracks(true) { error("Reopened cached track") })
        val result = preview.enrichSortedTracks(read = { track ->
            reads.add(track.id)
            track.copy(title = "A", titleSortKey = "A", audioPropertiesScanned = true)
        })
        assertEquals(preview.filterNot { it.audioPropertiesScanned }.map { it.id }, reads.sorted())
        assertEquals("B", preview[1].title)
        assertEquals(preview.size, result.size)
        assertEquals(result.sortedWith(compareBy(MusicTrack::titleSortKey, MusicTrack::contentUri)), result)
        assertTrue(result.all { it.audioPropertiesScanned })
        assertEquals(result, result.enrichSortedTracks(read = { error("Unchanged file reopened") }))
    }

    @Test
    fun completedScanRestoresTitlesAndQualityTogetherWithoutReopeningFiles() = runBlocking {
        val indexed = List(257) { index ->
            MusicTrack(index.toLong(), "Track $index", null, null, durationMs = 120_000L,
                dateAddedEpochSeconds = 1L, dateModifiedEpochSeconds = 2L, fileName = "$index.flac",
                fileSizeBytes = 100L, contentUri = "media/$index", titleSectionKey = "T",
                titleSortKey = index.toString().padStart(3, '0'))
        }
        val completed = indexed.enrichSortedTracks { track ->
            track.copy(title = "Tagged ${track.id}", sampleRateHz = 96_000,
                bitDepth = if (track.id % 2 == 0L) 24 else 16, audioPropertiesScanned = true)
        }
        val bytes = ByteArrayOutputStream()
        MusicLibrarySnapshotCodec.write(bytes, completed)
        val restored = MusicLibrarySnapshotCodec.read(bytes.toByteArray().inputStream())
        assertEquals(indexed.size, restored.size)
        restored.forEach { track ->
            assertEquals("Tagged ${track.id}", track.title)
            assertEquals(if (track.id % 2 == 0L) AudioQuality.HI_RES else AudioQuality.SQ, track.resolveAudioQuality())
        }
        assertEquals(completed, restored.enrichSortedTracks { error("Cached song reopened") })
    }

    @Test
    fun startupScanAndLaterNonGestureScansNeverRequestIndicatorExpansion() {
        val statuses = listOf(
            ScanStatus.Scanning,
            ScanStatus.Scanning,
            ScanStatus.Success(12),
            ScanStatus.Scanning,
            ScanStatus.Success(12),
        )

        assertEquals(
            List(statuses.size) { false },
            statuses.map { shouldKeepMusicPullRefreshing(it, RefreshState.Idle) },
        )
    }

    @Test
    fun aRealPullCanJoinStartupScanningAndRemainActiveUntilCompletion() {
        val states = listOf(
            RefreshState.Idle,
            RefreshState.Pulling,
            RefreshState.ThresholdReached,
            RefreshState.Refreshing,
        )

        assertEquals(
            listOf(false, true, true, true),
            states.map { shouldKeepMusicPullRefreshing(ScanStatus.Scanning, it) },
        )
        assertFalse(shouldKeepMusicPullRefreshing(ScanStatus.Success(12), RefreshState.Refreshing))
    }

    @Test
    fun completedFailedAndFastPullScansCannotLatchOrReplayTheIndicator() {
        val terminalStatuses = listOf(
            ScanStatus.Success(12),
            ScanStatus.Error("Read failed"),
            ScanStatus.PermissionRequired,
            ScanStatus.Idle,
        )

        for (status in terminalStatuses) {
            assertTrue(shouldKeepMusicPullRefreshing(ScanStatus.Scanning, RefreshState.Refreshing))
            assertFalse(shouldKeepMusicPullRefreshing(status, RefreshState.Refreshing))
            assertFalse(shouldKeepMusicPullRefreshing(status, RefreshState.RefreshComplete))
            assertFalse(shouldKeepMusicPullRefreshing(status, RefreshState.Idle))
            assertFalse(shouldKeepMusicPullRefreshing(ScanStatus.Scanning, RefreshState.Idle))
        }
    }

    @Test
    fun primaryDocumentTreeMapsToMediaStoreRelativePrefix() {
        assertEquals(
            "/Music/Albums",
            customFolderPrefixForDocumentId("primary:Music/Albums", sdkInt = 29),
        )
        assertEquals(
            "/storage/emulated/0/Music/Albums",
            customFolderPrefixForDocumentId("primary:Music/Albums", sdkInt = 28),
        )
        assertNull(customFolderPrefixForDocumentId("1234-5678:Music", sdkInt = 29))
    }

    @Test
    fun customFolderMatchesOnlyTheFolderAndItsDescendants() {
        assertTrue(
            folderMatchesPrefix(
                rawPath = "Music/Albums/",
                includesFileName = false,
                prefix = "/Music",
            ),
        )
        assertTrue(
            folderMatchesPrefix(
                rawPath = "/storage/emulated/0/Music/song.flac",
                includesFileName = true,
                prefix = "/storage/emulated/0/Music",
            ),
        )
        assertFalse(
            folderMatchesPrefix(
                rawPath = "Podcasts/",
                includesFileName = false,
                prefix = "/Music",
            ),
        )
        assertFalse(
            folderMatchesPrefix(
                rawPath = "Music2/song.flac",
                includesFileName = false,
                prefix = "/Music",
            ),
        )
    }

    @Test
    fun secondaryStorageTreeMatchesOnlyItsOwnMediaStoreVolume() {
        val scope = requireNotNull(
            customFolderScopeForDocumentId("1234-5678:Music/Albums", sdkInt = 29),
        )

        assertEquals("1234-5678", scope.volumeName)
        assertEquals("/Music/Albums", scope.folderPrefix)
        assertTrue(
            customFolderScopeMatches(
                scope = scope,
                volumeName = "1234-5678",
                rawPath = "Music/Albums/Live/",
                includesFileName = false,
                sdkInt = 29,
            ),
        )
        assertFalse(
            customFolderScopeMatches(
                scope = scope,
                volumeName = "external_primary",
                rawPath = "Music/Albums/Live/",
                includesFileName = false,
                sdkInt = 29,
            ),
        )
    }

    @Test
    fun safFallbackRecognizesAudioMimeTypesAndReferenceExtensions() {
        assertTrue(isSupportedAudioDocument("track.bin", "audio/x-custom"))
        assertTrue(isSupportedAudioDocument("track.ape", "application/octet-stream"))
        assertTrue(isSupportedAudioDocument("track.OPUS", null))
        assertFalse(isSupportedAudioDocument("cover.jpg", "image/jpeg"))
    }

    @Test
    fun directDocumentTrackIdsAreStableAndSeparatedFromMediaStoreIds() {
        val first = stableDocumentTrackId("content://documents/tree/primary%3AMusic/one.flac")
        val repeated = stableDocumentTrackId("content://documents/tree/primary%3AMusic/one.flac")
        val second = stableDocumentTrackId("content://documents/tree/primary%3AMusic/two.flac")

        assertEquals(first, repeated)
        assertTrue(first < 0L)
        assertTrue(second < 0L)
        assertFalse(first == second)
    }

    @Test
    fun secondaryVolumeTrackIdsDoNotCollideWithPrimaryRows() {
        assertEquals(42L, stableMediaStoreTrackId("external_primary", 42L))
        val secondary = stableMediaStoreTrackId("1234-5678", 42L)

        assertTrue(secondary > 0L)
        assertFalse(secondary == 42L)
        assertEquals(secondary, stableMediaStoreTrackId("1234-5678", 42L))
        assertFalse(secondary == stableMediaStoreTrackId("8765-4321", 42L))
    }

    @Test
    fun onlyExplicitUnchangedScansRequestNoChangesFeedback() {
        assertTrue(
            shouldEmitScanNoChanges(
                libraryChanged = false,
                notifyIfUnchanged = true,
            ),
        )
        assertFalse(
            shouldEmitScanNoChanges(
                libraryChanged = true,
                notifyIfUnchanged = true,
            ),
        )
        assertFalse(
            shouldEmitScanNoChanges(
                libraryChanged = false,
                notifyIfUnchanged = false,
            ),
        )
    }

    @Test
    fun onlyExplicitChangedScansRequestCompletionFeedback() {
        assertTrue(
            shouldEmitScanCompletion(
                libraryChanged = true,
                notifyUser = true,
            ),
        )
        assertFalse(
            shouldEmitScanCompletion(
                libraryChanged = false,
                notifyUser = true,
            ),
        )
        assertFalse(
            shouldEmitScanCompletion(
                libraryChanged = true,
                notifyUser = false,
            ),
        )
    }

    @Test
    fun sidecarCandidatesRequireTheExactAudioFileStem() {
        assertEquals(
            listOf(
                "Song Name.lrc" to LyricsFormat.LRC,
                "Song Name.ttml" to LyricsFormat.TTML,
                "Song Name.yrc" to LyricsFormat.YRC,
                "Song Name.krc" to LyricsFormat.KRC,
                "Song Name.qrc" to LyricsFormat.QRC,
                "Song Name.lys" to LyricsFormat.LYS,
            ),
            exactLyricsSidecarCandidates("Song Name.flac"),
        )
        assertEquals(
            listOf(
                "Song Name.ttml" to LyricsFormat.TTML,
                "Song Name.lrc" to LyricsFormat.LRC,
                "Song Name.yrc" to LyricsFormat.YRC,
                "Song Name.krc" to LyricsFormat.KRC,
                "Song Name.qrc" to LyricsFormat.QRC,
                "Song Name.lys" to LyricsFormat.LYS,
            ),
            exactLyricsSidecarCandidates(
                audioFileName = "Song Name.flac",
                order = LyricsOrder.restore(null, format = "TTML"),
            ),
        )
        assertFalse(
            exactLyricsSidecarCandidates("Song Name.flac")
                .any { (name, _) -> name == "Song Name (1).lrc" },
        )
        assertTrue(exactLyricsSidecarCandidates("Album/Song Name.flac").isEmpty())
        assertTrue(exactLyricsSidecarCandidates("Album\\Song Name.flac").isEmpty())
    }

    @Test
    fun lyricOrderMigratesAndRestoresCompleteStableRanks() {
        val migrated = LyricsOrder.restore(null, "SIDECAR", "KRC")
        assertEquals(6, migrated.embeddedIndex)
        assertEquals(LyricsFormat.KRC, migrated.formats.first())
        val moved = migrated.move(3, 1)
        assertEquals(4, moved.embeddedIndex)
        assertEquals(6, migrated.embeddedIndex)
        assertEquals(moved, LyricsOrder.restore(moved.items.joinToString(",") { it.name }, "SIDECAR", "KRC"))
        assertEquals(LyricsOrder(), LyricsOrder.restore("bogus,EMBEDDED,EMBEDDED"))
        assertEquals(0, LyricsOrder.restore(null, "EMBEDDED", "TTML").embeddedIndex)
    }
}
