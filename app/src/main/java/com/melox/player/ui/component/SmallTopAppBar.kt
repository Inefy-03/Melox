package com.melox.player.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import com.melox.player.ui.LocalLandscapeNavigation
import com.melox.player.ui.LocalSecondaryTopBar
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import top.yukonga.miuix.kmp.glass.GlassTopAppBar as MiuixGlassTopAppBar
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.*
import com.melox.player.ui.glass.*

@Composable
internal fun SmallTopAppBar(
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
    inlineTitleEnabled: Boolean = true,
    bottomContent: @Composable () -> Unit = {},
    glassBackgroundAlpha: () -> Float = { 1f },
    glassTitleAlpha: (() -> Float)? = null,
    expandedContent: (@Composable () -> Unit)? = null,
    showTitleWhileExpanded: Boolean = false,
) {
    val backdrop = LocalGlassTopBackdrop.current
    val landscapeNavigation = LocalLandscapeNavigation.current
    val secondary = LocalSecondaryTopBar.current
    val navigation = landscapeNavigation.takeUnless { secondary }
    val titleStartProgress: () -> Float = remember(navigation, inlineTitleEnabled) {
        { if (inlineTitleEnabled && navigation != null) 1f - navigation.titleAlpha() else 0f }
    }
    val indexTopBarHeight = LocalAlphabetIndexTopBarHeight.current
    val titleScroll = rememberTopBarTitleScroll()
    val searchExpanded = LocalGlassSearchPage.current?.isExpanded == true
    val blurEnabled = LocalTopBarBlurSettings.current.blurEnabled
    val isContentScrolled = topBarContentScrolled(scrollBehavior)
    val obstructionStart = landscapeNavigation?.centerObstructionStart?.takeIf { secondary }
    val titleAlpha: () -> Float = {
        val navigationProgress = navigation?.titleAlpha?.invoke()
        val navigationAlpha = if (inlineTitleEnabled) 1f else navigationProgress ?: 1f
        val inlineTitle = shouldShowInlineTopBarTitle(title, titleColor.alpha, navigationProgress, inlineTitleEnabled)
        (glassTitleAlpha?.invoke() ?: if (inlineTitle) 1f else titleColor.alpha) * navigationAlpha
    }
    val contentModifier = Modifier
        .glassSearchBarTransition(searchExpanded, blurEnabled) { 1f }
        .stableTopAppBarContentInsets()
        .doubleTapTitleToScroll(titleScroll, scrollBehavior) {
            title.isNotEmpty() && titleAlpha() > 0f
        }
    val barBottomContent: @Composable () -> Unit = {
        if (titleScroll == null) {
            bottomContent()
        } else {
            Box(Modifier.onSizeChanged { titleScroll.bottomContentHeight = it.height }) { bottomContent() }
        }
    }
    val barNavigationIcon: @Composable () -> Unit = {
        TopBarButtonHaptics {
            Box(Modifier.excludeTopBarControlsFromTitleTap(titleScroll)) { navigationIcon() }
        }
    }
    val barActions: @Composable RowScope.() -> Unit = {
        Row(
            modifier = Modifier.excludeTopBarControlsFromTitleTap(titleScroll),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { TopBarButtonHaptics { actions() } }
    }
    if (expandedContent == null) {
        MiuixGlassTopAppBar(
            title = title,
            modifier = if (indexTopBarHeight != null) {
                modifier.onSizeChanged { indexTopBarHeight.intValue = it.height }
            } else modifier,
            subtitle = subtitle,
            expandable = false,
            contentModifier = contentModifier,
            backgroundAlpha = glassBackgroundAlpha,
            backdrop = backdrop,
            scrollBehavior = scrollBehavior,
            isContentScrolled = isContentScrolled,
            progressiveBlur = blurEnabled,
            defaultWindowInsetsPadding = defaultWindowInsetsPadding,
            centerObstructionStart = obstructionStart?.invoke() ?: Dp.Unspecified,
            titleAlpha = titleAlpha,
            navigationIcon = barNavigationIcon,
            actions = barActions,
            bottomContent = barBottomContent,
        )
    } else {
        GlassTopAppBar(
            title = title,
            modifier = modifier,
            subtitle = subtitle,
            subtitleColor = subtitleColor,
            compact = true,
            expandable = false,
            expandedContent = expandedContent,
            showTitleWhileExpanded = showTitleWhileExpanded,
            contentModifier = contentModifier,
            backgroundAlpha = glassBackgroundAlpha,
            backdrop = backdrop,
            scrollBehavior = scrollBehavior,
            isContentScrolled = isContentScrolled,
            progressiveBlur = blurEnabled,
            defaultWindowInsetsPadding = defaultWindowInsetsPadding,
            compactTitleStartProgress = titleStartProgress,
            compactTitleObstructionStart = obstructionStart,
            titleAlpha = titleAlpha,
            navigationIcon = barNavigationIcon,
            actions = barActions,
            bottomContent = barBottomContent,
        )
    }
}

internal fun shouldShowInlineTopBarTitle(
    title: String,
    titleAlpha: Float,
    navigationProgress: Float?,
    enabled: Boolean,
): Boolean = enabled && title.isNotEmpty() && navigationProgress != null &&
    (navigationProgress <= 0f || titleAlpha <= 0f)
