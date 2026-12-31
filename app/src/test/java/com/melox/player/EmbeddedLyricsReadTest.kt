package com.melox.player

import com.melox.player.data.repository.embeddedLyricsCandidates
import com.melox.player.data.repository.embeddedReadingCandidates
import com.melox.player.data.repository.parseEmbeddedLyrics
import com.melox.player.data.repository.exactLyricsSidecarCandidates
import com.melox.player.data.repository.readOrderedLyrics
import com.melox.player.model.LyricsFormat
import com.melox.player.model.LyricsSource
import com.melox.player.model.LyricsOrder
import com.melox.player.model.LyricsPriority
import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test

class EmbeddedLyricsReadTest {
    private val lineLyrics = "[00:01.00]Line lyrics\n[00:03.00]Next line"
    private val wordLyrics = """
        <tt xmlns="http://www.w3.org/ns/ttml"><body><div>
          <p begin="1s" end="3s"><span begin="1s" end="2s">Word </span><span begin="2s" end="3s">lyrics</span></p>
        </div></body></tt>
    """.trimIndent()

    @Test
    fun karaokeFormatsUseTheSameAbsoluteClockForEmbeddedAndSidecarLyrics() {
        val samples = mapOf(
            LyricsFormat.YRC to "[1000,800](1000,300,0)A (1400,400,0)B",
            LyricsFormat.KRC to "[1000,800]<0,300,0>A <400,400,0>B",
            LyricsFormat.QRC to "[1000,800]A (1000,300)B(1400,400)",
            LyricsFormat.LYS to "[4]A (1000,300)B(1400,400)",
        )
        for ((format, raw) in samples) {
            val priority = LyricsOrder.restore(null, format = format.name)
            val properties = mapOf("LYRICS" to arrayOf(lineLyrics), format.name to arrayOf(raw))
            val files = mapOf("song.lrc" to lineLyrics, "song.${format.name.lowercase()}" to raw)
            val embedded = parseEmbeddedLyrics(embeddedLyricsCandidates(properties), 5_000, order = priority)!!
            val external = readOrderedLyrics(exactLyricsSidecarCandidates("song.flac", priority), 5_000, priority,
                read = files::get)!!
            assertEquals(format, embedded.format)
            assertEquals(format, external.format)
            assertEquals(embedded.lines, external.lines)
            val line = external.lines.single()
            assertEquals("A B", line.displayText)
            assertEquals(listOf(1_000L, 1_400L), line.words.map { it.startTimeMs })
            assertEquals(listOf(1_300L, 1_800L), line.words.map { it.endTimeMs })
        }
    }

    @Test
    fun qrcXmlAndLyricifyVoicesKeepTheirTextAndOverlap() {
        val xml = """<QrcInfos><Lyric_1 LyricType="1" LyricContent="[1000,800]A&amp;B(1000,800)"/></QrcInfos>"""
        assertEquals("A&B", parseEmbeddedLyrics(listOf(xml), 5_000)!!.lines.single().displayText)
        val doc = parseEmbeddedLyrics(listOf("[4]A(1000,900)\n[8]B(1100,400)\n[5]C(2000,500)"), 5000)!!
        assertTrue(doc.isDuet)
        assertTrue(doc.lines[1].isBackground)
        assertEquals(listOf(0, 1), doc.playbackFrame(1200).activeLineIndices)
        assertEquals(0, doc.playbackFrame(1600).anchorIndex)
        assertNull(parseEmbeddedLyrics(listOf("[123,456]no timing", "[1]A(999999999999999999999,9)"), 5000))
    }

    @Test
    fun relativeYrcKeepsMixedLineTimingAndGaps() {
        val raw = "[100,500]Intro\n[1000,800](0,300,0)A (400,400,0)B"
        val lines = parseEmbeddedLyrics(listOf(raw), 5000)!!.lines
        assertEquals("Intro", lines.first().displayText)
        assertFalse(lines.first().hasWordTiming)
        assertEquals(listOf(1000L, 1400L), lines.last().words.map { it.startTimeMs })
    }

    @Test
    fun krcCaptionMetadataCannotChangeTheLeadOrInventTiming() {
        val json = """{"content":[{"type":1,"lyricContent":[["Text"]]},{"type":0,"lyricContent":[["a","b"]]}]}"""
        val encoded = java.util.Base64.getEncoder().encodeToString(json.toByteArray())
        fun parse(tag: String) = parseEmbeddedLyrics(
            listOf("[language:$tag]\n[1000,800]<0,300,0>甲<400,400,0>乙"), 5000,
        )!!.lines.single()
        val line = parse(encoded)
        assertEquals("Text", line.translation)
        assertEquals("a b", line.romanization)
        assertEquals(listOf(1000L, 1400L), line.romanizations.single().words.map { it.startTimeMs })
        assertEquals(line.words, parse("!invalid").words)
    }

    @Test
    fun enhancedTranslationsAndSeparateReadingsStayOutOfTheLeadClock() {
        val primary = "[00:01.00]Lead"
        val translated = "[00:01.00]<00:01.00>甲<00:02.00>乙<00:03.00>"
        val tags = mapOf("LYRICS_ROMANIZED" to arrayOf("[00:01.00]ri do"))
        for (doc in listOf(
            parseEmbeddedLyrics(listOf(primary), 4000, listOf(translated), readings = embeddedReadingCandidates(tags))!!,
            parseEmbeddedLyrics(listOf("$primary\n$translated"), 4000, readings = embeddedReadingCandidates(tags))!!,
        )) {
            val line = doc.lines.single()
            assertEquals("Lead", line.displayText)
            assertFalse(line.hasWordTiming)
            assertEquals("ri do", line.romanization)
            assertEquals(listOf(1000L, 2000L), line.timedTranslations("甲乙").single().words.map { it.startTimeMs })
        }
    }

    @Test
    fun creditsAndPhoneticTagsNeverBecomeMainLyrics() {
        val tags = listOf("LYRICIST", "LYRICS_ROMANIZED", "LYRICS_TRANSLITERATION", "LYRICS_PINYIN")
            .associateWith { arrayOf(lineLyrics) }
        assertTrue(embeddedLyricsCandidates(tags).isEmpty())
        assertTrue(embeddedLyricsCandidates(tags, translation = true).isEmpty())
    }

    @Test
    fun lineToWordAndBackParsesCurrentTags() {
        var currentTags = lineLyrics
        fun load() = requireNotNull(parseEmbeddedLyrics(
            embeddedLyricsCandidates(mapOf("LYRICS" to arrayOf(currentTags))),
            durationMs = 30_000L,
        ))

        val line = load()
        assertEquals(LyricsFormat.LRC, line.format)
        assertEquals("Line lyrics", line.lines.first().text)
        currentTags = wordLyrics
        val word = load()
        assertEquals(LyricsFormat.TTML, word.format)
        assertEquals(2, word.lines.first().words.size)
        assertEquals(2_000L, word.lines.first().words.last().startTimeMs)
        currentTags = lineLyrics
        val restored = load()
        assertEquals(line, restored)
        assertEquals(LyricsSource.EMBEDDED, restored.source)
    }

    @Test
    fun embeddedFormatsFollowPreferenceRatherThanTagNames() {
        for (key in listOf("TTML", "TTML LYRICS", "TTML_LYRIC", "TXXX:TTML", "ttmllyrics")) {
            val candidates = embeddedLyricsCandidates(linkedMapOf(
                "LYRICS" to arrayOf(lineLyrics),
                key to arrayOf(wordLyrics),
                "TITLE" to arrayOf("Ignored title"),
            ))
            assertEquals(listOf(wordLyrics, lineLyrics), candidates)
            for (format in listOf(LyricsFormat.LRC, LyricsFormat.TTML)) {
                val priority = LyricsOrder.restore(null, format = format.name)
                assertEquals(format,
                    parseEmbeddedLyrics(candidates, 30_000L, order = priority)?.format)
                val mislabeled = embeddedLyricsCandidates(mapOf(
                    "LYRICS" to arrayOf(wordLyrics), key to arrayOf(lineLyrics)))
                assertEquals(format,
                    parseEmbeddedLyrics(mislabeled, 30_000L, order = priority)?.format)
            }
        }
    }

    @Test
    fun embeddedCanSitBetweenTwoFileFormatsAndStopsFurtherReads() {
        val order = LyricsOrder.restore("TTML,EMBEDDED,LRC,OTHER")
        val candidates = exactLyricsSidecarCandidates("song.flac", order)
        val reads = mutableListOf<String>()
        fun load(ttml: String?, embedded: String?) = readOrderedLyrics(candidates, 30_000, order, {
            reads += "embedded"
            embedded?.let { parseEmbeddedLyrics(listOf(it), 30_000) }
        }) { name ->
            reads += name
            when (name) {
                "song.ttml" -> ttml
                "song.lrc" -> lineLyrics
                else -> null
            }
        }!!
        assertEquals(LyricsFormat.TTML, load(wordLyrics, lineLyrics).format)
        assertEquals(listOf("song.ttml"), reads)
        reads.clear()
        assertEquals(LyricsSource.EMBEDDED, load(null, lineLyrics).source)
        assertEquals(listOf("song.ttml", "embedded"), reads)
        assertEquals(LyricsSource.SIDECAR, load(null, null).source)
        assertEquals(LyricsSource.EMBEDDED, load(lineLyrics, wordLyrics).source)
        assertEquals(LyricsFormat.TTML, parseEmbeddedLyrics(listOf(lineLyrics, wordLyrics), 30_000, order = order)?.format)
    }

    @Test
    fun everyDragOrderChoosesTheFirstAvailableOption() {
        val files = mapOf(
            LyricsPriority.LRC to ("song.lrc" to lineLyrics),
            LyricsPriority.TTML to ("song.ttml" to wordLyrics),
            LyricsPriority.OTHER to ("song.yrc" to "[1000,400](1000,400,0)A"),
        )
        fun permutations(items: List<LyricsPriority>): List<List<LyricsPriority>> =
            if (items.isEmpty()) listOf(emptyList()) else items.flatMap { first ->
                permutations(items - first).map { listOf(first) + it }
            }
        for (items in permutations(LyricsPriority.entries)) {
            val order = LyricsOrder.restore(items.joinToString(",") { it.name })
            assertEquals(items, order.items)
            for (first in items.indices) {
                val available = items.drop(first)
                val result = readOrderedLyrics(exactLyricsSidecarCandidates("song.mp3", order), 5000, order, {
                    if (LyricsPriority.EMBEDDED in available) parseEmbeddedLyrics(listOf(lineLyrics), 5000) else null
                }) { name -> available.mapNotNull(files::get).firstOrNull { it.first == name }?.second }!!
                when (available.first()) {
                    LyricsPriority.EMBEDDED -> assertEquals(LyricsSource.EMBEDDED, result.source)
                    LyricsPriority.LRC -> {
                        assertEquals(LyricsSource.SIDECAR, result.source)
                        assertEquals(LyricsFormat.LRC, result.format)
                    }
                    LyricsPriority.TTML -> assertEquals(LyricsFormat.TTML, result.format)
                    LyricsPriority.OTHER -> assertEquals(LyricsFormat.YRC, result.format)
                }
            }
        }
    }

    @Test
    fun otherFormatsShareOneRankAndFailuresFallThrough() {
        val order = LyricsOrder.restore("OTHER,LRC,TTML,EMBEDDED")
        val files = mapOf("song.qrc" to "[1000,500]A(1000,500)", "song.lrc" to lineLyrics)
        val result = readOrderedLyrics(exactLyricsSidecarCandidates("song.flac", order), 5000, order,
            embedded = { error("Lower priority") }) {
            if (it == "song.yrc") throw IOException("Unreadable")
            files[it]
        }
        assertEquals(LyricsFormat.QRC, result?.format)
    }

    @Test
    fun sidecarFormatsUseParsedContentAndRecoverFromUnreadablePreferredFiles() {
        val mislabeled = mapOf("song.lrc" to wordLyrics, "song.ttml" to lineLyrics)
        for (format in listOf(LyricsFormat.LRC, LyricsFormat.TTML)) {
            val priority = LyricsOrder.restore(null, format = format.name)
            val candidates = exactLyricsSidecarCandidates("song.flac", priority)
            val document = readOrderedLyrics(candidates, 30_000L, priority, read = mislabeled::get)!!
            assertEquals(format, document.format)
            for (failure in listOf("missing", "invalid", "unreadable")) {
                val fallback = readOrderedLyrics(candidates, 30_000L, priority) { name ->
                    when {
                        name == candidates.first().first -> when (failure) {
                            "missing" -> null
                            "invalid" -> "Not timed"
                            else -> throw IOException("Unreadable preferred file")
                        }
                        name == candidates.last().first -> if (format == LyricsFormat.LRC) wordLyrics else lineLyrics
                        else -> null
                    }
                }!!
                assertEquals(if (format == LyricsFormat.LRC) LyricsFormat.TTML else LyricsFormat.LRC,
                    fallback.format)
            }
            assertThrows(IOException::class.java) {
                readOrderedLyrics(candidates, 30_000L, priority) { throw IOException("Unreadable file") }
            }
        }
        assertThrows(CancellationException::class.java) {
            readOrderedLyrics(exactLyricsSidecarCandidates("song.flac"), 30_000L) { throw CancellationException() }
        }
    }

    @Test
    fun missingOrUntimedTagsDoNotRetainPreviousLyrics() {
        assertNotNull(parseEmbeddedLyrics(listOf(wordLyrics), 30_000L))
        assertNull(parseEmbeddedLyrics(emptyList(), 30_000L))
        assertNull(parseEmbeddedLyrics(listOf("Untimed lyrics"), 30_000L))
        assertEquals(LyricsFormat.LRC,
            parseEmbeddedLyrics(listOf("Invalid TTML", lineLyrics), 30_000L)?.format)
    }

    @Test
    fun tagCandidatesKeepCompatibleKeysAndRejectUnreadableText() {
        for (key in listOf("USLT", "SYLT", "©lyr", "SYNCED_LYRICS", "UNSYNCED LYRICS")) {
            assertEquals(listOf(lineLyrics), embeddedLyricsCandidates(mapOf(
                key to arrayOf("", "  $lineLyrics  ", lineLyrics, "\uFFFD unreadable"),
                "ARTIST" to arrayOf("Ignored artist"),
            )))
        }
    }

    @Test
    fun translationTagsNeverReplaceTheBilingualMainTagRegardlessOfMapOrder() {
        val bilingual = "[00:19.640]Original\n[00:19.640]Translation"
        val translated = "[00:19.64]Translation"
        for (entries in listOf(
            listOf("LYRICS_TRANSLATED", "LYRICS", "NERI_LYRICS_TRANSLATED"),
            listOf("NERI_LYRICS_TRANSLATED", "LYRICS_TRANSLATED", "LYRICS"),
            listOf("LYRICS", "LYRICS_TRANSLATED", "NERI_LYRICS_TRANSLATED"),
        )) {
            val properties = entries.associateWith { arrayOf(if (it == "LYRICS") bilingual else translated) }
            val candidates = embeddedLyricsCandidates(properties)
            val translations = embeddedLyricsCandidates(properties, translation = true)
            assertEquals(listOf(bilingual), candidates)
            assertEquals(listOf(translated), translations)
            val line = parseEmbeddedLyrics(candidates, 30_000L, translations)!!.lines.single()
            assertEquals("Original", line.displayText)
            assertEquals("Translation", line.translation)
        }
    }

    @Test
    fun separateEmbeddedTranslationsMatchEffectiveTimestampsWithoutChangingWords() {
        val original = "[00:01.00]<00:01.00>First <00:02.00>line\n[00:04.00]Second line"
        val properties = mapOf(
            "TXXX:LYRICS" to arrayOf(original),
            "NERI_LYRICS_TRANSLATED" to arrayOf("[offset:100]\n[00:00.90]Translated\n[00:05.00]Unmatched"),
        )
        val candidates = embeddedLyricsCandidates(properties)
        val base = parseEmbeddedLyrics(candidates, 10_000L)!!
        val merged = parseEmbeddedLyrics(candidates, 10_000L,
            embeddedLyricsCandidates(properties, translation = true))!!
        assertEquals(base.lines.map { it.copy(translation = null) }, merged.lines.map { it.copy(translation = null) })
        assertEquals("Translated", merged.lines.first().translation)
        assertNull(merged.lines.last().translation)
        assertNull(parseEmbeddedLyrics(embeddedLyricsCandidates(mapOf(
            "LYRICS_TRANSLATED" to arrayOf("[00:01.00]Translation only"),
        )), 10_000L))
    }

    @Test
    fun splitSidecarsUseOnlyMatchingTranslationLinesAndKeepTheMainTimeline() {
        for (suffix in listOf("_trans.lrc", ".trans.lrc", ".zh.lrc")) {
            val original = "[00:01.00]Original\n[00:03.00]Next\n[00:05.00]Untranslated"
            val files = mapOf(
                "song.lrc" to original,
                "song$suffix" to "[offset:100]\n[00:00.90]Translation\n[00:02.90]Next translation\n[00:08.00]Extra",
            )
            val reads = mutableListOf<String>()
            val document = readOrderedLyrics(exactLyricsSidecarCandidates("song.flac"), 10_000L) {
                reads += it
                files[it]
            }!!
            val base = readOrderedLyrics(listOf("song.lrc" to LyricsFormat.LRC), 10_000L) {
                files[it].takeIf { it == original }
            }!!
            assertEquals(base.lines, document.lines.map { it.copy(translation = null) })
            assertEquals(listOf("Translation", "Next translation", null), document.lines.map { it.translation })
            assertEquals(LyricsSource.SIDECAR, document.source)
            assertFalse(reads.contains("song.ttml"))
        }
    }

    @Test
    fun existingBilingualLyricsSkipTranslationSidecarsAndTtmlNeverReadsThem() {
        for ((name, text) in listOf(
            "song.lrc" to "[00:01.00]Original\n[00:01.00]Existing translation",
            "song.ttml" to wordLyrics,
        )) {
            val reads = mutableListOf<String>()
            val order = LyricsOrder.restore(null, format = name.substringAfterLast('.').uppercase())
            val document = readOrderedLyrics(exactLyricsSidecarCandidates("song.flac", order), 10_000L, order) {
                reads += it
                if (it == name) text else error("Unnecessary sidecar read: $it")
            }!!
            assertEquals(listOf(name), reads)
            if (document.format == LyricsFormat.LRC) assertEquals("Existing translation", document.lines.first().translation)
        }
    }

    @Test
    fun invalidMissingOrUnreadableTranslationsLeaveOriginalLyricsAvailable() {
        for (translation in listOf(null, "Not timed", "[00:05.00]Unmatched", "[00:01.00]Original", "unreadable")) {
            val document = readOrderedLyrics(exactLyricsSidecarCandidates("song.flac"), 10_000L) {
                when {
                    it == "song.lrc" -> "[00:01.00]Original"
                    translation == "unreadable" -> throw IOException("Unreadable translation")
                    else -> translation
                }
            }!!
            assertEquals("Original", document.lines.single().displayText)
            assertNull(document.lines.single().translation)
        }
        assertThrows(CancellationException::class.java) {
            readOrderedLyrics(exactLyricsSidecarCandidates("song.flac"), 10_000L) {
                if (it == "song.lrc") "[00:01.00]Original" else throw CancellationException()
            }
        }
    }

    @Test
    fun partialBilingualLyricsReadACompanionOnlyToFillMissingTranslations() {
        val reads = mutableListOf<String>()
        val files = mapOf(
            "song.lrc" to "[00:01.00]Original\n[00:01.00]Existing translation\n[00:03.00]Next\n[00:05.00]",
            "song_trans.lrc" to "[00:01.00]Replacement\n[00:03.00]Missing translation\n[00:05.00]Do not fill a blank row",
        )
        val document = readOrderedLyrics(exactLyricsSidecarCandidates("song.flac"), 10_000L) {
            reads += it
            files[it]
        }!!
        assertEquals(listOf("song.lrc", "song_trans.lrc"), reads)
        assertEquals(listOf("Existing translation", "Missing translation"), document.lines.map { it.translation })
        assertEquals(listOf(1_000L, 3_000L), document.lines.map { it.startTimeMs })
    }

    @Test
    fun translationOnlySidecarCannotBecomeMainLyricsAndFormatFallbackRemainsAvailable() {
        val files = mapOf("song_trans.lrc" to "[00:01.00]Translation only")
        val candidates = exactLyricsSidecarCandidates("song.flac")
        assertNull(readOrderedLyrics(candidates, 10_000L, read = files::get))
        val document = readOrderedLyrics(candidates, 10_000L, read = (files + ("song.ttml" to wordLyrics))::get)!!
        assertEquals(LyricsFormat.TTML, document.format)
        assertNull(document.lines.single().translation)
    }
}
