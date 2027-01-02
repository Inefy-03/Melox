package com.melox.player.playback

import com.melox.player.data.lyrics.LyricsParser
import com.melox.player.data.repository.LyricsRequest
import com.melox.player.model.LyricAuxiliaryText
import com.melox.player.model.LyricLine
import com.melox.player.model.LyricWord
import com.melox.player.model.LyricsDocument
import com.melox.player.model.LyricsFormat
import com.melox.player.model.LyricsSource
import com.melox.player.model.LyricsTranslationLanguage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionLyricsTest {
    private val duet = """
        <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
          <head><metadata>
            <ttm:agent xml:id="v1" type="person"/>
            <ttm:agent xml:id="v2" type="person"/>
          </metadata></head>
          <body><div>
            <p begin="00:01.250" end="00:02.500" ttm:agent="v1">
              <span begin="00:01.250" end="00:01.700">Blue </span><span begin="00:01.700" end="00:02.400">tile</span>
              <span ttm:role="x-translation" xml:lang="zh">蓝砖</span>
            </p>
            <p begin="00:03.000" end="00:04.000" ttm:agent="v2">
              <span begin="00:03.000" end="00:03.500">白</span><span begin="00:03.500" end="00:04.000">墙</span>
              <span ttm:role="x-bg" begin="00:03.100" end="00:03.600"><span begin="00:03.100" end="00:03.600">Echo</span></span>
            </p>
          </div></body>
        </tt>
    """.trimIndent()

    private fun parse(xml: String) = requireNotNull(LyricsParser.parse(xml, LyricsSource.SIDECAR))
    private fun SessionLyrics?.info() = Json.parseToJsonElement(
        colorOsLyricInfo("Test", "Singer", "42", "com.melox.player"),
    ).jsonObject

    private val solo = LyricsDocument(
        listOf(
            LyricLine("main", 1_000, 2_400, null, listOf(LyricWord(1_000, 2_400, "A", false)), null),
            LyricLine("main", 3_000, 4_000, null, listOf(
                LyricWord(3_000, 3_500, "B", false), LyricWord(3_500, 4_000, "C", false),
            ), "乙"),
            LyricLine("main", 8_000, 9_000, null, listOf(LyricWord(8_000, 9_000, "D", false)), null),
        ),
        LyricsFormat.YRC, LyricsSource.EMBEDDED,
    )

    @Test
    fun advancesOnlyColorOsRowTagsAndKeepsWordsOnTheAudioTimeline() {
        val original = "[00:01.000]A\n[00:03.000]BC\n[00:08.000]D\n"
        val normal = solo.sessionLyrics(true)!!
        assertEquals(original, normal.info()["lyric"]!!.jsonPrimitive.content)
        assertEquals("[00:03.000]乙\n", normal.translationLyric)
        assertEquals(SessionLyrics(original), solo.sessionLyrics(false, advance = true))

        val advanced = solo.sessionLyrics(true, advance = true)!!
        assertEquals(original, advanced.lineLrc)
        val info = advanced.info()
        assertEquals("[00:01.000]A\n[00:02.400]BC\n[00:06.000]D\n", info["lyric"]!!.jsonPrimitive.content)
        assertEquals(
            "[00:01.000]<00:01.000>A<00:02.400>\n" +
                "[00:02.400]<00:03.000>B<00:03.500>C<00:04.000>\n" +
                "[00:06.000]<00:08.000>D<00:09.000>\n",
            info["rawLyric"]!!.jsonPrimitive.content,
        )
        assertEquals("[00:02.400]乙\n", info["translationLyric"]!!.jsonPrimitive.content)
    }

    @Test
    fun leavesExistingLeadInsPlainRowsAndTtmlVocalsAlone() {
        val mixed = solo.copy(lines = listOf(
            solo.lines.first(),
            solo.lines[1].copy(startTimeMs = 2_800),
            LyricLine("main", 8_000, 9_000, "D", emptyList(), null),
        ))
        val backing = parse(duet.replace("ttm:agent=\"v2\"", "ttm:agent=\"v1\""))
        assertFalse(backing.isDuet)
        assertTrue(backing.lines.any { it.isBackground })
        for (document in listOf(mixed, parse(duet), backing, parse("[00:01.000]A\n[00:03.000]B"))) {
            assertEquals(document.sessionLyrics(true), document.sessionLyrics(true, advance = true))
        }
    }

    @Test
    fun restoresOriginalRowAndTranslationTimesWhenWordsExceedBudget() {
        val dense = solo.lines.last().copy(
            endTimeMs = 22_000,
            words = List(14_000) { LyricWord(8_000L + it, 8_001L + it, "x", false) },
        )
        val document = solo.copy(lines = solo.lines.take(2) + dense)
        val payload = document.sessionLyrics(true, advance = true)!!
        assertNull(payload.rawLyric)
        assertEquals(payload.lineLrc, payload.info()["lyric"]!!.jsonPrimitive.content)
        assertEquals("[00:03.000]乙\n", payload.translationLyric)
    }

    @Test
    fun publishesOriginalDuetAndNestedVocalsAlongsideAbsoluteWordTimes() {
        val document = parse(duet)
        assertTrue(document.isDuet)
        assertTrue(document.lines.any { it.isBackground })
        val info = document.sessionLyrics(true, LyricsTranslationLanguage.CHINESE).info()
        assertEquals("[00:01.250]Blue tile\n[00:03.000]白墙\n", info["lyric"]!!.jsonPrimitive.content)
        assertEquals(
            "[00:01.250]<00:01.250>Blue <00:01.700>tile<00:02.400>\n" +
                "[00:03.000]<00:03.000>白<00:03.500>墙<00:04.000>\n",
            info["rawLyric"]!!.jsonPrimitive.content,
        )
        assertEquals("[00:01.250]蓝砖\n", info["translationLyric"]!!.jsonPrimitive.content)
        val ttml = info["ttml"]!!.jsonPrimitive.content
        assertTrue("x-bg" in ttml && "Echo" in ttml && "ttm:agent=\"v2\"" in ttml)
        assertFalse('\n' in ttml)
        assertEquals(document.lines.map { it.displayText }, parse(ttml).lines.map { it.displayText })
    }

    @Test
    fun sameTrackPublishesNewAutoTranslationOnlyWhenLanguageChanges() {
        val source = LyricsRequest("42", "content://music/42", null, null, 4_000)
        val line = LyricLine("main", 1_000, 2_000, "青", emptyList(), null,
            translations = listOf(LyricAuxiliaryText("蓝色", "zh"), LyricAuxiliaryText("Blue", "en")))
        val document = LyricsDocument(listOf(line), LyricsFormat.LRC, LyricsSource.EMBEDDED)
        val updates = listOf("zh-CN", "en", "en", "zh-CN")
            .map { SessionLyricsRequest(source, it, LyricsTranslationLanguage.AUTO, false) }
            .let { requests -> requests.filterIndexed { i, request -> request != requests.getOrNull(i - 1) } }
            .map { it.render(document).info() }
        assertEquals(listOf("蓝色", "Blue", "蓝色").map { "[00:01.000]$it\n" },
            updates.map { it["translationLyric"]!!.jsonPrimitive.content })
        assertTrue(updates.all { it["lyric"]!!.jsonPrimitive.content == "[00:01.000]青\n" })
    }

    @Test
    fun translationFollowsLanguageAndNeverSubstitutesRomanizationOrSource() {
        val line = LyricLine("main", 61_234, 63_000, "Test", emptyList(), null,
            translations = listOf(LyricAuxiliaryText("测试", "zh"), LyricAuxiliaryText("Test", "en")),
            romanizations = listOf(LyricAuxiliaryText("ceshi")))
        val document = LyricsDocument(listOf(line), LyricsFormat.LRC, LyricsSource.EMBEDDED)
        val zh = document.sessionLyrics(true, LyricsTranslationLanguage.AUTO, "zh-CN")!!
        assertEquals("[01:01.234]测试\n", zh.translationLyric)
        assertNull(zh.rawLyric)
        assertNull(document.sessionLyrics(true, LyricsTranslationLanguage.ENGLISH)?.translationLyric)
    }

    @Test
    fun lineOnlyAndUnavailableLyricsOmitOptionalFields() {
        val plain = parse("[00:00.120]Label").sessionLyrics(true)!!
        assertEquals(SessionLyrics("[00:00.120]Label\n"), plain)
        assertEquals("true", null.info()["noLyric"].toString())
        assertFalse("lyric" in null.info())
        val nonColorOs = parse(duet).sessionLyrics(false)!!
        assertEquals(SessionLyrics(nonColorOs.lineLrc), nonColorOs)
    }

    @Test
    fun badTimingFallsBackPerLineWhileValidWordsRemainTimed() {
        val bad = LyricLine("main", 10, 20, null, listOf(
            LyricWord(14, 17, "a", false), LyricWord(11, 15, "b", false),
        ), null)
        val good = bad.copy(startTimeMs = 21, endTimeMs = 32,
            words = listOf(LyricWord(21, 32, "c", false)))
        val document = LyricsDocument(listOf(bad, good), LyricsFormat.YRC, LyricsSource.EMBEDDED)
        assertEquals("[00:00.010]ab\n[00:00.021]<00:00.021>c<00:00.032>\n",
            document.sessionLyrics(true)?.rawLyric)
    }

    @Test
    fun oversizedOrOffsetTtmlKeepsTheOtherFields() {
        for (source in listOf(
            duet.replace("<body>", "<body lyricOffset=\"500\">"),
            duet.replace("<body>", "<body><!--${"z".repeat(165_000)}-->"),
        )) {
            val payload = parse(source).sessionLyrics(true)!!
            assertNull(payload.ttml)
            assertTrue(payload.rawLyric!!.contains("Blue"))
            assertFalse(payload.rawLyric.contains("Echo"))
            assertTrue(payload.translationLyric!!.contains("蓝砖"))
        }
    }
}
