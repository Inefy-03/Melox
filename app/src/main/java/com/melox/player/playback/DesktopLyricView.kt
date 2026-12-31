package com.melox.player.playback

import android.content.Context
import android.os.Build
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.media3.common.Player
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.melox.player.model.AppSettings
import com.melox.player.model.LyricAuxiliaryText
import com.melox.player.model.LyricLine
import com.melox.player.ui.screen.playback.DesktopSyncedLyricLine
import com.melox.player.ui.screen.playback.LYRIC_PRIMARY_FONT_SIZE_SP
import com.melox.player.ui.screen.playback.lyricTypography
import com.melox.player.ui.theme.MeloxTheme
import top.yukonga.miuix.kmp.basic.Text

internal data class DesktopLyricContent(
    val title: String,
    val line: LyricLine?,
    val translation: String?,
    val animateWords: Boolean,
    val translationTracks: List<LyricAuxiliaryText>,
)

internal class DesktopLyricView(
    context: Context,
    private val settings: () -> AppSettings,
) : AbstractComposeView(context), SavedStateRegistryOwner {
    override val lifecycle = LifecycleRegistry(this)
    private val stateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = stateController.savedStateRegistry
    private var content by mutableStateOf<DesktopLyricContent?>(null)
    private var playback by mutableStateOf<Playback?>(null)
    private var textSizeSp by mutableIntStateOf(18)
    private var textColor by mutableStateOf(Color.White)

    init {
        stateController.performAttach()
        stateController.performRestore(null)
        setViewTreeLifecycleOwner(this)
        setViewTreeSavedStateRegistryOwner(this)
        lifecycle.currentState = Lifecycle.State.RESUMED
    }

    fun show(content: DesktopLyricContent, player: Player) {
        this.content = content
        playback = Playback(player, player.currentPosition, player.isPlaying)
    }

    fun setTextStyle(sizeSp: Int, argb: Int) {
        textSizeSp = sizeSp
        textColor = Color(argb)
    }

    fun release() {
        lifecycle.currentState = Lifecycle.State.DESTROYED
        disposeComposition()
    }

    // The platform window owns drag and click handling, even when text semantics are present.
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = true

    @Composable
    override fun Content() {
        val shown = content
        val sample = playback
        val appSettings = settings()
        MeloxTheme(appSettings) {
            val typography = lyricTypography(textSizeSp / LYRIC_PRIMARY_FONT_SIZE_SP, appSettings.lyricFontWeight)
            Box(
                Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).lyricDropShadow().padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                val line = shown?.line
                if (line != null && sample != null) {
                    val time = remember(sample, line) { mutableLongStateOf(sample.positionMs) }
                    val animate = shown.animateWords || shown.translationTracks.isNotEmpty()
                    LaunchedEffect(sample, line, animate) {
                        if (sample.playing && animate) {
                            while (time.longValue < line.endTimeMs) {
                                time.longValue = withFrameNanos { sample.player.currentPosition }
                            }
                        }
                    }
                    DesktopSyncedLyricLine(
                        line, shown.translation, shown.animateWords, shown.translationTracks, typography, textColor, { time.longValue },
                    )
                } else if (shown != null) {
                    Text(
                        text = shown.title,
                        style = typography.primary,
                        color = textColor,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    private data class Playback(val player: Player, val positionMs: Long, val playing: Boolean)
}

@Composable
private fun Modifier.lyricDropShadow(): Modifier {
    val foreground = rememberGraphicsLayer()
    val shadow = rememberGraphicsLayer()
    return drawWithCache {
        val radius = 2.dp.toPx()
        val offset = 1.dp.toPx()
        val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        shadow.colorFilter = ColorFilter.tint(Color.Black)
        shadow.renderEffect = if (canBlur) BlurEffect(radius, radius, TileMode.Decal) else null
        shadow.alpha = if (canBlur) 1f else 0.28f
        onDrawWithContent {
            // Reuse rendered glyph coverage, including the active opacity of each word and reading.
            foreground.record { this@onDrawWithContent.drawContent() }
            shadow.record { drawLayer(foreground) }
            if (canBlur) {
                translate(top = offset) { drawLayer(shadow) }
            } else {
                val spread = radius / 2f
                translate(-spread, offset) { drawLayer(shadow) }
                translate(spread, offset) { drawLayer(shadow) }
                translate(top = offset - spread) { drawLayer(shadow) }
                translate(top = offset + spread) { drawLayer(shadow) }
            }
            drawLayer(foreground)
        }
    }
}
