package com.melox.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.melox.player.data.library.AlbumGroup
import com.melox.player.data.library.ArtistGroup
import com.melox.player.data.library.FolderGroup
import com.melox.player.model.BottomBarTab
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavKey

internal fun rootPagerUserScrollEnabled(
    selectedTab: BottomBarTab,
    homeRecommendationGestureActive: Boolean,
): Boolean = selectedTab != BottomBarTab.HOME || !homeRecommendationGestureActive

internal fun shouldTriggerTabSwitchHaptic(
    enabled: Boolean,
    selectedPage: Int,
    targetPage: Int,
): Boolean = enabled && selectedPage != targetPage

@Serializable
internal enum class AppRoute {
    ROOT,
    SCAN_SETTINGS,
    MUSIC_STATISTICS,
    LISTENING_STATISTICS,
    PLAYBACK_BEHAVIOR,
    AUDIO_OUTPUT,
    EQUALIZER,
    THEME_SETTINGS,
    NAVIGATION_STYLE_SETTINGS,
    PLAYBACK_STYLE_SETTINGS,
    INTERFACE_STYLE, // Saved routes from older versions redirect to Theme Settings.
    MAIN_BACKGROUND,
    LYRICS_SETTINGS,
    LYRICS_INTERFACE,
    CONTENT_SETTINGS,
    WIDGET_SETTINGS,
    SETTINGS_HOME,
    ABOUT,
    BACKUP,
    ALBUM_DETAIL,
    ARTIST_DETAIL,
    FOLDER_DETAIL,
    INTERNAL_STORAGE,
    PLAYLISTS,
    ALBUMS,
    ARTISTS,
    FOLDERS,
    PLAYLIST_DETAIL,
    BLOCKED_FOLDERS,
    HIDDEN_SONGS,
    SPONSOR,
}

@Serializable
internal enum class WindowDestination : NavKey {
    PLAYER_SCAFFOLD,
    UPDATE,
}

@Serializable
internal data class AppNavDestination(
    val route: AppRoute,
    val contentKey: String? = null,
    val depth: Int,
) : NavKey

// Keep miuix-nav identity tied to the stack slot so a return can swap the displayed
// detail object without changing a pop into a forward replacement transition.
internal fun AppNavDestination.entryContentKey(): String =
    if (route == AppRoute.INTERNAL_STORAGE) "melox:${route.name}:$depth:$contentKey"
    else "melox:${route.name}:$depth"

internal fun List<AppNavDestination>.missingLibraryDetailCount(
    albums: List<AlbumGroup>,
    artists: List<ArtistGroup>,
    folders: List<FolderGroup>,
): Int = lastIndex - indexOfLast { destination ->
    when (destination.route) {
        AppRoute.ALBUM_DETAIL -> albums.any { it.key == destination.contentKey }
        AppRoute.ARTIST_DETAIL -> artists.any { it.key == destination.contentKey }
        AppRoute.FOLDER_DETAIL -> folders.any { it.key == destination.contentKey }
        else -> true
    }
}

/** Keep drawing the last available detail until NavDisplay removes its entry. */
@Composable
internal fun <T : Any> rememberLibraryDetailForExit(contentKey: String?, detail: T?): T? {
    var lastDetail by remember(contentKey) { mutableStateOf<T?>(null) }
    if (detail != null) {
        SideEffect { lastDetail = detail }
    }
    return detail ?: lastDetail
}

internal fun selectedSidebarShortcut(
    destinations: List<AppNavDestination>,
    sidebarRoutes: List<AppRoute>,
): Int? = destinations.asReversed()
    .firstNotNullOfOrNull { destination -> sidebarRoutes.indexOf(destination.route).takeIf { it >= 0 } }

internal val BottomBarTab.standaloneRoute: AppRoute?
    get() = when (this) {
        BottomBarTab.PLAYLISTS -> AppRoute.PLAYLISTS
        BottomBarTab.ALBUMS -> AppRoute.ALBUMS
        BottomBarTab.ARTISTS -> AppRoute.ARTISTS
        BottomBarTab.FOLDERS -> AppRoute.FOLDERS
        else -> null
    }

internal fun sidebarShortcutPrimaryTab(route: AppRoute?): BottomBarTab? = when (route) {
    AppRoute.PLAYLISTS -> BottomBarTab.HOME
    AppRoute.ALBUMS, AppRoute.ARTISTS, AppRoute.FOLDERS -> BottomBarTab.LIBRARY
    else -> null
}

internal fun secondaryBottomBarTabs(visibleTabs: List<BottomBarTab>): List<BottomBarTab> = buildList {
    val visible = visibleTabs.toSet()
    for (tab in visibleTabs) {
        val children = when (tab) {
            BottomBarTab.HOME -> listOf(BottomBarTab.PLAYLISTS)
            BottomBarTab.LIBRARY -> listOf(
                BottomBarTab.ALBUMS,
                BottomBarTab.ARTISTS,
                BottomBarTab.FOLDERS,
            )
            else -> emptyList()
        }
        children.filterNot { it in visible }.forEach { if (it !in this) add(it) }
    }
}

internal fun synchronizeAppNavBackStack(
    backStack: NavBackStack,
    destinations: List<AppNavDestination>,
) {
    var sharedCount = 0
    while (sharedCount < backStack.size && sharedCount < destinations.size) {
        val current = backStack[sharedCount] as? AppNavDestination ?: break
        val target = destinations[sharedCount]
        if (current.entryContentKey() != target.entryContentKey()) break
        if (current != target) backStack[sharedCount] = target
        sharedCount += 1
    }
    while (backStack.size > sharedCount) backStack.removeAt(backStack.lastIndex)
    for (index in sharedCount until destinations.size) backStack.add(destinations[index])
}
