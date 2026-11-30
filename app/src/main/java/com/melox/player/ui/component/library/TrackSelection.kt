package com.melox.player.ui.component.library

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import com.melox.player.ui.component.topBarIconSize
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun SelectionNavigationIconAnimatedContent(
    selectionMode: Boolean,
    modifier: Modifier = Modifier,
    onCloseSelection: () -> Unit,
    defaultNavigationIcon: @Composable () -> Unit = {},
) {
    AnimatedContent(
        targetState = selectionMode,
        modifier = modifier,
        contentAlignment = Alignment.CenterStart,
        label = "TopBarSelectionNavigationIcon",
    ) { selectionActive ->
        if (selectionActive) {
            IconButton(onClick = onCloseSelection) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Close1.toImageVector(),
                    contentDescription = stringResource(R.string.close),
                    modifier = Modifier.topBarIconSize(),
                )
            }
        } else {
            defaultNavigationIcon()
        }
    }
}

@Composable
fun SelectionActionsAnimatedContent(
    selectionMode: Boolean,
    modifier: Modifier = Modifier,
    selectionActions: @Composable RowScope.() -> Unit,
    defaultActions: @Composable RowScope.() -> Unit,
) {
    AnimatedContent(
        targetState = selectionMode,
        modifier = modifier,
        contentAlignment = Alignment.CenterEnd,
        label = "TopBarSelectionActions",
    ) { selectionActive ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (selectionActive) selectionActions() else defaultActions()
        }
    }
}

@Composable
fun TrackSelectionActions(
    modifier: Modifier = Modifier,
    allSelected: Boolean,
    actionEnabled: Boolean,
    enabled: Boolean = true,
    removeAction: Boolean = false,
    onToggleAll: () -> Unit,
    onAction: () -> Unit,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconButton(
            onClick = onToggleAll,
            enabled = enabled,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.SelectAll.toImageVector(),
                contentDescription = stringResource(
                    if (allSelected) {
                        R.string.selection_deselect_all
                    } else {
                        R.string.selection_select_all
                    },
                ),
                modifier = Modifier.topBarIconSize(),
                tint = when {
                    !enabled -> MiuixTheme.colorScheme.disabledOnSurface
                    allSelected -> MiuixTheme.colorScheme.primary
                    else -> LocalContentColor.current
                },
            )
        }
        IconButton(
            onClick = onAction,
            enabled = enabled && actionEnabled,
        ) {
            val contentDescription = stringResource(
                if (removeAction) {
                    R.string.selection_remove_from_playlist
                } else {
                    R.string.selection_add_to_playlist
                },
            )
            if (removeAction) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                    contentDescription = contentDescription,
                modifier = Modifier.topBarIconSize(),
                    tint = if (enabled && actionEnabled) LocalContentColor.current
                    else MiuixTheme.colorScheme.disabledOnSurface,
                )
            } else {
                Icon(
                    imageVector = MiuixIcons.Symbol.CopyEditPoint.toImageVector(),
                    contentDescription = contentDescription,
                modifier = Modifier.topBarIconSize(),
                    tint = if (enabled && actionEnabled) LocalContentColor.current
                    else MiuixTheme.colorScheme.disabledOnSurface,
                )
            }
        }
    }
}

internal fun toggleTrackSelection(
    selectedKeys: Set<String>,
    key: String,
): Set<String> = if (key in selectedKeys) selectedKeys - key else selectedKeys + key

internal fun toggleAllTrackSelection(
    selectedKeys: Set<String>,
    displayedKeys: List<String>,
): Set<String> {
    val availableKeys = displayedKeys.toSet()
    if (availableKeys.isEmpty()) return emptySet()
    return if (selectedKeys.containsAll(availableKeys)) emptySet() else availableKeys
}

internal fun <T> selectedItemsInDisplayedOrder(
    items: List<T>,
    selectedKeys: Set<String>,
    keyOf: (T) -> String,
): List<T> = items.filter { item -> keyOf(item) in selectedKeys }
