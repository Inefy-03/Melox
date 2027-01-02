package com.melox.player

import android.Manifest
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.LocaleManagerCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.melox.player.data.repository.SettingsRepository
import com.melox.player.model.BottomBarStyle
import com.melox.player.model.BottomBarTab
import com.melox.player.model.CoverShape
import com.melox.player.model.LyricAnimationMode
import com.melox.player.model.NavigationStyleOptions
import com.melox.player.model.NavigationTransitionStyle
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.model.ThemeMode
import com.melox.player.ui.locale.AppLanguage
import com.melox.player.ui.locale.localeContext
import com.melox.player.ui.component.library.extractArtworkColor
import com.melox.player.widget.XiaomiWidgetAppearance
import com.melox.player.widget.playbackPalette
import com.melox.player.widget.resolveXiaomiWidgetDark
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MeloxInstrumentedTest {
    @Test
    fun blurredWidgetUsesClassicDarkPaletteEvenWithLightArtwork() {
        val appearance = XiaomiWidgetAppearance(backgroundStyle = PlaybackBackgroundStyle.BLURRED_ARTWORK)
        val cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.YELLOW) }
        try {
            val seed = requireNotNull(cover.extractArtworkColor())
            val dark = resolveXiaomiWidgetDark(appearance, cover, hasTrack = true, systemDark = false)
            val colors = appearance.playbackPalette(dark, seed, hasItem = true) { null }
            assertEquals(appearance.palette.containerColors(seed, dark = true).foreground.toArgb(), colors.title)
        } finally {
            cover.recycle()
        }
    }

    @Test
    fun changingLanguageResolvesNewStringsWithoutChangingWindowConfiguration() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val initial = activity.resources.configuration.locales
                val choices = listOf(
                    AppLanguage.ENGLISH to "Language",
                    AppLanguage.JAPANESE to "言語",
                    AppLanguage.KOREAN to "언어",
                    AppLanguage.INDONESIAN to "Bahasa",
                    AppLanguage.GERMAN to "Sprache",
                    AppLanguage.SPANISH to "Idioma",
                    AppLanguage.FRENCH to "Langue",
                    AppLanguage.BRAZILIAN_PORTUGUESE to "Idioma",
                    AppLanguage.VIETNAMESE to "Ngôn ngữ",
                    AppLanguage.TURKISH to "Dil",
                    AppLanguage.RUSSIAN to "Язык",
                )
                for ((language, title) in choices) {
                    val localized = localeContext(activity, language)
                    assertEquals(title, localized.getString(R.string.language_title))
                    assertEquals(initial, activity.resources.configuration.locales)
                }
                val systemLocales = LocaleManagerCompat.getSystemLocales(activity)
                val expected = activity.createConfigurationContext(Configuration().apply {
                    setLocales(android.os.LocaleList.forLanguageTags(systemLocales.toLanguageTags()))
                }).getString(R.string.language_title)
                val other = choices.first { it.second != expected }
                val overridden = localeContext(activity, other.first)
                assertEquals(other.second, overridden.getString(R.string.language_title))
                val restored = localeContext(overridden, AppLanguage.FOLLOW_SYSTEM)
                assertEquals(expected, restored.getString(R.string.language_title))
                assertEquals(initial, activity.resources.configuration.locales)
            }
        }
    }

    @Test
    fun packageSupportsUpdatesAndUsesExpectedApplicationId() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS,
        )

        assertEquals(BuildConfig.APPLICATION_ID, context.packageName)
        val permissions = packageInfo.requestedPermissions.orEmpty()
        assertTrue(Manifest.permission.INTERNET in permissions)
        assertTrue(Manifest.permission.REQUEST_INSTALL_PACKAGES in permissions)
        assertFalse(
            packageInfo.requestedPermissions
                .orEmpty()
                .contains(Manifest.permission.ACCESS_NETWORK_STATE),
        )
    }

    @Test
    fun settingsRoundTripThroughDataStore() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = SettingsRepository(context)
        val original = repository.loadSettings()
        try {
            repository.setThemeMode(ThemeMode.DARK)
            repository.setDynamicColorEnabled(true)
            repository.setCustomBackgroundEnabled(false)
            repository.setShowSongListArtwork(false)
            repository.setAllowRectangularSongListArtwork(false)
            repository.setCircularArtwork(true)
            repository.setShowSongListFileName(true)
            repository.setBlurEnabled(false)
            repository.setBottomBarStyle(BottomBarStyle.LIQUID_GLASS)
            repository.setSmallPlayerBar(BottomBarStyle.LIQUID_GLASS, false)
            repository.setHideBottomBarOnSecondary(BottomBarStyle.LIQUID_GLASS, true)
            repository.setBottomBarStyle(BottomBarStyle.NORMAL)
            repository.setSmallPlayerBar(BottomBarStyle.NORMAL, true)
            repository.setHideBottomBarOnSecondary(BottomBarStyle.NORMAL, false)
            repository.setBottomBarStyle(BottomBarStyle.GLASS)
            repository.setHideBottomBarOnSecondary(BottomBarStyle.GLASS, true)
            repository.setBottomBarStyle(BottomBarStyle.LIQUID_GLASS)
            repository.setBottomBarOrder(
                listOf(
                    BottomBarTab.SONGS,
                    BottomBarTab.LIBRARY,
                    BottomBarTab.PLAYLISTS,
                    BottomBarTab.HOME,
                    BottomBarTab.SETTINGS,
                ),
            )
            repository.setBottomBarItemCount(2)
            repository.setSettingsEntryPage(BottomBarTab.SONGS)
            for (count in 2..5) {
                repository.setBottomBarItemCount(count)
                assertEquals(count, repository.loadSettings().bottomBarItemCount)
            }
            repository.setBottomBarItemCount(2)
            repository.setPredictiveBackEnabled(true)
            repository.setNavigationTransitionStyle(NavigationTransitionStyle.AOSP)

            val restored = repository.loadSettings()
            assertEquals(ThemeMode.DARK, restored.themeMode)
            assertEquals(true, restored.dynamicColorEnabled)
            assertEquals(false, restored.customBackgroundEnabled)
            assertEquals(original.customBackgroundId, restored.customBackgroundId)
            assertEquals(original.customBackgroundBlurPercent, restored.customBackgroundBlurPercent)
            assertEquals(original.customBackgroundDimPercent, restored.customBackgroundDimPercent)
            assertEquals(original.customBackgroundCardBlurPercent, restored.customBackgroundCardBlurPercent)
            assertEquals(original.customBackgroundCardOpacityPercent, restored.customBackgroundCardOpacityPercent)
            assertEquals(false, restored.showSongListArtwork)
            assertEquals(false, restored.allowRectangularSongListArtwork)
            assertEquals(true, restored.circularArtwork)
            assertEquals(true, restored.showSongListFileName)
            assertEquals(false, restored.blurEnabled)
            assertEquals(BottomBarStyle.LIQUID_GLASS, restored.bottomBarStyle)
            assertEquals(NavigationStyleOptions(false, true), restored.navigationOptionsFor(BottomBarStyle.LIQUID_GLASS))
            assertEquals(NavigationStyleOptions(true, false), restored.navigationOptionsFor(BottomBarStyle.NORMAL))
            assertEquals(NavigationStyleOptions(false, true), restored.navigationOptionsFor(BottomBarStyle.GLASS))
            assertEquals(2, restored.bottomBarItemCount)
            assertEquals(BottomBarTab.SONGS, restored.settingsEntryPage)
            assertEquals(true, restored.predictiveBackEnabled)
            assertEquals(
                NavigationTransitionStyle.AOSP,
                restored.navigationTransitionStyle,
            )
            for (shape in CoverShape.entries) {
                repository.setCoverShape(shape)
                val shaped = repository.loadSettings()
                assertEquals(shape, shaped.coverShape)
                assertEquals(shape == CoverShape.CIRCLE, shaped.circularArtwork)
            }
        } finally {
            repository.setThemeMode(original.themeMode)
            repository.setDynamicColorEnabled(original.dynamicColorEnabled)
            repository.setCustomBackgroundEnabled(original.customBackgroundEnabled)
            repository.setShowSongListArtwork(original.showSongListArtwork)
            repository.setAllowRectangularSongListArtwork(original.allowRectangularSongListArtwork)
            repository.setCoverShape(original.coverShape)
            repository.setShowSongListFileName(original.showSongListFileName)
            repository.setBlurEnabled(original.blurEnabled)
            repository.setBottomBarStyle(original.bottomBarStyle)
            for (style in listOf(BottomBarStyle.GLASS, BottomBarStyle.NORMAL, BottomBarStyle.LIQUID_GLASS)) {
                val options = original.navigationOptionsFor(style)
                repository.setSmallPlayerBar(style, options.smallPlayerBar)
                repository.setHideBottomBarOnSecondary(style, options.hideBottomBarOnSecondary)
            }
            repository.setBottomBarOrder(original.bottomBarOrder)
            repository.setBottomBarItemCount(original.bottomBarItemCount)
            repository.setSettingsEntryPage(original.settingsEntryPage)
            repository.setPredictiveBackEnabled(original.predictiveBackEnabled)
            repository.setNavigationTransitionStyle(original.navigationTransitionStyle)
        }
    }

    @Test
    fun audioFocusPreferencesPersistIndependently() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = SettingsRepository(context)
        val original = repository.loadSettings()
        try {
            for (enabled in listOf(false, true)) {
                for (behavior in com.melox.player.model.TransientAudioFocusBehavior.entries) {
                    repository.setAudioFocusEnabled(enabled)
                    repository.setTransientAudioFocusBehavior(behavior)
                    val restored = SettingsRepository(context).loadSettings()
                    assertEquals(enabled, restored.audioFocusEnabled)
                    assertEquals(behavior, restored.transientAudioFocusBehavior)
                    assertEquals(original.highPrecisionOutput, restored.highPrecisionOutput)
                }
            }
        } finally {
            repository.setAudioFocusEnabled(original.audioFocusEnabled)
            repository.setTransientAudioFocusBehavior(original.transientAudioFocusBehavior)
        }
    }

    @Test
    fun playbackBehaviorPreferencesPersistIndependently() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = SettingsRepository(context)
        val original = repository.loadSettings()
        try {
            for (autoPlay in listOf(false, true)) {
                for (terminate in listOf(false, true)) {
                    repository.setAutoPlayOnStart(autoPlay)
                    repository.setTerminateOnTaskRemoved(terminate)
                    val restored = SettingsRepository(context).loadSettings()
                    assertEquals(autoPlay, restored.autoPlayOnStart)
                    assertEquals(terminate, restored.terminateOnTaskRemoved)
                    assertEquals(original.playbackPauseFade, restored.playbackPauseFade)
                }
            }
        } finally {
            repository.setAutoPlayOnStart(original.autoPlayOnStart)
            repository.setTerminateOnTaskRemoved(original.terminateOnTaskRemoved)
        }
    }

    @Test
    fun immersiveAndStatusBarPreferencesPersistIndependently() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = SettingsRepository(context)
        val original = repository.loadSettings()
        try {
            repository.setHideControlsOnLyrics(true)
            repository.setHideStatusBar(true)
            repository.setImmersiveMode(true)
            repository.setImmersiveMode(false)
            val afterImmersion = SettingsRepository(context).loadSettings()
            assertEquals(false, afterImmersion.immersiveMode)
            assertEquals(true, afterImmersion.hideStatusBar)
            assertEquals(true, afterImmersion.statusBarHidden)
            assertEquals(true, afterImmersion.hideControlsOnLyrics)

            repository.setImmersiveMode(true)
            repository.setHideStatusBar(false)
            val afterStatusBar = SettingsRepository(context).loadSettings()
            assertEquals(true, afterStatusBar.immersiveMode)
            assertEquals(false, afterStatusBar.hideStatusBar)
            assertEquals(true, afterStatusBar.statusBarHidden)

            repository.setImmersiveMode(false)
            assertEquals(false, SettingsRepository(context).loadSettings().statusBarHidden)
        } finally {
            repository.setImmersiveMode(original.immersiveMode)
            repository.setHideStatusBar(original.hideStatusBar)
            repository.setHideControlsOnLyrics(original.hideControlsOnLyrics)
        }
    }

    @Test
    fun lyricAnimationModesPersistAndPreserveOtherLyricSettings() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = SettingsRepository(context)
        val original = repository.loadSettings()
        try {
            for (mode in LyricAnimationMode.entries) {
                repository.setLyricAnimationMode(mode)
                val restored = SettingsRepository(context).loadSettings()
                assertEquals(mode, restored.lyricAnimationMode)
                assertEquals(original.lyricFontScale, restored.lyricFontScale, 0f)
                assertEquals(original.lyricFontWeight, restored.lyricFontWeight)
                assertEquals(original.showLyricsTranslation, restored.showLyricsTranslation)
            }
        } finally {
            repository.setLyricAnimationMode(original.lyricAnimationMode)
        }
    }

    @Test
    fun translationLanguagePersistsIndependentlyOfCaptionVisibility() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = SettingsRepository(context)
        val original = repository.loadSettings()
        try {
            for (language in com.melox.player.model.LyricsTranslationLanguage.entries) {
                repository.setLyricsTranslationLanguage(language)
                val restored = SettingsRepository(context).loadSettings()
                assertEquals(language, restored.lyricsTranslationLanguage)
                assertEquals(original.showLyricsTranslation, restored.showLyricsTranslation)
                assertEquals(original.showLyricsRomanization, restored.showLyricsRomanization)
            }
        } finally {
            repository.setLyricsTranslationLanguage(original.lyricsTranslationLanguage)
        }
    }

    @Test
    fun romanizationVisibilityPersistsIndependentlyOfTranslation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = SettingsRepository(context)
        val original = repository.loadSettings()
        try {
            for (romanization in listOf(true, false)) {
                for (translation in listOf(true, false)) {
                    repository.setShowLyricsRomanization(romanization)
                    repository.setShowLyricsTranslation(translation)
                    val restored = SettingsRepository(context).loadSettings()
                    assertEquals(romanization, restored.showLyricsRomanization)
                    assertEquals(translation, restored.showLyricsTranslation)
                }
            }
        } finally {
            repository.setShowLyricsRomanization(original.showLyricsRomanization)
            repository.setShowLyricsTranslation(original.showLyricsTranslation)
        }
    }

    @Test
    fun cardBlurSettingPersistsIndependentlyAndClampsBounds() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = SettingsRepository(context)
        val original = repository.loadSettings()
        try {
            for ((requested, expected) in listOf(-1 to 0, 50 to 50, 101 to 100)) {
                repository.setCustomBackgroundCardBlurPercent(requested)
                val restored = SettingsRepository(context).loadSettings()
                assertEquals(expected, restored.customBackgroundCardBlurPercent)
                assertEquals(original.customBackgroundBlurPercent, restored.customBackgroundBlurPercent)
                assertEquals(original.customBackgroundDimPercent, restored.customBackgroundDimPercent)
                assertEquals(original.blurEnabled, restored.blurEnabled)
            }
        } finally {
            repository.setCustomBackgroundCardBlurPercent(original.customBackgroundCardBlurPercent)
        }
    }

    @Test
    fun wallpaperDimmingSettingStopsAtNinetyPercentAndPreservesOtherSettings() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = SettingsRepository(context)
        val original = repository.loadSettings()
        try {
            for ((requested, expected) in listOf(-1 to 0, 90 to 90, 91 to 90, 100 to 90)) {
                repository.setCustomBackgroundDimPercent(requested)
                val restored = SettingsRepository(context).loadSettings()
                assertEquals(expected, restored.customBackgroundDimPercent)
                assertEquals(original.customBackgroundBlurPercent, restored.customBackgroundBlurPercent)
                assertEquals(original.customBackgroundCardBlurPercent, restored.customBackgroundCardBlurPercent)
                assertEquals(original.customBackgroundCardOpacityPercent, restored.customBackgroundCardOpacityPercent)
                assertEquals(original.blurEnabled, restored.blurEnabled)
            }
        } finally {
            repository.setCustomBackgroundDimPercent(original.customBackgroundDimPercent)
        }
    }

    @Test
    fun cardOpacitySettingPersistsWithoutChangingBlurOrOtherBackgroundSettings() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repository = SettingsRepository(context)
        val original = repository.loadSettings()
        try {
            for ((requested, expected) in listOf(-1 to 0, 80 to 80, 81 to 80, 101 to 80)) {
                repository.setCustomBackgroundCardOpacityPercent(requested)
                val restored = SettingsRepository(context).loadSettings()
                assertEquals(expected, restored.customBackgroundCardOpacityPercent)
                assertEquals(original.customBackgroundCardBlurPercent, restored.customBackgroundCardBlurPercent)
                assertEquals(original.customBackgroundBlurPercent, restored.customBackgroundBlurPercent)
                assertEquals(original.customBackgroundDimPercent, restored.customBackgroundDimPercent)
                assertEquals(original.blurEnabled, restored.blurEnabled)
            }
        } finally {
            repository.setCustomBackgroundCardOpacityPercent(original.customBackgroundCardOpacityPercent)
        }
    }

    @Test
    fun mainActivityCreatesWithoutCrashing() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertFalse(activity.isFinishing)
            }
        }
    }

    @Test
    fun mainActivityHandlesUiAndWindowChangesInPlace() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        @Suppress("DEPRECATION")
        val activityInfo = context.packageManager.getActivityInfo(
            ComponentName(context, MainActivity::class.java),
            0,
        )

        assertEquals(
            ActivityInfo.CONFIG_LOCALE,
            activityInfo.configChanges and ActivityInfo.CONFIG_LOCALE,
        )
        assertEquals(
            ActivityInfo.CONFIG_LAYOUT_DIRECTION,
            activityInfo.configChanges and ActivityInfo.CONFIG_LAYOUT_DIRECTION,
        )
        assertEquals(
            ActivityInfo.CONFIG_ORIENTATION,
            activityInfo.configChanges and ActivityInfo.CONFIG_ORIENTATION,
        )
        assertEquals(
            ActivityInfo.CONFIG_SCREEN_SIZE,
            activityInfo.configChanges and ActivityInfo.CONFIG_SCREEN_SIZE,
        )
    }
}
