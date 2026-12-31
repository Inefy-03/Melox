package com.melox.player.playback

import android.animation.ValueAnimator
import android.app.AppOpsManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.animation.doOnEnd
import androidx.media3.common.Player
import com.melox.player.R
import com.melox.player.data.repository.SettingsRepository
import com.melox.player.model.AppSettings
import com.melox.player.model.LyricAnimationMode
import com.melox.player.model.LyricsDocument
import com.melox.player.ui.component.playback.DesktopLyricsEditor
import com.melox.player.ui.component.playback.DesktopLyricsEditorPlayback
import com.melox.player.ui.locale.currentAppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt

internal class DesktopLyrics(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsRepository: SettingsRepository,
    private val onPermissionChanged: () -> Unit,
    private val playbackRequested: () -> Boolean,
    private val requestPlayback: (Boolean) -> Unit,
) {
    private var settings by mutableStateOf(AppSettings())
    private var player: Player? = null
    private var document: LyricsDocument? = null
    private var hasTimedLyrics = false
    private var visibility = PlaybackUiVisibility.BACKGROUND
    private var window: DesktopLyricView? = null
    private var windowAnimator: ValueAnimator? = null
    private var windowVisibility = 0f
    private var windowTargetVisible = false
    private var manager: WindowManager? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var editor: DesktopLyricsEditor? = null
    private var editorPlayback by mutableStateOf(DesktopLyricsEditorPlayback())
    private var lockPending = false
    private var closePending = false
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
        scope.launch { onPermissionChanged() }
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
        if (!settings.showDesktopLyrics) closePending = false
        if (previewArgb == settings.desktopLyricsTextArgb) previewArgb = null
        if (previewSizeSp == settings.desktopLyricsTextSizeSp) previewSizeSp = null
        if (pendingTopOffsetDp == settings.desktopLyricsTopOffsetDp) pendingTopOffsetDp = null
        if (isLocked) closeEditor()
        updateWindowStyle()
    }

    fun canShowOverlay(): Boolean = !closePending && settings.showDesktopLyrics && Settings.canDrawOverlays(context)

    fun updateVisibility(visibility: PlaybackUiVisibility) {
        this.visibility = visibility
        render()
    }

    fun updateLyrics(player: Player?, document: LyricsDocument?) {
        this.player = player
        if (this.document !== document) {
            this.document = document
            hasTimedLyrics = document?.lines?.any { !it.isBackground && it.hasWordTiming } == true
        }
        if (editor != null) updateEditorPlayback()
        render()
    }

    fun onConfigurationChanged() {
        removeWindow()
        render()
    }

    fun release() {
        released = true
        if (settings.showDesktopLyrics) appOps.stopWatchingMode(overlayPermissionListener)
        player = null
        removeWindow()
    }

    private fun render() {
        val active = player
        val item = active?.currentMediaItem
        val playing = active?.playbackState != Player.STATE_ENDED && playbackRequested()
        if (released || !Settings.canDrawOverlays(context)) {
            removeWindow()
            return
        }
        if (item == null || !canShowOverlay() ||
            !settings.allowsDesktopLyrics(visibility, playing, hasLyrics = document != null)
        ) {
            animateWindowVisibility(false)
            return
        }
        val position = active.currentPosition
        val lyric = document?.let { current ->
            current.activePlaybackLyric(position, settings.lyricAdvanceEnabled)
                ?: current.lines.getOrNull(current.visualLineIndex(position))
                    ?.takeIf { !it.isBackground && it.displayText.isNotBlank() }
        }
        val title = item.mediaMetadata.title?.takeIf(CharSequence::isNotBlank)?.toString()
            ?: context.getString(R.string.lyrics_unavailable)
        val translation = if (settings.showDesktopLyricsTranslation && lyric != null) {
            val language = currentAppLanguage(context).languageTag.ifEmpty {
                context.resources.configuration.locales[0].toLanguageTag()
            }
            lyric.translationFor(settings.lyricsTranslationLanguage, language)
        } else null
        val animateWords = lyric != null && settings.lyricAnimationMode.usesWordAnimation(lyric.hasWordTiming, hasTimedLyrics)
        val tracks = if (settings.lyricAnimationMode == LyricAnimationMode.NEVER) emptyList()
            else lyric?.timedTranslations(translation).orEmpty()
        val view = window ?: showWindow() ?: return
        view.show(
            DesktopLyricContent(title, lyric?.forDesktopLyrics(settings.autoDesktopLyricsReading), translation,
                animateWords, tracks),
            active,
        )
        animateWindowVisibility(true)
    }

    private fun showWindow(): DesktopLyricView? {
        val display = context.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        val displayContext = context.createDisplayContext(display)
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val windowContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            displayContext.createWindowContext(type, null)
        } else displayContext
        val windowManager = windowContext.getSystemService(WindowManager::class.java)
        val density = windowContext.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()
        val (width, height) = availableSize(windowManager, windowContext)
        val view = DesktopLyricView(windowContext) { settings }.apply {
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
            if (bottom - top != previousBottom - previousTop) {
                val currentEditor = editor
                if (currentEditor != null) currentEditor.updateLyricHeight(bottom - top)
                else if (window === view) {
                    val previousY = params.y
                    val restingTop = pendingTopOffsetDp ?: settings.desktopLyricsTopOffsetDp
                    positionWindow(restingTop?.let(::dp) ?: defaultY)
                    if (params.y != previousY) updatePosition()
                }
            }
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
                        onDisableLyrics = ::disableLyrics,
                        onShowTranslationChange = { enabled ->
                            writeDisplaySetting { settingsRepository.setShowDesktopLyricsTranslation(enabled) }
                        },
                        onAutoReadingChange = { enabled ->
                            writeDisplaySetting { settingsRepository.setAutoDesktopLyricsReading(enabled) }
                        },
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
            return view
        } catch (exception: WindowManager.BadTokenException) {
            Log.w(TAG, "Unable to attach desktop lyrics window", exception)
        } catch (exception: WindowManager.InvalidDisplayException) {
            Log.w(TAG, "Unable to attach desktop lyrics window", exception)
        } catch (exception: SecurityException) {
            Log.w(TAG, "Unable to attach desktop lyrics window", exception)
        }
        view.release()
        return null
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
        if (offset < 0 && shouldRestartPreviousTrack(settings.previousTrackRestarts, active.currentPosition)) {
            active.seekTo(0L)
            return true
        }
        val target = active.adjacentMediaItemIndex(offset) ?: return false
        active.seekToDefaultPosition(target)
        requestPlayback(true)
        updateEditorPlayback()
        return true
    }

    private fun disableLyrics() {
        closePending = true
        animateWindowVisibility(false)
        scope.launch {
            try {
                settingsRepository.setShowDesktopLyrics(false)
            } catch (exception: IOException) {
                closePending = false
                render()
                Log.w(TAG, "Unable to turn off desktop lyrics", exception)
            }
        }
    }

    private fun writeDisplaySetting(write: suspend () -> Unit) {
        scope.launch {
            try {
                write()
            } catch (exception: IOException) {
                Log.w(TAG, "Unable to save the lyric display setting", exception)
            }
        }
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

    private fun applyWindowStyle(view: DesktopLyricView, params: WindowManager.LayoutParams) {
        val argb = previewArgb ?: settings.desktopLyricsTextArgb
        val opacity = Color.alpha(argb) / 255f
        view.setTextStyle(previewSizeSp ?: settings.desktopLyricsTextSizeSp, argb or 0xff000000.toInt())
        val touchable = !isLocked && windowTargetVisible
        view.isClickable = touchable
        view.importantForAccessibility = if (!touchable) View.IMPORTANT_FOR_ACCESSIBILITY_NO
        else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        val passThrough = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        params.flags = if (touchable) params.flags and passThrough.inv() else params.flags or passThrough
        params.alpha = if (touchable) 1f else minOf(opacity, touchThroughOpacityLimit)
        applyWindowAnimationFrame(view)
    }

    private fun applyWindowAnimationFrame(view: DesktopLyricView) {
        val opacity = Color.alpha(previewArgb ?: settings.desktopLyricsTextArgb) / 255f
        view.alpha = windowVisibility * if (isLocked || !windowTargetVisible) 1f else opacity
        view.scaleX = HIDDEN_WINDOW_SCALE + (1f - HIDDEN_WINDOW_SCALE) * windowVisibility
        view.scaleY = view.scaleX
    }

    private fun animateWindowVisibility(visible: Boolean) {
        val view = window ?: return
        if (visible == windowTargetVisible) return
        windowTargetVisible = visible
        val previousAnimator = windowAnimator
        windowAnimator = null
        previousAnimator?.cancel()
        if (!visible) closeEditor()
        updateWindowStyle()
        if (window !== view) return
        val target = if (visible) 1f else 0f
        val animator = ValueAnimator.ofFloat(windowVisibility, target)
        windowAnimator = animator
        animator.duration = (if (visible) 200L else 160L)
        animator.interpolator = DecelerateInterpolator()
        animator.addUpdateListener {
            windowVisibility = it.animatedValue as Float
            applyWindowAnimationFrame(view)
        }
        animator.doOnEnd {
            if (windowAnimator === animator) {
                windowAnimator = null
                if (!windowTargetVisible) removeWindow()
            }
        }
        animator.start()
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
        val animator = windowAnimator
        windowAnimator = null
        animator?.cancel()
        windowTargetVisible = false
        windowVisibility = 0f
        window = null
        windowParams = null
        val windowManager = manager
        manager = null
        view.release()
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
        const val HIDDEN_WINDOW_SCALE = 0.92f
    }
}
