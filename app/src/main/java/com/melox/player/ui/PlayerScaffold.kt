package com.melox.player.ui

import com.melox.player.ui.component.filledMusic1
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.FolderFill
import top.yukonga.miuix.kmp.icon.symbol.ContactsFill
import top.yukonga.miuix.kmp.icon.symbol.Album
import top.yukonga.miuix.kmp.icon.symbol.Item
import top.yukonga.miuix.kmp.material.EdgeStroke
import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.ui.component.BottomSearchAction
import com.melox.player.model.BottomBarStyle
import com.melox.player.model.BottomBarTab
import com.melox.player.ui.component.FixedPageBackgroundHost
import com.melox.player.ui.component.GaussianBlurredBar
import com.melox.player.ui.component.LocalCustomPageBackground
import com.melox.player.ui.component.miuixBarColor
import com.melox.player.ui.component.pageTextureBlur
import com.melox.player.ui.component.playback.miniPlayerArtworkSize
import com.melox.player.ui.component.playback.miniPlayerArtworkCornerRadius
import com.melox.player.ui.component.playback.miniPlayerHeight
import com.melox.player.ui.component.rememberBlurBackdrop
import com.melox.player.ui.component.rememberPageSurfaceBackdrop
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.nav.transition.NavSettleSpec
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.utils.getRoundedCorner
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.basic.NavigationRailState
import top.yukonga.miuix.kmp.basic.NavigationRailValue
import top.yukonga.miuix.kmp.basic.VerticalDivider
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.DividerDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.basic.rememberNavigationRailState
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class MiniPlayerChrome(
    val style: BottomBarStyle,
    val backdrop: LayerBackdrop?,
    val blurActive: Boolean,
    val liquidGlassActive: Boolean,
    val isDark: Boolean,
    val floatingHighlight: State<EdgeStroke>? = null,
    val smallPlayerBar: Boolean = false,
    val useIosLikeLayout: Boolean = false,
    val glassBackdrop: top.yukonga.miuix.kmp.blur.LayerBackdrop? = null,
    /** Aligns the player card with the bottom edge of its slot instead of reserving the floating bottom gap. */
    val cardBottomAligned: Boolean = false,
) {
    val usesSmallPlayerBar: Boolean
        get() = smallPlayerBar && style.supportsSmallPlayerBar && !useIosLikeLayout

    val height: Dp
        get() = miniPlayerHeight(if (useIosLikeLayout) BottomBarStyle.FLOATING else style, usesSmallPlayerBar)

    val cornerRadius: Dp
        get() = when (style) {
            BottomBarStyle.NORMAL -> 18.dp
            BottomBarStyle.GLASS -> height / 2
            else -> 32.dp
        }

    val contentFraction: Float
        get() = if (style == BottomBarStyle.GLASS) {
            val compactHeight = miniPlayerHeight(BottomBarStyle.FLOATING, true)
            val regularHeight = miniPlayerHeight(BottomBarStyle.FLOATING, false)
            ((height - compactHeight) / (regularHeight - compactHeight)).coerceIn(0f, 1f)
        } else {
            1f
        }

    val artworkSize: Dp
        get() = if (style == BottomBarStyle.GLASS && !useIosLikeLayout) 36.dp
            else miniPlayerArtworkSize(style == BottomBarStyle.NORMAL, usesSmallPlayerBar)

    fun glassArtworkStartPadding(circular: Boolean): Dp =
        if (circular) (height - artworkSize) / 2 else 16.dp

    val glassArtworkCornerRadius: Dp
        get() = 6.dp

    fun artworkCornerRadius(circular: Boolean): Dp = when {
        circular -> artworkSize / 2
        style == BottomBarStyle.GLASS && !useIosLikeLayout -> glassArtworkCornerRadius
        else -> miniPlayerArtworkCornerRadius(style == BottomBarStyle.NORMAL, usesSmallPlayerBar)
    }
}

internal const val NORMAL_BAR_STROKE_ALPHA = 0.42f
private const val NAVIGATION_ENTER_DURATION_MILLIS = 280
private const val NAVIGATION_EXIT_DURATION_MILLIS = 240
private const val NAVIGATION_FADE_IN_DURATION_MILLIS = 180
private const val NAVIGATION_FADE_OUT_DURATION_MILLIS = 140

internal val BottomBarTab.navigationLabelRes: Int
    get() = when (this) {
        BottomBarTab.HOME -> R.string.navigation_home
        BottomBarTab.SONGS -> R.string.navigation_music
        BottomBarTab.LIBRARY -> R.string.navigation_library
        BottomBarTab.SETTINGS -> R.string.navigation_settings
        BottomBarTab.PLAYLISTS -> R.string.home_playlists_title
        BottomBarTab.ALBUMS -> R.string.navigation_albums
        BottomBarTab.ARTISTS -> R.string.navigation_artists
        BottomBarTab.FOLDERS -> R.string.navigation_folders
    }

@Composable
internal fun rootNavigationItems(tabs: List<BottomBarTab>): List<NavigationItem> = tabs.map { tab ->
    val label = stringResource(tab.navigationLabelRes)
    val icon = remember(tab) {
        when (tab) {
            BottomBarTab.HOME -> MiuixIcons.Symbol.HomeFill.toImageVector()
            BottomBarTab.SONGS -> filledMusic1
            BottomBarTab.LIBRARY -> MiuixIcons.Symbol.SmartAlbum.toImageVector()
            BottomBarTab.SETTINGS -> MiuixIcons.Symbol.SettingsFill.toImageVector()
            BottomBarTab.PLAYLISTS -> MiuixIcons.Symbol.Item.toImageVector()
            BottomBarTab.ALBUMS -> MiuixIcons.Symbol.Album.toImageVector()
            BottomBarTab.ARTISTS -> MiuixIcons.Symbol.ContactsFill.toImageVector()
            BottomBarTab.FOLDERS -> MiuixIcons.Symbol.FolderFill.toImageVector()
        }
    }
    NavigationItem(label = label, icon = icon)
}

/** Holds the persistent bottom navigation while pages render inside the shared Pager. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun PlayerScaffold(
    selectedTab: Int,
    visibleTabs: List<BottomBarTab>,
    onTabSelected: (Int) -> Unit,
    showNavigation: Boolean,
    playerNavigationOffset: () -> Float,
    showNavigationRailOnSecondary: Boolean = false,
    navigationHideMotion: NavSettleSpec.Tween? = null,
    persistedNavigationRailExpanded: Boolean = true,
    onNavigationRailExpandedChange: (Boolean) -> Unit = {},
    bottomBarStyle: BottomBarStyle,
    smallPlayerBar: Boolean,
    liquidGlassSupported: Boolean,
    isDark: Boolean,
    blurEnabled: Boolean,
    backdropRefreshKey: Any,
    backdropPagingSignal: () -> Float,
    miniPlayer: @Composable (MiniPlayerChrome, Modifier) -> Unit,
    bottomSearchAction: BottomSearchAction? = null,
    showBottomSearch: Boolean = bottomSearchAction != null,
    searchExpanded: Boolean = false,
    searchOpen: Boolean = false,
    sidebarShortcutItems: List<NavigationItem> = emptyList(),
    selectedSidebarShortcut: Int? = null,
    selectedSidebarPrimaryTab: Int? = null,
    onSidebarShortcutSelected: (Int) -> Unit = {},
    content: @Composable (PaddingValues, navigationRailExpanded: Boolean) -> Unit,
) {
    val currentContent by rememberUpdatedState(content)
    // Keep NavDisplay and its entry dispatchers alive when adaptive scaffold branches change.
    val stableContent = remember {
        movableContentOf<PaddingValues, Boolean> { padding, railExpanded ->
            currentContent(padding, railExpanded)
        }
    }
    val effectiveStyle = resolveBottomBarStyle(bottomBarStyle, liquidGlassSupported)
    val navigationItems = rootNavigationItems(visibleTabs)
    val windowSize = adaptiveWindowSize()
    val density = LocalDensity.current
    val windowWidth = with(density) { windowSize.width.toDp() }
    val windowHeight = with(density) { windowSize.height.toDp() }
    val useNavigationRail = shouldUseNavigationRail(
        windowWidth = windowWidth,
        windowHeight = windowHeight,
        effectiveStyle = effectiveStyle,
    )
    val landscape = isMiuixWideLayout(windowWidth, windowHeight)
    val phoneLandscape = isPhoneLandscape(windowWidth, windowHeight)
    val effectiveSmallPlayerBar = smallPlayerBar && !landscape && effectiveStyle.supportsSmallPlayerBar
    val expandNavigationRail = landscape && windowWidth >= 1200.dp
    val navigationRailState = rememberNavigationRailState(
        initialValue = if (expandNavigationRail && persistedNavigationRailExpanded) {
            NavigationRailValue.Expanded
        } else {
            NavigationRailValue.Collapsed
        },
    )
    val normalBarBackdrop = if (effectiveStyle == BottomBarStyle.NORMAL) {
        key(useNavigationRail) { rememberBlurBackdrop() }
    } else null
    val refreshesBackdrop = when (effectiveStyle) {
        BottomBarStyle.NORMAL -> normalBarBackdrop != null || LocalCustomPageBackground.current != null
        BottomBarStyle.GLASS -> landscape && LocalCustomPageBackground.current != null
        else -> false
    }
    val backdropRefreshSignal: (() -> Float)? = if (refreshesBackdrop) {
        val routeBackdropRefresh = remember { Animatable(1f) }
        val currentPagingSignal by rememberUpdatedState(backdropPagingSignal)
        LaunchedEffect(backdropRefreshKey) {
            routeBackdropRefresh.snapTo(0f)
            routeBackdropRefresh.animateTo(1f, tween(650))
        }
        remember { { routeBackdropRefresh.value + currentPagingSignal() } }
    } else null
    LaunchedEffect(expandNavigationRail) {
        if (!expandNavigationRail) {
            navigationRailState.collapse()
        } else if (persistedNavigationRailExpanded) {
            navigationRailState.expand()
        }
    }
    LaunchedEffect(
        navigationRailState.currentValue,
        useNavigationRail,
        effectiveStyle,
        windowWidth,
        windowHeight,
    ) {
        if (useNavigationRail && effectiveStyle == BottomBarStyle.NORMAL &&
            landscape
        ) {
            onNavigationRailExpandedChange(navigationRailState.isExpanded)
        }
    }
    if (landscape && effectiveStyle == BottomBarStyle.GLASS && phoneLandscape) {
        key(navigationItems) {
            GlassLandscapeBottomBarPlayerScaffold(
                navigationItems = navigationItems,
                selectedTab = selectedSidebarPrimaryTab ?: selectedTab,
                onTabSelected = onTabSelected,
                blurEnabled = blurEnabled,
                isDark = isDark,
                playerNavigationOffset = playerNavigationOffset,
                miniPlayer = miniPlayer,
                refreshSignal = backdropRefreshSignal ?: { 0f },
                bottomSearchAction = bottomSearchAction,
                showBottomSearch = showBottomSearch,
                searchExpanded = searchExpanded,
                searchOpen = searchOpen,
                content = { padding -> stableContent(padding, false) },
            )
        }
        return
    }
    if (landscape && effectiveStyle == BottomBarStyle.GLASS) {
        key(navigationItems, sidebarShortcutItems) {
            GlassLandscapePlayerScaffold(
                navigationItems = navigationItems, selectedTab = selectedSidebarPrimaryTab ?: selectedTab, onTabSelected = onTabSelected,
                showNavigation = showNavigation || showNavigationRailOnSecondary,
                blurEnabled = blurEnabled, isDark = isDark,
                miniPlayer = miniPlayer, refreshSignal = backdropRefreshSignal ?: { 0f },
                shortcutItems = sidebarShortcutItems, selectedShortcut = selectedSidebarShortcut,
                onShortcutSelected = onSidebarShortcutSelected,
                content = { padding -> stableContent(padding, false) },
            )
        }
        return
    }

    if (effectiveStyle == BottomBarStyle.GLASS) {
        GlassPortraitPlayerScaffold(
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            navigationItems = navigationItems,
            blurEnabled = blurEnabled,
            effectsSupported = liquidGlassSupported,
            isDark = isDark,
            showNavigation = showNavigation,
            playerNavigationOffset = playerNavigationOffset,
            miniPlayer = miniPlayer,
            bottomSearchAction = bottomSearchAction,
            showBottomSearch = showBottomSearch,
            content = { padding -> stableContent(padding, false) },
        )
        return
    }

    if (landscape && effectiveStyle == BottomBarStyle.LIQUID_GLASS) {
        LandscapeFloatingPlayerScaffold(
            navigationItems = navigationItems, selectedTab = selectedTab, onTabSelected = onTabSelected,
            showNavigation = showNavigation || showNavigationRailOnSecondary,
            blurEnabled = blurEnabled,
            liquidGlassSupported = liquidGlassSupported, isDark = isDark,
            miniPlayer = miniPlayer, content = { padding -> stableContent(padding, false) },
        )
        return
    }

    if (useNavigationRail && landscape) {
        val pageBackdrop = normalBarBackdrop
        val railWidth = remember { mutableIntStateOf(0) }
        val railInsets = remember(density) {
            landscapeRailInsets { with(density) { railWidth.intValue.toDp() } }
        }
        val railPadding = railInsets.asPaddingValues()
        val navigationRailVisible = showNavigation || showNavigationRailOnSecondary
        val navigationBarBottomInset = WindowInsets.navigationBars
            .only(WindowInsetsSides.Bottom)
            .asPaddingValues()
            .calculateBottomPadding()
        val miniPlayerBottomPadding = normalMiniPlayerBottomPadding(
            windowWidth, windowHeight, navigationBarBottomInset,
        )
        val miniPlayerVerticalOffset = if (navigationBarBottomInset > 0.dp) {
            (PLAYER_NORMAL_MINI_PLAYER_INTERNAL_PADDING - navigationBarBottomInset)
                .coerceAtLeast(0.dp)
        } else {
            0.dp
        }
        FixedPageBackgroundHost(Modifier.fillMaxSize(), refreshSignal = backdropRefreshSignal ?: { 0f }) {
            Box(modifier = Modifier.fillMaxSize().refreshBackdropOnDraw(backdropRefreshSignal)) {
                Box(
                    Modifier.zIndex(1f).onSizeChanged { railWidth.intValue = it.width },
                ) {
                    AnimatedVisibility(
                        visible = navigationRailVisible,
                        enter = fadeIn(tween(NAVIGATION_FADE_IN_DURATION_MILLIS)) +
                            expandHorizontally(tween(NAVIGATION_ENTER_DURATION_MILLIS)),
                        exit = fadeOut(tween(NAVIGATION_FADE_OUT_DURATION_MILLIS)) +
                            shrinkHorizontally(tween(NAVIGATION_EXIT_DURATION_MILLIS)),
                    ) {
                        StableStatusBarNavigationRail(
                            state = navigationRailState,
                            backdrop = pageBackdrop,
                        ) {
                            navigationItems.forEachIndexed { index, item ->
                                NavigationRailItem(
                                    selected = selectedTab == index,
                                    onClick = { onTabSelected(index) },
                                    icon = item.icon,
                                    label = item.label,
                                )
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .consumeNavigationRailStartInsets(navigationRailVisible),
                ) {
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = Color.Transparent,
                        bottomBar = {
                            Spacer(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(
                                        miniPlayerHeight(BottomBarStyle.NORMAL, effectiveSmallPlayerBar) +
                                            miniPlayerBottomPadding,
                                    ),
                            )
                        },
                    ) { innerPadding ->
                        // Both overlays sample the same page layer without recording each other.
                        Box(modifier = Modifier.fillMaxSize().then(pageBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier)) {
                            CompositionLocalProvider(LocalOriginalNavigationRailInsets provides railInsets) {
                                stableContent(innerPadding, navigationRailVisible && navigationRailState.isExpanded)
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(railPadding)
                            .padding(bottom = miniPlayerBottomPadding)
                            .windowInsetsPadding(
                                WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                                    .only(WindowInsetsSides.Horizontal),
                            )
                            .padding(horizontal = 16.dp - PLAYER_NORMAL_MINI_PLAYER_INTERNAL_PADDING),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(
                            modifier = Modifier
                                .offset(y = miniPlayerVerticalOffset)
                                .widthIn(max = 720.dp)
                                .fillMaxWidth(),
                        ) {
                            miniPlayer(
                                MiniPlayerChrome(
                                    style = BottomBarStyle.NORMAL,
                                    smallPlayerBar = effectiveSmallPlayerBar,
                                    backdrop = pageBackdrop,
                                    blurActive = pageBackdrop != null,
                                    liquidGlassActive = false,
                                    isDark = isDark,
                                ),
                                Modifier,
                            )
                        }
                    }
                }
            }


        }
        return
    }

    if (useNavigationRail) {
        val navigationRailVisible = showNavigation || showNavigationRailOnSecondary
        FixedPageBackgroundHost(Modifier.fillMaxSize(), refreshSignal = backdropRefreshSignal ?: { 0f }) {
            val navigationRailBackdrop = rememberPageSurfaceBackdrop()
            val navigationRailModifier = navigationRailBackdrop?.let {
                Modifier.pageTextureBlur(it)
            } ?: Modifier
            val navigationRailColor = if (navigationRailBackdrop != null) {
                Color.Transparent
            } else {
                MiuixTheme.colorScheme.surface
            }
            Row(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visible = navigationRailVisible,
                    enter = fadeIn(tween(NAVIGATION_FADE_IN_DURATION_MILLIS)) +
                        expandHorizontally(tween(NAVIGATION_ENTER_DURATION_MILLIS)),
                    exit = fadeOut(tween(NAVIGATION_FADE_OUT_DURATION_MILLIS)) +
                        shrinkHorizontally(tween(NAVIGATION_EXIT_DURATION_MILLIS)),
                ) {
                    NavigationRail(
                        modifier = navigationRailModifier,
                        color = navigationRailColor,
                    ) {
                        navigationItems.forEachIndexed { index, item ->
                            NavigationRailItem(
                                selected = selectedTab == index,
                                onClick = { onTabSelected(index) },
                                icon = item.icon,
                                label = item.label,
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clipToBounds()
                        .consumeNavigationRailStartInsets(navigationRailVisible),
                ) {
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = Color.Transparent,
                        bottomBar = {
                            Column {
                                miniPlayer(
                                    MiniPlayerChrome(
                                        style = BottomBarStyle.NORMAL,
                                        smallPlayerBar = effectiveSmallPlayerBar,
                                        backdrop = null,
                                        blurActive = false,
                                        liquidGlassActive = false,
                                        isDark = isDark,
                                    ),
                                    Modifier,
                                )
                                Spacer(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .navigationBarsPadding(),
                                )
                            }
                        },
                    ) { innerPadding ->
                        Box(modifier = Modifier.fillMaxSize()) {
                            stableContent(innerPadding, false)
                        }
                    }
                }
            }
        }
        return
    }

    if (effectiveStyle != BottomBarStyle.NORMAL) {
        IosLikeFloatingPlayerScaffold(
            bottomSearchAction = bottomSearchAction,
            showBottomSearch = showBottomSearch,
            searchExpanded = searchExpanded,
            searchOpen = searchOpen,
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            navigationItems = navigationItems,
            blurEnabled = blurEnabled,
            bottomBarStyle = effectiveStyle,
            liquidGlassEnabled = bottomBarStyle == BottomBarStyle.LIQUID_GLASS && blurEnabled,
            smallPlayerBar = effectiveSmallPlayerBar,
            effectsSupported = liquidGlassSupported,
            isDark = isDark,
            showNavigation = showNavigation,
            navigationHideMotion = navigationHideMotion,
            playerNavigationOffset = playerNavigationOffset,
            miniPlayer = miniPlayer,
            content = { padding -> stableContent(padding, false) },
        )
    } else {
        BasePlayerScaffold(
            smallPlayerBar = effectiveSmallPlayerBar,
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
            navigationItems = navigationItems,
            bottomBarBackdrop = normalBarBackdrop,
            isDark = isDark,
            showNavigation = showNavigation,
            navigationHideMotion = navigationHideMotion,
            playerNavigationOffset = playerNavigationOffset,
            miniPlayer = miniPlayer,
            backdropRefreshSignal = backdropRefreshSignal,
            content = { padding -> stableContent(padding, false) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StableStatusBarNavigationRail(
    state: NavigationRailState,
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.surface,
    statusBarInsets: WindowInsets = WindowInsets.statusBarsIgnoringVisibility,
    scrollState: ScrollState = rememberScrollState(),
    backdrop: LayerBackdrop? = null,
    defaultWindowInsetsPadding: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val railSurface = if (backdrop != null) modifier.pageTextureBlur(backdrop)
        else modifier.background(color)
    val topInsets = if (defaultWindowInsetsPadding) {
        Modifier.windowInsetsPadding(statusBarInsets.only(WindowInsetsSides.Top))
            .consumeWindowInsets(WindowInsets.statusBars.only(WindowInsetsSides.Top))
    } else Modifier
    Row(railSurface.fillMaxHeight()) {
        NavigationRail(
            state = state,
            modifier = topInsets,
            color = Color.Transparent,
            showDivider = false,
            defaultWindowInsetsPadding = defaultWindowInsetsPadding,
            scrollState = scrollState,
            expandContentDescription = stringResource(R.string.navigation_expand),
            collapseContentDescription = stringResource(R.string.navigation_collapse),
            content = content,
        )
        VerticalDivider()
    }
}

internal fun resolveBottomBarStyle(
    bottomBarStyle: BottomBarStyle,
    liquidGlassSupported: Boolean,
): BottomBarStyle = com.melox.player.model.availableBottomBarStyle(bottomBarStyle, liquidGlassSupported)

internal fun shouldUseNavigationRail(
    windowWidth: Dp,
    windowHeight: Dp,
    effectiveStyle: BottomBarStyle,
): Boolean = isMiuixWideLayout(windowWidth, windowHeight) &&
    effectiveStyle == BottomBarStyle.NORMAL

internal fun isMiuixWideLayout(
    windowWidth: Dp,
    windowHeight: Dp,
): Boolean {
    if (windowWidth <= 0.dp) return false
    val heightToWidthRatio = windowHeight.value / windowWidth.value
    return windowWidth >= 840.dp ||
        (windowWidth >= 600.dp && heightToWidthRatio < 1.2f)
}

/**
 * 手机横屏：宽大于高且短边 < 600dp（与 MGAide `rememberIsPhoneLandscapeLive` 同口径）。
 * 横屏宽屏（平板 / 折叠屏展开，短边 ≥ 600dp）保留左侧栏，不套用手机横屏底栏。
 */
internal fun isPhoneLandscape(
    windowWidth: Dp,
    windowHeight: Dp,
): Boolean = windowWidth > windowHeight && windowHeight > 0.dp &&
    minOf(windowWidth, windowHeight) < 600.dp

internal val LocalAdaptiveWindowSize = staticCompositionLocalOf<IntSize?> { null }

@Composable
internal fun adaptiveWindowSize(): IntSize =
    LocalAdaptiveWindowSize.current ?: LocalWindowInfo.current.containerSize

@Composable
internal fun usesMiuixSmallTopAppBar(): Boolean {
    val windowSize = adaptiveWindowSize()
    val density = LocalDensity.current
    return isMiuixWideLayout(
        windowWidth = with(density) { windowSize.width.toDp() },
        windowHeight = with(density) { windowSize.height.toDp() },
    )
}

internal fun usesNormalMiniPlayerChrome(
    renderedBottomBarStyle: BottomBarStyle,
    liquidGlassSupported: Boolean,
): Boolean {
    val resolvedStyle = resolveBottomBarStyle(renderedBottomBarStyle, liquidGlassSupported)
    return resolvedStyle == BottomBarStyle.NORMAL
}

internal fun shouldUseImmediateSidebarNavigation(
    windowWidth: Dp,
    windowHeight: Dp,
    style: BottomBarStyle,
): Boolean = style == BottomBarStyle.GLASS && windowHeight > 0.dp && windowWidth > windowHeight

internal fun shouldShowNavigation(
    currentRouteIsRoot: Boolean,
    landscape: Boolean,
    requestedBottomBarStyle: BottomBarStyle,
    renderedBottomBarStyle: BottomBarStyle = requestedBottomBarStyle,
    hideBottomBarOnSecondary: Boolean = true,
): Boolean = (currentRouteIsRoot || !hideBottomBarOnSecondary) &&
    (!landscape || requestedBottomBarStyle == BottomBarStyle.GLASS || requestedBottomBarStyle == BottomBarStyle.NORMAL ||
        renderedBottomBarStyle != BottomBarStyle.NORMAL)

private val PLAYER_NORMAL_MINI_PLAYER_INTERNAL_PADDING = 6.dp

internal fun dockedNavigationBarCornerGap(cornerRadius: Dp): Dp =
    (cornerRadius * 0.25f).coerceIn(0.dp, 21.dp)

internal fun normalMiniPlayerBottomPadding(
    windowWidth: Dp,
    windowHeight: Dp,
    navigationBarBottomInset: Dp,
): Dp {
    val wideLayout = isMiuixWideLayout(windowWidth, windowHeight)
    val visibleBottomPadding = if (navigationBarBottomInset > 0.dp) {
        navigationBarBottomInset + if (wideLayout) 0.dp else 6.dp
    } else if (wideLayout) {
        16.dp
    } else {
        24.dp
    }
    return (visibleBottomPadding - PLAYER_NORMAL_MINI_PLAYER_INTERNAL_PADDING)
        .coerceAtLeast(0.dp)
}

@Composable
private fun Modifier.consumeNavigationRailStartInsets(
    navigationRailVisible: Boolean,
): Modifier = if (navigationRailVisible) {
    consumeWindowInsets(
        WindowInsets.displayCutout.only(WindowInsetsSides.Start)
            .union(WindowInsets.navigationBars.only(WindowInsetsSides.Start)),
    )
} else {
    this
}

@Composable
private fun BasePlayerScaffold(
    smallPlayerBar: Boolean,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    navigationItems: List<NavigationItem>,
    bottomBarBackdrop: LayerBackdrop?,
    isDark: Boolean,
    showNavigation: Boolean,
    navigationHideMotion: NavSettleSpec.Tween?,
    playerNavigationOffset: () -> Float,
    miniPlayer: @Composable (MiniPlayerChrome, Modifier) -> Unit,
    backdropRefreshSignal: (() -> Float)?,
    content: @Composable (PaddingValues) -> Unit,
) {
    val density = LocalDensity.current
    val windowSize = adaptiveWindowSize()
    val windowWidth = with(density) { windowSize.width.toDp() }
    val windowHeight = with(density) { windowSize.height.toDp() }
    val navigationBarBottomInset = WindowInsets.navigationBars
        .only(WindowInsetsSides.Bottom)
        .asPaddingValues()
        .calculateBottomPadding()
    val miniPlayerNavigationGap by animateDpAsState(
        targetValue = if (showNavigation) 0.dp else normalMiniPlayerBottomPadding(
            windowWidth, windowHeight, navigationBarBottomInset,
        ),
        animationSpec = navigationBarAnimationSpec(showNavigation, navigationHideMotion),
        label = "normalMiniPlayerNavigationGap",
    )

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            Column {
                Box(modifier = Modifier.padding(bottom = miniPlayerNavigationGap)) {
                    miniPlayer(
                        MiniPlayerChrome(
                            style = BottomBarStyle.NORMAL,
                            smallPlayerBar = smallPlayerBar,
                            backdrop = bottomBarBackdrop,
                            blurActive = bottomBarBackdrop != null,
                            liquidGlassActive = false,
                            isDark = isDark,
                        ),
                        Modifier,
                    )
                }
                AnimatedVisibility(
                    modifier = Modifier.graphicsLayer { translationY = playerNavigationOffset() },
                    visible = showNavigation,
                    enter = slideInVertically(
                        animationSpec = tween(NAVIGATION_ENTER_DURATION_MILLIS),
                        initialOffsetY = { it },
                    ) + expandVertically(tween(NAVIGATION_ENTER_DURATION_MILLIS)) +
                        fadeIn(tween(NAVIGATION_FADE_IN_DURATION_MILLIS)),
                    exit = slideOutVertically(
                        animationSpec = navigationBarAnimationSpec(false, navigationHideMotion),
                        targetOffsetY = { it },
                    ) + shrinkVertically(navigationBarAnimationSpec(false, navigationHideMotion)) +
                        if (navigationHideMotion == null) {
                            fadeOut(tween(NAVIGATION_FADE_OUT_DURATION_MILLIS))
                        } else {
                            ExitTransition.None
                        },
                ) {
                    DockedPortraitNavigationBar(
                        items = navigationItems,
                        selectedTab = selectedTab,
                        onTabSelected = onTabSelected,
                        backdrop = bottomBarBackdrop,
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .refreshBackdropOnDraw(backdropRefreshSignal)
                .then(
                    bottomBarBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier,
                ),
        ) {
            content(innerPadding)
        }
    }
}

@Composable
internal fun DockedPortraitNavigationBar(
    items: List<NavigationItem>,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    backdrop: LayerBackdrop? = null,
    previewBottomGap: Dp? = null,
) {
    val safeInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
    val hasBottomSafeInset = previewBottomGap == null &&
        safeInsets.union(WindowInsets.captionBar).getBottom(LocalDensity.current) > 0
    // Match the upstream docked bar's corner-derived gap when RC06 would add its fixed minimum.
    val bottomGap = previewBottomGap ?: if (hasBottomSafeInset) 0.dp else dockedNavigationBarCornerGap(getRoundedCorner())
    val color = backdrop.miuixBarColor()
    Box(Modifier.background(color)) {
        GaussianBlurredBar(backdrop) {
            Column {
                HorizontalDivider(
                    thickness = DividerDefaults.Thickness,
                    color = DividerDefaults.DividerColor.copy(alpha = NORMAL_BAR_STROKE_ALPHA),
                )
                NavigationBar(
                    modifier = if (hasBottomSafeInset || previewBottomGap != null) Modifier else Modifier
                        .windowInsetsPadding(safeInsets.only(WindowInsetsSides.Horizontal)),
                    color = color,
                    showDivider = false,
                    defaultWindowInsetsPadding = hasBottomSafeInset,
                ) {
                    items.forEachIndexed { index, item ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { onTabSelected(index) },
                            icon = item.icon,
                            label = item.label,
                        )
                    }
                }
                if (bottomGap > 0.dp) Spacer(Modifier.height(bottomGap))
            }
        }
    }
}

private fun Modifier.refreshBackdropOnDraw(signal: (() -> Float)?): Modifier =
    if (signal == null) this else drawWithContent {
        signal()
        drawContent()
    }

internal fun <T> navigationBarAnimationSpec(
    showNavigation: Boolean,
    hideMotion: NavSettleSpec.Tween?,
): TweenSpec<T> = when {
    showNavigation -> tween(NAVIGATION_ENTER_DURATION_MILLIS)
    hideMotion != null -> tween(hideMotion.durationMillis, easing = hideMotion.easing)
    else -> tween(NAVIGATION_EXIT_DURATION_MILLIS)
}
