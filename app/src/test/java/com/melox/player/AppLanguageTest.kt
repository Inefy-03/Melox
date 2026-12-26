package com.melox.player

import com.melox.player.ui.locale.AppLanguage
import com.melox.player.ui.locale.appLanguageForLocale
import com.melox.player.ui.locale.languagePreferenceLabel
import com.melox.player.ui.locale.orderedLanguagePreferences
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class AppLanguageTest {
    @Test
    fun supportedLanguageTagsResolveToTheirSelections() {
        for (language in AppLanguage.entries.filter { it != AppLanguage.FOLLOW_SYSTEM }) {
            assertEquals(language, appLanguageForLocale(Locale.forLanguageTag(language.languageTag)))
        }
        assertEquals(AppLanguage.TRADITIONAL_CHINESE, appLanguageForLocale(Locale.forLanguageTag("zh-HK")))
        assertEquals(AppLanguage.SIMPLIFIED_CHINESE, appLanguageForLocale(Locale.forLanguageTag("zh-SG")))
        assertEquals(AppLanguage.FOLLOW_SYSTEM, appLanguageForLocale(null))
        assertEquals(AppLanguage.FOLLOW_SYSTEM, appLanguageForLocale(Locale.forLanguageTag("it-IT")))
        assertEquals(AppLanguage.FOLLOW_SYSTEM, appLanguageForLocale(Locale.forLanguageTag("pt-PT")))
    }

    @Test
    fun languageNamesFollowTheSelectedLanguageOrUseTheirNativeNames() {
        assertEquals("Deutsch", languagePreferenceLabel(AppLanguage.GERMAN, AppLanguage.FOLLOW_SYSTEM, "Deutsch"))
        assertEquals("German", languagePreferenceLabel(AppLanguage.GERMAN, AppLanguage.ENGLISH, "Deutsch"))
        assertEquals("Inglés", languagePreferenceLabel(AppLanguage.ENGLISH, AppLanguage.SPANISH, "English").replaceFirstChar { it.titlecase(Locale.forLanguageTag("es")) })
        assertEquals("Follow system", languagePreferenceLabel(AppLanguage.FOLLOW_SYSTEM, AppLanguage.ENGLISH, "Follow system"))
    }

    @Test
    fun preferredLanguagesStayFirstAndRemainingLabelsSortInTheDisplayedLanguage() {
        val choices = listOf(
            AppLanguage.SPANISH to "Español",
            AppLanguage.KOREAN to "한국어",
            AppLanguage.GERMAN to "Deutsch",
            AppLanguage.FOLLOW_SYSTEM to "Follow system",
            AppLanguage.SIMPLIFIED_CHINESE to "中文（简体）",
            AppLanguage.TRADITIONAL_CHINESE to "中文（繁體）",
            AppLanguage.ENGLISH to "English",
            AppLanguage.JAPANESE to "日本語",
            AppLanguage.INDONESIAN to "Bahasa Indonesia",
        )
        val pinned = listOf(
            AppLanguage.FOLLOW_SYSTEM, AppLanguage.SIMPLIFIED_CHINESE,
            AppLanguage.TRADITIONAL_CHINESE, AppLanguage.ENGLISH, AppLanguage.JAPANESE, AppLanguage.KOREAN,
        )
        val following = orderedLanguagePreferences(choices, AppLanguage.FOLLOW_SYSTEM, Locale.ENGLISH)
        assertEquals(pinned, following.take(pinned.size).map { it.first })
        assertEquals(listOf("Bahasa Indonesia", "Deutsch", "Español"), following.drop(pinned.size).map { it.second })

        val english = orderedLanguagePreferences(choices, AppLanguage.ENGLISH, Locale.ENGLISH)
        assertEquals(pinned, english.take(pinned.size).map { it.first })
        assertEquals(listOf("German", "Indonesian", "Spanish"), english.drop(pinned.size).map { it.second })
    }

    @Test
    fun translatedResourcesAreCompleteAndPreserveFormatArguments() {
        val base = resources("values")
        val expected = base.filterValues { it.getAttribute("translatable") != "false" }
        val directories = listOf(
            "values-zh-rCN", "values-b+zh+Hant", "values-ja", "values-vi",
            "values-ko", "values-in", "values-de", "values-es", "values-fr",
            "values-pt-rBR", "values-tr", "values-ru",
        )
        for (directory in directories) {
            val actual = resources(directory)
            assertTrue("$directory is missing ${expected.keys - actual.keys}", actual.keys.containsAll(expected.keys))
            for ((name, reference) in expected) {
                val translated = actual.getValue(name)
                assertEquals("$directory/$name has a different resource type", reference.tagName, translated.tagName)
                if (reference.tagName == "plurals") {
                    val expectedArgs = arguments(pluralItems(reference).last().textContent)
                    val items = pluralItems(translated)
                    val requiredQuantities = when (directory) {
                        "values-tr" -> setOf("one", "other")
                        "values-ru" -> setOf("one", "few", "many", "other")
                        else -> setOf("other")
                    }
                    val actualQuantities = items.map { it.getAttribute("quantity") }.toSet()
                    assertTrue("$directory/$name needs $requiredQuantities", actualQuantities.containsAll(requiredQuantities))
                    for (item in items) {
                        assertEquals("$directory/$name/${item.getAttribute("quantity")}", expectedArgs, arguments(item.textContent))
                    }
                } else {
                    assertFalse("$directory/$name is empty", translated.textContent.isBlank())
                    assertEquals("$directory/$name", arguments(reference.textContent), arguments(translated.textContent))
                }
            }
        }
    }

    private fun resources(directory: String): Map<String, Element> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/$directory/strings.xml")).documentElement
        val children = root.childNodes
        return (0 until children.length).mapNotNull { children.item(it) as? Element }
            .associateBy { it.getAttribute("name") }
    }

    private fun pluralItems(element: Element): List<Element> {
        val items = element.childNodes
        return (0 until items.length).mapNotNull { items.item(it) as? Element }
    }

    private fun arguments(value: String): List<String> =
        Regex("""%(?:\d+\${'$'})?[-+# 0,(]*\d*(?:\.\d+)?[a-zA-Z]|%%""")
            .findAll(value).map { it.value }.sorted().toList()
}
