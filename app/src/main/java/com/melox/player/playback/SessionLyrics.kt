package com.melox.player.playback

import com.melox.player.model.LyricLine
import com.melox.player.model.LyricsDocument
import com.melox.player.model.LyricsTranslationLanguage
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The framework sends several copies of the plain LRC alongside artwork over Binder.
// Optional ColorOS fields share one additional budget, including JSON string escapes.
private const val MAX_LRC_CHARS = 32_000
private const val MAX_EXTRA_CHARS = 160_000
private val lineBreaks = Regex("[\\r\\n]+")
private val xmlIndentation = Regex(""">[ \t]*[\r\n]\s*<""")

internal data class SessionLyrics(
    val lineLrc: String,
    val rawLyric: String? = null,
    val translationLyric: String? = null,
    val ttml: String? = null,
)

internal fun SessionLyrics?.colorOsLyricInfo(title: String, artist: String, id: String, provider: String) =
    buildJsonObject {
        put("songName", title)
        put("artist", artist)
        put("songId", id)
        put("lyricType", 0)
        this@colorOsLyricInfo?.let {
            put("lyric", it.lineLrc)
            it.rawLyric?.let { raw -> put("rawLyric", raw) }
            it.translationLyric?.let { translation -> put("translationLyric", translation) }
            it.ttml?.let { xml -> put("ttml", xml) }
        }
        put("noLyric", this@colorOsLyricInfo == null)
        put("provider", provider)
    }.toString()

private fun timestamp(timeMs: Long): String {
    val time = timeMs.coerceAtLeast(0L)
    val minutes = (time / 60_000).toString().padStart(2, '0')
    val seconds = (time / 1_000 % 60).toString().padStart(2, '0')
    val millis = (time % 1_000).toString().padStart(3, '0')
    return "$minutes:$seconds.$millis"
}

private fun String.singleLine() = trim().replace(lineBreaks, " ")

private fun LyricLine.enhancedText(): String? {
    if (!hasWordTiming || words.isEmpty()) return null
    return buildString {
        var previous = startTimeMs
        for (word in words) {
            if (word.startTimeMs < previous || word.endTimeMs <= word.startTimeMs) return null
            append('<').append(timestamp(word.startTimeMs)).append('>')
            append(word.text.replace(lineBreaks, " "))
            if (word.hasTrailingSpace) append(' ')
            previous = word.startTimeMs
        }
        append('<').append(timestamp(words.last().endTimeMs)).append('>')
    }
}

private fun String.jsonCost(): Int {
    var cost = length
    for (c in this) {
        cost += when {
            c == '"' || c == '\\' || c == '\n' -> 1
            c < ' ' -> 5
            else -> 0
        }
    }
    return cost
}

internal fun LyricsDocument.sessionLyrics(
    colorOs: Boolean,
    language: LyricsTranslationLanguage = LyricsTranslationLanguage.AUTO,
    appLanguageTag: String = "",
): SessionLyrics? {
    val plain = StringBuilder()
    val raw = StringBuilder()
    val translations = StringBuilder()
    var hasWords = false
    var complete = true
    for (line in lines) {
        // Bridge attaches x-bg to its parent via TTML. Publishing it here would duplicate it.
        if (line.isBackground) continue
        val text = line.displayText.singleLine()
        if (text.isEmpty()) continue
        val tag = "[${timestamp(line.startTimeMs)}]"
        if (plain.length + tag.length + text.length + 1 > MAX_LRC_CHARS) {
            complete = false
            break
        }
        plain.append(tag).append(text).append('\n')
        if (!colorOs) continue
        if (raw.length <= MAX_EXTRA_CHARS) {
            val enhanced = line.enhancedText()
            if (enhanced != null) hasWords = true
            raw.append(tag).append(enhanced ?: text).append('\n')
        }
        if (translations.length <= MAX_LRC_CHARS) {
            val translated = line.translationFor(language, appLanguageTag)?.singleLine()
            if (!translated.isNullOrBlank() && translated != text) {
                translations.append(tag).append(translated).append('\n')
            }
        }
    }
    if (plain.isEmpty()) return null
    if (!complete || !colorOs) return SessionLyrics(plain.toString())

    var remaining = MAX_EXTRA_CHARS
    fun include(value: String): String? {
        if (value.isEmpty() || value.length > remaining) return null
        val cost = value.jsonCost()
        if (cost > remaining) return null
        remaining -= cost
        return value
    }
    val words = if (hasWords) include(raw.toString()) else null
    val translated = if (translations.length <= MAX_LRC_CHARS) include(translations.toString()) else null
    val xml = sourceTtml?.takeIf { isDuet || lines.any(LyricLine::isBackground) }
        ?.replace(xmlIndentation, "><")?.let(::include)
    return SessionLyrics(plain.toString(), words, translated, xml)
}
