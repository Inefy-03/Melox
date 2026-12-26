package com.melox.player.ui.screen.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.model.AppSettings
import com.melox.player.model.BottomBarStyle
import com.melox.player.model.BottomBarTab
import com.melox.player.model.CoverShape
import com.melox.player.model.VISIBLE_BOTTOM_BAR_TABS
import com.melox.player.model.availableBottomBarStyle
import com.melox.player.ui.DockedPortraitNavigationBar
import com.melox.player.ui.FLOATING_NAVIGATION_BAR_SHADOW_PADDING
import com.melox.player.ui.FloatingNavigationRailInset
import com.melox.player.ui.MiniPlayerChrome
import com.melox.player.ui.PortraitFloatingNavigationGutter
import com.melox.player.ui.StableStatusBarNavigationRail
import com.melox.player.ui.adaptiveWindowSize
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import com.melox.player.ui.component.LazyColumn
import com.melox.player.ui.component.PageCard
import com.melox.player.ui.component.PageScaffold
import com.melox.player.ui.component.TopAppBar
import com.melox.player.ui.component.TopBarBackdrop
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.library.responsiveGridColumnCount
import com.melox.player.ui.component.liquid.LiquidGlassNavigationBar
import com.melox.player.ui.component.liquid.LiquidGlassNavigationBarHeight
import com.melox.player.ui.component.liquid.rememberFloatingBarHighlight
import com.melox.player.ui.component.navigationBackIcon
import com.melox.player.ui.component.overScrollVertical
import com.melox.player.ui.component.playback.FLOATING_MINI_PLAYER_BOTTOM_PADDING
import com.melox.player.ui.component.playback.MiniPlayerPreview
import com.melox.player.ui.component.playback.NORMAL_MINI_PLAYER_OUTER_PADDING
import com.melox.player.ui.component.playback.miniPlayerHeight
import com.melox.player.ui.component.topBarIconSize
import com.melox.player.ui.dockedNavigationBarCornerGap
import com.melox.player.ui.floatingNavigationBarBottomPadding
import com.melox.player.ui.rememberFloatingBottomBarClearance
import com.melox.player.ui.rootNavigationItems
import top.yukonga.miuix.kmp.basic.DividerDefaults
import top.yukonga.miuix.kmp.basic.NavigationBarDefaults
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.NavigationRailDefaults
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.basic.NavigationRailValue
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.rememberNavigationRailState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private val NavigationStyles = listOf(BottomBarStyle.GLASS, BottomBarStyle.NORMAL, BottomBarStyle.LIQUID_GLASS)
private val PreviewTabs = BottomBarTab.entries.take(VISIBLE_BOTTOM_BAR_TABS)
private val PreviewHorizontalPadding = 12.dp
private val PreviewCornerRadius = 20.dp
private val LandscapePreviewCardWidth = GlassNavigationRailDefaults.ExpandedWidth +
    (GlassNavigationRailDefaults.Margin + AppearancePreviewInset) * 2
private val LandscapePreviewHeight = NavigationRailDefaults.VerticalPadding * 2 +
    NavigationRailDefaults.HeaderSpacing +
    (NavigationRailDefaults.IconSize + NavigationRailDefaults.ExpandedItemContentVerticalPadding * 2) *
    (PreviewTabs.size + 1)

@get:StringRes
internal val BottomBarStyle.navigationStyleLabelRes: Int
    get() = when (this) {
        BottomBarStyle.GLASS -> R.string.settings_bottom_bar_glass
        BottomBarStyle.NORMAL -> R.string.settings_bottom_bar_original
        BottomBarStyle.LIQUID_GLASS, BottomBarStyle.FLOATING -> R.string.settings_bottom_bar_ios_like
    }

internal fun navigationStylePreviewColumnCount(landscape: Boolean, availableWidth: Dp): Int =
    if (landscape) {
        responsiveGridColumnCount(
            availableWidth = availableWidth,
            horizontalPadding = PreviewHorizontalPadding * 2,
            minimumCellWidth = LandscapePreviewCardWidth,
            minimumColumns = 1,
            maximumColumns = NavigationStyles.size,
        )
    } else {
        1
    }

@Composable
internal fun NavigationStyleSettingsBottomSpace(
    usesSideRail: Boolean,
    sideRailLayoutBottomPadding: Dp,
    style: BottomBarStyle,
    smallPlayerBar: Boolean,
    tabs: List<BottomBarTab>,
    selectedTab: Int,
    content: @Composable (Dp) -> Unit,
) {
    if (usesSideRail) {
        content(sideRailLayoutBottomPadding)
        return
    }

    val floatingBottomClearance = if (style == BottomBarStyle.NORMAL) 0.dp
        else rememberFloatingBottomBarClearance().value
    val items = rootNavigationItems(tabs)
    SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
        val barHeight = when (style) {
            BottomBarStyle.GLASS, BottomBarStyle.NORMAL -> {
                // Measure the expanded bar without placing it. Its labels and window insets can
                // change the height independently of the live bar's collapse animation.
                subcompose("navigationBar") {
                    if (style == BottomBarStyle.NORMAL) {
                        DockedPortraitNavigationBar(items, selectedTab, onTabSelected = {})
                    } else {
                        val glassItems = remember(items) { items.map { GlassNavigationItem(it.icon, it.label) } }
                        Box(
                            Modifier.fillMaxWidth()
                                .windowInsetsPadding(
                                    WindowInsets.displayCutout.union(WindowInsets.navigationBars)
                                        .only(WindowInsetsSides.Horizontal),
                                )
                                .padding(horizontal = PortraitFloatingNavigationGutter),
                            contentAlignment = Alignment.Center,
                        ) {
                            GlassNavigationBar(
                                items = glassItems,
                                selectedIndex = selectedTab,
                                onSelect = {},
                                backdrop = null,
                                defaultWindowInsetsPadding = false,
                            )
                        }
                    }
                }.single().measure(constraints.copy(minWidth = 0, minHeight = 0)).height.toDp()
            }
            else -> LiquidGlassNavigationBarHeight.roundToPx().toDp()
        }
        val bottomPadding = expandedNavigationStyleBottomSpace(style, smallPlayerBar, barHeight, floatingBottomClearance)
        val page = subcompose("page") { content(bottomPadding) }.single().measure(constraints)
        layout(page.width, page.height) { page.placeRelative(0, 0) }
    }
}

internal fun expandedNavigationStyleBottomSpace(
    style: BottomBarStyle,
    smallPlayerBar: Boolean,
    expandedBarHeight: Dp,
    floatingBottomClearance: Dp,
): Dp = miniPlayerHeight(style, smallPlayerBar) + expandedBarHeight + when (style) {
    BottomBarStyle.NORMAL -> NORMAL_MINI_PLAYER_OUTER_PADDING
    BottomBarStyle.GLASS -> FLOATING_MINI_PLAYER_BOTTOM_PADDING + floatingBottomClearance
    else -> FLOATING_MINI_PLAYER_BOTTOM_PADDING + floatingBottomClearance + FLOATING_NAVIGATION_BAR_SHADOW_PADDING
}

@Composable
internal fun NavigationStyleSettingsScreen(
    settings: AppSettings,
    bottomContentPadding: Dp,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    liquidGlassSupported: Boolean,
    isDark: Boolean,
    onBack: () -> Unit,
    onNavigationStyleChange: (BottomBarStyle) -> Unit,
    onSmallPlayerBarChange: (BottomBarStyle, Boolean) -> Unit,
    onHideBottomBarOnSecondaryChange: (BottomBarStyle, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val windowSize = adaptiveWindowSize()
    val landscape = windowSize.width > windowSize.height
    val savedStyle = availableBottomBarStyle(settings.bottomBarStyle, liquidGlassSupported)
    var style by remember(savedStyle) { mutableStateOf(savedStyle) }
    val options = settings.navigationOptionsFor(style)

    PageScaffold(
        modifier = modifier,
        topBar = {
            TopBarBackdrop {
                TopAppBar(
                    title = stringResource(R.string.settings_navigation_style_title),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = navigationBackIcon(),
                                contentDescription = stringResource(R.string.back),
                                modifier = Modifier.topBarIconSize(),
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(scrollBehavior = scrollBehavior)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            state = listState,
            contentPadding = padding.adjustPadding(
                top = { it + 12.dp },
                bottom = { maxOf(it, bottomContentPadding) + 12.dp },
            ),
            overscrollEffect = null,
        ) {
            item(key = "navigation_style_previews") {
                NavigationStylePreviews(
                    selectedStyle = style,
                    landscape = landscape,
                    settings = settings,
                    coverShape = settings.coverShape,
                    blurEnabled = settings.blurEnabled,
                    liquidGlassSupported = liquidGlassSupported,
                    isDark = isDark,
                    onSelect = { selection ->
                        if (selection != style) {
                            style = selection
                            onNavigationStyleChange(selection)
                        }
                    },
                )
            }
            if (!landscape) {
                item(key = "navigation_style_options") {
                    PageCard(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 12.dp),
                    ) {
                        if (style.supportsSmallPlayerBar) {
                            SwitchPreference(
                                title = stringResource(R.string.settings_small_player_bar_title),
                                checked = options.smallPlayerBar,
                                onCheckedChange = { onSmallPlayerBarChange(style, it) },
                            )
                        }
                        SwitchPreference(
                            title = stringResource(R.string.settings_hide_bottom_bar_on_secondary),
                            checked = options.hideBottomBarOnSecondary,
                            onCheckedChange = { onHideBottomBarOnSecondaryChange(style, it) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NavigationStylePreviews(
    selectedStyle: BottomBarStyle,
    landscape: Boolean,
    settings: AppSettings,
    coverShape: CoverShape,
    blurEnabled: Boolean,
    liquidGlassSupported: Boolean,
    isDark: Boolean,
    onSelect: (BottomBarStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = rootNavigationItems(PreviewTabs)
    val glassItems = remember(items) {
        items.map {
            // This preview can move between scaffold owners when the app style changes.
            GlassNavigationItem(icon = it.icon, label = it.label, cacheIconLayer = false)
        }
    }
    val floatingBottomPadding = floatingNavigationBarBottomPadding(0.dp, PreviewCornerRadius)
    val dockedBottomPadding = dockedNavigationBarCornerGap(PreviewCornerRadius)
    val previewHeight = if (landscape) LandscapePreviewHeight else portraitNavigationStylePreviewHeight(
        floatingBottomPadding = floatingBottomPadding,
        dockedBottomPadding = dockedBottomPadding,
        dividerHeight = DividerDefaults.Thickness,
    )
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val columns = navigationStylePreviewColumnCount(landscape, maxWidth)
        val gaps = AppearancePreviewSpacing * (columns - 1)
        val cardWidth = ((maxWidth - PreviewHorizontalPadding * 2 - gaps) / columns)
            .coerceIn(0.dp, if (landscape) 320.dp else 480.dp)
        Column(
            modifier = Modifier.width(cardWidth * columns + gaps).selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(AppearancePreviewSpacing),
        ) {
            for (row in NavigationStyles.chunked(columns)) {
                Row(horizontalArrangement = Arrangement.spacedBy(AppearancePreviewSpacing)) {
                    for (style in row) {
                        val available = style != BottomBarStyle.LIQUID_GLASS || liquidGlassSupported
                        AppearancePreviewCard(
                            label = stringResource(
                                if (available) style.navigationStyleLabelRes
                                else R.string.settings_navigation_ios_like_unsupported_title,
                            ),
                            isSelected = available && style == selectedStyle,
                            onClick = if (available) ({ onSelect(style) }) else null,
                            modifier = Modifier.width(cardWidth),
                        ) {
                            NavigationStylePreview(
                                style = style,
                                items = items,
                                glassItems = glassItems,
                                landscape = landscape,
                                height = previewHeight,
                                bottomPadding = if (style == BottomBarStyle.NORMAL) dockedBottomPadding
                                    else floatingBottomPadding,
                                smallPlayerBar = settings.navigationOptionsFor(style).smallPlayerBar,
                                coverShape = coverShape,
                                useEffects = blurEnabled && liquidGlassSupported,
                                isDark = isDark,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun portraitNavigationStylePreviewHeight(
    floatingBottomPadding: Dp,
    dockedBottomPadding: Dp,
    dividerHeight: Dp,
): Dp = maxOf(
    miniPlayerHeight(BottomBarStyle.LIQUID_GLASS, false) + FLOATING_MINI_PLAYER_BOTTOM_PADDING +
        LiquidGlassNavigationBarHeight + floatingBottomPadding * 2,
    miniPlayerHeight(BottomBarStyle.NORMAL, false) + NORMAL_MINI_PLAYER_OUTER_PADDING +
        NavigationBarDefaults.ItemHeight + dividerHeight + dockedBottomPadding * 2,
    miniPlayerHeight(BottomBarStyle.GLASS, false) + FLOATING_MINI_PLAYER_BOTTOM_PADDING +
        GlassNavigationBarDefaults.Height + floatingBottomPadding * 2,
)

@Composable
private fun NavigationStylePreview(
    style: BottomBarStyle,
    items: List<NavigationItem>,
    glassItems: List<GlassNavigationItem>,
    landscape: Boolean,
    height: Dp,
    bottomPadding: Dp,
    smallPlayerBar: Boolean,
    coverShape: CoverShape,
    useEffects: Boolean,
    isDark: Boolean,
) {
    val backdrop = if (useEffects) rememberLayerBackdrop() else null
    val liquidGlassActive = backdrop != null && style == BottomBarStyle.LIQUID_GLASS
    val floatingHighlight = rememberFloatingBarHighlight(active = liquidGlassActive && !landscape)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .squircleClip(PreviewCornerRadius)
            .focusProperties { canFocus = false }
            .clearAndSetSemantics {},
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier.matchParentSize()
                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
                .background(AppearancePreviewBackground),
        )
        if (landscape) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.CenterStart,
            ) {
                when (style) {
                    BottomBarStyle.GLASS -> GlassNavigationRail(
                        items = glassItems,
                        selectedIndex = 0,
                        onSelect = {},
                        backdrop = backdrop,
                        modifier = Modifier.padding(
                            top = GlassNavigationRailDefaults.Margin - GlassNavigationRailDefaults.CollapsedTop,
                        ),
                        defaultWindowInsetsPadding = false,
                        statusBarInsets = WindowInsets(0, 0, 0, 0),
                        expandedWidth = (maxWidth - GlassNavigationRailDefaults.Margin * 2)
                            .coerceIn(0.dp, GlassNavigationRailDefaults.ExpandedWidth),
                    )
                    BottomBarStyle.NORMAL -> StableStatusBarNavigationRail(
                        state = rememberNavigationRailState(initialValue = NavigationRailValue.Expanded),
                        backdrop = backdrop,
                        defaultWindowInsetsPadding = false,
                    ) {
                        items.forEachIndexed { index, item ->
                            NavigationRailItem(
                                selected = index == 0,
                                onClick = {},
                                icon = item.icon,
                                label = item.label,
                            )
                        }
                    }
                    else -> LiquidGlassNavigationBar(
                        items = items,
                        selectedIndex = 0,
                        onItemClick = {},
                        backdrop = backdrop,
                        isBlurActive = backdrop != null,
                        isLiquidGlassActive = liquidGlassActive,
                        isDark = isDark,
                        modifier = Modifier.padding(start = FloatingNavigationRailInset - LiquidGlassNavigationBarHeight),
                        bottomPadding = 0.dp,
                        vertical = true,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().padding(
                    horizontal = if (style == BottomBarStyle.NORMAL) 0.dp else PortraitFloatingNavigationGutter,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MiniPlayerPreview(
                    chrome = MiniPlayerChrome(
                        style = style,
                        backdrop = backdrop.takeUnless { style == BottomBarStyle.GLASS },
                        glassBackdrop = backdrop.takeIf { style == BottomBarStyle.GLASS },
                        blurActive = backdrop != null,
                        liquidGlassActive = liquidGlassActive,
                        isDark = isDark,
                        floatingHighlight = floatingHighlight,
                        smallPlayerBar = smallPlayerBar,
                    ),
                    circularArtwork = coverShape == CoverShape.CIRCLE,
                    squareArtwork = coverShape == CoverShape.CIRCLE || coverShape == CoverShape.ROUNDED_RECT,
                )
                when (style) {
                    BottomBarStyle.GLASS -> GlassNavigationBar(
                        items = glassItems,
                        selectedIndex = 0,
                        onSelect = {},
                        backdrop = backdrop,
                        modifier = Modifier.padding(bottom = bottomPadding),
                        defaultWindowInsetsPadding = false,
                    )
                    BottomBarStyle.NORMAL -> DockedPortraitNavigationBar(
                        items = items,
                        selectedTab = 0,
                        onTabSelected = {},
                        backdrop = backdrop,
                        previewBottomGap = bottomPadding,
                    )
                    else -> LiquidGlassNavigationBar(
                        items = items,
                        selectedIndex = 0,
                        onItemClick = {},
                        backdrop = backdrop,
                        isBlurActive = backdrop != null,
                        isLiquidGlassActive = liquidGlassActive,
                        isDark = isDark,
                        containerHighlight = floatingHighlight,
                        bottomPadding = bottomPadding,
                    )
                }
            }
        }
        // Let the outer card handle taps and the list handle drags over the sample controls.
        Box(Modifier.matchParentSize().pointerInput(Unit) {
            awaitPointerEventScope { while (true) awaitPointerEvent() }
        })
    }
}
