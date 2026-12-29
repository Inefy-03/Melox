package com.melox.player.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.LocalGlassSearchQuery
import com.melox.player.ui.component.PageScaffold
import com.melox.player.ui.component.SmallTopAppBar
import com.melox.player.ui.component.TopAppBar
import com.melox.player.ui.component.TopBarBackdrop
import com.melox.player.ui.component.refreshFixedWallpaperSample
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PlayerPage(
    title: String,
    outerPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    useSmallTopAppBar: Boolean,
    isRootPage: Boolean = true,
    hasAlphabetIndex: Boolean = false,
    subtitle: String = "",
    subtitleVisible: Boolean = true,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    trailingAction: @Composable () -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
    searchHeader: (@Composable (top.yukonga.miuix.kmp.blur.Backdrop?, Float) -> Unit)? = null,
    layoutKey: Any? = null,
    content: @Composable (PaddingValues, ScrollBehavior) -> Unit,
) {
    val landscapeNavigation = LocalLandscapeNavigation.current.takeIf { isRootPage }
    val replaceTitle = landscapeNavigation?.labels?.contains(title) == true
    val pageNavigationIcon: @Composable () -> Unit = { key(layoutKey) { navigationIcon() } }
    val pageBottomContent: @Composable () -> Unit = { key(layoutKey) { bottomContent() } }
    val pageActions: @Composable RowScope.() -> Unit = {
        key(layoutKey) { actions() }
        // Keep the menu anchor attached while the mode-dependent slots are rebuilt.
        trailingAction()
    }
    PageScaffold(
        layoutKey = layoutKey,
        searchHeader = searchHeader,
        hasAlphabetIndex = hasAlphabetIndex,
        topBar = {
            TopBarBackdrop {
                if (!isRootPage) {
                    TopAppBar(
                        title = title,
                        subtitle = subtitle,
                        subtitleColor = if (subtitleVisible) {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        } else Color.Transparent,
                        scrollBehavior = scrollBehavior,
                        navigationIcon = pageNavigationIcon,
                        actions = pageActions,
                        bottomContent = pageBottomContent,
                    )
                } else if (useSmallTopAppBar) {
                    SmallTopAppBar(
                        title = title,
                        subtitle = subtitle,
                        subtitleColor = if (subtitleVisible) {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        } else Color.Transparent,
                        inlineTitleEnabled = !replaceTitle,
                        modifier = Modifier,
                        navigationIcon = pageNavigationIcon,
                        actions = pageActions,
                        scrollBehavior = scrollBehavior,
                        bottomContent = pageBottomContent,
                    )
                } else {
                    TopAppBar(
                        title = title,
                        subtitle = subtitle,
                        subtitleColor = if (subtitleVisible) {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        } else Color.Transparent,
                        modifier = Modifier,
                        navigationIcon = pageNavigationIcon,
                        actions = pageActions,
                        scrollBehavior = scrollBehavior,
                        bottomContent = pageBottomContent,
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
