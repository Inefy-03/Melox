package com.melox.player.ui.component.playback

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.doOnAttach
import androidx.core.view.doOnDetach
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.melox.player.R
import com.melox.player.model.AppSettings
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import com.melox.player.ui.screen.playback.AnimatedPlayPauseButton
import com.melox.player.ui.theme.MeloxTheme
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ColorPalette
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Background
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Translate
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class DesktopLyricsEditorPlayback(
    val title: String? = null,
    val hasItem: Boolean = false,
    val playing: Boolean = false,
)

internal data class DesktopLyricsEditorPlacement(val lyricsTop: Int, val panelTop: Int)

internal fun placeDesktopLyricsEditor(
    restingTop: Int,
    lyricsHeight: Int,
    availableHeight: Int,
    panelHeight: Int,
    compactPanelHeight: Int,
    gap: Int,
    above: Boolean,
): DesktopLyricsEditorPlacement {
    val maxLyricsTop = (availableHeight - lyricsHeight).coerceAtLeast(0)
    val maxPanelTop = (availableHeight - panelHeight).coerceAtLeast(0)
    val lyricsTop = if (above) {
        val preferredPanelTop = (restingTop - compactPanelHeight - gap).coerceAtLeast(0)
        val lastPanelTop = (maxLyricsTop - panelHeight - gap).coerceAtLeast(0)
        maxOf(restingTop, minOf(preferredPanelTop, lastPanelTop) + panelHeight + gap).coerceAtMost(maxLyricsTop)
    } else {
        minOf(restingTop, maxLyricsTop - panelHeight - gap).coerceAtLeast(0)
    }
    val panelTop = if (above) lyricsTop - gap - panelHeight else lyricsTop + lyricsHeight + gap
    return DesktopLyricsEditorPlacement(lyricsTop, panelTop.coerceIn(0, maxPanelTop))
}

internal class DesktopLyricsEditor(
    context: Context,
    private val manager: WindowManager,
    private val availableHeight: Int,
    availableWidth: Int,
    private val anchorTop: Int,
    initialLyricHeight: Int,
    settings: () -> AppSettings,
    playback: () -> DesktopLyricsEditorPlayback,
    initialArgb: Int,
    initialSizeSp: Int,
    onColorChange: (Int) -> Unit,
    onSizeChange: (Int) -> Unit,
    onLock: () -> Unit,
    onDisableLyrics: () -> Unit,
    onShowTranslationChange: (Boolean) -> Unit,
    onAutoReadingChange: (Boolean) -> Unit,
    onPrevious: () -> Boolean,
    onTogglePlayback: () -> Unit,
    onNext: () -> Boolean,
    private val onLyricTopChange: (Int) -> Unit,
    onClose: () -> Unit,
) : SavedStateRegistryOwner {
    override val lifecycle = LifecycleRegistry(this)
    private val stateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = stateController.savedStateRegistry
    private val density = context.resources.displayMetrics.density
    private val gap = (8 * density).roundToInt()
    private val above = anchorTop >= availableHeight - anchorTop - initialLyricHeight
    private var lyricsHeight by mutableIntStateOf(initialLyricHeight)
    private val restingTop get() = anchorTop.coerceIn(0, (availableHeight - lyricsHeight).coerceAtLeast(0))
    private val compactHeightLimit get() = (if (above) restingTop - gap else {
        availableHeight - restingTop - lyricsHeight - gap
    }).coerceAtLeast(1)
    private var compactContentHeight: Int? = null
    private var placed by mutableStateOf(false)
    private var show by mutableStateOf(true)
    private var closed = false
    private val params = WindowManager.LayoutParams(
        minOf(
            (DialogDefaults.MaxWidth.value * density).roundToInt(),
            (availableWidth - (DialogDefaults.outsideMargin.width.value * density * 2).roundToInt()).coerceAtLeast(1),
        ),
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            isFitInsetsIgnoringVisibility = true
        }
    }
    private val view = object : FrameLayout(context) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) show = false
            return true
        }

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                show = false
                return false
            }
            return super.dispatchTouchEvent(event)
        }

        override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
            super.onSizeChanged(width, height, oldWidth, oldHeight)
            if (height != oldHeight) post { updatePlacement() }
        }
    }

    init {
        stateController.performAttach()
        stateController.performRestore(null)
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) registerWindowBack()
        val compose = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val opacity = remember { Animatable(0f) }
                LaunchedEffect(placed, show) {
                    if (show && !placed) return@LaunchedEffect
                    opacity.animateTo(
                        if (show) 1f else 0f,
                        tween(if (show) 180 else PALETTE_MOTION_MS, easing = LinearOutSlowInEasing),
                    )
                    if (!show) onClose()
                }
                val appSettings = settings()
                MeloxTheme(appSettings) {
                    DesktopLyricsEditorContent(
                        modifier = Modifier.graphicsLayer { alpha = opacity.value },
                        show = show,
                        compactHeight = compactHeightLimit,
                        expandedHeight = availableHeight - lyricsHeight - gap,
                        playback = playback(),
                        initialArgb = initialArgb,
                        initialSizeSp = initialSizeSp,
                        onColorChange = onColorChange,
                        onSizeChange = onSizeChange,
                        onLock = onLock,
                        onDisableLyrics = onDisableLyrics,
                        showTranslation = appSettings.showDesktopLyricsTranslation,
                        autoReading = appSettings.autoDesktopLyricsReading,
                        onShowTranslationChange = onShowTranslationChange,
                        onAutoReadingChange = onAutoReadingChange,
                        onPrevious = onPrevious,
                        onTogglePlayback = onTogglePlayback,
                        onNext = onNext,
                        onCompactHeightChange = { height ->
                            if (compactContentHeight != height) {
                                compactContentHeight = height
                                view.post { updatePlacement() }
                            }
                        },
                    )
                }
            }
        }
        view.addView(compose, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
        ))
        lifecycle.currentState = Lifecycle.State.RESUMED
        try {
            manager.addView(view, params)
        } catch (exception: RuntimeException) {
            closed = true
            lifecycle.currentState = Lifecycle.State.DESTROYED
            throw exception
        }
    }

    fun updateLyricHeight(height: Int) {
        if (height <= 0 || height == lyricsHeight) return
        lyricsHeight = height
        view.post { updatePlacement() }
    }

    private fun updatePlacement() {
        if (closed || view.height <= 0 || !view.isAttachedToWindow) return
        val placement = placeDesktopLyricsEditor(
            restingTop = restingTop,
            lyricsHeight = lyricsHeight,
            availableHeight = availableHeight,
            panelHeight = view.height,
            compactPanelHeight = minOf(compactContentHeight ?: view.height, compactHeightLimit),
            gap = gap,
            above = above,
        )
        onLyricTopChange(placement.lyricsTop)
        if (closed) return
        if (params.y != placement.panelTop) {
            params.y = placement.panelTop
            try {
                manager.updateViewLayout(view, params)
            } catch (_: IllegalArgumentException) {
                show = false
                return
            }
        }
        placed = true
    }

    @RequiresApi(33)
    private fun registerWindowBack() {
        view.doOnAttach {
            val dispatcher = view.findOnBackInvokedDispatcher() ?: return@doOnAttach
            val callback = OnBackInvokedCallback { show = false }
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
            view.doOnDetach { dispatcher.unregisterOnBackInvokedCallback(callback) }
        }
    }

    fun close() {
        if (closed) return
        closed = true
        lifecycle.currentState = Lifecycle.State.DESTROYED
        try {
            manager.removeViewImmediate(view)
        } catch (_: IllegalArgumentException) {
        }
        onLyricTopChange(restingTop)
    }
}

@Composable
private fun DesktopLyricsEditorContent(
    modifier: Modifier,
    show: Boolean,
    compactHeight: Int,
    expandedHeight: Int,
    playback: DesktopLyricsEditorPlayback,
    initialArgb: Int,
    initialSizeSp: Int,
    onColorChange: (Int) -> Unit,
    onSizeChange: (Int) -> Unit,
    onLock: () -> Unit,
    onDisableLyrics: () -> Unit,
    showTranslation: Boolean,
    autoReading: Boolean,
    onShowTranslationChange: (Boolean) -> Unit,
    onAutoReadingChange: (Boolean) -> Unit,
    onPrevious: () -> Boolean,
    onTogglePlayback: () -> Unit,
    onNext: () -> Boolean,
    onCompactHeightChange: (Int) -> Unit,
) {
    var paletteVisible by remember { mutableStateOf(false) }
    var lyricsOptionsVisible by remember { mutableStateOf(false) }
    var textColor by remember { mutableStateOf(Color(initialArgb)) }
    var sizeSp by remember { mutableIntStateOf(initialSizeSp) }
    val paletteExpanded = show && paletteVisible
    val lyricsOptionsExpanded = show && lyricsOptionsVisible
    val panelHeight by animateIntAsState(
        targetValue = (if (paletteExpanded || lyricsOptionsExpanded) expandedHeight else compactHeight).coerceAtLeast(1),
        animationSpec = tween(PALETTE_MOTION_MS, easing = FastOutSlowInEasing),
        label = "desktopLyricsPanelHeight",
    )
    val maxHeight = with(LocalDensity.current) { panelHeight.toDp() }
    val headerButtonSize = GlassTopAppBarDefaults.ButtonSize
    val headerIconInset = (headerButtonSize - EditorIconSize) / 2
    val bottomPadding = DialogDefaults.insideMargin.height
    val topPadding = bottomPadding - headerIconInset
    val panelVerticalPadding = with(LocalDensity.current) { topPadding.roundToPx() + bottomPadding.roundToPx() }
    Column(
        modifier = modifier.fillMaxWidth()
            .heightIn(max = maxHeight)
            .squircleSurface(GlassDialogDefaults.containerColor().copy(alpha = 0.9f), DialogDefaults.CornerRadius)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DialogDefaults.insideMargin.width)
            .padding(top = topPadding, bottom = bottomPadding),
    ) {
        Column(
            modifier = Modifier.onSizeChanged { onCompactHeightChange(it.height + panelVerticalPadding) },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                DesktopLyricsCornerButton(
                    icon = MiuixIcons.Symbol.Lock.toImageVector(),
                    description = R.string.lyrics_desktop_lock,
                    onClick = onLock,
                )
                Text(
                    text = playback.title ?: stringResource(
                        if (playback.hasItem) R.string.music_unknown_title else R.string.no_track_selected,
                    ),
                    modifier = Modifier.weight(1f).padding(top = headerIconInset),
                    fontSize = MiuixTheme.textStyles.title4.fontSize,
                    fontWeight = FontWeight.Medium,
                    color = DialogDefaults.titleColor(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                DesktopLyricsCornerButton(
                    icon = MiuixIcons.Symbol.Background.toImageVector(),
                    description = R.string.lyrics_desktop_text_color,
                    onClick = {
                        paletteVisible = !paletteVisible
                        lyricsOptionsVisible = false
                    },
                )
            }
            DesktopLyricsControls(
                playback = playback,
                onDisableLyrics = onDisableLyrics,
                onPrevious = onPrevious,
                onTogglePlayback = onTogglePlayback,
                onNext = onNext,
                onToggleLyricsOptions = {
                    lyricsOptionsVisible = !lyricsOptionsVisible
                    paletteVisible = false
                },
            )
        }
        AnimatedVisibility(
            visible = lyricsOptionsExpanded,
            enter = fadeIn(tween(PALETTE_MOTION_MS)) +
                expandVertically(tween(PALETTE_MOTION_MS, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(PALETTE_MOTION_MS)) +
                shrinkVertically(tween(PALETTE_MOTION_MS, easing = FastOutSlowInEasing)),
        ) {
            val optionMargin = PaddingValues(
                top = BasicComponentDefaults.InsideMargin.calculateTopPadding(),
                bottom = BasicComponentDefaults.InsideMargin.calculateBottomPadding(),
            )
            Column(Modifier.padding(top = 8.dp)) {
                SwitchPreference(
                    insideMargin = optionMargin,
                    title = stringResource(R.string.lyrics_translation),
                    checked = showTranslation,
                    onCheckedChange = onShowTranslationChange,
                )
                SwitchPreference(
                    insideMargin = optionMargin,
                    title = stringResource(R.string.lyrics_reading_auto),
                    checked = autoReading,
                    onCheckedChange = onAutoReadingChange,
                )
            }
        }
        AnimatedVisibility(
            visible = paletteExpanded,
            enter = fadeIn(tween(PALETTE_MOTION_MS)) +
                expandVertically(tween(PALETTE_MOTION_MS, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(PALETTE_MOTION_MS)) +
                shrinkVertically(tween(PALETTE_MOTION_MS, easing = FastOutSlowInEasing)),
        ) {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                DesktopLyricsEditorSection(
                    title = stringResource(R.string.lyrics_desktop_text_size),
                    value = stringResource(R.string.lyrics_desktop_text_size_value, sizeSp),
                ) {
                    Slider(
                        value = sizeSp.toFloat(),
                        onValueChange = { value ->
                            val newSize = value.roundToInt().coerceIn(12, 24)
                            if (newSize != sizeSp) {
                                sizeSp = newSize
                                onSizeChange(newSize)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        valueRange = 12f..24f,
                        steps = 11,
                    )
                }
                DesktopLyricsEditorSection(
                    title = stringResource(R.string.lyrics_desktop_text_color),
                ) {
                    ColorPalette(
                        color = textColor,
                        onColorChanged = {
                            textColor = it
                            onColorChange(it.toArgb())
                        },
                        modifier = Modifier.fillMaxWidth(),
                        showPreview = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopLyricsEditorSection(
    title: String,
    value: String? = null,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SmallTitle(text = title, insideMargin = PaddingValues(0.dp))
            if (value != null) SmallTitle(text = value, insideMargin = PaddingValues(0.dp))
        }
        content()
    }
}

@Composable
private fun DesktopLyricsControls(
    playback: DesktopLyricsEditorPlayback,
    onDisableLyrics: () -> Unit,
    onPrevious: () -> Boolean,
    onTogglePlayback: () -> Unit,
    onNext: () -> Boolean,
    onToggleLyricsOptions: () -> Unit,
) {
    val tint = if (playback.hasItem) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.disabledOnSurface
    val buttonSize = 32.dp
    val sideIconSize = EditorIconSize - 8.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DesktopLyricsCornerButton(
            icon = MiuixIcons.Symbol.Close1.toImageVector(),
            description = R.string.lyrics_desktop_close,
            onClick = onDisableLyrics,
        )
        PlayerTrackSkipButton(
            direction = -1,
            tint = tint,
            iconSize = sideIconSize,
            touchSize = buttonSize,
            onClick = onPrevious,
            enabled = playback.hasItem,
        )
        AnimatedPlayPauseButton(
            playWhenReady = playback.playing,
            tint = tint,
            onClick = onTogglePlayback,
            iconSize = EditorIconSize,
            touchSize = buttonSize,
            enabled = playback.hasItem,
        )
        PlayerTrackSkipButton(
            direction = 1,
            tint = tint,
            iconSize = sideIconSize,
            touchSize = buttonSize,
            onClick = onNext,
            enabled = playback.hasItem,
        )
        DesktopLyricsCornerButton(
            icon = MiuixIcons.Symbol.Translate.toImageVector(),
            description = R.string.lyrics_translation_open,
            onClick = onToggleLyricsOptions,
        )
    }
}

@Composable
private fun DesktopLyricsCornerButton(icon: ImageVector, @StringRes description: Int, onClick: () -> Unit) {
    val size = GlassTopAppBarDefaults.ButtonSize
    IconButton(onClick = onClick, minWidth = size, minHeight = size, glassEnabled = false) {
        Icon(
            imageVector = icon,
            contentDescription = stringResource(description),
            modifier = Modifier.size(EditorIconSize),
        )
    }
}

private const val PALETTE_MOTION_MS = 220
private val EditorIconSize = 28.dp
