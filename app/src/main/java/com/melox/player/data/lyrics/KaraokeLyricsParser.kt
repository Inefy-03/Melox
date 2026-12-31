package com.melox.player.data.lyrics

import com.melox.player.model.LyricAuxiliaryText
import com.melox.player.model.LyricLine
import com.melox.player.model.LyricWord
import com.melox.player.model.LyricsDocument
import com.melox.player.model.LyricsFormat
import com.melox.player.model.LyricsSource
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Normalize prefix and suffix karaoke timestamps to absolute milliseconds. */
internal object KaraokeLyricsParser {
    private val header = Regex("""^\[(\d{1,10}),\s*(\d{1,10})]""")
    private val voice = Regex("""^\[([0-8])]""")
    private val prefixYrc = Regex("""\((\d{1,10}),\s*(\d{1,10}),\s*-?\d+\)""")
    private val prefixKrc = Regex("""<(\d{1,10}),\s*(\d{1,10}),\s*-?\d+>""")
    private val suffix = Regex("""\((\d{1,10}),\s*(\d{1,10})\)""")
    private val xmlContent = Regex("""\bLyricContent\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)

    fun parse(raw: String, source: LyricsSource, limit: Int): LyricsDocument? {
        val body = if (raw.startsWith('<')) {
            // Extract only the attribute. QRC commonly embeds literal newlines in it.
            val content = xmlContent.find(raw)?.groupValues?.get(1) ?: return null
            content.replace("&#10;", "\n").replace("&#xA;", "\n").replace("&#13;", "\r")
                .replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&amp;", "&")
        } else raw
        var language: String? = null
        var format: LyricsFormat? = null
        val lines = mutableListOf<LyricLine>()
        val plainRows = mutableListOf<LyricLine>()
        val implicitVoice = mutableListOf<Boolean>()
        for (rawLine in body.lineSequence()) {
            val line = rawLine.trim()
            if (line.startsWith("[language:") && line.endsWith(']')) {
                language = line.substringAfter(':').dropLast(1)
                continue
            }
            val lineHeader = header.find(line)
            val flag = if (lineHeader == null) voice.find(line)?.groupValues?.get(1)?.toInt() else null
            if (lineHeader == null && flag == null) continue
            val content = line.substring(lineHeader?.value?.length ?: 3).trim()
            val kind = when {
                flag != null -> LyricsFormat.LYS
                prefixYrc.matchesAt(content, 0) -> LyricsFormat.YRC
                prefixKrc.matchesAt(content, 0) -> LyricsFormat.KRC
                else -> LyricsFormat.QRC
            }
            val start = lineHeader?.groupValues?.get(1)?.toLong()
            val duration = lineHeader?.groupValues?.get(2)?.toLong()
            // Some YRC files mix line-only and syllable-timed rows. Require a real
            // YRC marker elsewhere before accepting an otherwise ambiguous numeric header.
            if (start != null && duration != null && duration > 0 && content.isNotBlank() &&
                content.none { it == '(' || it == '<' } && plainRows.size < limit
            ) {
                plainRows.add(LyricLine("main", start, start + duration, content, emptyList(), null))
                continue
            }
            if (format != null && format != kind) continue
            val words = parseWords(content, kind, start ?: 0L)
            if (words.isEmpty()) continue
            val begin = start ?: words.first().startTimeMs
            val end = maxOf(begin + (duration ?: 0), words.maxOf { it.endTimeMs })
            if (end <= begin) continue
            format = kind
            implicitVoice.add(flag == null || flag <= 2)
            lines.add(LyricLine(
                agent = when (flag) {
                    1, 4, 7 -> "left"
                    2, 5, 8 -> "right"
                    else -> "main"
                },
                startTimeMs = begin, endTimeMs = end, text = null, words = words,
                translation = null, isBackground = flag != null && flag >= 6,
            ))
            if (lines.size >= limit) break
        }
        if (format == null) return null
        if (format == LyricsFormat.YRC) lines.addAll(plainRows.take(limit - lines.size))
        if (format == LyricsFormat.KRC && language != null) attachKrcCaptions(lines, language)
        if (format == LyricsFormat.QRC || format == LyricsFormat.LYS) {
            // Only isolated parenthesized lines imply backing vocals. Explicit LYS flags win.
            val enclosed = lines.map { line ->
                val text = line.displayText
                (text.startsWith('(') && text.endsWith(')')) || (text.startsWith('（') && text.endsWith('）'))
            }
            for (index in lines.indices) {
                if (implicitVoice[index] && enclosed[index] &&
                    enclosed.getOrNull(index - 1) != true && enclosed.getOrNull(index + 1) != true
                ) lines[index] = lines[index].copy(isBackground = true)
            }
        }
        return LyricsDocument(lines.sortedBy { it.startTimeMs }, format, source)
    }

    private fun attachKrcCaptions(lines: MutableList<LyricLine>, encoded: String) {
        val root = try {
            Json.parseToJsonElement(Base64.getDecoder().decode(encoded).decodeToString()) as? JsonObject
        } catch (_: IllegalArgumentException) {
            null
        }
        for (element in root?.get("content") as? JsonArray ?: return) {
            val track = element as? JsonObject ?: continue
            val type = (track["type"] as? JsonPrimitive)?.content
            val rows = track["lyricContent"] as? JsonArray ?: continue
            for (index in 0 until minOf(lines.size, rows.size)) {
                val row = rows[index] as? JsonArray ?: continue
                val parts = row.mapNotNull { (it as? JsonPrimitive)?.content }
                if (parts.size != row.size || parts.all { it.isBlank() }) continue
                val line = lines[index]
                when (type) {
                    "1" -> lines[index] = line.copy(translation = parts.joinToString(""))
                    "0" -> {
                        val words = if (parts.size == line.words.size) line.words.mapIndexed { i, word ->
                            word.copy(text = parts[i].trim(), hasTrailingSpace = i != parts.lastIndex)
                        }.filter { it.text.isNotEmpty() } else emptyList()
                        val reading = LyricAuxiliaryText(parts.joinToString(" ").trim(), words = words)
                        lines[index] = line.copy(romanizations = listOf(reading))
                    }
                }
            }
        }
    }

    private fun parseWords(text: String, format: LyricsFormat, base: Long): List<LyricWord> {
        val token = when (format) {
            LyricsFormat.YRC -> prefixYrc
            LyricsFormat.KRC -> prefixKrc
            else -> suffix
        }
        val markers = token.findAll(text).iterator()
        var current = if (markers.hasNext()) markers.next() else return emptyList()
        val relative = format == LyricsFormat.KRC ||
            (format == LyricsFormat.YRC && current.groupValues[1].toLong() < base)
        val origin = if (relative) base else 0L
        val words = mutableListOf<LyricWord>()
        var offset = 0
        while (true) {
            val next = if (markers.hasNext()) markers.next() else null
            val raw = if (token == suffix) {
                text.substring(offset, current.range.first)
            } else {
                text.substring(current.range.last + 1, next?.range?.first ?: text.length)
            }
            val start = current.groupValues[1].toLong() + origin
            val end = start + current.groupValues[2].toLong()
            if (raw.firstOrNull()?.isWhitespace() == true && words.isNotEmpty()) {
                words[words.lastIndex] = words.last().copy(hasTrailingSpace = true)
            }
            if (raw.isNotBlank()) {
                if (start < base || start < (words.lastOrNull()?.startTimeMs ?: 0)) return emptyList()
                words.add(LyricWord(start, end, raw.trim(), raw.last().isWhitespace()))
            }
            offset = current.range.last + 1
            current = next ?: break
        }
        if (token == suffix && offset != text.length) return emptyList()
        return words
    }
}
