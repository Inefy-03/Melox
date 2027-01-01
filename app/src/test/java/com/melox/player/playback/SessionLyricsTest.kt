package com.melox.player.playback

import com.melox.player.data.lyrics.LyricsParser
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
