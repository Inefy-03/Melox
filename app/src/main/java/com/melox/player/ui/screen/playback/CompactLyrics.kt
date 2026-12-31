package com.melox.player.ui.screen.playback

import android.util.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.LyricAnimationMode
import com.melox.player.model.DEFAULT_ARTWORK_LYRIC_TEXT_SIZE_SP
import com.melox.player.model.ArtworkLyricTextSizeRange
import com.melox.player.model.LyricLine
import com.melox.player.model.LyricWord
import com.melox.player.model.LyricsDocument
import com.melox.player.model.LyricsUiState
import com.melox.player.model.PlaybackUiState
import com.melox.player.model.withoutPosition
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal const val COMPACT_LYRIC_HANDOFF_MS = 500
private val CompactArtworkMotion = spring<Dp>(dampingRatio = 1f, stiffness = 350f)
private val CompactLyricHorizontalEdgeFadeWidth = 6.dp

internal fun compactLyricsDocument(lyrics: LyricsUiState, mediaId: String?): LyricsDocument? {
    val available = lyrics as? LyricsUiState.Available ?: return null
    return available.document.takeIf { mediaId != null && available.mediaId == mediaId }
}

internal fun compactPrimaryLines(document: LyricsDocument?): List<LyricLine> =
    document?.lines.orEmpty().filter { !it.isBackground && it.displayText.isNotBlank() }

@Composable
internal fun rememberCompactArtworkLyricsPresence(lyrics: LyricsUiState): Boolean {
    var retainedPresence by remember { mutableStateOf(true) }
    val present = when (lyrics) {
        LyricsUiState.Loading -> retainedPresence
        LyricsUiState.Unavailable -> false
        is LyricsUiState.Available -> remember(lyrics.document) {
            lyrics.document.lines.any { !it.isBackground && it.displayText.isNotBlank() }
        }
    }
    SideEffect { retainedPresence = present }
    return present
}

internal fun compactArtworkTranslationLines(
    line: LyricLine,
    showTranslation: Boolean,
    translationLanguage: LyricsTranslationLanguage = LyricsTranslationLanguage.AUTO,
    appLanguageTag: String = "en",
): List<String> =
    if (showTranslation) {
        line.translationFor(translationLanguage, appLanguageTag)
            ?.lines()?.map(String::trim)?.filter(String::isNotEmpty).orEmpty()
    } else emptyList()

internal fun compactLyricSingleLine(line: LyricLine): LyricLine {
    fun String.hasBreak() = '\n' in this || '\r' in this
    fun LyricWord.hasBreak() = text.hasBreak() || ruby.any { it.text.hasBreak() }
    if (line.text?.hasBreak() != true && line.words.none { it.hasBreak() } &&
        line.romanizations.none { it.text.hasBreak() || it.words.any { word -> word.hasBreak() } }
    ) return line
    fun String.singleLine(preserveOffsets: Boolean = false) =
        replace("\r\n", if (preserveOffsets) "\u200B " else " ").replace('\r', ' ').replace('\n', ' ')
    fun LyricWord.singleLine() = copy(
        text = text.singleLine(preserveOffsets = line.readings.isNotEmpty()),
        ruby = ruby.map { it.copy(text = it.text.singleLine()) },
    )
    return line.copy(
        text = line.text?.singleLine(preserveOffsets = line.readings.isNotEmpty()),
        words = line.words.map { it.singleLine() },
        romanizations = line.romanizations.map { track ->
            track.copy(text = track.text.singleLine(), words = track.words.map { it.singleLine() })
        },
    )
}

/** Keeps the same gap between adjacent rows even when their heights differ. */
internal fun compactLyricRowCenters(heights: List<Float>, gap: Float): FloatArray {
    var top = 0f
    return FloatArray(heights.size) { index ->
        val center = top + heights[index] / 2f
        top += heights[index] + gap
        center
    }
}

internal fun compactLyricRowTops(
    heights: List<Float>,
    firstRow: Int,
    focus: Int,
    gap: Float,
): Map<Int, Int> {
    val centers = compactLyricRowCenters(heights, gap)
    val anchor = centers[focus - firstRow]
    return heights.indices.associate { index ->
        (firstRow + index) to (centers[index] - anchor - heights[index] / 2f).roundToInt()
    }
}

/** Match the filtered compact rows to the document's cached presentation boundaries. */
internal fun compactPrimaryLineStarts(document: LyricsDocument?, advance: Boolean): LongArray =
    document?.lines?.mapIndexedNotNull { index, line ->
        if (line.isBackground || line.displayText.isBlank()) null
        else document.displayStartTimeMs(index, advance)
    }?.toLongArray() ?: LongArray(0)

/** Keep the previous line through gaps, unless the optional display boundary has been reached. */
internal fun compactLyricIndexAtPosition(
    lines: List<LyricLine>, positionMs: Long, displayStarts: LongArray? = null,
): Int {
    var low = 0
    var high = lines.lastIndex
    var index = -1
    while (low <= high) {
        val middle = (low + high).ushr(1)
        if ((displayStarts?.get(middle) ?: lines[middle].startTimeMs) <= positionMs) {
            index = middle
            low = middle + 1
        } else {
            high = middle - 1
        }
    }
    return index
}

/** Centers the active lyric cursor where possible without scrolling past the text edges. */
internal fun compactLyricScrollTarget(
    viewportWidth: Float,
    textWidth: Float,
    cursorX: Float,
    centered: Boolean,
    endPaddingPx: Float = 0f,
): Float = if (textWidth > viewportWidth) {
    (viewportWidth / 2f - cursorX).coerceIn(viewportWidth - textWidth - endPaddingPx.coerceAtLeast(0f), 0f)
} else if (centered) {
    (viewportWidth - textWidth) / 2f
} else {
    0f
}

internal class CompactLyricScroll {
    private var offset = Float.NaN
    private var positionMs = 0L
    private var viewportWidth = Float.NaN
    private var textWidth = Float.NaN
    var isSettling = false
        private set

    fun update(target: Float, positionMs: Long, viewportWidth: Float, textWidth: Float,
        smooth: Boolean = true,
        settleAtSubpixel: Boolean = false,
    ): Float {
        val elapsed = positionMs - this.positionMs
        val sameGeometry = abs(this.viewportWidth - viewportWidth) < 0.5f &&
            abs(this.textWidth - textWidth) < 0.5f
        val previousOffset = offset
        offset = if (smooth && offset.isFinite() && sameGeometry && elapsed == 0L) {
            offset
        } else if (smooth && offset.isFinite() && sameGeometry && elapsed in 1..1_000) {
            offset + (target - offset) * (1f - exp(-elapsed / 250f))
        } else {
            target
        }
        // At long offsets the next easing step can round back to the same Float.
        if (settleAtSubpixel && (abs(offset - target) < 0.001f || elapsed > 0L && offset == previousOffset)) {
            offset = target
        }
        isSettling = offset != target
        this.positionMs = positionMs
        this.viewportWidth = viewportWidth
        this.textWidth = textWidth
        return offset
    }
}

internal class MiniLyricFrameDemand(
    private val lines: List<LyricLine>,
    private val displayStarts: LongArray? = null,
) {
    private val rows = mutableStateMapOf<Any, Long>()

    fun update(row: Any, deadline: Long) {
        if (rows[row] != deadline) rows[row] = deadline
    }

    fun remove(row: Any) {
        rows.remove(row)
    }

    fun nextDeadline(playbackPosition: () -> Long): Long {
        val redraw = rows.values.minOrNull() ?: Long.MAX_VALUE
        if (redraw == 0L) return 0L
        val positionMs = playbackPosition()
        if (redraw <= positionMs) return 0L
        val lineIndex = compactLyricIndexAtPosition(lines, positionMs, displayStarts)
        val nextStart = displayStarts?.getOrNull(lineIndex + 1)
            ?: lines.getOrNull(lineIndex + 1)?.startTimeMs
        return minOf(redraw, nextStart ?: Long.MAX_VALUE)
    }
}

internal data class CompactArtworkLayout(
    val artworkTop: Dp,
    val artworkHeight: Dp,
    val lyricsTop: Dp,
    val lyricsHeight: Dp,
)

internal fun compactArtworkLayout(
    height: Dp,
    preferredArtworkSize: Dp,
    reserveLyrics: Boolean = true,
    captionHeight: Dp = (DEFAULT_ARTWORK_LYRIC_TEXT_SIZE_SP * 4).dp,
): CompactArtworkLayout {
    val available = height.coerceAtLeast(0.dp)
    // Keep the smaller viewport on layouts that previously used the 24 dp lyric slot.
    val lyricHeight = if (available - preferredArtworkSize <= 86.dp) captionHeight / 2f else captionHeight
    val reservedHeight = lyricHeight + 6.dp
    val showLyrics = reserveLyrics && available > reservedHeight + 12.dp
    val artworkArea = if (showLyrics) available - reservedHeight else available
    val artworkHeight = (preferredArtworkSize + PLAYER_ARTWORK_VERTICAL_FOOTPRINT_EXPANSION)
        .coerceIn(0.dp, artworkArea)
    return CompactArtworkLayout(
        artworkTop = (artworkArea - artworkHeight) / 2f,
        artworkHeight = artworkHeight,
        lyricsTop = if (showLyrics) artworkArea + 6.dp else artworkArea,
        lyricsHeight = if (showLyrics) lyricHeight else 0.dp,
    )
}

internal fun compactArtworkLyricsHeight(lyricSizeSp: Int, hasTranslation: Boolean): TextUnit =
    if (hasTranslation) {
        // Interpolate the translated viewport from 72 to 160 at the ends of the size slider.
        val progress = (lyricSizeSp - ArtworkLyricTextSizeRange.first).toFloat() /
            (ArtworkLyricTextSizeRange.last - ArtworkLyricTextSizeRange.first)
        (72f + 88f * progress).sp
    } else {
        (lyricSizeSp * 4).sp
    }

internal fun compactLyricLineHeight(style: TextStyle): TextUnit =
    if (style.lineHeight == TextUnit.Unspecified) style.fontSize * 1.4f else style.lineHeight

@Composable
private fun rememberCompactLyricTime(
    document: LyricsDocument,
    playback: PlaybackUiState,
    active: Boolean,
    frameDemand: MiniLyricFrameDemand? = null,
    samples: State<PlaybackUiState>? = null,
    playbackSample: (() -> PlaybackUiState)? = null,
): () -> Long {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return key(
        playback.currentItem?.mediaId,
        playback.playbackIteration,
        playback.positionDiscontinuityRevision,
    ) {
        rememberSmoothLyricTimeProvider(
            document = document,
            positionMs = { (samples?.value ?: playback).positionMs },
            positionUpdateElapsedRealtimeMs = { (samples?.value ?: playback).positionUpdateElapsedRealtimeMs },
            playbackIteration = playback.playbackIteration,
            playbackSpeed = playback.playbackPositionSpeed,
            isPlaying = playback.isPlaybackPositionAdvancing,
            active = active && lifecycleState.isAtLeast(Lifecycle.State.STARTED),
            positionDiscontinuityRevision = playback.positionDiscontinuityRevision,
            seekRequestKey = 0,
            miniFrameDemand = frameDemand,
            playbackSample = playbackSample ?: { samples?.value ?: playback },
        )
    }
}

internal fun PlaybackUiState.forMiniLyricClock(): PlaybackUiState =
    if (isPlaybackPositionAdvancing || positionUpdateElapsedRealtimeMs == 0L) this
    else copy(positionUpdateElapsedRealtimeMs = 0L)

@Composable
private fun StateFlow<PlaybackUiState>.collectMiniLyricPlayback(): State<PlaybackUiState> {
    val playback = collectAsStateWithLifecycle()
    return remember(playback) {
        derivedStateOf(structuralEqualityPolicy()) { playback.value.forMiniLyricClock() }
    }
}

@Composable
internal fun MiniPlayerLyrics(
    document: LyricsDocument?,
    playback: StateFlow<PlaybackUiState>,
    artist: String,
    style: TextStyle,
    color: Color,
    active: Boolean,
    animationMode: LyricAnimationMode,
    lyricAdvanceEnabled: Boolean = false,
    modifier: Modifier = Modifier,
    textStartPadding: Dp = 0.dp,
) {
    val measurer = rememberTextMeasurer()
    val artistLayout = remember(measurer, artist, style) {
        measurer.measure(artist, style, softWrap = false, maxLines = 1)
    }
    val density = LocalDensity.current
    val lineHeight = with(density) { artistLayout.size.height.toDp() }
    val textBaseline = with(density) { artistLayout.firstBaseline.toDp() }
    val lines = remember(document) { compactPrimaryLines(document) }
    val displayStarts = remember(document, lyricAdvanceEnabled) {
        compactPrimaryLineStarts(document, lyricAdvanceEnabled)
    }
    val frameDemand = remember(lines, displayStarts) { MiniLyricFrameDemand(lines, displayStarts) }
    val timedPlayback = if (lines.isNotEmpty()) playback.collectMiniLyricPlayback() else null
    val controls = timedPlayback?.let { samples ->
        remember(samples) {
            derivedStateOf(structuralEqualityPolicy()) { samples.value.withoutPosition() }
        }.value
    }
    val time = if (document != null && controls != null) {
        rememberCompactLyricTime(document, controls, active, frameDemand, timedPlayback)
    } else null
    val index by remember(lines, time, displayStarts) {
        derivedStateOf(structuralEqualityPolicy()) {
            if (time == null) -1 else compactLyricIndexAtPosition(lines, time(), displayStarts)
        }
    }
    val hasTimedWords = remember(lines) { lines.any { it.hasWordTiming } }
    CompactLyricCacheScope() {
        if (active && controls?.isPlaying == true) {
            val nextStart = displayStarts.getOrNull(index + 1)
            val nextLine = nextStart?.let { lines[compactLyricIndexAtPosition(lines, it, displayStarts)] }
            PrepareNextCompactLyric(nextLine, style, color)
        }
        AnimatedContent(
            targetState = lines.getOrNull(index),
            modifier = modifier.height(lineHeight).clipToBounds(),
            transitionSpec = {
                if (active) {
                    (slideInVertically(tween(COMPACT_LYRIC_HANDOFF_MS)) { it } togetherWith
                        slideOutVertically(tween(COMPACT_LYRIC_HANDOFF_MS)) { -it }).using(null)
                } else {
                    (EnterTransition.None togetherWith ExitTransition.None).using(null)
                }
            },
            label = "miniLyricHandoff",
        ) { line ->
            if (line == null) {
                Text(artist, modifier = Modifier.fillMaxWidth().padding(start = textStartPadding), style = style, color = color,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                // Keep sampling an outgoing line until its handoff to the artist finishes.
                val linePlayback = timedPlayback ?: playback.collectMiniLyricPlayback()
                val lineTime = time ?: remember(linePlayback) { { linePlayback.value.positionMs } }
                val scrollResetKey by remember(linePlayback) {
                    derivedStateOf(structuralEqualityPolicy()) {
                        val sample = linePlayback.value
                        sample.playbackIteration to sample.positionDiscontinuityRevision
                    }
                }
                CompactTimedLyricLine(line, style, color, lineTime, animationMode, hasTimedWords,
                    modifier = Modifier.fillMaxWidth().height(lineHeight).graphicsLayer(),
                    textStartPadding = textStartPadding,
                    textBaseline = textBaseline,
                    resetKey = scrollResetKey,
                    miniFrameDemand = frameDemand)
            }
        }
    }
}

@Composable
internal fun PortraitArtworkWithLyrics(
    lyrics: LyricsUiState,
    playback: PlaybackUiState,
    enabled: Boolean,
    lyricTextSizeSp: Int,
    active: Boolean,
    showTranslation: Boolean,
    centerLyrics: Boolean,
    animationMode: LyricAnimationMode,
    lyricBlurEnabled: Boolean,
    lyricAdvanceEnabled: Boolean = false,
    lyricFontWeight: Int,
    contentWidth: Dp,
    preferredArtworkSize: Dp,
    color: Color,
    artworkContent: @Composable (Dp) -> Unit,
    modifier: Modifier = Modifier,
    activeLyricAlpha: Float = 1f,
    lyricsVisible: Boolean = true,
    lyricsReady: Boolean = true,
    immersiveLyricColor: Color? = null,
    previewPositionMs: () -> Long? = { null },
    translationLanguage: LyricsTranslationLanguage = LyricsTranslationLanguage.AUTO,
    playbackSample: () -> PlaybackUiState = { playback },
) {
    if (!enabled) {
        BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) { artworkContent(maxHeight) }
        return
    }
    val incomingDocument = compactLyricsDocument(lyrics, playback.currentItem?.mediaId)
    val incomingLyrics = when {
        !lyricsVisible -> LyricsUiState.Unavailable
        incomingDocument != null -> lyrics
        lyrics == LyricsUiState.Unavailable -> LyricsUiState.Unavailable
        else -> LyricsUiState.Loading
    }
    val reserveLyrics = rememberCompactArtworkLyricsPresence(incomingLyrics)
    val presentationLyrics = if (lyricsVisible && !lyricsReady) LyricsUiState.Loading else incomingLyrics
    val displayedLyrics = rememberRetainedLyricDocument(presentationLyrics)
    val density = LocalDensity.current
    val appLanguageTag = LocalConfiguration.current.locales[0].toLanguageTag()
    val document = displayedLyrics?.document
    val hasTranslation = remember(document, showTranslation, translationLanguage, appLanguageTag) {
        showTranslation && document?.lines?.any {
            !it.isBackground && !it.translationFor(translationLanguage, appLanguageTag).isNullOrBlank()
        } == true
    }
    val lyricFontScale = lyricTextSizeSp / LYRIC_PRIMARY_FONT_SIZE_SP
    val typography = lyricTypography(lyricFontScale, lyricFontWeight)
    val captionHeight = with(density) { compactArtworkLyricsHeight(lyricTextSizeSp, hasTranslation).toDp() }
    BoxWithConstraints(modifier = modifier) {
        val geometry = compactArtworkLayout(maxHeight, preferredArtworkSize, captionHeight = captionHeight)
        val artworkTarget = if (reserveLyrics) geometry else {
            compactArtworkLayout(maxHeight, preferredArtworkSize, reserveLyrics = false)
        }
        val artworkTop by animateDpAsState(artworkTarget.artworkTop, CompactArtworkMotion,
            label = "compactArtworkTop")
        val artworkHeight by animateDpAsState(artworkTarget.artworkHeight, CompactArtworkMotion,
            label = "compactArtworkHeight")
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().height(artworkHeight)
                .offset(y = artworkTop),
            contentAlignment = Alignment.Center,
        ) { artworkContent(maxHeight) }
        LyricContentTransition(
            // The artwork surface has no empty-state message to transition.
            lyrics = displayedLyrics ?: LyricsUiState.Loading,
            modifier = Modifier.align(Alignment.TopCenter).width(contentWidth)
                .expandLeftForMarquee(CompactLyricHorizontalEdgeFadeWidth)
                .height(geometry.lyricsHeight).offset(y = geometry.lyricsTop),
        ) { frame, _, target ->
            val document = (frame as? LyricsUiState.Available)?.document
            val lines = remember(document) { compactPrimaryLines(document) }
            val displayStarts = remember(document, lyricAdvanceEnabled) {
                compactPrimaryLineStarts(document, lyricAdvanceEnabled)
            }
            val currentDocument = target && frame == presentationLyrics
            val frameColor = rememberLyricFrameColor(color, immersiveLyricColor, currentDocument)
            val renderActive = active && currentDocument
            if (document != null && lines.isNotEmpty() && geometry.lyricsHeight > 0.dp) {
                var retainedPlayback by remember(frame) { mutableStateOf(playbackSample()) }
                val renderPlayback = if (currentDocument) {
                    playbackSample().also { sample -> SideEffect { retainedPlayback = sample } }
                } else {
                    retainedPlayback.copy(isPlaying = false, positionAdvancingOverride = null)
                }
                val frameDemand = remember(lines, displayStarts) { MiniLyricFrameDemand(lines, displayStarts) }
                val liveTime = rememberCompactLyricTime(
                    document, renderPlayback, renderActive, frameDemand,
                    playbackSample = playbackSample.takeIf { currentDocument },
                )
                val previewing by remember(currentDocument, previewPositionMs) {
                    derivedStateOf(structuralEqualityPolicy()) { currentDocument && previewPositionMs() != null }
                }
                val time = remember(liveTime, currentDocument, previewPositionMs) {
                    { (if (currentDocument) previewPositionMs() else null) ?: liveTime() }
                }
                val frozenTime = remember(frame, currentDocument) {
                    if (currentDocument) null else time()
                }
                val renderTime = remember(time, frozenTime) {
                    if (frozenTime == null) time else { { frozenTime } }
                }
                CompactLyricsViewport(
                    lines, renderPlayback, renderTime, renderActive, previewing,
                    typography, lyricFontScale,
                    frameDemand = frameDemand,
                    showTranslation = showTranslation,
                    centered = centerLyrics,
                    lyricBlurEnabled = lyricBlurEnabled,
                    animationMode = animationMode,
                    color = frameColor,
                    displayStarts = displayStarts,
                    translationLanguage = translationLanguage,
                    activeLyricAlpha = activeLyricAlpha,
                    verticalFadeHeight = if (hasTranslation) 12.dp else 6.dp,
                    modifier = Modifier.fillMaxWidth().height(geometry.lyricsHeight),
                )
            }
        }
    }
}

@Composable
private fun CompactLyricsViewport(
    lines: List<LyricLine>,
    playback: PlaybackUiState,
    time: () -> Long,
    active: Boolean,
    previewing: Boolean,
    typography: LyricTypography,
    lyricFontScale: Float,
    showTranslation: Boolean,
    centered: Boolean,
    lyricBlurEnabled: Boolean,
    animationMode: LyricAnimationMode,
    color: Color,
    verticalFadeHeight: Dp,
    displayStarts: LongArray,
    frameDemand: MiniLyricFrameDemand,
    modifier: Modifier = Modifier,
    activeLyricAlpha: Float = 1f,
    translationLanguage: LyricsTranslationLanguage = LyricsTranslationLanguage.AUTO,
) {
    val index by remember(lines, time, displayStarts) {
        derivedStateOf(structuralEqualityPolicy()) { compactLyricIndexAtPosition(lines, time(), displayStarts) }
    }
    val focus = index.coerceAtLeast(0)
    val density = LocalDensity.current
    val appLanguageTag = LocalConfiguration.current.locales[0].toLanguageTag()
    val visibleRows = (focus - 2).coerceAtLeast(0)..(focus + 2).coerceAtMost(lines.lastIndex)
    val primaryStyle = typography.primary
    val captionGap = (LYRIC_TRANSLATION_GAP_DP * lyricFontScale).dp
    val translations = remember(lines, visibleRows, showTranslation, translationLanguage, appLanguageTag) {
        visibleRows.map { row ->
            compactArtworkTranslationLines(lines[row], showTranslation, translationLanguage, appLanguageTag)
        }
    }
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val rowHeights = visibleRows.map { row ->
        key(row) {
            val line = lines[row]
            val captions = translations[row - visibleRows.first]
            remember(line, captions, typography, captionGap, density, measurer) {
                val original = compactLyricSingleLine(line).animationWords().joinToString("") {
                    it.text + if (it.hasTrailingSpace) " " else ""
                }
                val primaryHeight = measurer.measure(original, primaryStyle.copy(lineHeightStyle = LyricLineHeightStyle),
                    softWrap = false).size.height
                with(density) {
                    val captionHeight = if (captions.isEmpty()) 0 else captionGap.roundToPx() +
                        captions.sumOf { text ->
                            val measured = measurer.measure(text, typography.translation, softWrap = false).size.height
                            maxOf(measured, compactLyricLineHeight(typography.translation).roundToPx())
                        }
                    (primaryHeight + captionHeight).toDp()
                }
            }
        }
    }
    val rowTops = remember(rowHeights, visibleRows, focus, density) {
        with(density) { compactLyricRowTops(rowHeights.map { it.toPx() }, visibleRows.first, focus, 6.dp.toPx()) }
    }
    val resetKey = playback.playbackIteration to playback.positionDiscontinuityRevision
    val hasTimedWords = remember(lines) { lines.any { it.hasWordTiming } }
    val blurEffects = remember { LruCache<Float, BlurEffect>(64) }
    val glyphOutset = with(density) { lyricGlyphOutsetPx(primaryStyle.lineHeight.toPx()).toDp() }
    BoxWithConstraints(
        modifier = modifier.clipToBounds().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val edge = (verticalFadeHeight.toPx() / size.height.coerceAtLeast(1f)).coerceAtMost(0.5f)
                val verticalMask = Brush.verticalGradient(0f to Color.Transparent, edge to Color.Black,
                    1f - edge to Color.Black, 1f to Color.Transparent)
                val horizontalEdge = (CompactLyricHorizontalEdgeFadeWidth.toPx() / size.width.coerceAtLeast(1f))
                    .coerceIn(0f, 0.18f)
                val horizontalMask = Brush.horizontalGradient(0f to Color.Transparent, horizontalEdge to Color.Black,
                    1f - horizontalEdge to Color.Black, 1f to Color.Transparent)
                onDrawWithContent {
                    drawContent()
                    drawRect(verticalMask, blendMode = BlendMode.DstIn)
                    drawRect(horizontalMask, blendMode = BlendMode.DstIn)
                }
            },
    ) {
        val viewportHeight = with(density) { maxHeight.roundToPx() }
        val rowMotion = remember(lines) { LyricRowMotion() }
        var placedRows by remember(lines) { mutableStateOf(rowTops) }
        var previousFocus by remember(lines) { mutableIntStateOf(focus) }
        var previousResetKey by remember(lines) { mutableStateOf(resetKey) }
        LaunchedEffect(rowTops, focus, active, previewing, resetKey, viewportHeight) {
            val animate = active && !previewing && previousResetKey == resetKey &&
                abs(previousFocus - focus) == 1
            val previousOffsets = placedRows.mapValues { (row, top) -> top + rowMotion.offset(row) }
            val previousRowOrder = lyricVisibleRowOrder(
                rows = previousOffsets.mapNotNull { (row, top) ->
                    val height = rowHeights.getOrNull(row - visibleRows.first) ?: return@mapNotNull null
                    LyricVisualRow(row, top, with(density) { height.roundToPx() })
                },
                viewportStart = -viewportHeight / 2f,
                viewportEnd = viewportHeight / 2f,
            )
            val fallbackRow = rowTops.keys.firstOrNull { it in previousOffsets }
            val fallbackOffset = fallbackRow?.let { previousOffsets.getValue(it) - rowTops.getValue(it) } ?: 0f
            rowMotion.place(
                previousVisualOffsets = previousOffsets,
                placedOffsets = rowTops,
                fallbackTranslation = fallbackOffset,
                fallbackVelocity = fallbackRow?.let(rowMotion::velocity) ?: 0f,
                animate = animate,
            )
            placedRows = rowTops
            previousFocus = focus
            previousResetKey = resetKey
            if (animate) {
                val nextGap = lines.getOrNull(focus + 1)?.startTimeMs?.minus(lines[focus].startTimeMs)
                rowMotion.settle(lyricCenteringSpringStiffness(nextGap), previousRowOrder, cascade = true)
            }
        }
        CompactLyricCacheScope() {
            for (row in visibleRows) {
                key(row) {
                    val localRow = row - visibleRows.first
                    val line = lines[row]
                    val focused = row == index
                    val rowHeight = rowHeights[localRow]
                    val usesWordProgress = animationMode.usesWordAnimation(line.hasWordTiming, hasTimedWords)
                    val focusScale by rememberLyricFocusScale(focused)
                    val focusAlpha = rememberLyricFocusAlpha(focused)
                    val blurRadius = rememberLyricFocusBlur(lyricBlurEnabled, abs(row - focus))
                    Column(
                        modifier = Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true)
                            .height(rowHeight)
                            .graphicsLayer {
                                val top = viewportHeight / 2f +
                                    (placedRows[row] ?: rowTops.getValue(row)) + rowMotion.offset(row)
                                translationY = top
                                scaleX = focusScale
                                scaleY = focusScale
                                transformOrigin = TransformOrigin(if (centered) 0.5f else 0f, 1f)
                                val radius = blurRadius.value
                                val outset = glyphOutset + (radius * 3f).toDp()
                                outsets = LayerOutsets(outset, outset, outset, outset)
                                val layerAlpha = lyricLineLayerAlpha(focusAlpha.value, usesWordProgress)
                                val visible = lyricRowIntersectsViewport(
                                    top, rowHeight.roundToPx(), viewportHeight, outset.toPx(), outset.toPx(),
                                )
                                alpha = if (visible) layerAlpha else 0f
                                renderEffect = if (visible) blurEffects.lyricBlurEffect(radius) else null
                            },
                        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
                        verticalArrangement = Arrangement.Top,
                    ) {
                        CompactTimedLyricLine(line, primaryStyle, color, time, animationMode, hasTimedWords,
                            modifier = Modifier.fillMaxWidth(), centered = centered, focused = focused,
                            activeOpacityLimit = activeLyricAlpha,
                            textStartPadding = CompactLyricHorizontalEdgeFadeWidth,
                            textEndPadding = CompactLyricHorizontalEdgeFadeWidth,
                            artworkFrameDemand = frameDemand,
                            artworkFocusAlpha = focusAlpha,
                            completed = row < index,
                            previewing = previewing,
                            resetKey = resetKey)
                        val captions = translations[localRow]
                        if (captions.isNotEmpty()) {
                            Spacer(Modifier.height(captionGap))
                            Column(Modifier.fillMaxWidth().graphicsLayer {
                                alpha = lyricTranslationAlpha(lyricLineLayerAlpha(focusAlpha.value, usesWordProgress))
                            }) {
                                captions.forEach { text ->
                                    CompactArtworkTranslationLine(line, text, typography.translation, color, time, focused, centered,
                                        previewing, frameDemand, animationMode, row < index)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactArtworkTranslationLine(line: LyricLine, text: String, style: TextStyle,
    color: Color, time: () -> Long, focused: Boolean, centered: Boolean, previewing: Boolean,
    frameDemand: MiniLyricFrameDemand,
    animationMode: LyricAnimationMode,
    completed: Boolean,
) {
    val auxiliary = remember(line, text) {
        val words = line.timedTranslations(text).singleOrNull()?.words.orEmpty()
        line.copy(text = text, words = words, hasWordTiming = words.isNotEmpty(),
            romanizations = emptyList(), readings = emptyList())
    }
    val mode = if (animationMode == LyricAnimationMode.NEVER) animationMode else LyricAnimationMode.CURRENT_LINE
    CompactTimedLyricLine(auxiliary, style, color, time, mode, auxiliary.hasWordTiming, completed = completed,
        modifier = Modifier.fillMaxWidth(), centered = centered, focused = focused, previewing = previewing,
        artworkFrameDemand = frameDemand,
        textStartPadding = CompactLyricHorizontalEdgeFadeWidth,
        textEndPadding = CompactLyricHorizontalEdgeFadeWidth)
}
