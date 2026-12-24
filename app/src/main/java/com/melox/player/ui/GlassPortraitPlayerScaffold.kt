package com.melox.player.ui

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.melox.player.R
import com.melox.player.model.BottomBarStyle
import com.melox.player.ui.component.BottomSearchAction
import com.melox.player.ui.component.LocalCustomPageBackground
import com.melox.player.ui.component.playback.FLOATING_MINI_PLAYER_BOTTOM_PADDING
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.material.GlassShadows

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun GlassPortraitPlayerScaffold(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    navigationItems: List<NavigationItem>,
    blurEnabled: Boolean,
    effectsSupported: Boolean,
    isDark: Boolean,
    showNavigation: Boolean,
    playerNavigationOffset: () -> Float,
    miniPlayer: @Composable (MiniPlayerChrome) -> Unit,
    bottomSearchAction: BottomSearchAction?,
    showBottomSearch: Boolean,
    content: @Composable (PaddingValues) -> Unit,
) {
    val surfaceColor = MiuixTheme.colorScheme.surface
    val blurActive = blurEnabled && effectsSupported
    val backdrop = if (!blurActive) null else if (LocalCustomPageBackground.current == null && surfaceColor.alpha == 1f) {
        rememberLayerBackdrop(backgroundColor = surfaceColor)
    } else {
        rememberLayerBackdrop(onDrawUnderlay = { drawRect(surfaceColor) })
    }
    val items = remember(navigationItems) {
        navigationItems.map { GlassNavigationItem(icon = it.icon, label = it.label) }
    }
    val bottomInsets = WindowInsets.navigationBarsIgnoringVisibility
        .union(WindowInsets.captionBar).union(WindowInsets.displayCutout)

    val miniPlayerBottomCompensation by animateDpAsState(
        targetValue = if (showNavigation) 0.dp else FLOATING_MINI_PLAYER_BOTTOM_PADDING,
        animationSpec = floatingBottomBarSpring(),
        label = "glassMiniPlayerBottomCompensation",
    )

    var retainedBottomSearch by remember { mutableStateOf(showBottomSearch) }
    if (showNavigation) SideEffect { retainedBottomSearch = showBottomSearch }
    val displayBottomSearch = if (showNavigation) showBottomSearch else retainedBottomSearch

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            // The mini player and navigation share the same horizontal gutters.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal),
                    )
                    .padding(horizontal = 16.dp)
                    .layout { measurable, constraints ->
                        val bottom = glassPortraitBottomPaddingPx(bottomInsets.getBottom(this), miniPlayerBottomCompensation)
                            .coerceAtMost(constraints.maxHeight)
                        val placeable = measurable.measure(constraints.offset(vertical = -bottom))
                        layout(placeable.width, placeable.height + bottom) {
                            placeable.placeRelative(0, 0)
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                miniPlayer(
                    MiniPlayerChrome(
                        style = BottomBarStyle.GLASS,
                        backdrop = null,
                        blurActive = blurActive,
                        liquidGlassActive = false,
                        isDark = isDark,
                        glassBackdrop = backdrop,
                    ),
                )
                FloatingBottomBarVisibility(
                    visible = showNavigation,
                    animateBlur = effectsSupported,
                    playerNavigationOffset = playerNavigationOffset,
                ) {
                    val capsuleMaxWidth = GlassNavigationBarDefaults.maxWidth(items.size)
                    GlassNavigationBar(
                        items = items,
                        modifier = Modifier.widthIn(
                            max = capsuleMaxWidth + GlassNavigationBarDefaults.Height + GlassNavigationBarDefaults.ActionSpacing,
                        ),
                        capsuleMaxWidth = capsuleMaxWidth,
                        selectedIndex = selectedTab,
                        onSelect = onTabSelected,
                        backdrop = backdrop,
                        defaultWindowInsetsPadding = false,
                        // Reserve the destination action before its page registers the callback.
                        trailingAction = if (displayBottomSearch) {
                            {
                                GlassIconButton(
                                    onClick = {
                                        bottomSearchAction?.let { action ->
                                            if (action.enabled.value) action.onClick.value()
                                        }
                                    },
                                    backdrop = backdrop,
                                    size = GlassNavigationBarDefaults.Height,
                                    shadow = GlassShadows.Float,
                                ) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Search.toImageVector(),
                                        contentDescription = bottomSearchAction?.label?.value.orEmpty().ifEmpty { stringResource(R.string.search_hint) },
                                        modifier = Modifier.size(28.dp),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        } else null,
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            Modifier.fillMaxSize()
                .then(backdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier),
        ) {
            content(innerPadding)
        }
    }
}

internal fun Density.glassPortraitBottomPaddingPx(systemBottom: Int, miniPlayerBottomCompensation: Dp): Int =
    (maxOf(24.dp.roundToPx(), systemBottom + 8.dp.roundToPx()) - miniPlayerBottomCompensation.roundToPx())
        .coerceAtLeast(0)
