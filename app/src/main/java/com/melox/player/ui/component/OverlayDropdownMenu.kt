package com.melox.player.ui.component

import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.DropdownEntry

@Composable
internal fun OverlayDropdownMenu(
    entry: DropdownEntry,
    title: String,
    itemIcons: List<ImageVector> = emptyList(),
    modifier: Modifier = Modifier,
    startAction: (@Composable () -> Unit)? = null,
) {
    val menu = if (itemIcons.isEmpty()) entry else DropdownEntry(
        items = entry.items.mapIndexed { index, item ->
            val image = itemIcons.getOrNull(index) ?: return@mapIndexed item
            DropdownItem(
                text = item.text,
                selected = item.selected,
                enabled = item.enabled,
                summary = item.summary,
                children = item.children,
                icon = { Icon(imageVector = image, contentDescription = null, modifier = it) },
                onClick = item.onClick,
            )
        },
        enabled = entry.enabled,
    )
    GlassDropdownPreference(
        title = title,
        modifier = modifier,
        backdrop = LocalBottomSheetBlurBackdrop.current,
        showValue = false,
        startAction = startAction,
        entry = menu,
    )
}
