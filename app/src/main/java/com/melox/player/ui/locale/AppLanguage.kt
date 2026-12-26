package com.melox.player.ui.locale

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.view.ContextThemeWrapper
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.LocaleListCompat
import java.text.Collator
import java.util.Locale

enum class AppLanguage(val languageTag: String) {
    FOLLOW_SYSTEM(""),
    SIMPLIFIED_CHINESE("zh-CN"),
    TRADITIONAL_CHINESE("zh-Hant"),
    ENGLISH("en"),
    JAPANESE("ja"),
    KOREAN("ko"),
    INDONESIAN("id"),
    GERMAN("de"),
    SPANISH("es"),
    FRENCH("fr"),
    BRAZILIAN_PORTUGUESE("pt-BR"),
    VIETNAMESE("vi"),
    TURKISH("tr"),
    RUSSIAN("ru"),
}

internal fun AppLanguage.displayNameIn(displayLanguage: AppLanguage): String {
    require(this != AppLanguage.FOLLOW_SYSTEM && displayLanguage != AppLanguage.FOLLOW_SYSTEM)
    val displayTag = when (this) {
        AppLanguage.SIMPLIFIED_CHINESE -> "zh-Hans"
        else -> languageTag
    }
    return Locale.forLanguageTag(displayTag).getDisplayName(Locale.forLanguageTag(displayLanguage.languageTag))
}

internal fun languagePreferenceLabel(
    language: AppLanguage,
    selection: AppLanguage,
    nativeName: String,
): String = if (language == AppLanguage.FOLLOW_SYSTEM || selection == AppLanguage.FOLLOW_SYSTEM) {
    nativeName
} else {
    language.displayNameIn(selection)
}

internal fun orderedLanguagePreferences(
    languages: List<Pair<AppLanguage, String>>,
    selection: AppLanguage,
    systemLocale: Locale,
): List<Pair<AppLanguage, String>> {
    val pinned = listOf(
        AppLanguage.FOLLOW_SYSTEM,
        AppLanguage.SIMPLIFIED_CHINESE,
        AppLanguage.TRADITIONAL_CHINESE,
        AppLanguage.ENGLISH,
        AppLanguage.JAPANESE,
        AppLanguage.KOREAN,
    )
    val labels = languages.map { (language, nativeName) ->
        language to languagePreferenceLabel(language, selection, nativeName)
    }
    val displayLocale = if (selection == AppLanguage.FOLLOW_SYSTEM) {
        systemLocale
    } else {
        Locale.forLanguageTag(selection.languageTag)
    }
    val collator = Collator.getInstance(displayLocale)
    return labels.filter { it.first in pinned }.sortedBy { pinned.indexOf(it.first) } +
        labels.filterNot { it.first in pinned }.sortedWith { first, second ->
            collator.compare(first.second, second.second)
        }
}

// Changing the platform locale can redraw the whole window. Only commit it once hidden.
internal var foregroundLanguage by mutableStateOf<AppLanguage?>(null)
    private set

internal fun selectAppLanguage(language: AppLanguage) {
    foregroundLanguage = language
}

internal fun localeContext(context: Context, language: AppLanguage?): Context {
    if (language == null) return context
    // Process resources can still include the previously committed app override.
    val system = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.getSystemService(LocaleManager::class.java).systemLocales
    } else {
        Resources.getSystem().configuration.locales
    }
    val locales = if (language == AppLanguage.FOLLOW_SYSTEM) {
        system
    } else {
        val preferred = Locale.forLanguageTag(language.languageTag)
        val fallback = List(system.size()) { system[it] }.filterNot { it == preferred }
        LocaleList(preferred, *fallback.toTypedArray())
    }
    return ContextThemeWrapper(context, context.theme).apply {
        applyOverrideConfiguration(Configuration().apply { setLocales(locales) })
    }
}

fun currentAppLanguage(context: Context): AppLanguage {
    foregroundLanguage?.let { return it }
    val locale = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.getSystemService(LocaleManager::class.java)
            .applicationLocales
            .takeUnless(LocaleList::isEmpty)
            ?.get(0)
    } else {
        AppCompatDelegate.getApplicationLocales()
            .takeUnless(LocaleListCompat::isEmpty)
            ?.get(0)
    })
    return appLanguageForLocale(locale)
}

internal fun appLanguageForLocale(locale: Locale?): AppLanguage {
    if (locale == null) return AppLanguage.FOLLOW_SYSTEM
    return when (locale.language) {
        "zh" -> when (locale.script) {
            "Hant" -> AppLanguage.TRADITIONAL_CHINESE
            "" -> when (locale.country) {
                "TW", "HK", "MO" -> AppLanguage.TRADITIONAL_CHINESE
                else -> AppLanguage.SIMPLIFIED_CHINESE
            }
            else -> AppLanguage.SIMPLIFIED_CHINESE
        }
        "en" -> AppLanguage.ENGLISH
        "ja" -> AppLanguage.JAPANESE
        "ko" -> AppLanguage.KOREAN
        "id", "in" -> AppLanguage.INDONESIAN
        "de" -> AppLanguage.GERMAN
        "es" -> AppLanguage.SPANISH
        "fr" -> AppLanguage.FRENCH
        "pt" -> if (locale.country.isEmpty() || locale.country == "BR") {
            AppLanguage.BRAZILIAN_PORTUGUESE
        } else {
            AppLanguage.FOLLOW_SYSTEM
        }
        "vi" -> AppLanguage.VIETNAMESE
        "tr" -> AppLanguage.TURKISH
        "ru" -> AppLanguage.RUSSIAN
        else -> AppLanguage.FOLLOW_SYSTEM
    }
}

fun setAppLanguage(context: Context, language: AppLanguage) {
    foregroundLanguage = null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.getSystemService(LocaleManager::class.java).applicationLocales =
            when (language) {
                AppLanguage.FOLLOW_SYSTEM -> LocaleList.getEmptyLocaleList()
                else -> LocaleList.forLanguageTags(language.languageTag)
            }
    } else {
        AppCompatDelegate.setApplicationLocales(
            when (language) {
                AppLanguage.FOLLOW_SYSTEM -> LocaleListCompat.getEmptyLocaleList()
                else -> LocaleListCompat.forLanguageTags(language.languageTag)
            },
        )
    }
}
