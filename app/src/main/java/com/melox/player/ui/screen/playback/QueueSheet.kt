package com.melox.player.ui.screen.playback

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.glass.GlassBottomSheetDefaults
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.melox.player.ui.component.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.melox.player.R
import com.melox.player.data.library.displayArtistName
import com.melox.player.model.PlaybackQueueItem
import com.melox.player.ui.component.library.LocalAllowRectangularSongListArtwork
import com.melox.player.ui.component.library.LocalSongListArtworkVisible
import com.melox.player.ui.component.library.TrackArtwork
import java.io.Serializable
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.BasicComponent
import com.melox.player.ui.component.TopBarIconSize
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.basic.Icon
import com.melox.player.ui.component.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import com.melox.player.ui.component.OverlayBottomSheet
import com.melox.player.ui.component.BottomSheetHeaderButton
import com.melox.player.ui.component.OverlayDialog
import com.melox.player.ui.component.OverlayDialogActions
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

private val QueueArtworkSize = 48.dp
private val QueueArtworkCornerRadius = 6.dp
private val QueueRowHeight = QueueArtworkSize + 16.dp
private val QueueCurrentInset = 16.dp
private val QueueActionInset = 12.dp
private val QueueActionSpacing = 8.dp
// Center standard IconButtons within the same columns as the glass header actions.
private val QueueActionSlot = Modifier.width(GlassBottomSheetDefaults.ButtonSize).wrapContentWidth()
private val QueueRowPadding = PaddingValues(start = 16.dp, top = 8.dp, end = QueueActionInset, bottom = 8.dp)
private val QueuePlacement = spring<IntOffset>()
private val QueueActionEnter = fadeIn(animationSpec = GlassMotion.navShowHide())
private val QueueActionExit = fadeOut(animationSpec = GlassMotion.navShowHide())

@Composable
private fun QueueSheetHeader(
    title: String,
    position: String,
    startAction: @Composable () -> Unit,
    endAction: @Composable () -> Unit,
) {
    Layout(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        content = {
            Box { startAction() }
            Box { endAction() }
            Text(
                text = title,
                fontSize = MiuixTheme.textStyles.title4.fontSize,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = position,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val start = measurables[0].measure(Constraints(maxWidth = width))
        val end = measurables[1].measure(Constraints(maxWidth = width))
        val reservedWidth = 2 * maxOf(start.width, end.width)
        val textConstraints = Constraints(maxWidth = (width - reservedWidth).coerceAtLeast(0))
        val titleText = measurables[2].measure(textConstraints)
        val positionText = measurables[3].measure(textConstraints)
        val titleRowHeight = maxOf(start.height, end.height, titleText.height)
        val titleTop = (titleRowHeight - titleText.height) / 2
        val positionTop = titleTop + titleText.height
        val height = maxOf(titleRowHeight, positionTop + positionText.height) +
            TopAppBarDefaults.SubtitleBottomPadding.roundToPx()
        layout(width, height) {
            start.placeRelative(0, (titleRowHeight - start.height) / 2)
            end.placeRelative(width - end.width, (titleRowHeight - end.height) / 2)
            titleText.placeRelative((width - titleText.width) / 2, titleTop)
            positionText.placeRelative((width - positionText.width) / 2, positionTop)
        }
    }
}

// Lazy list keys are saveable, and duplicate tracks keep distinct queue positions.
internal data class QueueSheetSlotKey(
    private val mediaId: String,
    private val contentUri: String,
    private val sourceOrderBits: Long,
) : Serializable {
    fun matches(item: PlaybackQueueItem): Boolean =
        mediaId == item.mediaId && contentUri == item.contentUri && sourceOrderBits == item.sourceOrder.toBits()
}

internal fun PlaybackQueueItem.queueSlotKey(): QueueSheetSlotKey =
    QueueSheetSlotKey(mediaId, contentUri, sourceOrder.toBits())

internal fun List<PlaybackQueueItem>.indexOfSlot(key: Any, indexHint: Int = -1): Int {
    if (key !is QueueSheetSlotKey) return -1
    val hintedSlot = getOrNull(indexHint)
    if (hintedSlot != null && key.matches(hintedSlot)) return indexHint
    if (this is QueueMovePreview) {
        if (key.matches(get(destination))) return destination
        // Between drag callbacks, any other slot can shift by at most one row.
        if (hintedSlot != null) {
            if (indexHint > 0 && key.matches(get(indexHint - 1))) return indexHint - 1
            if (indexHint < lastIndex && key.matches(get(indexHint + 1))) return indexHint + 1
        }
    }
    return indexOfFirst(key::matches)
}

private fun queueIndexAfterMove(index: Int, from: Int, to: Int): Int = when {
    index == from -> to
    index > from && index <= to -> index - 1
    index >= to && index < from -> index + 1
    else -> index
}

private class QueueMovePreview(
    val source: List<PlaybackQueueItem>,
    val origin: Int,
    val destination: Int,
) : AbstractList<PlaybackQueueItem>(), RandomAccess {
    override val size get() = source.size
    override fun get(index: Int) = source[queueIndexAfterMove(index, destination, origin)]
}

internal fun List<PlaybackQueueItem>.previewQueueMove(from: Int, to: Int): List<PlaybackQueueItem> {
    if (from !in indices || to !in indices || from == to) return this
    if (this !is QueueMovePreview) return QueueMovePreview(this, from, to)
    if (from == destination) return if (to == origin) source else QueueMovePreview(source, origin, to)
    return toMutableStateList().apply { moveQueueListItem(from, to) }.toList()
}

internal fun List<PlaybackQueueItem>.displayedQueueIndex(queue: List<PlaybackQueueItem>, current: Int): Int {
    val item = queue.getOrNull(current) ?: return -1
    if (this === queue) return current
    if (this is QueueMovePreview && source === queue) return queueIndexAfterMove(current, origin, destination)
    return indexOfSlot(item.queueSlotKey(), current)
}

internal fun <T> SnapshotStateList<T>.moveQueueListItem(
    fromIndex: Int,
    toIndex: Int,
) {
    if (fromIndex !in indices || toIndex !in indices || fromIndex == toIndex) return
    Snapshot.withMutableSnapshot {
        add(toIndex, removeAt(fromIndex))
    }
}

internal fun queueMoveTargetAfterCurrent(
    itemIndex: Int,
    currentIndex: Int,
    itemCount: Int,
): Int? {
    if (
        itemIndex == currentIndex ||
        itemIndex !in 0 until itemCount ||
        currentIndex !in 0 until itemCount
    ) {
        return null
    }
    return if (itemIndex < currentIndex) currentIndex else currentIndex + 1
}

internal fun queueShowsPlayNextAction(
    itemIndex: Int,
    currentIndex: Int,
    itemCount: Int,
): Boolean =
    itemIndex in 0 until itemCount &&
        currentIndex in 0 until itemCount &&
        itemIndex != currentIndex &&
        itemIndex != currentIndex + 1

internal fun queueOffscreenExitTranslation(
    itemIndex: Int,
    currentIndex: Int,
    itemOffsetPx: Int,
    itemSizePx: Int,
    viewportStartPx: Int,
    viewportEndPx: Int,
): Float = if (itemIndex > currentIndex) {
    (viewportStartPx - itemOffsetPx - itemSizePx).toFloat()
} else {
    (viewportEndPx - itemOffsetPx).toFloat()
}

internal fun queueOffscreenExitAlpha(
    itemIndex: Int,
    currentIndex: Int,
    itemOffsetPx: Int,
    itemSizePx: Int,
    translationY: Float,
    viewportStartPx: Int,
    viewportEndPx: Int,
): Float {
    if (itemSizePx <= 0) return 0f
    val translatedTop = itemOffsetPx + translationY
    return if (itemIndex > currentIndex) {
        ((translatedTop + itemSizePx - viewportStartPx) / itemSizePx).coerceIn(0f, 1f)
    } else {
        ((viewportEndPx - translatedTop) / itemSizePx).coerceIn(0f, 1f)
    }
}

internal fun queuePlayNextPeerTranslation(
    itemIndex: Int,
    movingIndex: Int,
    currentIndex: Int,
    rowHeightPx: Float,
    progress: Float,
): Float = when {
    movingIndex > currentIndex && itemIndex in (currentIndex + 1) until movingIndex ->
        rowHeightPx * progress
    movingIndex < currentIndex && itemIndex in (movingIndex + 1)..currentIndex ->
        -rowHeightPx * progress
    else -> 0f
}

@Composable
internal fun QueueSheet(
    show: Boolean,
    queue: List<PlaybackQueueItem>,
    currentIndex: Int,
    onDismiss: () -> Unit,
    onJumpTo: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClear: () -> Unit,
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    val queueListState = rememberLazyListState()
    var draftSlots by remember {
        mutableStateOf<List<PlaybackQueueItem>?>(null, referentialEqualityPolicy())
    }
    val draftQueue = draftSlots ?: queue
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var draggedKey by remember { mutableStateOf<QueueSheetSlotKey?>(null) }
    var playNextExitKey by remember { mutableStateOf<QueueSheetSlotKey?>(null) }
    var playNextExitTranslationY by remember { mutableFloatStateOf(0f) }
    var playNextExitOrigin by remember { mutableIntStateOf(-1) }
    var playNextExitItemOffsetPx by remember { mutableIntStateOf(0) }
    var playNextExitItemSizePx by remember { mutableIntStateOf(0) }
    var playNextExitViewportStartPx by remember { mutableIntStateOf(0) }
    var playNextExitViewportEndPx by remember { mutableIntStateOf(0) }
    val playNextExitProgress = remember { Animatable(0f) }
    val queueCoroutineScope = rememberCoroutineScope()
    val currentOnMove by rememberUpdatedState(onMove)
    val density = LocalDensity.current
    val rowHeightPx = with(density) { QueueRowHeight.toPx() }
    val currentOffset = -with(density) { QueueCurrentInset.roundToPx() }
    val hapticFeedback = LocalHapticFeedback.current

    fun activeSlots() = draftSlots ?: queue

    fun moveDraftItem(from: Int, to: Int) {
        val slots = activeSlots()
        if (from !in slots.indices || to !in slots.indices || from == to) return
        draftSlots = slots.previewQueueMove(from, to)
    }

    fun finishDraggedItem(activeKey: QueueSheetSlotKey) {
        if (draggedKey != activeKey) return
        val fromIndex = dragStartIndex
        val slots = activeSlots()
        val toIndex = slots.indexOfSlot(activeKey, fromIndex)
        if (fromIndex in slots.indices && toIndex in slots.indices && fromIndex != toIndex) {
            currentOnMove(fromIndex, toIndex)
            hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
        }
        draggedKey = null
        dragStartIndex = -1
    }

    LaunchedEffect(show) {
        if (!show) {
            showClearConfirm = false
            if (draftSlots != null) draftSlots = queue
            playNextExitKey = null
            playNextExitProgress.snapTo(0f)
            draggedKey = null
            dragStartIndex = -1
        } else {
            draftSlots = null
            withFrameNanos { }
            if (currentIndex in queue.indices) queueListState.scrollToItem(currentIndex, currentOffset)
        }
    }
    val queueListBottomPadding = WindowInsets.navigationBars
        .asPaddingValues()
        .calculateBottomPadding() + 12.dp
    val currentSlot = queue.getOrNull(currentIndex)
    val displayedCurrentIndex = draftQueue.displayedQueueIndex(queue, currentIndex)
    val playNextExitIndex = playNextExitKey?.let { key ->
        draftQueue.indexOfSlot(key, playNextExitOrigin)
    }
    fun moveAfterCurrent(index: Int, slotKey: QueueSheetSlotKey) {
        if (playNextExitKey != null) return
        val targetIndex = queueMoveTargetAfterCurrent(
            itemIndex = index,
            currentIndex = displayedCurrentIndex,
            itemCount = draftQueue.size,
        ) ?: return
        val layoutInfo = queueListState.layoutInfo
        val viewportStart = layoutInfo.viewportStartOffset + layoutInfo.beforeContentPadding
        val currentKey = currentSlot?.queueSlotKey()
        val currentVisible = layoutInfo.visibleItemsInfo.any { itemInfo ->
            itemInfo.key == currentKey && itemInfo.offset + itemInfo.size > viewportStart
        }
        val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { visibleItem ->
            visibleItem.key == slotKey
        }

        if (currentVisible || itemInfo == null) {
            moveDraftItem(index, targetIndex)
            currentOnMove(index, targetIndex)
            return
        }

        val exitTranslationY = queueOffscreenExitTranslation(
            itemIndex = index,
            currentIndex = displayedCurrentIndex,
            itemOffsetPx = itemInfo.offset,
            itemSizePx = itemInfo.size,
            viewportStartPx = viewportStart,
            viewportEndPx = layoutInfo.viewportEndOffset,
        )
        queueCoroutineScope.launch {
            playNextExitOrigin = index
            playNextExitKey = slotKey
            playNextExitTranslationY = exitTranslationY
            playNextExitItemOffsetPx = itemInfo.offset
            playNextExitItemSizePx = itemInfo.size
            playNextExitViewportStartPx = viewportStart
            playNextExitViewportEndPx = layoutInfo.viewportEndOffset
            playNextExitProgress.snapTo(0f)
            playNextExitProgress.animateTo(
                targetValue = 1f,
                animationSpec = folmeSpring(damping = 0.9f, response = 0.38f),
            )
            moveDraftItem(index, targetIndex)
            currentOnMove(index, targetIndex)
            playNextExitProgress.snapTo(0f)
            withFrameNanos { }
            playNextExitKey = null
        }
    }

    val moveNext = rememberUpdatedState { index: Int, key: QueueSheetSlotKey ->
        moveAfterCurrent(index, key)
    }
    val itemCount = draftQueue.size
    OverlayBottomSheet(
        show = show,
        insideMargin = DpSize(0.dp, 0.dp),
        headerBottomContent = {
            QueueSheetHeader(
                title = stringResource(R.string.playback_queue),
                position = "${(displayedCurrentIndex + 1).coerceAtLeast(0)} / $itemCount",
                startAction = {
                    BottomSheetHeaderButton(
                        onClick = onDismiss,
                        modifier = Modifier.padding(start = 12.dp),
                        progressiveHeader = true,
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Close1.toImageVector(),
                            modifier = Modifier.size(28.dp),
                            contentDescription = stringResource(R.string.close),
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
                endAction = {
                    val currentTrackAvailable = displayedCurrentIndex in draftQueue.indices
                    val queueNotEmpty = queue.isNotEmpty()
                    Row(
                        modifier = Modifier.padding(end = QueueActionInset),
                        horizontalArrangement = Arrangement.spacedBy(QueueActionSpacing),
                    ) {
                        BottomSheetHeaderButton(
                            onClick = {
                                if (displayedCurrentIndex in draftQueue.indices) {
                                    queueCoroutineScope.launch {
                                        queueListState.animateScrollToItem(displayedCurrentIndex, currentOffset)
                                    }
                                }
                            },
                            enabled = currentTrackAvailable,
                            progressiveHeader = true,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_locate_current_track),
                                modifier = Modifier.size(28.dp),
                                contentDescription = stringResource(R.string.locate_current_track),
                                tint = if (currentTrackAvailable) LocalContentColor.current
                                else MiuixTheme.colorScheme.disabledOnSurface,
                            )
                        }
                        BottomSheetHeaderButton(
                            onClick = { showClearConfirm = true },
                            enabled = queueNotEmpty,
                            progressiveHeader = true,
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Delete.toImageVector(),
                                modifier = Modifier.size(28.dp),
                                contentDescription = stringResource(R.string.clear_queue),
                                tint = if (queueNotEmpty) LocalContentColor.current
                                else MiuixTheme.colorScheme.disabledOnSurface,
                            )
                        }
                    }
                },
            )
        },
        enableWindowDim = true,
        onDismissRequest = onDismiss,
        onDismissFinished = { draftSlots = null },
        progressiveBlur = true,
        scrollOffset = {
            when {
                itemCount == 0 -> 0f
                queueListState.firstVisibleItemIndex > 0 -> Float.MAX_VALUE
                else -> queueListState.firstVisibleItemScrollOffset.toFloat()
            }
        },
    ) { headerPadding ->
        val queueReorderState = rememberReorderableLazyListState(
            lazyListState = queueListState,
            scrollThresholdPadding = headerPadding,
        ) { from, to ->
            val slots = activeSlots()
            // A drag callback can arrive before the layout reflects the last move.
            val fromIndex = slots.indexOfSlot(from.key, from.index)
            val toIndex = slots.indexOfSlot(to.key, to.index)
            moveDraftItem(fromIndex, toIndex)
        }
        LaunchedEffect(show, queue) {
            if (show && !queueReorderState.isAnyItemDragging && playNextExitKey == null) {
                draftSlots = null
            }
        }
        val listPadding = remember(headerPadding, queueListBottomPadding) {
            object : PaddingValues by headerPadding {
                override fun calculateBottomPadding() = queueListBottomPadding
            }
        }
        if (draftQueue.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(listPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.queue_empty),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(),
                state = queueListState,
                userScrollEnabled = !queueReorderState.isAnyItemDragging,
                contentPadding = listPadding,
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                itemsIndexed(
                    items = draftQueue,
                    key = { _, item -> item.queueSlotKey() },
                ) { index, item ->
                    val slotKey = remember(item.mediaId, item.contentUri, item.sourceOrder) { item.queueSlotKey() }
                    val isCurrent = index == displayedCurrentIndex
                    val isPlayNextExiting = slotKey == playNextExitKey
                    val peerExitOffsetY = playNextExitIndex?.let { movingIndex ->
                        queuePlayNextPeerTranslation(
                            itemIndex = index,
                            movingIndex = movingIndex,
                            currentIndex = displayedCurrentIndex,
                            rowHeightPx = rowHeightPx,
                            progress = 1f,
                        )
                    } ?: 0f
                    ReorderableItem(
                        state = queueReorderState,
                        key = slotKey,
                        animateItemModifier = if (playNextExitKey == null) {
                            Modifier.animateItem(
                                fadeInSpec = null,
                                placementSpec = QueuePlacement,
                                fadeOutSpec = null,
                            )
                        } else {
                            Modifier
                        },
                    ) { isDragging ->
                        QueueSheetRow(
                            item = item,
                            highlighted = isCurrent || isDragging,
                            showPlayNext = queueShowsPlayNextAction(index, displayedCurrentIndex, itemCount),
                            beforeCurrent = index < displayedCurrentIndex,
                            movingNext = playNextExitKey != null,
                            onPlayNext = { moveNext.value(index, slotKey) },
                            onRemove = { onRemove(index) },
                            onSelect = {
                                onJumpTo(index)
                                onDismiss()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .longPressDraggableHandle(
                                    enabled = playNextExitKey == null,
                                    onDragStarted = {
                                        hapticFeedback.performHapticFeedback(
                                            HapticFeedbackType.LongPress,
                                        )
                                        draggedKey = slotKey
                                        dragStartIndex = activeSlots().indexOfSlot(slotKey, index)
                                    },
                                    onDragStopped = { finishDraggedItem(slotKey) },
                                )
                                .then(
                                    when {
                                        isPlayNextExiting -> Modifier
                                            .zIndex(1f)
                                            .graphicsLayer {
                                                val progress = playNextExitProgress.value
                                                translationY = playNextExitTranslationY * progress
                                                alpha = queueOffscreenExitAlpha(
                                                    itemIndex = index,
                                                    currentIndex = displayedCurrentIndex,
                                                    itemOffsetPx = playNextExitItemOffsetPx,
                                                    itemSizePx = playNextExitItemSizePx,
                                                    translationY = translationY,
                                                    viewportStartPx = playNextExitViewportStartPx,
                                                    viewportEndPx = playNextExitViewportEndPx,
                                                )
                                            }
                                        peerExitOffsetY != 0f -> Modifier.graphicsLayer {
                                            translationY = peerExitOffsetY * playNextExitProgress.value
                                        }
                                        else -> Modifier
                                    }
                                ),
                        )
                    }
                }
            }
        }
    }

    OverlayDialog(
        show = show && showClearConfirm,
        title = stringResource(R.string.clear_queue_confirm_title),
        summary = stringResource(R.string.clear_queue_confirm_message),
        enableWindowDim = true,
        onDismissRequest = { showClearConfirm = false },
    ) {
        OverlayDialogActions(
            dismissText = stringResource(R.string.clear_queue_confirm_cancel),
            confirmText = stringResource(R.string.clear_queue_confirm_confirm),
            onDismiss = { showClearConfirm = false },
            onConfirm = {
                showClearConfirm = false
                onClear()
                onDismiss()
            },
            confirmRole = GlassDialogButtonRole.Destructive,
        )
    }
}

@Composable
private fun QueueSheetRow(
    item: PlaybackQueueItem,
    highlighted: Boolean,
    showPlayNext: Boolean,
    beforeCurrent: Boolean,
    movingNext: Boolean,
    onPlayNext: () -> Unit,
    onRemove: () -> Unit,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showArtwork = LocalSongListArtworkVisible.current
    BasicComponent(
        modifier = modifier.heightIn(min = QueueRowHeight),
        holdDownState = highlighted,
        insideMargin = QueueRowPadding,
        onClick = onSelect,
        startAction = if (showArtwork) {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrackArtwork(
                        contentUri = item.contentUri,
                        dateModifiedEpochSeconds = item.dateModifiedEpochSeconds,
                        fileSizeBytes = item.fileSizeBytes,
                        size = QueueArtworkSize,
                        cornerRadius = QueueArtworkCornerRadius,
                        allowRectangular = LocalAllowRectangularSongListArtwork.current,
                    )
                    Spacer(Modifier.width(4.dp))
                }
            }
        } else null,
        endActions = {
            AnimatedVisibility(visible = showPlayNext, enter = QueueActionEnter, exit = QueueActionExit) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onPlayNext,
                        modifier = QueueActionSlot,
                        glassEnabled = false,
                        enabled = showPlayNext && !movingNext,
                    ) {
                        Icon(
                            imageVector = if (beforeCurrent) {
                                MiuixIcons.Symbol.ExpandList.toImageVector()
                            } else {
                                MiuixIcons.Symbol.CollapseList.toImageVector()
                            },
                            contentDescription = stringResource(R.string.move_after_current),
                            modifier = Modifier.size(TopBarIconSize),
                        )
                    }
                    Spacer(Modifier.width(QueueActionSpacing))
                }
            }
            IconButton(
                onClick = onRemove,
                modifier = QueueActionSlot,
                glassEnabled = false,
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Subtract.toImageVector(weight = SymbolWeights.Demibold),
                    contentDescription = stringResource(R.string.remove_from_queue),
                    modifier = Modifier.size(TopBarIconSize),
                )
            }
        },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                style = MiuixTheme.textStyles.headline2,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = remember(item.artist) { displayArtistName(item.artist) }
                    ?: stringResource(R.string.music_unknown_artist),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
