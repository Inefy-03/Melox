package com.melox.player

import com.melox.player.data.lyrics.LyricsParser
import com.melox.player.data.lyrics.LyricReadings
import com.melox.player.playback.forDesktopLyrics
import com.melox.player.ui.screen.playback.lyricPhonetics
import java.io.File
import kotlinx.coroutines.runBlocking
import com.melox.player.model.JapaneseReadingStyle
import com.melox.player.model.LyricLine
import com.melox.player.model.LyricsFormat
import com.melox.player.model.LyricsSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsParserTest {
    @Test
    fun desktopReadingsReplaceSuppliedTracksAndRetainOriginalWordTiming() = runBlocking {
        val engine = LyricReadings { File("src/main/assets/readings", it).inputStream() }
        val document = LyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xml:lang="ja">
            <body><div><p begin="1s" end="3s"><span begin="1s" end="3s">二人</span>
            <span ttm:role="x-roman"><span begin="1s" end="3s">supplied</span></span></p></div></body></tt>
        """.trimIndent(), LyricsSource.SIDECAR)!!
        val original = document.lines.single()
        assertEquals("supplied", lyricPhonetics(original).words.single())
        val desktop = engine.annotate(document, preferSourcePronunciation = false).lines.single()
            .forDesktopLyrics(showReadings = true)
        assertEquals("futari", lyricPhonetics(desktop).words.filterNotNull().joinToString(""))
        assertEquals(original.words, desktop.words)
        assertFalse(lyricPhonetics(original.forDesktopLyrics(showReadings = true)).hasText)
        assertFalse(lyricPhonetics(desktop.forDesktopLyrics(showReadings = false)).hasText)
    }

    @Test
    fun automaticReadingsKeepSuppliedTimingAndSkipBothDictionaries() = runBlocking {
        val engine = LyricReadings { error("Unexpected dictionary access: $it") }
        val timed = LyricsParser.parse("""
            <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xml:lang="ja">
            <body><div><p begin="1s" end="3s"><span begin="1s" end="3s">宇宙</span>
            <span ttm:role="x-roman"><span begin="1s" end="3s">sora</span></span></p></div></body></tt>
        """.trimIndent(), LyricsSource.SIDECAR)!!
        for (style in JapaneseReadingStyle.entries) {
            assertTrue(timed === engine.annotate(timed, japaneseStyle = style))
        }
        assertEquals("sora", lyricPhonetics(timed.lines.single()).words.first())
        val chinese = LyricsParser.parse("[00:01.00]我真的爱你", LyricsSource.SIDECAR)!!
        assertTrue(chinese === engine.annotate(chinese))
    }

    @Test
    fun japaneseReadingStylesKeepKanaOutOfKanjiOnlyAnnotations() = runBlocking {
        val engine = LyricReadings { File("src/main/assets/readings", it).inputStream() }
        val document = LyricsParser.parse(
            "[lang:ja]\n[00:01.00]赤い花が咲く\n[00:02.00]ひらがな\n[00:03.00]取り戻す",
            LyricsSource.SIDECAR,
        )!!
        val romaji = engine.annotate(document)
        val kanjiRomaji = engine.annotate(document, japaneseStyle = JapaneseReadingStyle.KANJI_ROMAJI)
        val furigana = engine.annotate(document, japaneseStyle = JapaneseReadingStyle.FURIGANA)

        fun LyricLine.annotations() = readings.map { displayText.substring(it.start, it.end) to it.text }
        assertEquals(listOf("赤" to "aka", "い" to "i", "花" to "hana", "が" to "ga", "咲" to "sa", "く" to "ku"),
            romaji.lines[0].annotations())
        assertEquals(listOf("赤" to "aka", "花" to "hana", "咲" to "sa"), kanjiRomaji.lines[0].annotations())
        assertEquals(listOf("赤" to "あか", "花" to "はな", "咲" to "さ"), furigana.lines[0].annotations())
        assertTrue(romaji.lines[1].readings.isNotEmpty())
        assertTrue(kanjiRomaji.lines[1].readings.isEmpty())
        assertTrue(furigana.lines[1].readings.isEmpty())
        assertEquals(listOf("取" to "と", "戻" to "もど"), furigana.lines[2].annotations())
        for (annotated in listOf(romaji, kanjiRomaji, furigana)) {
            assertEquals(document.lines, annotated.lines.map { it.copy(readings = emptyList()) })
        }

        val cantonese = LyricsParser.parse("[lang:yue]\n[00:01.00]我愛你", LyricsSource.SIDECAR)!!
        assertEquals(engine.annotate(cantonese).lines,
            engine.annotate(cantonese, japaneseStyle = JapaneseReadingStyle.FURIGANA).lines)
    }

    @Test
    fun offlineDictionariesPreserveTextAndDisambiguateReadings() = runBlocking {
        val loaded = mutableListOf<String>()
        val engine = LyricReadings {
            loaded.add(it)
            File("src/main/assets/readings", it).inputStream()
        }
        suspend fun read(text: String, tag: String = ""): String {
            val original = LyricsParser.parse("$tag\n[00:01.00]$text", LyricsSource.SIDECAR)!!
            val line = engine.annotate(original).lines.single()
            assertEquals(original.lines.single(), line.copy(readings = emptyList()))
            assertNull(lyricPhonetics(line).standaloneRomanization)
            return line.readings.joinToString(" ") { it.text }
        }
        val source = LyricsParser.parse("[00:01.00]君の名は\n[00:01.00]so ra no na wa", LyricsSource.SIDECAR)!!
        assertEquals(source, engine.annotate(source))
        assertTrue(loaded.isEmpty())
        val line = engine.annotate(source, preferSourcePronunciation = false).lines.single()
        assertEquals(listOf("kimi", "no", "na", "wa"), lyricPhonetics(line).words)
        assertNull(lyricPhonetics(line).standaloneRomanization)
        assertEquals("so ra no na wa", lyricPhonetics(source.lines.single()).standaloneRomanization)
        assertEquals(listOf("ja.dat"), loaded)
        assertEquals("kyou wa kimi o omo u", read("今日は君を想う"))
        assertEquals("mouichidokimito", read("もう一度君と").replace(" ", ""))
        assertEquals("pattohikatte", read("パッと光って").replace(" ", ""))
        assertEquals("futari", read("二人", "[lang:ja]").replace(" ", ""))
        assertEquals("kudasai", read("下サイ").replace(" ", ""))
        assertEquals("matataku", read("瞬く").replace(" ", ""))
        assertEquals("koohii", read("コーヒー").replace(" ", ""))
        assertEquals(listOf("ja.dat"), loaded)
        val yue = LyricsParser.parse("[00:01.00]我愛你\n[00:01.00]ngo5 oi3 nei2", LyricsSource.SIDECAR)!!
        assertEquals("ngo5 oi3 nei2", engine.annotate(yue).lines.single().romanization)
        assertEquals(listOf("ngo5", "oi3", "nei5"), engine.annotate(yue, preferSourcePronunciation = false)
            .lines.single().readings.map { it.text })
        val plain = LyricsParser.parse(
            "[00:01]我愛你\n[00:01]ngo oi nei\n[00:02]今日\n[00:02]gam jat", LyricsSource.SIDECAR,
        )!!
        val tagged = plain.copy(lines = plain.lines.map {
            it.copy(romanizations = listOf(com.melox.player.model.LyricAuxiliaryText(it.translation!!)))
        })
        assertEquals("ngo5", engine.annotate(tagged, preferSourcePronunciation = false).lines.first().readings.first().text)
        assertEquals("ngo5 zan1 hai6 oi3 nei5", read("我真係愛你", "[lang:yue]"))
        assertEquals("ngan4 hong4 haang4 lou6", read("銀行行路", "[language:yue]"))
        assertEquals("jam1 ngok6 faai3 lok6", read("音乐快乐", "[lang:yue]"))
        assertEquals("fong3 sung1", read("放松", "[lang:yue]"))
        assertEquals("jat1 go3 jan4", read("一個人", "[lang:yue]"))
        assertEquals("ngo5 m4 zi1", read("我唔知"))
        assertEquals(listOf("ja.dat", "yue.dat"), loaded)
    }

    @Test
    fun mixedLyricsKeepJapaneseReadingsLocalUnlessTheSongHasJapaneseContext() = runBlocking {
        val engine = LyricReadings { File("src/main/assets/readings", it).inputStream() }
        val mixed = LyricsParser.parse("""
            [00:01.00]中文第一句
            [00:02.00]中文接日语すみません
            [00:03.00]中文接日语すみません
            [00:04.00]后半段仍是中文
        """.trimIndent(), LyricsSource.EMBEDDED)!!
        val readings = engine.annotate(mixed).lines.map { it.readings }
        assertEquals(listOf(false, true, true, false), readings.map { it.isNotEmpty() })
        for ((index, spans) in readings.withIndex()) {
            if (spans.isEmpty()) continue
            val text = mixed.lines[index].displayText
            assertEquals("すみません", spans.joinToString("") { text.substring(it.start, it.end) })
            assertEquals("sumimasen", spans.joinToString("") { it.text })
        }

        val japanese = LyricsParser.parse("""
            [00:01.00]君はここにいる
            [00:02.00]二人
            [00:03.00]もう一度会いたい
        """.trimIndent(), LyricsSource.SIDECAR)!!
        assertEquals("futari", engine.annotate(japanese).lines[1].readings.joinToString("") { it.text })
        val explicitlyChinese = japanese.copy(language = "zh")
        assertTrue(engine.annotate(explicitlyChinese).lines[1].readings.isEmpty())
    }

    @Test
    fun lyricsWithoutSuppliedReadingsNeverGainPronunciationInEitherFormat() {
        for (source in LyricsSource.entries) {
            val lrc = LyricsParser.parse("[00:01.000]今日も君を想う\n[00:03.000]あの日のまま", source)!!
            val ttml = LyricsParser.parse("""
                <tt xmlns="http://www.w3.org/ns/ttml" xml:lang="ja"><body><div>
                <p begin="1s" end="3s">今日も君を想う</p>
                <p begin="3s" end="5s">あの日のまま</p>
                </div></body></tt>
            """.trimIndent(), source)!!
            for (document in listOf(lrc, ttml)) {
                assertEquals(listOf("今日も君を想う", "あの日のまま"), document.lines.map { it.displayText })
                assertTrue(document.lines.all { it.romanization == null && it.romanizations.isEmpty() })
                assertTrue(document.lines.all { it.words.all { word -> word.ruby.isEmpty() } })
            }
        }
    }

    @Test
    fun shortKanjiReadingsUseConsistentSuppliedColumnsWithoutGeneratingAnyCaption() {
        val text = "[00:01.000]あの日\n[00:01.000]a no hi\n[00:01.000]那一天\n" +
            "[00:02.000]君の名は\n[00:02.000]ki mi no na wa\n[00:02.000]你的名字\n" +
            "[00:03.000]今日\n[00:03.000]kyou\n[00:03.000]今天\n[00:04.000]あの日のまま"
        val document = LyricsParser.parse(text, LyricsSource.SIDECAR)!!
        val today = document.lines.single { it.displayText == "今日" }
        assertEquals("kyou", today.romanization)
        assertEquals("今天", today.translation)
        assertNull(document.lines.last().romanization)
        assertEquals(3, document.lines.count { it.romanization != null })
    }

    @Test
    fun suppliedShortJapaneseReadingsRemainRomanizationWithEveryOriginalTimestamp() {
        val sample = javaClass.getResource("/lyrics/tada-kimi-ni-hare-romanized.lrc")!!.readText()
        val document = LyricsParser.parse(sample, LyricsSource.SIDECAR)!!
        val originals = LyricsParser.parse(sample.lineSequence().distinctBy { it.substringBefore(']') }
            .joinToString("\n"), LyricsSource.SIDECAR)!!
        val short = document.lines.filter { it.displayText == "だけ" }
        assertEquals(listOf(21_253L, 72_742L, 189_544L), short.map { it.startTimeMs })
        assertTrue(short.all { it.romanization == "da ke" && it.translation == "仅此而已" })
        assertTrue(short.all {
            it.translationFor(com.melox.player.model.LyricsTranslationLanguage.AUTO, "zh-CN") == "仅此而已"
        })
        assertTrue(short.all {
            it.translationFor(com.melox.player.model.LyricsTranslationLanguage.ALL, "zh-CN") == "仅此而已"
        })
        assertEquals(54, document.lines.count { it.romanization != null })
        assertEquals(originals.lines.size, document.lines.size)
        for ((line, original) in document.lines.zip(originals.lines)) {
            assertEquals(original.displayText, line.displayText)
            assertEquals(original.words, line.words)
            assertEquals(original.startTimeMs, line.startTimeMs)
            assertEquals(original.endTimeMs, line.endTimeMs)
        }
    }

    @Test
    fun shortKanaReadingsNeedActualPhoneticCorrespondenceAndNeverConsumeEnglishTranslations() {
        for ((primary, reading) in listOf("だけ" to "da ke", "だけ" to "dake", "ねえ" to "nee",
            "アオ" to "a o", "きゃ" to "kya", "きっと" to "kitto", "まっちゃ" to "ma tcha",
            "そう" to "sō", "そう" to "sou", "がっこう" to "gakkō", "コーヒー" to "kōhī",
            "カフェ" to "kafe", "うん" to "un", "ｺｰﾋｰ" to "ko\u0304hi\u0304")) {
            val line = LyricsParser.parse("[00:01.000]$primary\n[00:01.000]$reading", LyricsSource.SIDECAR)!!.lines.single()
            assertEquals(reading, line.romanization)
            assertNull(line.translation)
        }
        for ((primary, translation) in listOf("だけ" to "Only", "君に" to "to me", "もう" to "no more",
            "そう" to "so")) {
            val line = LyricsParser.parse("[00:00.000]あの日\n[00:00.000]a no hi\n" +
                "[00:01.000]$primary\n[00:01.000]$translation", LyricsSource.SIDECAR)!!.lines.last()
            assertNull(line.romanization)
            assertEquals(translation, line.translation)
        }
    }

    @Test
    fun automaticLrcTranslationSelectsOneLanguageTrackInsteadOfShowingAllAuxiliaryRows() {
        val line = LyricsParser.parse("[00:01.000]あの日\n[00:01.000]a no hi\n" +
            "[00:02.000]だけ\n[00:02.000]Latin reading\n[00:02.000]仅此而已\n" +
            "[00:02.000]那就是全部", LyricsSource.SIDECAR)!!.lines.last()
        assertEquals("Latin reading\n仅此而已\n那就是全部", line.translation)
        assertEquals(listOf("en", "zh", "zh"), line.translations.map { it.language })
        assertEquals("仅此而已", line.translationFor(
            com.melox.player.model.LyricsTranslationLanguage.AUTO, "zh-CN"))
        assertEquals("Latin reading\n仅此而已\n那就是全部", line.translationFor(
            com.melox.player.model.LyricsTranslationLanguage.ALL, "zh-CN"))
        assertEquals("Latin reading", line.translationFor(
            com.melox.player.model.LyricsTranslationLanguage.AUTO, "en-US"))
        assertEquals("Latin reading", line.translationFor(
            com.melox.player.model.LyricsTranslationLanguage.ENGLISH, "zh-CN"))
        val lineWithUnknownLatin = line.copy(translations = line.translations.map {
            if (it.text == "Latin reading") it.copy(language = null) else it
        })
        assertEquals("仅此而已", lineWithUnknownLatin.translationFor(
            com.melox.player.model.LyricsTranslationLanguage.AUTO, "zh-CN"))
    }

    @Test
    fun inlineTranslationDoesNotEnterOriginalWordTimingOrRendering() {
        for (primary in listOf(
            "[00:01.000]Hello[00:02.000] world[00:03.000]",
            "[00:01.000]Hello[00:02.000] world",
            "[00:01.000]<00:01.500>Hello<00:02.000> world<00:03.000>",
        )) {
            val original = LyricsParser.parse(primary, LyricsSource.SIDECAR)!!.lines.single()
            for (caption in listOf("你好世界", "<00:07.000>你好<00:08.000>世界<00:09.000>")) {
                val line = LyricsParser.parse("$primary\u2009$caption", LyricsSource.SIDECAR)!!.lines.single()
                assertEquals(original.displayText, line.displayText)
                assertEquals(original.words, line.words)
                assertEquals(original.animationWords(), line.animationWords())
                assertEquals(original.endTimeMs, line.endTimeMs)
                assertEquals("你好世界", line.translation)
                assertEquals(original.revealProgress(2_250L, false), line.revealProgress(2_250L, false), 0f)
            }
        }
    }

    @Test
    fun inlineCaptionsKeepRomanizationAndRepeatedTranslationsSeparate() {
        val line = LyricsParser.parse(
            "[offset:250]\n[00:01.000]君[00:02.000]の名は[00:03.000]\u2009你的名字\n" +
                "[00:01.000]ki mi no na wa\n[00:01.000]你的名字\n[00:04.000]次の行",
            LyricsSource.SIDECAR,
        )!!.lines.first()
        assertEquals("君の名は", line.displayText)
        assertEquals("你的名字", line.translation)
        assertEquals("ki mi no na wa", line.romanization)
        assertEquals(listOf(1_250L, 2_250L), line.words.map { it.startTimeMs })
        assertEquals(4_250L, line.endTimeMs)
    }

    @Test
    fun inlineCaptionSplitKeepsPlainPausesAndRequiresVisibleTextOnBothSides() {
        for (text in listOf("Hello world", "Hello\u3000world", "\u2009Hello", "Hello\u2009")) {
            val line = LyricsParser.parse("[00:01.000]$text", LyricsSource.SIDECAR)!!.lines.single()
            assertEquals(text.trim(), line.displayText)
            assertNull(line.translation)
        }
        val line = LyricsParser.parse("[00:01.000]Hello\u2009你好", LyricsSource.SIDECAR)!!.lines.single()
        assertEquals("Hello", line.displayText)
        assertEquals("你好", line.translation)
        assertTrue(line.words.isEmpty())
    }

    @Test
    fun suppliedRomanizedLyricsKeepSokuonAndMixedCreditsOutOfTranslations() {
        val sample = javaClass.getResource("/lyrics/uchiage-hanabi-romanized.lrc")!!.readText()
        val document = LyricsParser.parse(sample, LyricsSource.SIDECAR)!!
        for ((original, romanization, translation) in listOf(
            Triple("きっとまだ 胸に住んでいた", "ki tto ma da  mu ne ni su n de i ta", "便定会再次寄宿于心中"),
            Triple("あったかい未来は", "a tta ka i mi ra i wa", "那温暖的未来"),
            Triple("打上花火 - DAOKO (ダヲコ)/米津玄師 (よねづ けんし)",
                "u chi a ge ha na bi  - DAOKO (da wo ko )/yo ne tsu ge n shi  (yo ne du  ke n shi )", null),
            Triple("词：米津玄師", "shi :yo ne tsu ge n shi", null),
            Triple("Sound Produce：浦本雅史(Soi.Co.Ltd)", "Sound Produce:u ra mo to ma sa fu mi (Soi.Co.Ltd)", null),
        )) {
            val line = document.lines.first { it.displayText == original }
            assertEquals(original, romanization, line.romanization)
            assertEquals(original, translation, line.translation)
        }
        val credits = document.lines.filter { it.startTimeMs < 19_953L }
        assertTrue(credits.all { it.translation == null })
        assertEquals(credits.size - 1, credits.count { it.romanization != null })
        assertEquals("Mastering：Ted Jensen(Stering Sound)", credits.single { it.romanization == null }.displayText)
        assertEquals(document.lines.size - 1, document.lines.count { it.romanization != null })
        val primaryOnly = sample.lineSequence().distinctBy { it.substringBefore(']') }.joinToString("\n")
        val primaryDocument = LyricsParser.parse(primaryOnly, LyricsSource.SIDECAR)!!
        assertEquals(primaryDocument.lines.size, document.lines.size)
        for ((line, original) in document.lines.zip(primaryDocument.lines)) {
            assertTrue(line.translation.orEmpty().none { it in 'a'..'z' || it in 'A'..'Z' })
            assertEquals(original.displayText, line.displayText)
            assertEquals(original.words, line.words)
            assertEquals(original.startTimeMs, line.startTimeMs)
            assertEquals(original.endTimeMs, line.endTimeMs)
        }
    }

    @Test
    fun japaneseSokuonCaptionsAreRecognizedWithoutAnAccompanyingTranslation() {
        for (romanization in listOf("a tta ka i", "ki tto ma da", "a sshu ni na tte", "ma tcha no ka o ri")) {
            val line = LyricsParser.parse("[00:01.000]あったかい未来は\n[00:01.000]$romanization",
                LyricsSource.SIDECAR)!!.lines.single()
            assertEquals(romanization, line.romanization)
            assertNull(line.translation)
        }
    }

    @Test
    fun mixedJapaneseCreditsKeepEnglishTranslationsAndMetadataSeparateFromReadings() {
        val prefix = "[00:01.000]あの日\n[00:01.000]a no hi\n[00:02.000]Sound Produce：米津玄師\n"
        for (translation in listOf("Sound Produce:music from the heart", "声音制作：米津玄师", "(9899,154)")) {
            val line = LyricsParser.parse(prefix + "[00:02.000]Sound Produce:yo ne tsu ge n shi\n" +
                "[00:02.000]$translation", LyricsSource.SIDECAR)!!.lines.last()
            assertEquals("Sound Produce:yo ne tsu ge n shi", line.romanization)
            assertEquals(translation, line.translation)
        }
        val withoutContext = LyricsParser.parse(
            "[00:01.000]主歌词\n[00:01.000]a no hi mi wa ta shi ta", LyricsSource.SIDECAR)!!.lines.single()
        assertNull(withoutContext.romanization)
    }

    @Test
    fun suppliedJapaneseLyricsSeparateAllRomanizationsWithoutChangingWordTiming() {
        val sample = javaClass.getResource("/lyrics/uchiage-hanabi.lrc")!!.readText()
        val document = LyricsParser.parse(sample, LyricsSource.SIDECAR)!!
        val romanized = document.lines.filter { it.romanizations.isNotEmpty() }

        assertEquals(44, romanized.size)
        for (line in romanized) {
            for (language in com.melox.player.model.LyricsTranslationLanguage.entries) {
                assertEquals(line.translation, line.translationFor(language, "zh-CN"))
            }
        }
        assertTrue(romanized.all { it.translation != null && it.romanizations.single().language == "ja-Latn" })
        assertTrue(romanized.all { it.romanization.orEmpty() !in it.translation.orEmpty() })
        val first = romanized.first()
        assertEquals(19_953L, first.startTimeMs)
        assertEquals("a no hi mi wa ta shi ta na gi sa wo", first.romanization)
        assertEquals("如今我仍在回想", first.translation)
        val primaryOnly = sample.lineSequence().first { it.startsWith("[00:19.953]") }
        val original = LyricsParser.parse(
            "$primaryOnly\n[00:24.936]Next", LyricsSource.SIDECAR,
        )!!.lines.first()
        assertEquals(original.displayText, first.displayText)
        assertEquals(original.words, first.words)
        assertEquals(original.endTimeMs, first.endTimeMs)
        assertTrue(first.romanizations.single().words.isEmpty())
    }

    @Test
    fun japaneseRomanizationKeepsTranslationOrderAndWorksWithoutTranslation() {
        for (auxiliaries in listOf(
            "[00:01.000]君の名は\n[00:01.000]ki mi no na wa",
            "[00:01.000]君の名は\n[00:01.000]你的名字\n[00:01.000]ki mi no na wa",
            "[00:01.000]君の名は\nki mi no na wa\n你的名字",
            "[00:01.000]君の名は\n[00:01.000]ki mi no na wa\n你的名字",
        )) {
            val line = LyricsParser.parse(auxiliaries, LyricsSource.EMBEDDED)!!.lines.single()
            assertEquals("君の名は", line.displayText)
            assertEquals("ki mi no na wa", line.romanization)
            assertEquals("你的名字".takeIf { it in auxiliaries }, line.translation)
        }
    }

    @Test
    fun ordinaryTranslationsAndTimingMetadataAreNotClassifiedAsRomanization() {
        for ((primary, auxiliary) in listOf(
            "あの日" to "I remember that day",
            "あの日" to "i remember that day",
            "あの日" to "(9899,154)",
            "主歌词" to "a no hi mi wa ta shi ta",
            "あの日" to "中文翻译",
            "あの日" to "ka ${"a".repeat(4_096)}b no",
        )) {
            val line = LyricsParser.parse(
                "[00:01.000]$primary\n[00:01.000]$auxiliary", LyricsSource.SIDECAR,
            )!!.lines.single()
            assertTrue(line.romanizations.isEmpty())
            assertNull(line.romanization)
            assertEquals(auxiliary, line.translation)
        }
    }

    @Test
    fun splAcceptsUpToSixFractionalDigits() {
        val line = LyricsParser.parse(
            "[1:02.123456]First[1:03.654321]",
            LyricsSource.SIDECAR,
        )!!.lines.single()

        assertEquals(62_123L, line.startTimeMs)
        assertEquals(63_654L, line.endTimeMs)
    }

    @Test
    fun splTimestampOnlyLineExplicitlyClosesThePreviousPlainLine() {
        val document = LyricsParser.parse(
            "[00:01.000]First line\n[00:02.250]\n[00:04.000]Next line",
            LyricsSource.SIDECAR,
        )!!

        assertEquals(2_250L, document.lines.first().endTimeMs)
        assertEquals(-1, document.currentLineIndex(3_000L))
    }

    @Test
    fun splCollectsAdjacentUntimedLinesAsMultilineTranslation() {
        val document = LyricsParser.parse(
            "[00:01.000]主歌词\nFirst translation\n第二行翻译\n[00:03.000]下一句",
            LyricsSource.SIDECAR,
        )!!

        assertEquals("First translation\n第二行翻译", document.lines.first().translation)
    }

    @Test
    fun splSupportsDelayedFirstWordAndMixedInlineDelimiters() {
        val line = LyricsParser.parse(
            "[05:20.22]<05:21.22>你好<05:23.22>夏日微风[05:24.22]",
            LyricsSource.SIDECAR,
        )!!.lines.single()

        assertEquals("你好夏日微风", line.displayText)
        assertEquals(listOf(321_220L, 323_220L), line.words.map { it.startTimeMs })
        assertEquals(324_220L, line.endTimeMs)
    }

    @Test
    fun splIgnoresInvalidInlineTimingWithoutDroppingText() {
        val line = LyricsParser.parse(
            "[00:10.000]A<00:09.000>B<00:11.000>C<00:10.500>D[00:12.000]",
            LyricsSource.SIDECAR,
        )!!.lines.single()

        assertEquals("ABCD", line.displayText)
        assertEquals(listOf("AB", "CD"), line.words.map { it.text })
        assertEquals(listOf(10_000L, 11_000L), line.words.map { it.startTimeMs })
        assertEquals(12_000L, line.endTimeMs)
    }

    @Test
    fun splIgnoresInlineTimingOutsideTheExplicitLineEnd() {
        val line = LyricsParser.parse(
            "[00:10.000]A<00:13.000>B[00:12.000]",
            LyricsSource.SIDECAR,
        )!!.lines.single()

        assertEquals("AB", line.displayText)
        assertEquals(listOf("AB"), line.words.map { it.text })
        assertEquals(10_000L, line.words.single().startTimeMs)
        assertEquals(12_000L, line.words.single().endTimeMs)
    }

    @Test
    fun splExpandsRepeatedTimedLinesIndependently() {
        val document = LyricsParser.parse(
            "[00:10.000][00:20.000]A[00:21.000]B[00:22.000]",
            LyricsSource.SIDECAR,
        )!!

        assertEquals(listOf(10_000L, 20_000L), document.lines.map { it.startTimeMs })
        assertEquals(listOf("AB", "AB"), document.lines.map { it.displayText })
        assertEquals(2, document.lines.first().words.size)
        assertEquals(2, document.lines.last().words.size)
    }

    @Test
    fun squareWordTimingAcceptsADuplicateOrDelayedFirstWordStamp() {
        for (prefix in listOf("[00:01.00][00:01.00]", "[00:00.00] [00:01.00]")) {
            val line = LyricsParser.parse(
                prefix + "Hello [00:02.00]world[00:03.00]",
                LyricsSource.SIDECAR,
            )!!.lines.single()
            assertEquals("Hello world", line.displayText)
            assertEquals(listOf(1_000L, 2_000L), line.words.map { it.startTimeMs })
            assertEquals(3_000L, line.words.last().endTimeMs)
        }
    }

    @Test
    fun squareBracketWordTimesKeepContentTranslationsAndTerminalEnd() {
        val document = LyricsParser.parse(
            "[00:01.000]Hello [00:02.000]world[00:05.000]\n" +
                "[00:01.000]你好世界[00:04.990]\n" +
                "[00:08.000]Last [00:09.000]word[00:12.000]",
            LyricsSource.EMBEDDED,
            durationMs = 20_000L,
        )!!
        assertEquals(2, document.lines.size)
        val first = document.lines.first()
        assertEquals(1_000L, first.startTimeMs)
        assertEquals("Hello world", first.displayText)
        assertEquals("你好世界", first.translation)
        assertEquals(listOf("Hello", "world"), first.words.map { it.text })
        assertEquals(listOf(1_000L, 2_000L), first.words.map { it.startTimeMs })
        assertTrue(first.words.first().hasTrailingSpace)
        assertEquals(8_000L, first.words.last().endTimeMs)
        assertEquals(12_000L, document.lines.last().words.last().endTimeMs)
    }

    @Test
    fun squareBracketWordTimesWithoutATerminalMarkerRetainTheEarlierWords() {
        val line = LyricsParser.parse(
            "[00:01.000]Hel[00:02.000]lo [00:03.000]world",
            LyricsSource.SIDECAR,
            durationMs = 5_000L,
        )!!.lines.single()
        assertEquals("Hello world", line.displayText)
        assertEquals(listOf("Hel", "lo", "world"), line.words.map { it.text })
        assertEquals(listOf(false, true, false), line.words.map { it.hasTrailingSpace })
        assertEquals(5_000L, line.endTimeMs)
    }

    @Test
    fun adjacentLeadingTimestampsStillRepeatTheSamePlainLine() {
        val document = LyricsParser.parse(
            "[00:01.00][00:05.00]Repeated line",
            LyricsSource.SIDECAR,
        )!!
        assertEquals(listOf(1_000L, 5_000L), document.lines.map { it.startTimeMs })
        assertTrue(document.lines.all { it.displayText == "Repeated line" && it.words.isEmpty() })
    }

    @Test
    fun squareBracketWordTimesApplyOffsetToStartsAndTerminalEnd() {
        val line = LyricsParser.parse(
            "[00:01.00]Hello[00:02.00] [00:03.00]world[00:06.00]\n[offset:250]",
            LyricsSource.SIDECAR,
        )!!.lines.single()
        assertEquals("Hello world", line.displayText)
        assertEquals(listOf(1_250L, 3_250L), line.words.map { it.startTimeMs })
        assertEquals(6_250L, line.words.last().endTimeMs)
    }

    @Test
    fun squareAngleAndPlainLrcCanCoexistInOneDocument() {
        val document = LyricsParser.parse(
            "[00:01.00]First [00:02.00]row[00:03.00]\n" +
                "[00:04.00]<00:04.00>Second <00:05.00>row<00:06.00>\n" +
                "[00:07.00]Plain row",
            LyricsSource.SIDECAR,
        )!!
        assertEquals(listOf("First row", "Second row", "Plain row"), document.lines.map { it.displayText })
        assertEquals(listOf(2, 2, 0), document.lines.map { it.words.size })
    }

    @Test
    fun finalSongLineRetainsTheTerminalTimestampWithoutAFollowingLine() {
        val line = LyricsParser.parse(
            "[00:01.00]<00:01.00>Hello <00:02.00>world<00:05.00>",
            LyricsSource.SIDECAR,
            durationMs = 10_000L,
        )!!.lines.single()
        assertEquals(5_000L, line.words.last().endTimeMs)
        assertEquals(5_000L, line.endTimeMs)
    }

    @Test
    fun ttmlRetainsExplicitTailAndLineEndBeforeTheFollowingLine() {
        val doc = LyricsParser.parse(
            "<tt><body><p begin='1s' end='4s'><span begin='1s' end='2s'>First </span><span begin='2s' end='4s'>tail</span></p><p begin='7s' end='8s'>Next</p></body></tt>",
            LyricsSource.SIDECAR,
        )!!
        assertEquals(2_000L, doc.lines.first().words.first().endTimeMs)
        assertEquals(4_000L, doc.lines.first().words.last().endTimeMs)
        assertEquals(4_000L, doc.lines.first().endTimeMs)
    }

    @Test
    fun enhancedLrcFinalWordContinuesToTheNextLineEvenWithATerminalMarker() {
        val doc = LyricsParser.parse(
            "[offset:250]\n[00:01.00]<00:01.00>Hello <00:02.00>world<00:05.00>\n[00:08.00]Next",
            LyricsSource.SIDECAR,
        )!!
        val lastWord = doc.lines.first().words.last()
        assertEquals(2_250L, lastWord.startTimeMs)
        assertEquals(8_250L, lastWord.endTimeMs)
        assertEquals(8_250L, doc.lines.first().endTimeMs)
        assertEquals(0, doc.currentLineIndex(6_000L))
    }

    @Test
    fun missingTerminalTimestampUsesTheNextLineOrTrackEnd() {
        val raw = "[00:01.00]<00:01.00>Hello <00:02.00>world"
        val nextLine = LyricsParser.parse(raw + "\n[00:05.00]Next", LyricsSource.SIDECAR)!!
        assertEquals(5_000L, nextLine.lines.first().words.last().endTimeMs)
        val trackEnd = LyricsParser.parse(raw, LyricsSource.SIDECAR, durationMs = 8_000L)!!
        assertEquals(8_000L, trackEnd.lines.last().words.last().endTimeMs)
        assertTrue(trackEnd.lines.last().revealProgress(3_000L, false) < 0.75f)
    }

    @Test
    fun ttmlFinalWordUsesItsExplicitEndAndMissingEndUsesParagraphEnd() {
        for ((ending, expected) in listOf("end='5s'" to 5_000L, "" to 8_000L)) {
            val doc = LyricsParser.parse(
                "<tt><body><p begin='1s' end='8s'><span begin='1s' end='2s'>Hello </span><span begin='2s' $ending>world</span></p></body></tt>",
                LyricsSource.SIDECAR,
            )!!
            assertEquals(expected, doc.lines.single().words.last().endTimeMs)
        }
    }

    @Test
    fun ttmlKeepsSpacesInsideTimedSpansOnEveryLine() {
        val document = LyricsParser.parse(
            raw = """
                <tt><body><div>
                  <p begin="1s" end="3s"><span begin="1s" end="2s">Hello </span><span begin="2s" end="3s">world</span></p>
                  <p begin="4s" end="6s"><span begin="4s" end="5s">Hello</span><span begin="5s" end="6s"> world</span></p>
                </div></body></tt>
            """.trimIndent(),
            source = LyricsSource.SIDECAR,
        )!!
        assertEquals(listOf("Hello world", "Hello world"), document.lines.map { it.displayText })
        assertTrue(document.lines.all { it.words.first().hasTrailingSpace })
    }

    @Test
    fun enhancedLrcKeepsLeadingWhitespaceInTheTimedDrawingPath() {
        for (payload in listOf(
            "<00:01.00>Hello<00:02.00> world",
            "<00:01.00>Hello <00:02.00>world",
            "<00:01.00>Hello<00:01.50> <00:02.00>world",
        )) {
            val line = LyricsParser.parse("[00:01.00]$payload", LyricsSource.SIDECAR)!!.lines.single()
            assertEquals("Hello world", line.words.joinToString("") {
                it.text + if (it.hasTrailingSpace) " " else ""
            })
            assertEquals(listOf(1_000L, 2_000L), line.words.map { it.startTimeMs })
        }
    }

    @Test
    fun adjacentTimedSyllablesNeverGainInventedSpaces() {
        for (parts in listOf("Hel" to "lo", "你" to "好")) {
            val line = LyricsParser.parse(
                "<tt><body><p begin='1s' end='3s'><span begin='1s' end='2s'>${parts.first}</span><span begin='2s' end='3s'>${parts.second}</span></p></body></tt>",
                LyricsSource.SIDECAR,
            )!!.lines.single()
            assertEquals(parts.first + parts.second, line.displayText)
            assertFalse(line.words.first().hasTrailingSpace)
        }
    }

    @Test
    fun enhancedLrcRetainsWordTimingSpacingAndTranslation() {
        val document = LyricsParser.parse(
            raw = """
                [00:10.00]<00:10.00>Hello <00:10.50>world
                [00:10.00]你好世界
                [00:12.00]Next line
            """.trimIndent(),
            source = LyricsSource.SIDECAR,
            durationMs = 15_000L,
        )

        assertNotNull(document)
        assertEquals(LyricsFormat.LRC, document?.format)
        assertEquals(2, document?.lines?.size)
        val first = document!!.lines.first()
        assertEquals("Hello world", first.displayText)
        assertEquals("你好世界", first.translation)
        assertEquals(2, first.words.size)
        assertTrue(first.words.first().hasTrailingSpace)
        assertEquals(10_500L, first.words.first().endTimeMs)
        assertEquals(12_000L, first.words.last().endTimeMs)
    }

    @Test
    fun lrcOffsetAppliesToLinesBeforeItsMetadataTag() {
        val document = LyricsParser.parse(
            raw = """
                [00:01.00]First
                [offset:+250]
                [00:02.00]Second
            """.trimIndent(),
            source = LyricsSource.SIDECAR,
        )!!

        assertEquals(1_250L, document.lines[0].startTimeMs)
        assertEquals(2_250L, document.lines[1].startTimeMs)
    }

    @Test
    fun ttmlRetainsAgentTranslationAndTimedSpans() {
        val document = LyricsParser.parse(
            raw = """
                <?xml version="1.0" encoding="utf-8"?>
                <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
                  <body><div>
                    <p begin="00:00:10.000" end="00:00:12.000" ttm:agent="v1">
                      <span begin="00:00:10.000" end="00:00:10.500">Hello </span>
                      <span begin="00:00:10.500" end="00:00:12.000">world</span>
                      <span ttm:role="x-translation">你好世界</span>
                    </p>
                  </div></body>
                </tt>
            """.trimIndent(),
            source = LyricsSource.EMBEDDED,
        )

        val line = document!!.lines.single()
        assertEquals(LyricsFormat.TTML, document.format)
        assertEquals("v1", line.agent)
        assertEquals("Hello world", line.displayText)
        assertEquals("你好世界", line.translation)
        assertEquals(2, line.words.size)
    }

    @Test
    fun ttmlRetainsExplicitWordEndBeforeTheNextWordStarts() {
        val document = LyricsParser.parse(
            raw = """
                <tt xmlns="http://www.w3.org/ns/ttml">
                  <body><div>
                    <p begin="10s" end="12s">
                      <span begin="10s" end="10.2s">Short</span>
                      <span begin="11s" end="12s">gap</span>
                    </p>
                  </div></body>
                </tt>
            """.trimIndent(),
            source = LyricsSource.EMBEDDED,
        )!!

        assertEquals(10_200L, document.lines.single().words.first().endTimeMs)
        assertEquals(11_000L, document.lines.single().words.last().startTimeMs)
    }

    @Test
    fun ttmlUsesDeclaredFrameRateMultiplierAndTickRate() {
        val document = LyricsParser.parse(
            raw = """
                <tt xmlns="http://www.w3.org/ns/ttml"
                    xmlns:ttp="http://www.w3.org/ns/ttml#parameter"
                    ttp:frameRate="25"
                    ttp:frameRateMultiplier="1000 1001"
                    ttp:tickRate="50">
                  <body><div>
                    <p begin="00:00:01:12" end="125t">Timed</p>
                  </div></body>
                </tt>
            """.trimIndent(),
            source = LyricsSource.EMBEDDED,
        )!!.lines.single()

        assertEquals(1_480L, document.startTimeMs)
        assertEquals(2_500L, document.endTimeMs)
    }

    @Test
    fun forcedRevealUsesLineDurationButPlainModeRevealsImmediately() {
        val line = LyricsParser.parse(
            raw = "[00:10.00]Hello world\n[00:12.00]Next",
            source = LyricsSource.SIDECAR,
        )!!.lines.first()

        assertEquals(0.5f, line.revealProgress(11_000L, forceWordByWord = true), 0.001f)
        assertEquals(1f, line.revealProgress(10_001L, forceWordByWord = false), 0.001f)
    }

    @Test
    fun currentLineRespectsTimedGaps() {
        val document = LyricsParser.parse(
            raw = """
                <tt xmlns="http://www.w3.org/ns/ttml">
                  <body><div>
                    <p begin="1s" end="2s">First</p>
                    <p begin="4s" end="5s">Second</p>
                  </div></body>
                </tt>
            """.trimIndent(),
            source = LyricsSource.EMBEDDED,
        )!!

        assertEquals(0, document.currentLineIndex(1_500L))
        assertEquals(-1, document.currentLineIndex(3_000L))
        assertEquals(1, document.currentLineIndex(4_500L))
        assertEquals(0, document.visualLineIndex(3_000L))
        assertEquals(0, document.visualFocusLineIndex(3_000L))
        assertEquals(1, document.visualLineIndex(4_000L))
        assertEquals(1, document.visualFocusLineIndex(4_000L))
        assertEquals(0, document.focusLineIndex(0L))
        assertEquals(1, document.focusLineIndex(3_000L))
        assertEquals(1, document.focusLineIndex(9_000L))
    }

    @Test
    fun denseLrcLinesRemainIndividuallyCurrent() {
        val document = LyricsParser.parse(
            raw = """
                [00:11.100]Guitar
                [00:11.640]Guitar:
                [00:11.850]Bass:
                [00:12.270]Drums:
                [00:12.510]Lyrics
            """.trimIndent(),
            source = LyricsSource.SIDECAR,
            durationMs = 20_000L,
        )!!

        assertEquals(0, document.currentLineIndex(11_100L))
        assertEquals(1, document.currentLineIndex(11_640L))
        assertEquals(2, document.currentLineIndex(11_850L))
        assertEquals(3, document.currentLineIndex(12_270L))
        assertEquals(4, document.currentLineIndex(12_510L))
    }

    @Test
    fun enhancedLrcTailRemainsCurrentUntilTheNextLine() {
        val document = LyricsParser.parse(
            raw = """
                [00:01.00]<00:01.00>First<00:01.50>
                [00:06.50]Second
            """.trimIndent(),
            source = LyricsSource.SIDECAR,
        )!!

        assertEquals(0, document.currentLineIndex(4_000L))
        assertEquals(0, document.focusLineIndex(4_000L))
        assertEquals(0, document.visualLineIndex(4_000L))
        assertEquals(0, document.visualFocusLineIndex(4_000L))
    }

    @Test
    fun untimedOrMalformedLyricsAreIgnored() {
        assertNull(
            LyricsParser.parse(
                raw = "plain lyrics without timestamps",
                source = LyricsSource.EMBEDDED,
            ),
        )
        assertFalse(
            LyricsParser.parse(
                raw = "[00:01.00]Timed",
                source = LyricsSource.SIDECAR,
            )!!.lines.isEmpty(),
        )
    }
}
