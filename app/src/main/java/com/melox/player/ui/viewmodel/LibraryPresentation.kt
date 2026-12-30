package com.melox.player.ui.viewmodel

import com.melox.player.data.library.AlbumGroup
import com.melox.player.data.library.AlbumSortConfig
import com.melox.player.data.library.AlbumSortField
import com.melox.player.data.library.ArtistGroup
import com.melox.player.data.library.ArtistSortConfig
import com.melox.player.data.library.ArtistSortField
import com.melox.player.data.library.FolderGroup
import com.melox.player.data.library.FolderSortConfig
import com.melox.player.data.library.FolderSortField
import com.melox.player.data.library.MusicSortConfig
import com.melox.player.data.library.MusicSortField
import com.melox.player.data.library.albumSectionKey
import com.melox.player.data.library.artistSectionKey
import com.melox.player.data.library.buildAlbumGroups
import com.melox.player.data.library.buildArtistGroups
import com.melox.player.data.library.buildFolderGroups
import com.melox.player.data.library.musicSectionKey
import com.melox.player.data.library.filterAlbums
import com.melox.player.data.library.filterArtists
import com.melox.player.data.library.SongSearchFields
import com.melox.player.data.library.filterMusicTracks
import com.melox.player.data.library.folderSectionKey
import com.melox.player.data.library.isMusicFolderHidden
import com.melox.player.data.library.normalizedHiddenFolderPaths
import com.melox.player.data.library.sortAlbums
import com.melox.player.data.library.sortArtists
import com.melox.player.data.library.sortFolders
import com.melox.player.data.library.sortMusicTracks
import com.melox.player.data.library.visibleMusicTracks
import com.melox.player.model.MusicTrack
import com.melox.player.model.ScanStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext

data class MusicPresentationState(
    val items: List<MusicTrack> = emptyList(),
    val queueItems: List<MusicTrack> = emptyList(),
    val queueSectionIndexMap: Map<String, Int> = emptyMap(),
    val query: String = "",
    val sortConfig: MusicSortConfig = MusicSortConfig(),
)

data class AlbumPresentationState(
    val items: List<AlbumGroup> = emptyList(),
    val sectionIndexMap: Map<String, Int> = emptyMap(),
    val query: String = "",
    val sortConfig: AlbumSortConfig = AlbumSortConfig(),
    internal val sourceItems: List<AlbumGroup> = emptyList(),
)

data class ArtistPresentationState(
    val items: List<ArtistGroup> = emptyList(),
    val sectionIndexMap: Map<String, Int> = emptyMap(),
    val query: String = "",
    val sortConfig: ArtistSortConfig = ArtistSortConfig(),
    internal val sourceItems: List<ArtistGroup> = emptyList(),
)

data class FolderPresentationState(
    val items: List<FolderGroup> = emptyList(),
    val sectionIndexMap: Map<String, Int> = emptyMap(),
    val sortConfig: FolderSortConfig = FolderSortConfig(),
    internal val sourceItems: List<FolderGroup> = emptyList(),
)

internal data class MusicPresentationRequest(
    val query: String = "",
    val sortConfig: MusicSortConfig = MusicSortConfig(),
    val searchFields: SongSearchFields = SongSearchFields(),
)

internal data class AlbumPresentationRequest(
    val query: String = "",
    val sortConfig: AlbumSortConfig = AlbumSortConfig(),
    val unknownName: String? = null,
)

internal data class ArtistPresentationRequest(
    val query: String = "",
    val sortConfig: ArtistSortConfig = ArtistSortConfig(),
    val unknownName: String? = null,
)

internal data class FolderPresentationRequest(
    val sortConfig: FolderSortConfig = FolderSortConfig(),
)

internal data class LibraryProjection(
    val tracks: List<MusicTrack> = emptyList(),
    val albums: List<AlbumGroup> = emptyList(),
    val artists: List<ArtistGroup> = emptyList(),
    val folders: List<FolderGroup> = emptyList(),
    val hadSourceTracks: Boolean = tracks.isNotEmpty(),
) {
    fun displayStatus(status: ScanStatus, hasTracks: Boolean): ScanStatus = when {
        status == ScanStatus.PermissionRequired -> status
        hasTracks && !hadSourceTracks -> ScanStatus.Scanning
        status is ScanStatus.Success -> ScanStatus.Success(tracks.size)
        else -> status
    }
}

// A query may legitimately match nothing. Check the unfiltered presentation source.
internal fun ScanStatus.forPresentation(source: List<*>, prepared: List<*>): ScanStatus =
    if (this != ScanStatus.PermissionRequired && source.isNotEmpty() && prepared.isEmpty()) ScanStatus.Scanning else this

// An empty filtered list can mean that every track was hidden, even on the first emission.
internal data class VisibleTracks(val tracks: List<MusicTrack>, val hadSourceTracks: Boolean)

internal fun visibleTrackLists(
    tracks: Flow<List<MusicTrack>>,
    hiddenPaths: Flow<List<String>>,
    hiddenTrackUris: Flow<Set<String>> = kotlinx.coroutines.flow.flowOf(emptySet()),
): Flow<VisibleTracks> = combine(tracks, hiddenPaths, hiddenTrackUris) { allTracks, paths, uris ->
    VisibleTracks(visibleMusicTracks(allTracks, paths, uris), allTracks.isNotEmpty())
}.flowOn(Dispatchers.Default)

internal fun visibleLibraryProjections(
    tracks: Flow<List<MusicTrack>>,
    hiddenPaths: Flow<List<String>>,
    hiddenTrackUris: Flow<Set<String>> = kotlinx.coroutines.flow.flowOf(emptySet()),
): Flow<LibraryProjection> = groupVisibleTracks(visibleTrackLists(tracks, hiddenPaths, hiddenTrackUris))

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal fun groupVisibleTracks(tracks: Flow<VisibleTracks>): Flow<LibraryProjection> = tracks.mapLatest { (visibleTracks, hadSourceTracks) ->
    withContext(Dispatchers.Default) {
        val albums = buildAlbumGroups(visibleTracks)
        currentCoroutineContext().ensureActive()
        val artists = buildArtistGroups(visibleTracks)
        currentCoroutineContext().ensureActive()
        val folders = buildFolderGroups(visibleTracks)
        currentCoroutineContext().ensureActive()
        LibraryProjection(visibleTracks, albums, artists, folders, hadSourceTracks)
    }
}

internal fun FolderPresentationState.withHiddenFolders(paths: List<String>): FolderPresentationState {
    if (paths.isEmpty()) return this
    val prefixes = normalizedHiddenFolderPaths(paths)
    val visibleFolders = items.filterNot { isMusicFolderHidden(it.path, prefixes) }
    if (visibleFolders.size == items.size) return this
    val indices = if (sortConfig.field == FolderSortField.NAME) {
        buildMap {
            visibleFolders.forEachIndexed { index, folder ->
                putIfAbsent(folderSectionKey(folder), index)
            }
        }
    } else emptyMap()
    return copy(items = visibleFolders, sectionIndexMap = indices)
}

internal fun musicPresentations(
    tracks: Flow<List<MusicTrack>>,
    requests: Flow<MusicPresentationRequest>,
): Flow<MusicPresentationState> = channelFlow {
    var previousTracks: List<MusicTrack>? = null
    var previousSortConfig: MusicSortConfig? = null
    var queueItems: List<MusicTrack> = emptyList()
    var sectionIndexMap: Map<String, Int> = emptyMap()
    combine(tracks, requests) { library, request -> library to request }
        .collectLatest { (library, request) ->
            withContext(Dispatchers.Default) {
                if (previousTracks !== library || previousSortConfig != request.sortConfig) {
                    val sorted = if (request.sortConfig == MusicSortConfig()) {
                        library
                    } else {
                        sortMusicTracks(library, request.sortConfig)
                    }
                    currentCoroutineContext().ensureActive()
                    val indices = if (request.sortConfig.field in setOf(
                            MusicSortField.TITLE, MusicSortField.ARTIST, MusicSortField.FILE_NAME,
                        )
                    ) {
                        buildMap {
                            sorted.forEachIndexed { index, track ->
                                currentCoroutineContext().ensureActive()
                                val key = when (request.sortConfig.field) {
                                    MusicSortField.ARTIST -> musicSectionKey(track.artist)
                                    MusicSortField.FILE_NAME -> musicSectionKey(track.fileName)
                                    else -> track.titleSectionKey
                                }
                                putIfAbsent(key, index)
                            }
                        }
                    } else emptyMap()
                    previousTracks = library
                    previousSortConfig = request.sortConfig
                    queueItems = sorted
                    sectionIndexMap = indices
                }
                val items = filterMusicTracks(queueItems, request.query, request.searchFields)
                currentCoroutineContext().ensureActive()
                send(MusicPresentationState(
                    items = items,
                    queueItems = queueItems,
                    queueSectionIndexMap = sectionIndexMap,
                    query = request.query,
                    sortConfig = request.sortConfig,
                ))
            }
        }
}

internal fun albumPresentations(
    library: Flow<LibraryProjection>,
    requests: Flow<AlbumPresentationRequest>,
): Flow<AlbumPresentationState> = combine(library, requests) { projection, request ->
    val items = filterAlbums(
        sortAlbums(projection.albums, request.sortConfig), request.query, request.unknownName,
    )
    val columns = request.sortConfig.gridStyle.columns
    val sectionIndexMap = if (
        request.query.isBlank() &&
        (
            request.sortConfig.field == AlbumSortField.ALBUM ||
                request.sortConfig.field == AlbumSortField.ALBUM_ARTIST
        )
    ) {
        buildMap {
            items.forEachIndexed { index, album ->
                val key = albumSectionKey(album, request.sortConfig.field)
                putIfAbsent(key, index - index % columns)
            }
        }
    } else {
        emptyMap()
    }
    AlbumPresentationState(
        items = items,
        sectionIndexMap = sectionIndexMap,
        query = request.query,
        sortConfig = request.sortConfig,
        sourceItems = projection.albums,
    )
}

internal fun artistPresentations(
    library: Flow<LibraryProjection>,
    requests: Flow<ArtistPresentationRequest>,
): Flow<ArtistPresentationState> = combine(library, requests) { projection, request ->
    val items = filterArtists(
        sortArtists(projection.artists, request.sortConfig), request.query, request.unknownName,
    )
    val sectionIndexMap = if (
        request.query.isBlank() &&
        request.sortConfig.field == ArtistSortField.NAME
    ) {
        buildMap {
            items.forEachIndexed { index, artist ->
                putIfAbsent(artistSectionKey(artist), index)
            }
        }
    } else {
        emptyMap()
    }
    ArtistPresentationState(
        items = items,
        sectionIndexMap = sectionIndexMap,
        query = request.query,
        sortConfig = request.sortConfig,
        sourceItems = projection.artists,
    )
}

internal fun folderPresentations(
    library: Flow<LibraryProjection>,
    requests: Flow<FolderPresentationRequest>,
): Flow<FolderPresentationState> = combine(library, requests) { projection, request ->
    val items = sortFolders(
        projection.folders,
        request.sortConfig,
    )
    val sectionIndexMap = if (request.sortConfig.field == FolderSortField.NAME) {
        buildMap {
            items.forEachIndexed { index, folder ->
                putIfAbsent(folderSectionKey(folder), index)
            }
        }
    } else {
        emptyMap()
    }
    FolderPresentationState(
        items = items,
        sectionIndexMap = sectionIndexMap,
        sortConfig = request.sortConfig,
        sourceItems = projection.folders,
    )
}
