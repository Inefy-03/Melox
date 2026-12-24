package com.melox.player.ui.component

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.glass.GlassTopAppBar

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.surface,
    titleColor: Color = MiuixTheme.colorScheme.onSurface,
    subtitle: String = "",
    subtitleColor: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: ScrollBehavior? = null,
    defaultWindowInsetsPadding: Boolean = true,
    bottomContent: @Composable () -> Unit = {},
    glassTitleAlpha: (() -> Float)? = null,
    expandable: Boolean = true,
) {
    val backdrop = LocalGlassTopBackdrop.current
    if (com.melox.player.ui.usesMiuixSmallTopAppBar()) {
        SmallTopAppBar(
            title = title,
            modifier = modifier,
            color = color,
            titleColor = titleColor,
            subtitle = subtitle,
            navigationIcon = navigationIcon,
            actions = actions,
            scrollBehavior = scrollBehavior,
            defaultWindowInsetsPadding = defaultWindowInsetsPadding,
            bottomContent = bottomContent,
            glassTitleAlpha = glassTitleAlpha,
        )
    } else {
        val searchExpanded = LocalGlassSearchPage.current?.isExpanded == true
        val indexTopBarHeight = LocalAlphabetIndexTopBarHeight.current
        val titleScroll = rememberTopBarTitleScroll()
        val topInsets = WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.systemBars)
        val titleContentModifier = Modifier
            .glassSearchBarTransition(searchExpanded, LocalTopBarBlurSettings.current.blurEnabled) { 1f }
            .stableTopAppBarContentInsets()
            .doubleTapTitleToScroll(titleScroll, scrollBehavior) {
                title.isNotEmpty() && (glassTitleAlpha?.invoke() ?: titleColor.alpha) > 0f
            }
        GlassTopAppBar(
            title = title,
            modifier = modifier,
            subtitle = subtitle,
            expandable = expandable,
            contentModifier = titleContentModifier,
            backdrop = backdrop, scrollBehavior = scrollBehavior,
            isContentScrolled = topBarContentScrolled(scrollBehavior),
            progressiveBlur = LocalTopBarBlurSettings.current.blurEnabled,
            defaultWindowInsetsPadding = defaultWindowInsetsPadding,
            titleAlpha = { (glassTitleAlpha?.invoke() ?: titleColor.alpha) },
            navigationIcon = {
                TopBarButtonHaptics {
                    Box(Modifier.excludeTopBarControlsFromTitleTap(titleScroll)) { navigationIcon() }
                }
            },
            actions = {
                Row(
                    modifier = Modifier.excludeTopBarControlsFromTitleTap(titleScroll),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { TopBarButtonHaptics { actions() } }
            },
            bottomContent = {
                if (indexTopBarHeight == null) {
                    bottomContent()
                } else {
                    Box(Modifier.onSizeChanged { titleScroll?.bottomContentHeight = it.height }.layout { measurable, constraints ->
                        val bottom = measurable.measure(constraints)
                        // The native collapse range is the full large-title height.
                        val limit = scrollBehavior?.state?.heightOffsetLimit ?: 0f
                        if (!expandable || limit != -Float.MAX_VALUE) {
                            val titleHeight = if (expandable) (-limit).roundToInt().coerceAtLeast(0) else 0
                            indexTopBarHeight.intValue = topInsets.getTop(this) +
                                TopAppBarDefaults.CollapsedHeight.roundToPx() + titleHeight +
                                TopAppBarDefaults.LargeTitleBottomPadding.roundToPx() + bottom.height
                        }
                        layout(bottom.width, bottom.height) { bottom.placeRelative(0, 0) }
                    }) { bottomContent() }
                }
            },
        )
    }
}

@Composable
internal fun expandedTopBarBottomContentGap(
    scrollBehavior: ScrollBehavior,
    expandedGap: Dp,
): Dp = expandedGap * (1f - scrollBehavior.state.collapsedFraction.coerceIn(0f, 1f))
