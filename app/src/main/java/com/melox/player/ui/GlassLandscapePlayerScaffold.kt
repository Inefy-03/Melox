package com.melox.player.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.melox.player.R
import com.melox.player.model.BottomBarStyle
import com.melox.player.ui.component.BottomSearchAction
import com.melox.player.ui.component.FixedPageBackgroundHost
import com.melox.player.ui.component.LocalCustomPageBackground
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.upstream.glass.rememberGlassNavigationRailState
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

internal class LandscapeNavigation(
    val labels: List<String>,
    val overlayInsets: WindowInsets,
    val titleAlpha: () -> Float,
    val searchTopPadding: () -> Dp,
    val centerObstructionStart: () -> Dp,
)

internal val LocalLandscapeNavigation = staticCompositionLocalOf<LandscapeNavigation?> { null }
internal val LocalSecondaryTopBar = staticCompositionLocalOf { false }

internal fun landscapeRailInsets(start: () -> Dp): WindowInsets = object : WindowInsets {
    override fun getLeft(density: Density, layoutDirection: LayoutDirection): Int =
        if (layoutDirection == LayoutDirection.Ltr) with(density) { start().roundToPx() } else 0

    override fun getRight(density: Density, layoutDirection: LayoutDirection): Int =
        if (layoutDirection == LayoutDirection.Rtl) with(density) { start().roundToPx() } else 0

    override fun getTop(density: Density): Int = 0

    override fun getBottom(density: Density): Int = 0
}

@Composable
internal fun GlassLandscapePlayerScaffold(
    navigationItems: List<NavigationItem>,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    showNavigation: Boolean,
    blurEnabled: Boolean,
    isDark: Boolean,
    miniPlayer: @Composable (MiniPlayerChrome, Modifier) -> Unit,
    refreshSignal: () -> Float,
    shortcutItems: List<NavigationItem>,
    selectedShortcut: Int?,
    onShortcutSelected: (Int) -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    val railState = rememberGlassNavigationRailState()
    val showRail = showNavigation
    val navigation = remember(navigationItems, showRail, railState) {
        val railInset = {
            if (showRail) {
                (GlassNavigationRailDefaults.Margin + GlassNavigationRailDefaults.ExpandedWidth) * railState.progress
            } else {
                0.dp
            }
        }
        LandscapeNavigation(
            labels = navigationItems.map { it.label },
            overlayInsets = landscapeRailInsets(railInset),
            titleAlpha = { if (showRail) railState.progress else 1f },
            centerObstructionStart = {
                if (showRail && !railState.expanded && railState.collapsedWidth > 0.dp) {
                    (railState.collapsedStart - railInset()).coerceAtLeast(0.dp)
                } else {
                    Dp.Unspecified
                }
            },
            searchTopPadding = {
                if (showRail) {
                    (GlassNavigationRailDefaults.CollapsedTop +
                        GlassNavigationRailDefaults.CollapsedHeight + 4.dp) * (1f - railState.progress)
                } else {
                    0.dp
                }
            },
        )
    }
    val blurActive = blurEnabled && isRuntimeShaderSupported()
    val surfaceColor = MiuixTheme.colorScheme.surface
    val glassBackdrop = if (!blurActive) null else if (LocalCustomPageBackground.current == null && surfaceColor.alpha == 1f) {
        rememberLayerBackdrop(backgroundColor = surfaceColor)
    } else {
        rememberLayerBackdrop(onDrawUnderlay = { drawRect(surfaceColor) })
    }
    val primaryItems = remember(navigationItems) {
        navigationItems.map { GlassNavigationItem(it.icon, it.label) }
    }
    val secondaryItems = remember(shortcutItems) {
        shortcutItems.map { GlassNavigationItem(it.icon, it.label) }
    }
    val secondaryOffset = primaryItems.size
    val railSelection = selectedShortcut?.let { secondaryOffset + it } ?: selectedTab

    FixedPageBackgroundHost(Modifier.fillMaxSize(), refreshSignal = refreshSignal) {
        CompositionLocalProvider(LocalLandscapeNavigation provides navigation) {
            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = {
                    Box(
                        Modifier.fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .padding(navigation.overlayInsets.asPaddingValues())
                            .landscapeMiniPlayerInsets()
                            .padding(start = 16.dp, end = 16.dp, top = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                            miniPlayer(
                                MiniPlayerChrome(
                                    style = BottomBarStyle.GLASS,
                                    backdrop = null,
                                    blurActive = blurActive,
                                    liquidGlassActive = false,
                                    isDark = isDark,
                                    useIosLikeLayout = true,
                                    glassBackdrop = glassBackdrop,
                                ),
                                Modifier,
                            )
                        }
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().then(
                    glassBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier,
                )) { content(padding) }
            }
            if (showRail) {
                GlassNavigationRail(
                    items = primaryItems,
                    secondaryItems = secondaryItems,
                    selectedIndex = railSelection,
                    secondaryParentIndex = selectedTab,
                    onSelect = { index ->
                        if (index < secondaryOffset) {
                            onTabSelected(index)
                        } else {
                            onShortcutSelected(index - secondaryOffset)
                        }
                    },
                    backdrop = glassBackdrop,
                    state = railState,
                    statusBarInsets = WindowInsets.statusBarsIgnoringVisibility,
                    expandContentDescription = stringResource(R.string.navigation_expand),
                    collapseContentDescription = stringResource(R.string.navigation_collapse),
                )
            }
        }
    }
}

/**
 * 手机横屏（短边 < 600dp）的 GLASS 底栏：左下角横排导航胶囊 + 右下角 mini 播放器与搜索钮，
 * 替代宽屏左侧的 `GlassNavigationRail`（宽屏 / 平板仍走 [GlassLandscapePlayerScaffold]）。
 *
 * 搜索浮层展开时整组底栏按 miuix 双曲线退场（400ms 几何进度 + 150ms 模糊浓度），
 * 完全退场后不再保留组合，避免透明节点拦截搜索浮层的触摸。
 */
@Composable
internal fun GlassLandscapeBottomBarPlayerScaffold(
    navigationItems: List<NavigationItem>,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    blurEnabled: Boolean,
    isDark: Boolean,
    playerNavigationOffset: () -> Float,
    miniPlayer: @Composable (MiniPlayerChrome, Modifier) -> Unit,
    refreshSignal: () -> Float,
    bottomSearchAction: BottomSearchAction?,
    showBottomSearch: Boolean,
    searchExpanded: Boolean,
    searchOpen: Boolean,
    content: @Composable (PaddingValues) -> Unit,
) {
    val blurActive = blurEnabled && isRuntimeShaderSupported()
    val surfaceColor = MiuixTheme.colorScheme.surface
    val glassBackdrop = if (!blurActive) null else if (LocalCustomPageBackground.current == null && surfaceColor.alpha == 1f) {
        rememberLayerBackdrop(backgroundColor = surfaceColor)
    } else {
        rememberLayerBackdrop(onDrawUnderlay = { drawRect(surfaceColor) })
    }
    val dockTransition = updateTransition(searchExpanded || searchOpen, label = "landscapeBottomBarDock")
    // 进度只在绘制/布局阶段按帧读取（dockFadeBlur / offset），组合期只观察是否已跑完，
    // 避免整组底栏在 400ms 退场动画里每帧重组。
    val dockProgress = dockTransition.animateFloat(
        transitionSpec = {
            tween(durationMillis = 400, easing = LandscapeDockEasing)
        },
        label = "landscapeBottomBarDockProgress",
    ) { if (it) 1f else 0f }
    val dockBlurProgress = dockTransition.animateFloat(
        transitionSpec = {
            tween(
                durationMillis = 150,
                delayMillis = if (targetState) 0 else 100,
                easing = LinearEasing,
            )
        },
        label = "landscapeBottomBarDockBlur",
    ) { if (it) 1f else 0f }
    // 只有退场进度真跑完才撤掉节点（动画期间照常绘制、保留命中）。
    val dockedAway by remember(dockProgress) { derivedStateOf { dockProgress.value >= 0.999f } }

    FixedPageBackgroundHost(Modifier.fillMaxSize(), refreshSignal = refreshSignal) {
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                if (!dockedAway) {
                    LandscapeBottomBar(
                        items = navigationItems,
                        selectedIndex = selectedTab,
                        onItemSelect = onTabSelected,
                        miniPlayer = { modifier ->
                            miniPlayer(
                                MiniPlayerChrome(
                                    style = BottomBarStyle.GLASS,
                                    backdrop = null,
                                    blurActive = blurActive,
                                    liquidGlassActive = false,
                                    isDark = isDark,
                                    glassBackdrop = glassBackdrop,
                                    cardBottomAligned = true,
                                ),
                                modifier,
                            )
                        },
                        searchAction = bottomSearchAction,
                        showSearch = showBottomSearch,
                        backdrop = glassBackdrop,
                        modifier = Modifier.zIndex(3.5f),
                        navigationOffset = playerNavigationOffset,
                        dockProgress = { dockProgress.value },
                        dockBlurPx = { 50f * dockBlurProgress.value },
                        dockScale = { 1f - 0.28f * dockProgress.value },
                    )
                }
            },
        ) { padding ->
            Box(
                Modifier.fillMaxSize().then(
                    glassBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier,
                ),
            ) { content(padding) }
        }
    }
}
