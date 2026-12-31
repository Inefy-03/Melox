package com.melox.player.data.lyrics

import com.melox.player.data.library.kanaToRomaji
import com.melox.player.model.JapaneseReadingStyle
import com.melox.player.model.LyricLine
import com.melox.player.model.LyricReading
import com.melox.player.model.LyricsDocument
import java.io.DataInputStream
import java.io.InputStream
import java.util.zip.InflaterInputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private val japaneseTags = setOf("ja", "jpn", "japanese")
private val cantoneseTags = setOf("yue", "cantonese", "粤语", "粵語")
private val japaneseRun = Regex("[ぁ-ゖァ-ヺー々一-鿿]+")
private val kanaRun = Regex("[ぁ-ゖァ-ヺー]+")
private val hanRun = Regex("[㐀-鿿]+")
private val jyutpingCaption = Regex("[a-zA-Z]+[1-6](?:\\s++[a-zA-Z]+[1-6])*+")

internal fun isJyutpingCaption(text: String, caption: String): Boolean =
    jyutpingCaption.matches(caption.trim()) && text.count { it in '㐀'..'鿿' } == caption.trim().count { it in '1'..'6' }

private val cantoneseSyllable = Regex("""(?i)\b(?:ngo|keoi|gam|jat|jau|mou|soeng|dik|sam|waa|tung|bat|joeng|zoek|gwo|jyut|ngaan|ngoi|nei5)[1-6]?\b""")
private val cantoneseMarker = Regex("唔|冇|嘅|佢|哋|咗|喺|係咪|點解|点解|乜嘢|啲|咁|真係|我係|你係|就係|都係|唔係|畀你|畀我|嘢|嚟|揾|搵|邊個|边个")
private val japaneseUnits = Regex("[一-鿿々]+|[っッ]?[ぁ-ゖァ-ヺ][ゃゅょぁぃぅぇぉャュョァィゥェォ]?ー*")
private fun Char.isKana() = this in 'ぁ'..'ゖ' || this in 'ァ'..'ヺ'
private fun Char.isJapaneseKanji() = this in '一'..'鿿' || this == '々'
private fun romaji(kana: String) = kanaToRomaji(kana, forLyrics = true).orEmpty()
private fun hiragana(kana: String) = buildString(kana.length) {
    for (char in kana) append(if (char in 'ァ'..'ヶ') (char.code - 0x60).toChar() else char)
}

private enum class ReadingLanguage { JAPANESE, JAPANESE_KANA_ONLY, CANTONESE }

internal class LyricReadings(private val open: (String) -> InputStream) {
    private fun dictionary(name: String) = DataInputStream(InflaterInputStream(open(name).buffered()).buffered())

    private val japanese by lazy { dictionary("ja.dat").use(::JapaneseDictionary) }
    private val cantonese by lazy { dictionary("yue.dat").use(::CantoneseDictionary) }

    suspend fun annotate(
        document: LyricsDocument,
        preferSourcePronunciation: Boolean = true,
        japaneseStyle: JapaneseReadingStyle = JapaneseReadingStyle.ROMAJI,
    ): LyricsDocument {
        // Untagged Han-only lines inherit Japanese only when kana dominate the distinct CJK lines.
        // Refrain repeats should not turn a borrowed phrase into a document language hint.
        val distinctLines = document.lines.asSequence().map { it.displayText }.distinct()
        var kanaLines = 0
        var hanOnlyLines = 0
        for (text in distinctLines) {
            if (text.any(Char::isKana)) kanaLines++
            else if (hanRun.containsMatchIn(text)) hanOnlyLines++
        }
        val japaneseSong = kanaLines > hanOnlyLines
        val cantoneseSong = document.lines.any { line ->
            cantoneseMarker.containsMatchIn(line.displayText) || line.romanizations.any {
                it.language?.contains("jyutping", ignoreCase = true) == true ||
                    it.language?.startsWith("yue") == true
            }
        } || (!japaneseSong && document.lines.count { line ->
            line.romanizations.any { cantoneseSyllable.containsMatchIn(it.text) }
        } >= 2)
        val cache = mutableMapOf<Pair<ReadingLanguage, String>, List<LyricReading>>()
        val lines = document.lines.map { line ->
            currentCoroutineContext().ensureActive()
            val text = line.displayText
            if (line.words.isNotEmpty() && line.text != null &&
                text != line.words.joinToString("") { it.text + if (it.hasTrailingSpace) " " else "" }.trimEnd()
            ) return@map line
            if (text.isBlank() || text.length > 2048 || line.readings.isNotEmpty()) return@map line
            if (preferSourcePronunciation &&
                (line.words.any { it.ruby.isNotEmpty() } || line.romanizations.any {
                    it.words.isNotEmpty() || (japaneseStyle == JapaneseReadingStyle.ROMAJI && it.text.isNotBlank())
                })
            ) return@map line
            val supplied = line.romanizations.singleOrNull()
            val language = (supplied?.language?.takeIf { it.startsWith("yue") || it.startsWith("ja") }
                ?: line.language ?: document.language).orEmpty().lowercase().replace('_', '-')
            val untagged = language.isEmpty() || language == "und"
            val readingLanguage = when {
                language.substringBefore('-') in japaneseTags -> ReadingLanguage.JAPANESE
                language in cantoneseTags || language.split('-').contains("yue") || "jyutping" in language ->
                    ReadingLanguage.CANTONESE
                untagged && japaneseSong -> ReadingLanguage.JAPANESE
                text.any(Char::isKana) -> ReadingLanguage.JAPANESE_KANA_ONLY
                cantoneseSong && (untagged || language.substringBefore('-') == "zh") -> ReadingLanguage.CANTONESE
                else -> return@map line
            }
            val readings = cache.getOrPut(readingLanguage to text) {
                when (readingLanguage) {
                    ReadingLanguage.JAPANESE -> japaneseReadings(text, japaneseRun, japaneseStyle)
                    ReadingLanguage.JAPANESE_KANA_ONLY -> if (japaneseStyle == JapaneseReadingStyle.ROMAJI) {
                        japaneseReadings(text, kanaRun, japaneseStyle)
                    } else emptyList()
                    ReadingLanguage.CANTONESE -> cantoneseReadings(text)
                }
            }
            if (readings.isEmpty() && line.romanizations.isEmpty()) line
            else line.copy(readings = readings, romanizations = emptyList())
        }
        return if (lines.indices.all { lines[it] === document.lines[it] }) document else document.copy(lines = lines)
    }

    private fun japaneseReadings(text: String, runPattern: Regex, style: JapaneseReadingStyle) = buildList {
        val kanjiOnly = style != JapaneseReadingStyle.ROMAJI
        for (run in runPattern.findAll(text)) {
            if (kanjiOnly && run.value.none(Char::isJapaneseKanji)) continue
            var start = run.range.first
            val tokens = japanese.read(run.value)
            for ((index, token) in tokens.withIndex()) {
                val (word, kana) = token
                if (kanjiOnly) {
                    addKanjiReadings(word, kana, start, style)
                    start += word.length
                    continue
                }
                val reading = romaji(kana)
                val trailingSokuon = kana.endsWith('ッ') && word.last() in "っッ"
                val base = if (trailingSokuon) word.dropLast(1) else word
                if (reading.isNotEmpty() && base.isNotEmpty()) {
                    val parts = splitDictionaryWord(base, reading)
                    if (parts.isEmpty()) add(LyricReading(start, start + base.length, reading))
                    else parts.forEach { add(it.copy(start = start + it.start, end = start + it.end)) }
                }
                if (trailingSokuon) {
                    // Inflected stems often end in a small tsu before a separate auxiliary.
                    val next = tokens.getOrNull(index + 1)?.second.orEmpty()
                    val doubled = romaji("ッ$next").removeSuffix(romaji(next))
                    if (doubled.isNotEmpty()) add(LyricReading(start + base.length, start + word.length, doubled))
                }
                start += word.length
            }
        }
    }

    private fun MutableList<LyricReading>.addKanjiReadings(
        word: String,
        kana: String,
        start: Int,
        style: JapaneseReadingStyle,
    ) {
        if (kana.isEmpty() || word.none(Char::isJapaneseKanji)) return
        // Align in kana so okurigana is excluded before converting the reading to Latin script.
        val parts = splitDictionaryWord(word, hiragana(kana), ::hiragana)
        for (part in parts) {
            if (!word[part.start].isJapaneseKanji()) continue
            val reading = if (style == JapaneseReadingStyle.FURIGANA) part.text else romaji(part.text)
            if (reading.isNotEmpty()) add(LyricReading(start + part.start, start + part.end, reading))
        }
    }

    private fun cantoneseReadings(text: String) = buildList {
        for (run in hanRun.findAll(text)) {
            cantonese.read(run.value).forEachIndexed { index, sound ->
                val start = run.range.first + index
                if (sound.isNotEmpty()) add(LyricReading(start, start + 1, sound))
            }
        }
    }
}

/** Anchor kana from both ends. Accept a Han span only when its boundaries are unambiguous. */
private fun splitDictionaryWord(
    text: String,
    caption: String,
    transformKana: (String) -> String = ::romaji,
): List<LyricReading> {
    if (text.any { it.isLetterOrDigit() && !it.isKana() && !it.isJapaneseKanji() }) return emptyList()
    val units = japaneseUnits.findAll(text).toList()
    if (units.isEmpty() || caption.length > 8192) return emptyList()
    val spelling = caption.filterNot { it.isWhitespace() }
    if (spelling.isEmpty() || spelling.any { !it.isLetter() && it !in "'’-" }) return emptyList()
    val sounds = units.map { unit ->
        when (unit.value) {
            "は" -> listOf(transformKana("は"), transformKana("わ"))
            "へ" -> listOf(transformKana("へ"), transformKana("え"))
            "を" -> listOf(transformKana("を"), transformKana("お"))
            else -> if (unit.value.first().isJapaneseKanji()) emptyList()
                else listOfNotNull(transformKana(unit.value).takeIf { it.isNotEmpty() })
        }
    }
    fun match(reverse: Boolean): List<LyricReading>? {
        val result = mutableListOf<LyricReading>()
        var offset = if (reverse) spelling.length else 0
        var pending: MatchResult? = null
        fun emit(unit: MatchResult, a: Int, b: Int) {
            result.add(LyricReading(unit.range.first, unit.range.last + 1, spelling.substring(minOf(a, b), maxOf(a, b))))
        }
        for (i in if (reverse) units.indices.reversed() else units.indices) {
            if (sounds[i].isEmpty()) {
                if (pending != null) return null
                pending = units[i]
                continue
            }
            var boundary = offset
            val direction = if (reverse) -1 else 1
            if (pending != null) boundary += direction
            while (true) {
                if (boundary !in 0..spelling.length) return null
                val sound = sounds[i].firstOrNull {
                    spelling.regionMatches(if (reverse) boundary - it.length else boundary, it, 0, it.length, true)
                }
                if (sound != null) {
                    pending?.let { emit(it, offset, boundary) }
                    pending = null
                    offset = boundary + direction * sound.length
                    emit(units[i], boundary, offset)
                    break
                }
                if (pending == null) return null
                boundary += direction
            }
        }
        val end = if (reverse) 0 else spelling.length
        if (pending != null && offset != end) emit(pending, offset, end)
        else if (pending != null || offset != end) return null
        return if (reverse) result.asReversed() else result
    }
    val forward = match(false) ?: return emptyList()
    return forward.takeIf { it == match(true) }.orEmpty()
}
