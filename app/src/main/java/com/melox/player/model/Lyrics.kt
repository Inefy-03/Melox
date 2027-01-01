package com.melox.player.model

import java.util.Locale

enum class LyricsFormat {
    LRC,
    TTML,
    YRC,
    KRC,
    QRC,
    LYS,
}

enum class LyricsSource {
    EMBEDDED,
    SIDECAR,
}

data class LyricRuby(
    val text: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
)

data class LyricWord(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val text: String,
    val hasTrailingSpace: Boolean,
    val ruby: List<LyricRuby> = emptyList(),
)

data class LyricAuxiliaryText(
    val text: String,
    val language: String? = null,
    val words: List<LyricWord> = emptyList(),
)

data class LyricAgent(
    val id: String,
    val type: String?,
    val name: String?,
)

enum class LyricAlignment {
    START,
    END,
    CENTER,
}

data class LyricPlaybackFrame(
    val activeLineIndices: List<Int>,
    val anchorIndex: Int,
    val anchorLineIndices: List<Int> = if (anchorIndex >= 0) listOf(anchorIndex) else emptyList(),
)

/** Original UTF-16 offsets, independent of playback word boundaries. */
data class LyricReading(val start: Int, val end: Int, val text: String)

data class LyricLine(
    val agent: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val text: String?,
    val words: List<LyricWord>,
    val translation: String?,
    val translations: List<LyricAuxiliaryText> = emptyList(),
    val romanizations: List<LyricAuxiliaryText> = emptyList(),
    val isBackground: Boolean = false,
    val key: String? = null,
    val songPart: String? = null,
    val language: String? = null,
    val hasWordTiming: Boolean = words.isNotEmpty(),
    val readings: List<LyricReading> = emptyList(),
) {
    val displayText: String
        get() = text ?: words.joinToString(separator = "") { word ->
            word.text + if (word.hasTrailingSpace) " " else ""
        }.trimEnd()

    val romanization: String?
        get() = romanizations.map { it.text }.filter(String::isNotBlank).distinct()
            .joinToString("\n").takeIf(String::isNotEmpty)

    fun timedTranslations(text: String?): List<LyricAuxiliaryText> {
        if (text == null || translations.none { it.words.isNotEmpty() }) return emptyList()
        val selected = text.lines().map { row ->
            translations.firstOrNull { it.text.trim() == row && it.words.isNotEmpty() }
                ?.copy(text = row) ?: LyricAuxiliaryText(row)
        }
        return selected.takeIf { rows -> rows.any { it.words.isNotEmpty() } }.orEmpty()
    }

    /** Select captions for presentation without changing the parsed auxiliary tracks. */
    fun translationFor(preference: LyricsTranslationLanguage, appLanguageTag: String): String? {
        val captions = translations.mapNotNull { caption ->
            val text = caption.text.trim().takeIf(String::isNotEmpty) ?: return@mapNotNull null
            val language = caption.language.orEmpty().trim().replace('_', '-').lowercase(Locale.ROOT)
                .takeUnless { it == "und" }.orEmpty()
            language to text
        }.distinct()
        if (captions.isEmpty()) return translation?.takeIf(String::isNotBlank)
        if (preference == LyricsTranslationLanguage.ALL) {
            return captions.map { it.second }.distinct().joinToString("\n")
        }
        val appTag = appLanguageTag.replace('_', '-').lowercase(Locale.ROOT)
        val preferred = when (preference) {
            LyricsTranslationLanguage.AUTO -> appTag.substringBefore('-')
            LyricsTranslationLanguage.CHINESE -> "zh"
            LyricsTranslationLanguage.ENGLISH -> "en"
            LyricsTranslationLanguage.ALL -> error("Handled above")
        }
        // Untagged LRC has no language metadata; infer a script per caption and select one track.
        if (captions.all { it.first.isEmpty() }) {
            if (captions.size == 1) return captions.single().second
            return captions.firstOrNull { (inferCaptionLanguage(it.second) ?: "") == preferred }?.second
        }
        val languages = captions.map { it.first }.distinct()
        fun matchingLanguage(language: String): String? = languages
            .filter { it.substringBefore('-') == language }
            .minWithOrNull(compareBy<String> {
                when {
                    it == appTag && preferred == language -> 0
                    it == language -> 1
                    it == "zh-hans" || it == "zh-cn" -> 2
                    else -> 3
                }
            }.thenBy { it })
        val selected = matchingLanguage(preferred) ?: matchingLanguage("en")
            ?: "".takeIf { it in languages } ?: languages.sorted().first()
        return captions.firstOrNull { it.first == selected }?.second
    }

    private fun inferCaptionLanguage(text: String): String? {
        val codePoints = text.codePoints().toArray()
        if (codePoints.any { code ->
                val script = Character.UnicodeScript.of(code)
                script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA
            }) return "ja"
        if (codePoints.any { Character.UnicodeScript.of(it) == Character.UnicodeScript.HAN }) return "zh"
        if (codePoints.any { Character.isLetter(it) } && codePoints.all { code ->
                val script = Character.UnicodeScript.of(code)
                script == Character.UnicodeScript.LATIN || Character.isWhitespace(code) ||
                    Character.getType(code) in translationPunctuationTypes
            }) return "en"
        return null
    }

    private companion object {
        val translationPunctuationTypes = setOf(
            Character.CONNECTOR_PUNCTUATION.toInt(), Character.DASH_PUNCTUATION.toInt(),
            Character.START_PUNCTUATION.toInt(), Character.END_PUNCTUATION.toInt(),
            Character.OTHER_PUNCTUATION.toInt(), Character.INITIAL_QUOTE_PUNCTUATION.toInt(),
            Character.FINAL_QUOTE_PUNCTUATION.toInt(),
        )
    }

    fun animationWords(): List<LyricWord> = words.ifEmpty {
        listOf(LyricWord(startTimeMs, endTimeMs, displayText, hasTrailingSpace = false))
    }

    fun revealProgress(positionMs: Long, forceWordByWord: Boolean): Float {
        if (positionMs < startTimeMs) return 0f
        if (!hasWordTiming || words.isEmpty()) {
            if (!forceWordByWord) return if (positionMs >= startTimeMs) 1f else 0f
            return intervalProgress(positionMs, startTimeMs, endTimeMs)
        }

        val totalCharacters = words.sumOf { word ->
            word.text.length + if (word.hasTrailingSpace) 1 else 0
        }.coerceAtLeast(1)
        var revealedCharacters = 0f
        for (word in words) {
            val wordCharacters = word.text.length + if (word.hasTrailingSpace) 1 else 0
            when {
                positionMs >= word.endTimeMs -> revealedCharacters += wordCharacters
                positionMs > word.startTimeMs -> {
                    revealedCharacters += wordCharacters * intervalProgress(
                        positionMs = positionMs,
                        startTimeMs = word.startTimeMs,
                        endTimeMs = word.endTimeMs,
                    )
                    break
                }
                else -> break
            }
        }
        return (revealedCharacters / totalCharacters).coerceIn(0f, 1f)
    }
}

internal const val LYRIC_INTERLUDE_THRESHOLD_MS = 5_000L

internal data class LyricInterlude(val nextIndex: Int, val startMs: Long, val endMs: Long)

data class LyricsDocument(
    val lines: List<LyricLine>,
    val format: LyricsFormat,
    val source: LyricsSource,
    val metadata: Map<String, List<String>> = emptyMap(),
    val agents: List<LyricAgent> = emptyList(),
    val songwriters: List<String> = emptyList(),
    val language: String? = null,
    // The original document preserves nested backing vocals and singer assignments.
    val sourceTtml: String? = null,
) {
    private val agentTypes = agents.associate { it.id to it.type }
    private val singingAgents = lines.asSequence().filterNot { it.isBackground }
        .map { it.agent }.filter { id ->
            id.isNotBlank() && !isGroupAgent(id) && (id != "main" || id in agentTypes)
        }.distinct().toList().let { ids ->
            (agents.map { it.id }.filter { it in ids } + ids.filter { id -> agents.none { it.id == id } }).distinct()
        }
    val isDuet: Boolean = format != LyricsFormat.LRC && singingAgents.size > 1
    private val playbackTimeline by lazy { LyricPlaybackTimeline(this) }
    private val earlyLineStarts by lazy { earlyLyricLineStarts(this) }
    private val earlyPlaybackTimeline by lazy { LyricPlaybackTimeline(this, earlyLineStarts) }

    fun lineAlignment(index: Int): LyricAlignment {
        val line = lines.getOrNull(index) ?: return LyricAlignment.START
        if (format == LyricsFormat.LYS && line.agent == "right") return LyricAlignment.END
        if (!isDuet) return LyricAlignment.START
        if (format == LyricsFormat.LYS && line.agent == "left") return LyricAlignment.START
        val singerIndex = singingAgents.indexOf(line.agent)
        return when {
            isGroupAgent(line.agent) || singerIndex < 0 -> LyricAlignment.CENTER
            singerIndex % 2 == 0 -> LyricAlignment.START
            else -> LyricAlignment.END
        }
    }

    fun playbackFrame(positionMs: Long, advance: Boolean = false): LyricPlaybackFrame =
        (if (advance) earlyPlaybackTimeline else playbackTimeline).frameAt(positionMs)

    internal fun nextPlaybackBoundary(positionMs: Long, advance: Boolean): Long =
        (if (advance) earlyPlaybackTimeline else playbackTimeline).nextBoundary(positionMs)

    /** Presentation only: seeking, words and auxiliary tracks retain their parsed timestamps. */
    fun displayStartTimeMs(index: Int, advance: Boolean = false): Long =
        if (advance) earlyLineStarts[index] else lines[index].startTimeMs

    private fun isGroupAgent(id: String): Boolean =
        agentTypes[id].equals("group", ignoreCase = true) || id == "v1000" && id !in agentTypes

    private val prefixEndTimes = LongArray(lines.size).also { ends ->
        lines.forEachIndexed { index, line ->
            ends[index] = maxOf(line.endTimeMs, ends.getOrElse(index - 1) { Long.MIN_VALUE })
        }
    }

    // Each wait belongs to the upcoming lyric. Index zero is the intro, never an outro.
    private val interludes by lazy {
        Array(lines.size) { index ->
            val start = if (index == 0) 0L else prefixEndTimes[index - 1]
            val end = lines[index].startTimeMs
            if ((index == 0 || !lines[index].isBackground) && end - start > LYRIC_INTERLUDE_THRESHOLD_MS) {
                LyricInterlude(index, start, end)
            } else null
        }
    }

    internal fun interludeAt(positionMs: Long): LyricInterlude? =
        interludes.getOrNull(lastLineIndexAtOrBefore(positionMs) + 1)?.takeIf { positionMs >= it.startMs }

    fun currentLineIndex(positionMs: Long): Int {
        if (lines.isEmpty() || positionMs < lines.first().startTimeMs) return -1
        val candidate = lastLineIndexAtOrBefore(positionMs)
        if (candidate < 0) return -1
        var index = candidate
        while (index >= 0) {
            val line = lines[index]
            if (positionMs < line.endTimeMs ||
                (index == lines.lastIndex && line.endTimeMs <= line.startTimeMs)
            ) return index
            if (format == LyricsFormat.LRC || prefixEndTimes[index] <= positionMs) break
            index--
        }
        return -1
    }

    /** Keeps a completed line visually focused until the next line starts. */
    fun visualLineIndex(positionMs: Long): Int {
        currentLineIndex(positionMs).takeIf { it >= 0 }?.let { return it }
        val previousIndex = lastLineIndexAtOrBefore(positionMs)
        if (previousIndex < 0 || previousIndex >= lines.lastIndex) return -1
        val nextLineStartTimeMs = lines[previousIndex + 1].startTimeMs
        return previousIndex.takeIf { positionMs < nextLineStartTimeMs } ?: -1
    }

    /** Resolves the line that owns visual centering. */
    fun visualFocusLineIndex(positionMs: Long): Int =
        visualLineIndex(positionMs).takeIf { it >= 0 } ?: focusLineIndex(positionMs)

    fun focusLineIndex(positionMs: Long): Int {
        currentLineIndex(positionMs).takeIf { it >= 0 }?.let { return it }
        if (lines.isEmpty()) return -1

        return (lastLineIndexAtOrBefore(positionMs) + 1).coerceAtMost(lines.lastIndex)
    }

    private fun lastLineIndexAtOrBefore(positionMs: Long): Int {
        var low = 0
        var high = lines.lastIndex
        var candidate = -1
        while (low <= high) {
            val middle = (low + high).ushr(1)
            if (lines[middle].startTimeMs <= positionMs) {
                candidate = middle
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        return candidate
    }
}

/** Advances line focus on a cached presentation timeline without changing word timing. */
private fun earlyLyricLineStarts(document: LyricsDocument): LongArray {
    val lines = document.lines
    val starts = LongArray(lines.size) { lines[it].startTimeMs }
    // Sequential line advancement cannot represent overlapping lead singers safely.
    if (document.isDuet) return starts
    val primaryIndices = lines.indices.filterNot { lines[it].isBackground }
    for ((position, index) in primaryIndices.withIndex()) {
        val line = lines[index]
        val previousIndex = primaryIndices.getOrNull(position - 1) ?: continue
        val next = primaryIndices.getOrNull(position + 1)?.let(lines::get)
        if (next?.startTimeMs == line.startTimeMs) continue
        val previous = lines.getOrNull(previousIndex)
        val lastWord = previous?.takeIf { it.hasWordTiming }?.words?.lastOrNull()
        if (lastWord != null && line.hasWordTiming && line.words.isNotEmpty() &&
            line.startTimeMs > previous.startTimeMs && line.endTimeMs > line.startTimeMs &&
            lastWord.endTimeMs >= lastWord.startTimeMs
        ) {
            val start = line.startTimeMs
            val gap = start - lastWord.endTimeMs
            val adjusted = when {
                gap > 2_000 -> start - 2_000
                gap < 120 && start - starts[previousIndex] > 50 ->
                    maxOf(start - 600, lastWord.startTimeMs + 50)
                start > lastWord.endTimeMs -> lastWord.endTimeMs
                else -> start
            }
            // Broken/overlapping word times must not delay a line or reverse visual ordering.
            starts[index] = adjusted.coerceIn(starts[previousIndex], start)
        }
    }
    return starts
}

/** Resolve all active vocals once per boundary; display frames only perform a binary search. */
private class LyricPlaybackTimeline(
    document: LyricsDocument,
    displayStarts: LongArray = LongArray(document.lines.size) { document.lines[it].startTimeMs },
) {
    private class Boundary {
        val starts = mutableListOf<Int>()
        val ends = mutableListOf<Int>()
    }

    private val initial = LyricPlaybackFrame(
        emptyList(),
        document.lines.indexOfFirst { !it.isBackground }.takeIf { it >= 0 }
            ?: if (document.lines.isEmpty()) -1 else 0,
    )
    private val times: LongArray
    private val frames: List<LyricPlaybackFrame>

    init {
        val hasAdvance = document.lines.indices.any { displayStarts[it] < document.lines[it].startTimeMs }
        val displayEnds = LongArray(document.lines.size) { document.lines[it].endTimeMs }
        if (hasAdvance) {
            var previous = -1
            for (next in document.lines.indices) {
                if (document.lines[next].isBackground) continue
                if (previous < 0) {
                    previous = next
                    continue
                }
                val lastWord = document.lines[previous].words.lastOrNull()
                if (lastWord != null && displayStarts[next] < document.lines[next].startTimeMs) {
                    // End old emphasis at handoff, but never cut off a word that is still singing.
                    displayEnds[previous] = minOf(displayEnds[previous],
                        maxOf(displayStarts[next], lastWord.endTimeMs))
                }
                previous = next
            }
        }
        val boundaries = java.util.TreeMap<Long, Boundary>()
        document.lines.forEachIndexed { index, line ->
            if (line.endTimeMs > line.startTimeMs || index == document.lines.lastIndex) {
                boundaries.getOrPut(displayStarts[index], ::Boundary).starts += index
                if (line.endTimeMs > line.startTimeMs) {
                    boundaries.getOrPut(displayEnds[index], ::Boundary).ends += index
                }
            }
        }
        val active = sortedSetOf<Int>()
        val hasMainVocals = document.lines.any { !it.isBackground }
        var anchor = initial.anchorIndex
        var anchorLines = initial.anchorLineIndices
        times = boundaries.keys.toLongArray()
        frames = boundaries.map { (time, boundary) ->
            for (index in boundary.ends) active.remove(index)
            active.addAll(boundary.starts)
            if (document.format != LyricsFormat.LRC) {
                // An ending short part must never pull scrolling back to an older long part.
                boundary.starts.firstOrNull { !hasMainVocals || !document.lines[it].isBackground }
                    ?.let {
                        anchor = maxOf(anchor, it)
                        // The next line owns early centering, while the previous words may still sing.
                        anchorLines = if (displayStarts[it] < document.lines[it].startTimeMs) listOf(it)
                        else active.filter { index -> !hasMainVocals || !document.lines[index].isBackground }
                    }
            } else {
                anchor = document.interludeAt(time)?.let { (it.nextIndex - 1).coerceAtLeast(0) } ?: document.focusLineIndex(time)
                if (hasAdvance) {
                    val earlyAnchor = active.lastOrNull { displayStarts[it] < document.lines[it].startTimeMs }
                    if (earlyAnchor != null) anchor = maxOf(anchor, earlyAnchor)
                }
                anchorLines = listOf(anchor)
            }
            LyricPlaybackFrame(active.toList(), anchor, anchorLines)
        }
    }

    fun nextBoundary(positionMs: Long): Long {
        val found = times.binarySearch(positionMs)
        return times.getOrElse(if (found >= 0) found + 1 else -found - 1) { Long.MAX_VALUE }
    }

    fun frameAt(positionMs: Long): LyricPlaybackFrame {
        val found = times.binarySearch(positionMs)
        val index = if (found >= 0) found else -found - 2
        return frames.getOrElse(index) { initial }
    }
}

sealed interface LyricsUiState {
    data object Loading : LyricsUiState

    data object Unavailable : LyricsUiState

    data class Available(
        val document: LyricsDocument,
        val mediaId: String? = null,
    ) : LyricsUiState
}

fun LyricsUiState.isDuetForMedia(mediaId: String?): Boolean =
    mediaId != null && this is LyricsUiState.Available && this.mediaId == mediaId && document.isDuet

private fun intervalProgress(
    positionMs: Long,
    startTimeMs: Long,
    endTimeMs: Long,
): Float {
    val durationMs = endTimeMs - startTimeMs
    if (durationMs <= 0L) return if (positionMs >= startTimeMs) 1f else 0f
    return ((positionMs - startTimeMs).toFloat() / durationMs).coerceIn(0f, 1f)
}
