package com.melox.player.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.LocalGlassSearchQuery
import com.melox.player.ui.component.PageScaffold
import com.melox.player.ui.component.SmallTopAppBar
import com.melox.player.ui.component.TopAppBar
import com.melox.player.ui.component.TopBarBackdrop
import com.melox.player.ui.component.refreshFixedWallpaperSample
import top.yukonga.miuix.kmp.basic.ScrollBehavior

@Composable
internal fun PlayerPage(
    title: String,
    outerPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    useSmallTopAppBar: Boolean,
    isRootPage: Boolean = true,
    hasAlphabetIndex: Boolean = false,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
    content: @Composable (PaddingValues, ScrollBehavior) -> Unit,
) {
    val landscapeNavigation = LocalLandscapeNavigation.current.takeIf { isRootPage }
    val replaceTitle = landscapeNavigation?.labels?.contains(title) == true
    PageScaffold(
        hasAlphabetIndex = hasAlphabetIndex,
        topBar = {
            TopBarBackdrop {
                if (!isRootPage) {
                    TopAppBar(
                        title = title,
                        scrollBehavior = scrollBehavior,
                        navigationIcon = navigationIcon,
                        actions = actions,
                        bottomContent = bottomContent,
                    )
                } else if (useSmallTopAppBar) {
                    SmallTopAppBar(
                        title = title,
                        inlineTitleEnabled = !replaceTitle,
                        modifier = Modifier,
                        navigationIcon = navigationIcon,
                        actions = actions,
                        scrollBehavior = scrollBehavior,
                        bottomContent = bottomContent,
                    )
                } else {
                    TopAppBar(
                        title = title,
                        modifier = Modifier,
                        navigationIcon = navigationIcon,
                        actions = actions,
                        scrollBehavior = scrollBehavior,
                        bottomContent = bottomContent,
                    )
                }
            }
        },
    ) { innerPadding ->
        val showingSearch = LocalGlassSearchQuery.current != null
        // The page bar owns top/system insets; the outer scaffold owns bottom-bar clearance.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (showingSearch) Modifier else Modifier.refreshFixedWallpaperSample()),
        ) {
            content(
                innerPadding.adjustPadding(
                    bottom = {
                        val outerBottom = outerPadding.calculateBottomPadding()
                        if (showingSearch) maxOf(it, outerBottom) else outerBottom
                    },
                ),
                scrollBehavior,
            )
        }
    }
}
