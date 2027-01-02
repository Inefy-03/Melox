package com.melox.player.playback

import com.melox.player.data.repository.LyricsRequest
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

// Presentation changes invalidate the session payload without invalidating the parsed document.
internal data class SessionLyricsRequest(
    val source: LyricsRequest,
    val appLanguageTag: String? = null,
    val language: LyricsTranslationLanguage = LyricsTranslationLanguage.AUTO,
    val advance: Boolean = false,
) {
    fun render(document: LyricsDocument) = document.sessionLyrics(
        colorOs = appLanguageTag != null, language, appLanguageTag.orEmpty(), advance,
    )
}

internal data class SessionLyrics(
    val lineLrc: String,
    val rawLyric: String? = null,
    val translationLyric: String? = null,
    val ttml: String? = null,
    val colorOsLineLrc: String = lineLrc,
)

internal fun SessionLyrics?.colorOsLyricInfo(title: String, artist: String, id: String, provider: String) =
    buildJsonObject {
        put("songName", title)
        put("artist", artist)
        put("songId", id)
        put("lyricType", 0)
        this@colorOsLyricInfo?.let {
            put("lyric", it.colorOsLineLrc)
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
    advance: Boolean = false,
): SessionLyrics? {
    // Bridge matches TTML vocals to the original row timestamps.
    val overlay = sourceTtml?.takeIf { colorOs && (isDuet || lines.any(LyricLine::isBackground)) }
    val advanceRows = colorOs && advance && !isDuet && overlay == null
    val plain = StringBuilder()
    var display: StringBuilder? = null
    val raw = StringBuilder()
    val translations = StringBuilder()
    var hasWords = false
    var previousTimed = false
    var complete = true
    for ((index, line) in lines.withIndex()) {
        // Bridge attaches x-bg to its parent via TTML. Publishing it here would duplicate it.
        if (line.isBackground) continue
        val text = line.displayText.singleLine()
        if (text.isEmpty()) continue
        val tag = "[${timestamp(line.startTimeMs)}]"
        if (plain.length + tag.length + text.length + 1 > MAX_LRC_CHARS) {
            complete = false
            break
        }
        val enhanced = if (colorOs && raw.length <= MAX_EXTRA_CHARS) line.enhancedText() else null
        // A gap before the first word is already a lead-in. Keep all word tags absolute.
        val displayTime = if (advanceRows && previousTimed && enhanced != null &&
            line.words.first().startTimeMs == line.startTimeMs
        ) displayStartTimeMs(index, advance = true) else line.startTimeMs
        val displayTag = if (displayTime < line.startTimeMs) {
            if (display == null) display = StringBuilder(plain)
            "[${timestamp(displayTime)}]"
        } else tag
        plain.append(tag).append(text).append('\n')
        display?.append(displayTag)?.append(text)?.append('\n')
        if (!colorOs) continue
        previousTimed = enhanced != null
        if (raw.length <= MAX_EXTRA_CHARS) {
            if (enhanced != null) hasWords = true
            raw.append(displayTag).append(enhanced ?: text).append('\n')
        }
        if (translations.length <= MAX_LRC_CHARS) {
            val translated = line.translationFor(language, appLanguageTag)?.singleLine()
            if (!translated.isNullOrBlank() && translated != text) {
                translations.append(displayTag).append(translated).append('\n')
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
    // Without the word track, an early row would also start highlighting early.
    if (words == null && display != null) return sessionLyrics(colorOs, language, appLanguageTag, advance = false)
    val translated = if (translations.length <= MAX_LRC_CHARS) include(translations.toString()) else null
    val xml = overlay?.replace(xmlIndentation, "><")?.let(::include)
    val lineLrc = plain.toString()
    return SessionLyrics(lineLrc, words, translated, xml, display?.toString() ?: lineLrc)
}
