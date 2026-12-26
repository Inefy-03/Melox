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
import java.util.Locale

enum class AppLanguage(val languageTag: String) {
    FOLLOW_SYSTEM(""),
    SIMPLIFIED_CHINESE("zh-CN"),
    TRADITIONAL_CHINESE("zh-Hant"),
    ENGLISH("en"),
    JAPANESE("ja"),
    VIETNAMESE("vi"),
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
    }) ?: return AppLanguage.FOLLOW_SYSTEM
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
        "vi" -> AppLanguage.VIETNAMESE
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
