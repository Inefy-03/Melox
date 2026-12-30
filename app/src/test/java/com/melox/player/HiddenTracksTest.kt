package com.melox.player

import com.melox.player.data.library.visibleMusicTracks
import com.melox.player.data.library.musicFolderPathFromSourceUri
import com.melox.player.data.playlist.resolvePlaylistTracks
import com.melox.player.model.LocalPlaylist
import com.melox.player.model.PlaylistTrackEntry
import com.melox.player.model.MusicTrack
import com.melox.player.model.PlaybackMode
import com.melox.player.model.PlaybackQueueItem
import com.melox.player.model.PlaybackSnapshot
import com.melox.player.model.AppSettings
import com.melox.player.data.repository.playbackExclusionUpdates
import com.melox.player.playback.removePlaybackContentUris
import com.melox.player.playback.withoutContentUris
import com.melox.player.playback.visibleQueueStart
import androidx.media3.common.C
import androidx.media3.common.Player
import java.lang.reflect.Proxy
import com.melox.player.model.ScanStatus
import com.melox.player.ui.viewmodel.LibraryProjection
import com.melox.player.ui.viewmodel.forPresentation
import com.melox.player.ui.viewmodel.visibleLibraryProjections
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class HiddenTracksTest {
    @Test
    fun startupWaitsForGroupingAndSortingButAllHiddenTracksAreReallyEmpty() = runBlocking {
        val songs = listOf(track(1, "/Music"))
        val complete = ScanStatus.Success(1)
        assertEquals(ScanStatus.Scanning, LibraryProjection().displayStatus(complete, hasTracks = true))
        assertEquals(ScanStatus.Success(0), LibraryProjection().displayStatus(ScanStatus.Success(0), false))
        val grouped = visibleLibraryProjections(flowOf(songs), flowOf(emptyList())).first()
        val status = grouped.displayStatus(complete, true)
        assertEquals(complete, status)
        for (source in listOf(grouped.tracks, grouped.albums, grouped.artists, grouped.folders)) {
            assertEquals(ScanStatus.Scanning, status.forPresentation(source, emptyList<Any>()))
            assertEquals(complete, status.forPresentation(source, source))
        }
        val hidden = visibleLibraryProjections(flowOf(songs), flowOf(listOf("/Music"))).first()
        assertEquals(ScanStatus.Success(0), hidden.displayStatus(complete, true))
        assertEquals(ScanStatus.PermissionRequired, hidden.displayStatus(ScanStatus.PermissionRequired, true))
    }

    @Test
    fun individualHidingUsesContentUriAndCombinesWithFolders() {
        val tracks = listOf(track(1, "/Music"), track(2, "/Other"), track(3, "/Other"))
        val hiddenUris = setOf(tracks[1].contentUri)
        assertEquals(listOf(3L), visibleMusicTracks(tracks, listOf("/Music"), hiddenUris).map { it.id })
        assertEquals(listOf(1L, 3L), visibleMusicTracks(tracks, emptyList(), hiddenUris).map { it.id })
        assertEquals(tracks, visibleMusicTracks(tracks, emptyList(), emptySet()))
    }

    @Test
    fun hidingProjectsAllLibraryGroupsFromVisibleTracks() = runBlocking {
        val tracks = listOf(track(1, "/Music"), track(2, "/Other"))
        val projection = visibleLibraryProjections(
            MutableStateFlow(tracks),
            MutableStateFlow(emptyList()),
            MutableStateFlow(setOf(tracks[0].contentUri)),
        ).first()
        assertEquals(listOf(2L), projection.tracks.map { it.id })
        assertEquals(listOf(2L), projection.albums.flatMap { it.tracks }.map { it.id })
        assertEquals(listOf(2L), projection.artists.flatMap { it.tracks }.map { it.id })
        assertEquals(listOf(2L), projection.folders.flatMap { it.tracks }.map { it.id })
    }

    @Test
    fun folderVisibilityChangesNeverReadOrMutateThePlayer() = runBlocking {
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) {
            _, method, _ -> error("Folder visibility must not access the player: ${method.name}")
        } as Player
        val requests = mutableListOf<Set<String>>()
        flowOf(
            AppSettings(),
            AppSettings(blockedFolderPaths = listOf("/Music")),
            AppSettings(blockedFolderPaths = listOf("/Music", "/Other")),
            AppSettings(),
        ).playbackExclusionUpdates().collect { uris ->
            requests += uris
            player.removePlaybackContentUris(uris)
        }
        assertEquals(listOf(emptySet<String>()), requests)
    }

    @Test
    fun queueRulesKeepOnlyIndividualUrisAcrossFolderChanges() = runBlocking {
        val individuallyHidden = setOf("content://unindexed/7")
        val settings = AppSettings(hiddenTrackUris = individuallyHidden)
        assertEquals(
            listOf(emptySet(), individuallyHidden, emptySet<String>()),
            flowOf(
                AppSettings(blockedFolderPaths = listOf("/Music")),
                settings.copy(blockedFolderPaths = listOf("/Music")),
                settings.copy(blockedFolderPaths = listOf("/Other")),
                settings,
                AppSettings(blockedFolderPaths = listOf("/Music")),
            ).playbackExclusionUpdates().toList(),
        )
    }

    @Test
    fun largeQueueRestorationRetainsFolderHiddenSongsAndCurrentPosition() = runBlocking {
        val original = snapshot(1)
        val large = original.copy(
            queue = List(20_000) { original.queue[it % original.queue.size] },
            currentIndex = 10_001,
        )
        flowOf(
            AppSettings(),
            AppSettings(blockedFolderPaths = listOf("/Music")),
            AppSettings(),
        ).playbackExclusionUpdates().collect { uris ->
            assertSame(large, large.withoutContentUris(uris))
        }
        val individuallyHidden = flowOf(
            AppSettings(blockedFolderPaths = listOf("/Music"), hiddenTrackUris = setOf(uri(1))),
        ).playbackExclusionUpdates().first()
        val restored = large.withoutContentUris(individuallyHidden)
        assertTrue(restored.queue.none { it.contentUri == uri(1) })
        assertEquals(large.queue[large.currentIndex], restored.queue[restored.currentIndex])
        assertEquals(large.positionMs, restored.positionMs)
    }

    @Test
    fun restoreKeepsCurrentPositionWhenEarlierAndLaterSongsAreHidden() {
        val snapshot = snapshot(1)
        val filtered = snapshot.withoutContentUris(setOf(uri(1), uri(3)))
        assertEquals(listOf(uri(2)), filtered.queue.map { it.contentUri })
        assertEquals(0, filtered.currentIndex)
        assertEquals(12345L, filtered.positionMs)
        assertEquals(PlaybackMode.RANDOM, filtered.playbackMode)
    }

    @Test
    fun restoreMovesHiddenCurrentSongToNextSurvivorAtStart() {
        val filtered = snapshot(0).withoutContentUris(setOf(uri(1), uri(2)))
        assertEquals(listOf(uri(3)), filtered.queue.map { it.contentUri })
        assertEquals(0, filtered.currentIndex)
        assertEquals(0L, filtered.positionMs)
    }

    @Test
    fun restoreWrapsWhenTheCurrentTailIsHidden() {
        val filtered = snapshot(2).withoutContentUris(setOf(uri(3)))
        assertEquals(0, filtered.currentIndex)
        assertEquals(0L, filtered.positionMs)
    }

    @Test
    fun allHiddenRestoreProducesEmptyQueueAndNoOpRetainsSnapshot() {
        val snapshot = snapshot(1)
        assertSame(snapshot, snapshot.withoutContentUris(emptySet()))
        val filtered = snapshot.withoutContentUris(snapshot.queue.map { it.contentUri }.toSet())
        assertTrue(filtered.queue.isEmpty())
        assertEquals(-1, filtered.currentIndex)
        assertEquals(0L, filtered.positionMs)
    }

    @Test
    fun hidingOneSourceRemovesAllDuplicateQueueSlots() {
        val source = snapshot(1)
        val duplicated = source.copy(queue = source.queue + source.queue[1])
        val filtered = duplicated.withoutContentUris(setOf(uri(2)))
        assertEquals(listOf(uri(1), uri(3)), filtered.queue.map { it.contentUri })
        assertEquals(1, filtered.currentIndex)
        assertEquals(0L, filtered.positionMs)
    }

    @Test
    fun documentAndFileSourcesResolveParentsWithoutLibraryCache() {
        val primary = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FAlbum%2Fsong.flac"
        val removable = "content://com.android.externalstorage.documents/document/ABCD-1234%3AMusic%2Fsong.flac"
        assertEquals("/Music/Album", musicFolderPathFromSourceUri(primary))
        assertEquals("/Music", musicFolderPathFromSourceUri(removable))
        assertEquals("/", musicFolderPathFromSourceUri("content://com.android.externalstorage.documents/document/primary%3Asong.flac"))
        assertEquals("/storage/emulated/0/Music", musicFolderPathFromSourceUri("file:///storage/emulated/0/Music/song.flac"))
        assertEquals("/storage/emulated/0/Music", musicFolderPathFromSourceUri("file:///sdcard/Music/song.flac"))
        assertNull(musicFolderPathFromSourceUri("content://unrelated.provider/audio/1"))
        assertNull(musicFolderPathFromSourceUri("content://media/external/audio/media/1"))
    }

    @Test
    fun queueStartMapsSurvivingAndHiddenSelectionsWithoutSkippingPosition() {
        assertEquals(0 to 123L, visibleQueueStart(listOf(1, 3), 1, 123L))
        assertEquals(1 to C.TIME_UNSET, visibleQueueStart(listOf(1, 3), 2, 123L))
        assertEquals(0 to C.TIME_UNSET, visibleQueueStart(listOf(1, 3), 4, 123L))
        assertEquals(C.INDEX_UNSET to C.TIME_UNSET, visibleQueueStart(emptyList(), 1, 123L))
        assertEquals(C.INDEX_UNSET to C.TIME_UNSET, visibleQueueStart(listOf(1, 3), C.INDEX_UNSET, C.TIME_UNSET))
    }

    @Test
    fun hiddenPlaylistSlotsRemainAndPartialRestoreRespectsFolderRules() {
        val tracks = listOf(track(1, "/Music"), track(2, "/Other"), track(3, "/Other"))
        val playlist = LocalPlaylist(
            id = "playlist", name = "Playlist", createdAtEpochMillis = 0L, updatedAtEpochMillis = 0L,
            entries = tracks.map { PlaylistTrackEntry("entry-${it.id}", 0L, it) },
        )
        val readableUris = tracks.mapTo(HashSet(), MusicTrack::contentUri)
        val hiddenUris = setOf(uri(1), uri(2), uri(3))
        fun available(uris: Set<String>): List<Boolean> {
            val resolved = resolvePlaylistTracks(playlist, visibleMusicTracks(tracks, listOf("/Music"), uris), readableUris)
            assertEquals(playlist.entries, resolved.map { it.entry })
            assertEquals(tracks, resolved.map { it.track })
            return resolved.map { it.available }
        }
        assertEquals(listOf(false, false, false), available(hiddenUris))
        assertEquals(listOf(false, true, false), available(hiddenUris - uri(2)))
        assertEquals(listOf(false, true, true), available(emptySet()))
        assertEquals(3, playlist.entries.size)
    }

    @Test
    fun undisclosedExternalFolderIsNotTreatedAsHidden() {
        val external = track(1, "/Other").copy(contentUri = "content://unrelated.provider/audio/1", folderPath = null)
        assertEquals(listOf(external), visibleMusicTracks(listOf(external), listOf("/storage/emulated/0/Music")))
    }

    private fun snapshot(currentIndex: Int) = PlaybackSnapshot(
        queue = (1..3).map { id ->
            PlaybackQueueItem(
                mediaId = "$id", trackId = id.toLong(), contentUri = uri(id), title = "Song $id",
                artist = null, album = null, durationMs = 60_000, dateModifiedEpochSeconds = 0,
                fileSizeBytes = 100, sourceOrder = id.toDouble(), playbackMode = PlaybackMode.RANDOM,
            )
        },
        currentIndex = currentIndex,
        positionMs = 12345,
        playbackMode = PlaybackMode.RANDOM,
    )

    private fun uri(id: Int) = "content://music/$id"

    private fun track(id: Int, path: String) = MusicTrack(
        id = id.toLong(), title = "Song $id", artist = "Artist $id", album = "Album $id",
        durationMs = 60_000, dateAddedEpochSeconds = 0, dateModifiedEpochSeconds = 0,
        fileName = "$id.flac", fileSizeBytes = 100, contentUri = uri(id), titleSectionKey = "S",
        titleSortKey = "song $id", folderPath = path,
    )
}
