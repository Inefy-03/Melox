package com.melox.player.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.melox.player.data.library.INTERNAL_STORAGE_ROOT
import com.melox.player.model.BottomBarTab
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Only stable navigation identifiers and positions cross an APK boundary. No UI objects,
// pending actions, dialogs, or serialized Compose state from the previous installation.
@Serializable
internal data class TaskNavigation(
    val tab: String? = null,
    val route: AppRoute = AppRoute.ROOT,
    val shortcut: Boolean = false,
    val libraryPage: Int = 0,
    val libraryParent: AppRoute = AppRoute.ROOT,
    val album: String? = null,
    val artist: String? = null,
    val folder: String? = null,
    val directory: String = INTERNAL_STORAGE_ROOT,
    val playlist: String? = null,
    val playlistParent: AppRoute = AppRoute.ROOT,
    val albumParent: AppRoute = AppRoute.ROOT,
    val parentArtist: String? = null,
    val artistParent: AppRoute = AppRoute.ROOT,
    val parentAlbum: String? = null,
    val equalizer: Boolean = false,
    val returnToPlayer: Boolean = false,
    val playerOpen: Boolean = false,
    val artworkPage: Boolean = true,
    val positions: Map<String, ScrollPosition> = emptyMap(),
) {
    fun initialTab(visible: List<BottomBarTab>, default: BottomBarTab): BottomBarTab =
        visible.firstOrNull { it.name == tab } ?: default

    fun encode(): String = format.encodeToString(this)

    companion object {
        const val MAX_LENGTH = 32 * 1024
        private val format by lazy {
            Json {
                ignoreUnknownKeys = true
                coerceInputValues = true
            }
        }

        fun decode(encoded: String?): TaskNavigation? {
            if (encoded == null || encoded.length > MAX_LENGTH) return null
            val state = runCatching { format.decodeFromString<TaskNavigation>(encoded) }.getOrNull() ?: return null
            val validRoute = when (state.route) {
                AppRoute.ALBUM_DETAIL -> !state.album.isNullOrBlank()
                AppRoute.ARTIST_DETAIL -> !state.artist.isNullOrBlank()
                AppRoute.FOLDER_DETAIL -> !state.folder.isNullOrBlank()
                AppRoute.PLAYLIST_DETAIL -> !state.playlist.isNullOrBlank()
                AppRoute.EQUALIZER -> false // The equalizer is an overlay on a base route.
                else -> true
            }
            return state.copy(
                route = if (validRoute) state.route else AppRoute.ROOT,
                libraryParent = when (state.libraryParent) {
                    AppRoute.ALBUMS, AppRoute.ARTISTS, AppRoute.FOLDERS, AppRoute.PLAYLISTS -> state.libraryParent
                    AppRoute.PLAYLIST_DETAIL if !state.playlist.isNullOrBlank() -> state.libraryParent
                    else -> AppRoute.ROOT
                },
                playlistParent = if (state.playlistParent == AppRoute.PLAYLISTS) AppRoute.PLAYLISTS else AppRoute.ROOT,
                albumParent = if (state.albumParent == AppRoute.ARTIST_DETAIL && !state.parentArtist.isNullOrBlank())
                    AppRoute.ARTIST_DETAIL else AppRoute.ROOT,
                artistParent = if (state.artistParent == AppRoute.ALBUM_DETAIL && !state.parentAlbum.isNullOrBlank())
                    AppRoute.ALBUM_DETAIL else AppRoute.ROOT,
                positions = state.positions.filterValues { it.index >= 0 && it.offset >= 0 },
            )
        }
    }
}

@Serializable
internal data class ScrollPosition(val index: Int, val offset: Int)

// Read positions only at a handoff or system save, never on every scroll frame.
internal class TaskScrollPositions(initial: Map<String, ScrollPosition>) {
    private val pending = initial.toMutableMap()
    private val readers = mutableMapOf<String, () -> ScrollPosition>()

    fun initial(key: String) = pending[key]
    fun snapshot() = pending + readers.mapValues { it.value() }

    @Composable
    fun Track(key: String, state: Any, read: () -> ScrollPosition) {
        DisposableEffect(key, state) {
            pending.remove(key)
            readers[key] = read
            onDispose { readers.remove(key, read) }
        }
    }
}

internal val LocalTaskScrollPositions = staticCompositionLocalOf<TaskScrollPositions?> { null }

@Composable
internal fun rememberTaskListState(key: String): LazyListState {
    val positions = LocalTaskScrollPositions.current
    val start = remember(key) { positions?.initial(key) }
    val state = rememberLazyListState(start?.index ?: 0, start?.offset ?: 0)
    positions?.Track(key, state) { ScrollPosition(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset) }
    return state
}

@Composable
internal fun rememberTaskGridState(key: String): LazyGridState {
    val positions = LocalTaskScrollPositions.current
    val start = remember(key) { positions?.initial(key) }
    val state = rememberLazyGridState(start?.index ?: 0, start?.offset ?: 0)
    positions?.Track(key, state) { ScrollPosition(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset) }
    return state
}

@Composable
internal fun rememberTaskPagerState(key: String, pageCount: Int): PagerState {
    val positions = LocalTaskScrollPositions.current
    val start = remember(key) { positions?.initial(key)?.index }
    val state = rememberPagerState(initialPage = start?.takeIf { it in 0 until pageCount } ?: 0) { pageCount }
    positions?.Track(key, state) { ScrollPosition(state.targetPage, 0) }
    return state
}
