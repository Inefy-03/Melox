package com.melox.player.ui.component.library

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.model.MusicTrack
import com.melox.player.model.QueueInsertion
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import com.melox.player.ui.component.OverlayIconDropdownMenu
import com.melox.player.ui.component.topBarIconSize
import com.melox.player.ui.glass.GlassShadows
import com.melox.player.ui.glass.popupShadowOutsets
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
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
    SelectionTopBarContent(
        selectionMode = selectionMode,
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
    SelectionTopBarContent(
        selectionMode = selectionMode,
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
private fun SelectionTopBarContent(
    selectionMode: Boolean,
    modifier: Modifier,
    contentAlignment: Alignment,
    label: String,
    content: @Composable (Boolean) -> Unit,
) {
    val density = LocalDensity.current
    val shadowOutsets = remember(density) { with(density) { popupShadowOutsets(GlassShadows.Regular) } }
    AnimatedContent(
        targetState = selectionMode,
        modifier = modifier,
        contentAlignment = contentAlignment,
        transitionSpec = {
            (EnterTransition.None togetherWith ExitTransition.None).using(SizeTransform(clip = false))
        },
        label = label,
    ) { selectionActive ->
        val visibility = transition.animateFloat(
            transitionSpec = { GlassMotion.navShowHide() },
            label = "TopBarSelectionVisibility",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        Box(
            modifier = Modifier.graphicsLayer {
                val fraction = visibility.value.coerceIn(0f, 1f)
                outsets = shadowOutsets
                alpha = fraction
                scaleX = fraction
                scaleY = fraction
            },
        ) {
            content(selectionActive)
        }
    }
}

@Composable
internal fun AddSelectedTracksActions(
    tracks: List<MusicTrack>,
    selectedUris: Set<String>,
    onSelectionChange: (Set<String>) -> Unit,
    onAddToPlaylist: (List<MusicTrack>, () -> Unit) -> Unit,
    onAddToQueue: (List<MusicTrack>, QueueInsertion, () -> Unit) -> Unit,
    onAdded: () -> Unit,
) {
    val displayedUris = remember(tracks) { tracks.map(MusicTrack::contentUri) }
    fun selectedTracks() =
        selectedItemsInDisplayedOrder(tracks, selectedUris, MusicTrack::contentUri)

    TrackSelectionActions(
        allSelected = displayedUris.isNotEmpty() && selectedUris.containsAll(displayedUris),
        actionEnabled = selectedUris.isNotEmpty(),
        onToggleAll = { onSelectionChange(toggleAllTrackSelection(selectedUris, displayedUris)) },
        onAction = {
            val selection = selectedTracks()
            if (selection.isNotEmpty()) onAddToPlaylist(selection, onAdded)
        },
        onAddToQueue = { position ->
            val selection = selectedTracks()
            if (selection.isNotEmpty()) onAddToQueue(selection, position, onAdded)
        },
    )
}

@Composable
internal fun TrackSelectionActions(
    modifier: Modifier = Modifier,
    allSelected: Boolean,
    actionEnabled: Boolean,
    enabled: Boolean = true,
    onToggleAll: () -> Unit,
    onAction: () -> Unit,
    onAddToQueue: ((QueueInsertion) -> Unit)? = null,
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
        val canAct = enabled && actionEnabled
        val actionTint = if (canAct) LocalContentColor.current else MiuixTheme.colorScheme.disabledOnSurface
        if (onAddToQueue == null) {
            IconButton(onClick = onAction, enabled = canAct) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                    contentDescription = stringResource(R.string.selection_remove_from_playlist),
                modifier = Modifier.topBarIconSize(),
                    tint = actionTint,
                )
            }
        } else {
            OverlayIconDropdownMenu(
                entry = DropdownEntry(
                    items = listOf(
                        DropdownItem(text = stringResource(R.string.playlist_add_to), onClick = onAction),
                        DropdownItem(
                            text = stringResource(R.string.music_add_to_queue),
                            children = queueInsertionMenuItems(onAddToQueue),
                        ),
                    ),
                ),
                enabled = canAct,
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.AddCircle.toImageVector(),
                    contentDescription = stringResource(R.string.selection_add),
                    modifier = Modifier.topBarIconSize(),
                    tint = actionTint,
                )
            }
        }
    }
}

@Composable
internal fun queueInsertionMenuItems(onSelect: (QueueInsertion) -> Unit): List<DropdownItem> =
    QueueInsertion.entries.map { position ->
        DropdownItem(
            text = stringResource(
                when (position) {
                    QueueInsertion.AFTER_CURRENT -> R.string.selection_queue_after_current
                    QueueInsertion.AFTER_LAST_INSERTION -> R.string.selection_queue_after_last_insertion
                    QueueInsertion.END -> R.string.selection_queue_end
                },
            ),
            onClick = { onSelect(position) },
        )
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
