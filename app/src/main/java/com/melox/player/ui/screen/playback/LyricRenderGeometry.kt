package com.melox.player.ui.screen.playback

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.melox.player.model.LyricWord
import kotlin.math.cos

/** Inactive rows use stable endpoints without changing state when they acquire focus. */
internal fun lyricStableRenderPositionMs(live: Boolean, completed: Boolean, positionMs: Long): Long =
    if (live) positionMs else if (completed) Long.MAX_VALUE else Long.MIN_VALUE

private const val LYRIC_EXACT_FLOAT_TIME_MS = 1L shl 24
private const val LYRIC_RENDER_TIME_MARGIN_MS = 32L

/** Bound only glyph rendering, where fill and motion have saturated at both ends. */
internal fun lyricGlyphRenderWindow(words: List<LyricWord>): LongRange? {
    if (words.isEmpty()) return null
    val safeTime = LYRIC_EXACT_FLOAT_TIME_MS / 2 - LYRIC_RENDER_TIME_MARGIN_MS
    var start = Long.MAX_VALUE
    var end = Long.MIN_VALUE
    for (word in words) {
        if (word.startTimeMs !in -safeTime..safeTime || word.endTimeMs !in -safeTime..safeTime ||
            word.endTimeMs <= word.startTimeMs
        ) return null
        start = minOf(start, word.startTimeMs)
        end = maxOf(end, word.endTimeMs)
    }
    return lyricGlyphMotionWindow(start, end)
}

// Character motion computes fractional endpoints in Float; stay beyond rounding drift.
internal fun lyricGlyphMotionWindow(start: Long, end: Long): LongRange =
    (start.coerceAtLeast(Long.MIN_VALUE + LYRIC_RENDER_TIME_MARGIN_MS) - LYRIC_RENDER_TIME_MARGIN_MS)..
        (end.coerceAtMost(Long.MAX_VALUE - LYRIC_RENDER_TIME_MARGIN_MS) + LYRIC_RENDER_TIME_MARGIN_MS)

internal fun LongRange.sampleLyricGlyphTime(positionMs: Long): Long =
    if (positionMs in -LYRIC_EXACT_FLOAT_TIME_MS..LYRIC_EXACT_FLOAT_TIME_MS) positionMs.coerceIn(this)
    else positionMs

/** Keep the same alpha and fade once the paragraph highlight leaves a wrapped row. */
internal fun lyricWrappedRowDistance(distance: Float, start: Float, end: Float): Float =
    if (end > start) distance.coerceIn(start, end) else distance

internal fun lyricLayerOutsets(bounds: Rect, width: Float, height: Float, density: Density): LayerOutsets =
    with(density) {
        LayerOutsets(
            // Dp orders -0 below +0; negating an exact zero must not reach LayerOutsets.
            left = if (bounds.left < 0f) (-bounds.left).toDp() else 0.dp,
            right = if (bounds.right > width) (bounds.right - width).toDp() else 0.dp,
            top = if (bounds.top < 0f) (-bounds.top).toDp() else 0.dp,
            bottom = if (bounds.bottom > height) (bounds.bottom - height).toDp() else 0.dp,
        )
    }

internal fun lyricForegroundFadeWidthPx(fontSizePx: Float): Float = fontSizePx.coerceIn(1f, 36f)

internal fun lyricWaitingDotSizeSp(fontSizeSp: Float): Float =
    (fontSizeSp - 6f).coerceAtLeast(0f) * (2f / 3f)

/** Use one fixed CJK character advance for all three waiting dots at this text size. */
internal fun lyricWaitingDotAdvancePx(fontSizePx: Float): Float =
    fontSizePx.coerceAtLeast(1f)

internal fun lyricWaitingDotsCenterFromNextTop(lineHeightPx: Int, bottomPaddingPx: Int): Float =
    -bottomPaddingPx - lineHeightPx * 0.5f

internal fun lyricWaitingRevealBounds(diameter: Float, progress: Float, fadeWidthPx: Float): LyricFadeBounds {
    val width = 3f * diameter
    return when {
        progress <= 0f -> LyricFadeBounds(0f, 0f)
        progress >= 1f -> LyricFadeBounds(width, width)
        else -> lyricFadeBounds(0f, width, width * progress, fadeWidthPx)
    }
}

/** Preserve the shaped glyph centers and only synthesize cells when a row has fewer than three. */
internal fun lyricWaitingDotCenters(glyphCenters: List<Float>, firstCellCenter: Float, cellAdvance: Float): List<Float> {
    val edge = if (cellAdvance < 0f) glyphCenters.minOrNull() else glyphCenters.maxOrNull()
    return List(3) { index ->
        glyphCenters.getOrNull(index) ?: if (edge != null) {
            edge + (index - glyphCenters.lastIndex) * cellAdvance
        } else firstCellCenter + index * cellAdvance
    }
}

// Preserve the previous 4 px lift at the common 24 sp / 3x density while scaling typography.
internal fun lyricEffectGeometryScale(fontSizePx: Float): Float = (fontSizePx / 72f).coerceAtLeast(0f)

/** Shaping/eligibility count graphemes; split timestamps retain the original UTF-16 timing units. */
internal fun lyricChunkTimeMs(startMs: Long, endMs: Long, sourceLength: Int, offset: Int): Long =
    if (sourceLength <= 0) startMs else startMs + (endMs - startMs) * offset / sourceLength

internal data class LyricFadeBounds(val startX: Float, val endX: Float)

internal data class LyricTimedDistance(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val start: Float,
    val end: Float,
)

/** One clock follows the original timing tags through the shaped paragraph's advances. */
internal class LyricParagraphClock(private val spans: List<LyricTimedDistance>) {
    private val cursor = LyricTimingCursor(
        LongArray(spans.size) { spans[it].startTimeMs }, LongArray(spans.size) { spans[it].endTimeMs },
    )

    fun distanceAt(positionMs: Long): Float {
        val span = spans.getOrNull(cursor.indexAt(positionMs)) ?: return spans.lastOrNull()?.end ?: 0f
        return span.start + (span.end - span.start) *
            lyricIntervalProgress(positionMs, span.startTimeMs, span.endTimeMs)
    }

    fun highlightSampleTime(positionMs: Long): Long {
        val span = spans.getOrNull(cursor.indexAt(positionMs)) ?: return positionMs
        return if (positionMs < span.startTimeMs) span.startTimeMs - 1L else positionMs
    }

    fun progressBetween(positionMs: Long, start: Float, end: Float): Float {
        val distance = distanceAt(positionMs)
        return if (end > start) ((distance - start) / (end - start)).coerceIn(0f, 1f)
        else if (distance >= end) 1f else 0f
    }
}

/** Visual direction is independent of logical playback order, including mixed-direction rows. */
internal data class LyricRevealPiece(
    val startX: Float,
    val endX: Float,
    val startDistance: Float,
    val endDistance: Float,
)

/** Pieces have positive advances in reading order, even when their screen positions run backwards. */
internal fun lyricRevealPosition(pieces: List<LyricRevealPiece>, distance: Float): Float {
    var low = 0
    var high = pieces.size
    while (low < high) {
        val middle = (low + high).ushr(1)
        if (distance < pieces[middle].endDistance) high = middle else low = middle + 1
    }
    val piece = pieces.getOrNull(low) ?: return pieces.lastOrNull()?.endX ?: 0f
    val progress = ((distance - piece.startDistance) / (piece.endDistance - piece.startDistance))
        .coerceIn(0f, 1f)
    return piece.startX + (piece.endX - piece.startX) * progress
}

/** Reveal logical pronunciation order within each visual row, including mixed directions. */
internal fun lyricRevealClipRects(
    pieces: List<LyricRevealPiece>,
    progress: Float,
    top: Float,
    bottom: Float,
): List<Rect> = buildList {
    forEachLyricRevealClipRect(pieces, progress, top, bottom) { add(it) }
}

internal inline fun forEachLyricRevealClipRect(
    pieces: List<LyricRevealPiece>,
    progress: Float,
    top: Float,
    bottom: Float,
    drawClip: (Rect) -> Unit,
) {
    if (pieces.isEmpty() || progress <= 0f) return
    val start = pieces.first().startDistance
    val end = pieces.last().endDistance
    val distance = start + (end - start) * progress.coerceAtMost(1f)
    for (piece in pieces) {
        if (distance <= piece.startDistance) break
        val length = piece.endDistance - piece.startDistance
        if (length <= 0f) continue
        val fraction = ((distance - piece.startDistance) / length).coerceAtMost(1f)
        val edge = piece.startX + (piece.endX - piece.startX) * fraction
        drawClip(Rect(minOf(piece.startX, edge), top, maxOf(piece.startX, edge), bottom))
    }
}

internal fun lyricRevealMaskStops(
    pieces: List<LyricRevealPiece>,
    fade: LyricFadeBounds,
    activeAlpha: Float,
    inactiveAlpha: Float,
): List<Pair<Float, Float>> = LyricRevealMask(pieces).run {
    val count = update(fade, activeAlpha, inactiveAlpha)
    List(count) { coordinate(it) to opacity(it) }
}

internal class LyricRevealMask(pieces: List<LyricRevealPiece>) {
    private val visualOrder = pieces.sortedBy { minOf(it.startX, it.endX) }
    private val coordinates = FloatArray(pieces.size * 4)
    private val opacities = FloatArray(coordinates.size)
    private val distances = FloatArray(4)

    fun coordinate(index: Int): Float = coordinates[index]
    fun opacity(index: Int): Float = opacities[index]

    /** The renderer consumes this scratch buffer immediately on the draw thread. */
    fun update(fade: LyricFadeBounds, activeAlpha: Float, inactiveAlpha: Float): Int {
        var count = 0
        for (piece in visualOrder) {
            val length = piece.endDistance - piece.startDistance
            if (length <= 0f || piece.startX == piece.endX) continue
            distances[0] = piece.startDistance
            distances[1] = fade.startX
            distances[2] = fade.endX
            distances[3] = piece.endDistance
            val firstStop = count
            for (index in distances.indices) {
                val distance = distances[index]
                if (!(distance >= piece.startDistance && distance <= piece.endDistance)) continue
                var duplicate = false
                for (previous in 0 until index) {
                    if (distances[previous].toBits() == distance.toBits()) {
                        duplicate = true
                        break
                    }
                }
                if (duplicate) continue
                val fraction = (distance - piece.startDistance) / length
                val x = piece.startX + (piece.endX - piece.startX) * fraction
                val progress = if (fade.endX > fade.startX) {
                    ((distance - fade.startX) / (fade.endX - fade.startX)).coerceIn(0f, 1f)
                } else if (distance <= fade.startX) 0f else 1f
                val alpha = when {
                    progress <= 0f -> activeAlpha
                    progress >= 1f -> inactiveAlpha
                    else -> activeAlpha + (inactiveAlpha - activeAlpha) * progress
                }
                // Preserve the old stable x order, including coincident stops at bidi edges.
                var insertion = count
                while (insertion > firstStop && coordinates[insertion - 1].compareTo(x) > 0) {
                    coordinates[insertion] = coordinates[insertion - 1]
                    opacities[insertion] = opacities[insertion - 1]
                    insertion--
                }
                coordinates[insertion] = x
                opacities[insertion] = alpha
                count++
            }
        }
        return count
    }
}

internal fun Rect.lyricUnion(other: Rect): Rect = Rect(
    minOf(left, other.left), minOf(top, other.top),
    maxOf(right, other.right), maxOf(bottom, other.bottom),
)

/** A unit finishes rising exactly when the opaque edge has passed its shaped bounds. */
internal fun lyricGlyphRevealProgress(left: Float, right: Float, fade: LyricFadeBounds): Float {
    val width = (right - left).coerceAtLeast(0f)
    val fadeWidth = (fade.endX - fade.startX).coerceAtLeast(0f)
    if (width + fadeWidth <= 0f) return if (fade.startX >= right) 1f else 0f
    return ((fade.endX - left) / (width + fadeWidth)).coerceIn(0f, 1f)
}

internal fun lyricRevealFloatOffset(progress: Float): Float =
    -LYRIC_FLOAT_MAX_OFFSET_PX * (1f - cos(progress.coerceIn(0f, 1f) * Math.PI).toFloat()) / 2f

/** Main glyphs scale about their bottom edge. The reading follows the transformed top. */
internal fun lyricReadingLift(rise: Float, height: Float, scale: Float, strength: Float): Float =
    (rise - height * (scale - 1f)) * strength

/** Include rest and maximum transformed coverage, independently of list layout spacing. */
internal fun lyricGlyphVisualBounds(bounds: Rect, pivot: Offset, maxScale: Float, liftPx: Float): Rect {
    val scale = maxScale.coerceAtLeast(1f)
    return Rect(
        minOf(bounds.left, pivot.x + (bounds.left - pivot.x) * scale),
        minOf(bounds.top, pivot.y + (bounds.top - pivot.y) * scale) - liftPx.coerceAtLeast(0f),
        maxOf(bounds.right, pivot.x + (bounds.right - pivot.x) * scale),
        maxOf(bounds.bottom, pivot.y + (bounds.bottom - pivot.y) * scale),
    )
}

/** Match the original clipped stops, including the shrinking fade at the row's first/last pixels. */
internal fun lyricFadeBounds(minX: Float, maxX: Float, pixelPosition: Float, fadeWidthPx: Float): LyricFadeBounds {
    val width = maxX - minX
    if (width <= 0f) return LyricFadeBounds(minX, minX)
    val fadeWidth = fadeWidthPx.coerceIn(0f, width)
    val progress = ((pixelPosition - minX) / width).coerceIn(0f, 1f)
    val end = (width + fadeWidth) * progress
    return LyricFadeBounds(minX + (end - fadeWidth).coerceIn(0f, width),
        minX + end.coerceIn(0f, width))
}

internal data class LyricWordEffects(val glow: Boolean, val scale: Boolean)

internal fun lyricWordEffects(
    content: String,
    durationMs: Long,
    hasNativeWordTiming: Boolean = true,
    graphemes: List<IntRange>? = null,
): LyricWordEffects {
    if (!hasNativeWordTiming || durationMs < 1_000L) return LyricWordEffects(false, false)
    val visible = (graphemes ?: lyricGraphemeRanges(content)).map { content.substring(it) }.filter { grapheme ->
        grapheme.codePoints().anyMatch { code ->
            !Character.isWhitespace(code) && Character.getType(code) !in punctuationTypes
        }
    }
    if (visible.isEmpty()) return LyricWordEffects(false, false)
    val cjk = visible.all { grapheme ->
        grapheme.codePoints().allMatch { code ->
            code in 0x3400..0x4DBF || code in 0x4E00..0x9FFF ||
                code in 0xF900..0xFAFF || code in 0x20000..0x323AF ||
                Character.getType(code) == Character.NON_SPACING_MARK.toInt()
        }
    }
    val eligible = cjk || durationMs.toDouble() / visible.size > 200.0
    return LyricWordEffects(glow = eligible, scale = eligible)
}

internal fun lyricUsesJoinedGlyphs(content: String): Boolean = content.codePoints().anyMatch { code ->
        val script = Character.UnicodeScript.of(code)
        // ADLAM's enum field is absent before API 34; the name remains safe on every runtime.
        script in joinedScripts || script.name == "ADLAM"
}

private val joinedScripts = setOf(
    Character.UnicodeScript.ARABIC, Character.UnicodeScript.SYRIAC,
    Character.UnicodeScript.NKO, Character.UnicodeScript.MANDAIC,
    Character.UnicodeScript.DEVANAGARI, Character.UnicodeScript.BENGALI,
    Character.UnicodeScript.GURMUKHI, Character.UnicodeScript.GUJARATI,
    Character.UnicodeScript.ORIYA, Character.UnicodeScript.TAMIL,
    Character.UnicodeScript.TELUGU, Character.UnicodeScript.KANNADA,
    Character.UnicodeScript.MALAYALAM, Character.UnicodeScript.SINHALA,
    Character.UnicodeScript.THAI, Character.UnicodeScript.LAO,
    Character.UnicodeScript.MYANMAR, Character.UnicodeScript.KHMER,
    Character.UnicodeScript.TIBETAN,
)

private val punctuationTypes = setOf(
    Character.CONNECTOR_PUNCTUATION.toInt(), Character.DASH_PUNCTUATION.toInt(),
    Character.START_PUNCTUATION.toInt(), Character.END_PUNCTUATION.toInt(),
    Character.INITIAL_QUOTE_PUNCTUATION.toInt(), Character.FINAL_QUOTE_PUNCTUATION.toInt(),
    Character.OTHER_PUNCTUATION.toInt(),
)

/** Forward playback advances once per word; backward seeks find the first possible live interval. */
internal class LyricTimingCursor(private val starts: LongArray, private val ends: LongArray) {
    private val prefixEnds = LongArray(ends.size)
    private var index = 0
    private var previousPosition = Long.MIN_VALUE

    init {
        require(starts.size == ends.size)
        ends.indices.forEach { prefixEnds[it] = maxOf(ends[it], prefixEnds.getOrElse(it - 1) { Long.MIN_VALUE }) }
    }

    fun indexAt(positionMs: Long): Int {
        if (positionMs < previousPosition) {
            var low = 0
            var high = ends.size
            while (low < high) {
                val middle = (low + high) ushr 1
                if (prefixEnds[middle] <= positionMs) low = middle + 1 else high = middle
            }
            index = low
        }
        while (index < ends.size && prefixEnds[index] <= positionMs) index++
        previousPosition = positionMs
        var active = index
        while (active < ends.size && starts[active] <= positionMs) {
            if (positionMs < ends[active]) return active
            active++
        }
        return index.coerceAtMost(ends.size)
    }
}
