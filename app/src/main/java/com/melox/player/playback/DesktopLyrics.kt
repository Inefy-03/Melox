package com.melox.player.playback

import android.app.AppOpsManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.TextView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import com.melox.player.R
import com.melox.player.data.repository.LyricsRepository
import com.melox.player.data.repository.LyricsRequest
import com.melox.player.data.repository.SettingsRepository
import com.melox.player.model.AppSettings
import com.melox.player.model.LyricsDocument
import com.melox.player.ui.component.playback.DesktopLyricsEditor
import com.melox.player.ui.component.playback.DesktopLyricsEditorPlayback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt

internal class DesktopLyrics(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsRepository: SettingsRepository,
    private val repository: LyricsRepository,
    private val playbackRequested: () -> Boolean,
    private val requestPlayback: (Boolean) -> Unit,
) {
    private var settings = AppSettings()
    private var player: Player? = null
    private var request: LyricsRequest? = null
    private var document: LyricsDocument? = null
    private var loadJob: Job? = null
    private var tickJob: Job? = null
    private var window: TextView? = null
    private var manager: WindowManager? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var editor: DesktopLyricsEditor? = null
    private var editorPlayback by mutableStateOf(DesktopLyricsEditorPlayback())
    private var lockPending = false
    private var previewArgb: Int? = null
    private var colorWriteJob: Job? = null
    private var previewSizeSp: Int? = null
    private var sizeWriteJob: Job? = null
    private val isLocked get() = lockPending || settings.desktopLyricsLocked
    private val touchThroughOpacityLimit by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
        } else 1f
    }
    private var pendingTopOffsetDp: Int? = null
    private var released = false
    private val appOps = context.getSystemService(AppOpsManager::class.java)
    private val overlayPermissionListener = AppOpsManager.OnOpChangedListener { _, _ ->
        scope.launch { updatePlayer(player) }
    }

    fun updateSettings(settings: AppSettings) {
        if (released) return
        if (this.settings.showDesktopLyrics != settings.showDesktopLyrics) {
            if (settings.showDesktopLyrics) {
                appOps.startWatchingMode(
                    AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    context.packageName,
                    overlayPermissionListener,
                )
            } else {
                appOps.stopWatchingMode(overlayPermissionListener)
            }
        }
        this.settings = settings
        if (settings.desktopLyricsLocked) lockPending = false
        if (previewArgb == settings.desktopLyricsTextArgb) previewArgb = null
        if (previewSizeSp == settings.desktopLyricsTextSizeSp) previewSizeSp = null
        if (pendingTopOffsetDp == settings.desktopLyricsTopOffsetDp) pendingTopOffsetDp = null
        if (isLocked) closeEditor()
        updateWindowStyle()
        updatePlayer(player)
    }

    fun refresh(contentUri: String) {
        if (request?.contentUri == contentUri) updatePlayer(player, refresh = true)
    }

    fun updatePlayer(player: Player?) = updatePlayer(player, refresh = false)

    private fun updatePlayer(player: Player?, refresh: Boolean) {
        if (released) return
        this.player = player
        if (editor != null) updateEditorPlayback()
        val target = if (settings.showDesktopLyrics && Settings.canDrawOverlays(context)) {
            player?.currentMediaItem?.toPlaybackQueueItem()?.takeIf { it.contentUri.isNotEmpty() }?.let { item ->
                LyricsRequest(
                    mediaId = item.mediaId,
                    contentUri = item.contentUri,
                    fileName = null,
                    folderPath = null,
                    durationMs = item.durationMs.takeIf { it > 0 } ?: player.duration.coerceAtLeast(0L),
                    sourcePriority = settings.lyricsSourcePriority,
                    formatPriority = settings.lyricsFormatPriority,
                )
            }
        } else null
        if (refresh || target != request) {
            if (target != request) document = null
            request = target
            loadJob?.cancel()
            loadJob = target?.let {
                scope.launch {
                    document = withContext(Dispatchers.IO) {
                        try {
                            repository.loadForPlayback(target, refresh)
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (exception: Exception) {
                            Log.w(TAG, "Unable to load desktop lyrics", exception)
                            null
                        }
                    }
                    updateDisplay()
                }
            }
        }
        updateDisplay()
    }

    fun onConfigurationChanged() {
        removeWindow()
        updateDisplay()
    }

    fun release() {
        released = true
        if (settings.showDesktopLyrics) appOps.stopWatchingMode(overlayPermissionListener)
        player = null
        loadJob?.cancel()
        tickJob?.cancel()
        removeWindow()
    }

    private fun updateDisplay() {
        val shouldShow = !released && settings.showDesktopLyrics && Settings.canDrawOverlays(context)
        if (shouldShow) renderLine() else removeWindow()

        if (!shouldShow || player?.isPlaying != true || document == null) {
            tickJob?.cancel()
            tickJob = null
            return
        }
        if (tickJob?.isActive != true) {
            tickJob = scope.launch {
                while (isActive) {
                    delay(100L)
                    renderLine()
                }
            }
        }
    }

    private fun renderLine() {
        val currentPlayer = player
        val position = currentPlayer?.currentPosition ?: 0L
        val lyric = document?.let { currentDocument ->
            val index = currentDocument.visualLineIndex(position)
            currentDocument.lines.getOrNull(index)?.takeUnless { it.isBackground }?.displayText
                ?: currentDocument.playbackFrame(position).anchorLineIndices
                    .firstNotNullOfOrNull { lineIndex ->
                        currentDocument.lines.getOrNull(lineIndex)
                            ?.takeIf { !it.isBackground && position >= it.startTimeMs }
                            ?.displayText
                    }
        }?.takeIf(String::isNotBlank)
        val item = currentPlayer?.currentMediaItem ?: currentPlayer
            ?.takeIf { it.mediaItemCount > 0 }?.getMediaItemAt(0)
        val text = if (item == null) "" else {
            lyric ?: item.mediaMetadata.title?.takeIf(CharSequence::isNotBlank)
                ?: context.getString(R.string.lyrics_unavailable)
        }
        val currentWindow = window
        if (currentWindow == null) showWindow(text)
        else if (!TextUtils.equals(currentWindow.text, text)) currentWindow.text = text
    }

    private fun showWindow(line: CharSequence) {
        if (!Settings.canDrawOverlays(context)) return
        val display = context.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY) ?: return
        val displayContext = context.createDisplayContext(display)
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val windowContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            displayContext.createWindowContext(type, null)
        } else displayContext
        val windowManager = windowContext.getSystemService(WindowManager::class.java)
        val density = windowContext.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()
        val (width, height) = availableSize(windowManager, windowContext)
        val view = TextView(windowContext).apply {
            text = line
            typeface = Typeface.DEFAULT
            gravity = Gravity.CENTER
            maxLines = 2
            minimumHeight = dp(48)
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(24), dp(8), dp(24), dp(8))
            setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), Color.BLACK)
            contentDescription = windowContext.getString(R.string.lyrics_desktop_edit)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                isFitInsetsIgnoringVisibility = true
            }
        }
        fun positionWindow(y: Int) {
            params.y = y.coerceIn(0, (height - maxOf(dp(96), view.height)).coerceAtLeast(0))
        }
        val defaultY = (height - dp(144)).coerceAtLeast(0)
        val savedTop = pendingTopOffsetDp ?: settings.desktopLyricsTopOffsetDp
        positionWindow(savedTop?.let(::dp) ?: defaultY)
        fun updatePosition() = try {
            windowManager.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
            removeWindow()
        }
        fun moveWindow(y: Int) {
            if (window !== view) return
            positionWindow(y)
            updatePosition()
        }
        view.addOnLayoutChangeListener { _, _, top, _, bottom, _, previousTop, _, previousBottom ->
            if (bottom - top != previousBottom - previousTop) editor?.updateLyricHeight(bottom - top)
        }
        view.setOnClickListener {
            if (!isLocked && editor == null && Settings.canDrawOverlays(context)) {
                updateEditorPlayback()
                try {
                    editor = DesktopLyricsEditor(
                        windowContext,
                        windowManager,
                        availableWidth = width,
                        availableHeight = height,
                        anchorTop = params.y,
                        initialLyricHeight = view.height.coerceAtLeast(dp(48)),
                        settings = { settings },
                        playback = { editorPlayback },
                        initialArgb = previewArgb ?: settings.desktopLyricsTextArgb,
                        initialSizeSp = previewSizeSp ?: settings.desktopLyricsTextSizeSp,
                        onColorChange = ::previewColor,
                        onSizeChange = ::previewSize,
                        onLock = ::lock,
                        onPrevious = { skip(-1) },
                        onTogglePlayback = {
                            requestPlayback(!playbackRequested())
                            updateEditorPlayback()
                        },
                        onNext = { skip(1) },
                        onLyricTopChange = { top ->
                            if (window === view && view.isAttachedToWindow && params.y != top) {
                                params.y = top
                                updatePosition()
                            }
                        },
                        onClose = ::closeEditor,
                    )
                } catch (exception: RuntimeException) {
                    Log.w(TAG, "Unable to attach desktop lyrics editor", exception)
                }
            }
        }
        val touchSlop = ViewConfiguration.get(windowContext).scaledTouchSlop
        var startX = 0f
        var startY = 0f
        var initialY = 0
        var moved = false
        view.setOnTouchListener { _, event ->
            if (isLocked || editor != null) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    initialY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaX = event.rawX - startX
                    val deltaY = event.rawY - startY
                    moved = moved || abs(deltaX) > touchSlop || abs(deltaY) > touchSlop
                    if (moved) {
                        moveWindow(initialY + deltaY.roundToInt())
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (moved && window === view && params.y != initialY) {
                        saveTopOffset((params.y / density).roundToInt())
                    } else if (!moved && event.actionMasked == MotionEvent.ACTION_UP) {
                        view.performClick()
                    }
                    true
                }
                else -> false
            }
        }
        try {
            applyWindowStyle(view, params)
            windowManager.addView(view, params)
            manager = windowManager
            window = view
            windowParams = params
        } catch (exception: WindowManager.BadTokenException) {
            Log.w(TAG, "Unable to attach desktop lyrics window", exception)
        } catch (exception: WindowManager.InvalidDisplayException) {
            Log.w(TAG, "Unable to attach desktop lyrics window", exception)
        } catch (exception: SecurityException) {
            Log.w(TAG, "Unable to attach desktop lyrics window", exception)
        }
    }

    private fun updateEditorPlayback() {
        val item = player?.currentMediaItem
        editorPlayback = DesktopLyricsEditorPlayback(
            title = item?.mediaMetadata?.title?.toString()?.takeIf(String::isNotBlank),
            hasItem = item != null,
            playing = playbackRequested(),
        )
    }

    private fun skip(offset: Int): Boolean {
        val active = player ?: return false
        val target = active.adjacentMediaItemIndex(offset) ?: return false
        active.seekToDefaultPosition(target)
        requestPlayback(true)
        updateEditorPlayback()
        return true
    }

    private fun lock() {
        lockPending = true
        closeEditor()
        updateWindowStyle()
        scope.launch {
            try {
                settingsRepository.setDesktopLyricsLocked(true)
            } catch (exception: IOException) {
                lockPending = false
                updateWindowStyle()
                Log.w(TAG, "Unable to save desktop lyrics lock", exception)
            }
        }
    }

    private fun previewColor(argb: Int) {
        previewArgb = argb
        updateWindowStyle()
        colorWriteJob?.cancel()
        colorWriteJob = scope.launch {
            delay(160L)
            try {
                settingsRepository.setDesktopLyricsTextColor(argb)
            } catch (exception: IOException) {
                Log.w(TAG, "Unable to save desktop lyrics text color", exception)
            }
        }
    }

    private fun previewSize(sizeSp: Int) {
        previewSizeSp = sizeSp
        updateWindowStyle()
        sizeWriteJob?.cancel()
        sizeWriteJob = scope.launch {
            delay(160L)
            try {
                settingsRepository.setDesktopLyricsTextSize(sizeSp)
            } catch (exception: IOException) {
                Log.w(TAG, "Unable to save desktop lyrics text size", exception)
            }
        }
    }

    private fun saveTopOffset(topDp: Int) {
        if (topDp == (pendingTopOffsetDp ?: settings.desktopLyricsTopOffsetDp)) return
        pendingTopOffsetDp = topDp
        scope.launch {
            try {
                settingsRepository.setDesktopLyricsTopOffset(topDp)
            } catch (exception: IOException) {
                Log.w(TAG, "Unable to save desktop lyrics position", exception)
            }
        }
    }

    private fun applyWindowStyle(view: TextView, params: WindowManager.LayoutParams) {
        val argb = previewArgb ?: settings.desktopLyricsTextArgb
        val opacity = Color.alpha(argb) / 255f
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, (previewSizeSp ?: settings.desktopLyricsTextSizeSp).toFloat())
        view.setTextColor(argb or 0xff000000.toInt())
        view.alpha = if (isLocked) 1f else opacity
        view.isClickable = !isLocked
        view.importantForAccessibility = if (isLocked) View.IMPORTANT_FOR_ACCESSIBILITY_NO
        else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        val passThrough = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        params.flags = if (isLocked) params.flags or passThrough else params.flags and passThrough.inv()
        params.alpha = if (isLocked) minOf(opacity, touchThroughOpacityLimit) else 1f
    }

    private fun updateWindowStyle() {
        val view = window ?: return
        val params = windowParams ?: return
        val oldFlags = params.flags
        val oldAlpha = params.alpha
        applyWindowStyle(view, params)
        if (params.flags == oldFlags && params.alpha == oldAlpha) return
        try {
            manager?.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
            removeWindow()
        }
    }

    private fun removeWindow() {
        closeEditor()
        val view = window ?: return
        window = null
        windowParams = null
        val windowManager = manager
        manager = null
        try {
            windowManager?.removeViewImmediate(view)
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun closeEditor() {
        val currentEditor = editor
        editor = null
        currentEditor?.close()
    }

    private fun availableSize(manager: WindowManager, context: Context): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = manager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            return (metrics.bounds.width() - insets.left - insets.right) to
                (metrics.bounds.height() - insets.top - insets.bottom)
        }
        val metrics = context.resources.displayMetrics
        return metrics.widthPixels to metrics.heightPixels
    }

    private companion object {
        const val TAG = "DesktopLyrics"
    }
}
