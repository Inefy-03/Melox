package com.melox.player.ui.screen.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.model.LyricsOrder
import com.melox.player.model.LyricsPriority
import com.melox.player.ui.component.BottomSheetHeaderButton
import com.melox.player.ui.component.LazyColumn
import com.melox.player.ui.component.OverlayBottomSheet
import com.melox.player.ui.component.overScrollVertical
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close
import top.yukonga.miuix.kmp.icon.symbol.DrawerListHandle
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
internal fun lyricsPriorityLabels() = mapOf(
    LyricsPriority.EMBEDDED to stringResource(R.string.lyrics_source_embedded),
    LyricsPriority.LRC to stringResource(R.string.lyrics_format_lrc),
    LyricsPriority.TTML to stringResource(R.string.lyrics_format_ttml),
    LyricsPriority.OTHER to stringResource(R.string.lyrics_priority_other),
)

@Composable
internal fun LyricsPrioritySheet(
    show: Boolean,
    draft: LyricsOrder,
    labels: Map<LyricsPriority, String>,
    onMove: (LyricsPriority, LyricsPriority) -> Unit,
    onClose: () -> Unit,
    onConfirm: () -> Unit,
) {
    val state = rememberLazyListState()
    LaunchedEffect(show) { if (show) state.scrollToItem(0) }
    OverlayBottomSheet(
        show = show,
        title = stringResource(R.string.lyrics_priority_section),
        startAction = {
            BottomSheetHeaderButton(onClick = onClose, progressiveHeader = true) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Close.toImageVector(),
                    modifier = Modifier.size(28.dp),
                    contentDescription = stringResource(R.string.close),
                    tint = MiuixTheme.colorScheme.onSurface,
                )
            }
        },
        endAction = {
            BottomSheetHeaderButton(onClick = onConfirm, progressiveHeader = true) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Ok.toImageVector(),
                    modifier = Modifier.size(28.dp),
                    contentDescription = stringResource(R.string.lyrics_priority_confirm),
                    tint = MiuixTheme.colorScheme.onSurface,
                )
            }
        },
        onDismissRequest = onClose,
        progressiveBlur = true,
        scrollOffset = {
            if (state.firstVisibleItemIndex == 0) state.firstVisibleItemScrollOffset.toFloat() else Float.MAX_VALUE
        },
    ) { header ->
        val haptics = LocalHapticFeedback.current
        val up = stringResource(R.string.settings_bottom_bar_move_up)
        val down = stringResource(R.string.settings_bottom_bar_move_down)
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        // Reorderable keys its gesture state on padding equality across recompositions.
        val padding = PaddingValues(
            top = header.calculateTopPadding(),
            bottom = header.calculateBottomPadding() + bottom + 16.dp,
        )
        val reorder = rememberReorderableLazyListState(state, scrollThresholdPadding = padding) { from, to ->
            onMove(from.key as LyricsPriority, to.key as LyricsPriority)
            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().scrollEndHaptic().overScrollVertical(
                isEnabled = { !reorder.isAnyItemDragging && (state.canScrollBackward || state.canScrollForward) },
            ),
            state = state,
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            userScrollEnabled = !reorder.isAnyItemDragging,
            overscrollEffect = null,
        ) {
            itemsIndexed(draft.items, key = { _, item -> item }) { index, item ->
                ReorderableItem(state = reorder, key = item) { dragging ->
                    Box(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                        customActions = buildList {
                            draft.items.getOrNull(index - 1)?.let { previous ->
                                add(CustomAccessibilityAction(up) {
                                    onMove(item, previous)
                                    true
                                })
                            }
                            draft.items.getOrNull(index + 1)?.let { next ->
                                add(CustomAccessibilityAction(down) {
                                    onMove(item, next)
                                    true
                                })
                            }
                        }
                    }) {
                        GlassCard(modifier = Modifier.fillMaxWidth().longPressDraggableHandle(
                            onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                        )) {
                            BasicComponent(
                                title = labels.getValue(item),
                                summary = if (item == LyricsPriority.OTHER) draft.otherFormats.joinToString(", ") else null,
                                startAction = {
                                    Text(
                                        text = (index + 1).toString(),
                                        modifier = Modifier.width(24.dp),
                                        textAlign = TextAlign.Center,
                                        style = MiuixTheme.textStyles.headline1,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                },
                                endActions = {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.DrawerListHandle.toImageVector(),
                                        contentDescription = stringResource(R.string.settings_bottom_bar_reorder),
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                        modifier = Modifier.size(24.dp),
                                    )
                                },
                                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                holdDownState = dragging,
                            )
                        }
                        // Keep the immediate handle and the long-press surface on separate hit paths.
                        Box(Modifier.align(Alignment.CenterEnd).size(56.dp).draggableHandle(
                            onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                        ))
                    }
                }
            }
        }
    }
}
