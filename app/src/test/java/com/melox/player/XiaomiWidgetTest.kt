package com.melox.player

import com.melox.player.model.AppSettings
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.model.PlaybackColorStyle
import com.melox.player.model.ThemeMode
import com.melox.player.widget.PlaybackWidgetVariant
import com.melox.player.widget.XiaomiCompactPlaybackWidgetProvider
import com.melox.player.widget.XiaomiDynamicBarCoverPlaybackWidgetProvider
import com.melox.player.widget.XiaomiDynamicBarTitlePlaybackWidgetProvider
import com.melox.player.widget.XiaomiDynamicCompactPlaybackWidgetProvider
import com.melox.player.widget.XiaomiDynamicWidePlaybackWidgetProvider
import com.melox.player.widget.XiaomiWidePlaybackWidgetProvider
import com.melox.player.widget.XiaomiWidgetAppearance
import com.melox.player.widget.awaitWidgetRenders
import com.melox.player.widget.resolveXiaomiWidgetDark
import com.melox.player.widget.widgetPalette
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XiaomiWidgetTest {
    @Test
    fun shutdownWaitsForTheReplacementWidgetWhenArtworkArrivesDuringRendering() = runBlocking {
        val initial = Job()
        val replacement = Job()
        val renders = mutableMapOf<Int, Job>(1 to initial)
        val shutdown = launch(start = CoroutineStart.UNDISPATCHED) { awaitWidgetRenders(renders) }
        renders[1] = replacement
        initial.cancel()
        yield()
        assertFalse(shutdown.isCompleted)
        renders.clear()
        replacement.complete()
        shutdown.join()
    }

    @Test
    fun combinedWidgetImagesFitTheDisplayBudget() {
        for ((width, height) in listOf(360 to 640, 720 to 1280, 1080 to 2400, 2560 to 1600)) {
            for (count in 1..16) {
                val budget = com.melox.player.widget.WidgetImageBudget(width, height, count)
                val pixels = budget.backgroundPixels + budget.coverEdge * budget.coverEdge +
                    budget.iconEdge * budget.iconEdge
                assertTrue(pixels.toLong() * count <= width.toLong() * height)
            }
        }
    }


    @Test
    fun appearanceFollowsPlaybackBackgroundAndThemeSettings() {
        val settings = AppSettings(
            playbackBackgroundStyle = PlaybackBackgroundStyle.BLURRED_ARTWORK,
            dynamicFlowStyle = PlaybackColorStyle.DARK,
            themeMode = ThemeMode.LIGHT,
        )
        assertEquals(
            XiaomiWidgetAppearance(
                backgroundStyle = PlaybackBackgroundStyle.BLURRED_ARTWORK,
                dynamicFlowStyle = PlaybackColorStyle.DARK,
                themeMode = ThemeMode.LIGHT,
            ),
            XiaomiWidgetAppearance.from(settings),
        )
        assertEquals(XiaomiWidgetAppearance(), XiaomiWidgetAppearance.from(AppSettings()))
    }

    @Test
    fun dynamicFlowDarknessFollowsFlowStyleAndAppTheme() {
        val system = XiaomiWidgetAppearance(
            backgroundStyle = PlaybackBackgroundStyle.DYNAMIC_FLOW,
            dynamicFlowStyle = PlaybackColorStyle.SYSTEM,
            themeMode = ThemeMode.LIGHT,
        )
        assertTrue(resolveXiaomiWidgetDark(system, cover = null, hasTrack = true, systemDark = true))
        assertFalse(resolveXiaomiWidgetDark(system, cover = null, hasTrack = true, systemDark = false))
        assertFalse(
            resolveXiaomiWidgetDark(
                system.copy(dynamicFlowStyle = PlaybackColorStyle.LIGHT),
                cover = null,
                hasTrack = true,
                systemDark = true,
            ),
        )
        assertTrue(
            resolveXiaomiWidgetDark(
                system.copy(dynamicFlowStyle = PlaybackColorStyle.DARK),
                cover = null,
                hasTrack = true,
                systemDark = false,
            ),
        )
        // 跟随封面（ADAPTIVE）无封面时回退到应用主题
        assertFalse(
            resolveXiaomiWidgetDark(
                system.copy(dynamicFlowStyle = PlaybackColorStyle.ADAPTIVE),
                cover = null,
                hasTrack = true,
                systemDark = true,
            ),
        )
        assertTrue(
            resolveXiaomiWidgetDark(
                system.copy(dynamicFlowStyle = PlaybackColorStyle.ADAPTIVE, themeMode = ThemeMode.DARK),
                cover = null,
                hasTrack = true,
                systemDark = false,
            ),
        )
    }

    @Test
    fun blurredArtworkFollowsPlaybackRule() {
        val blurred = XiaomiWidgetAppearance(
            backgroundStyle = PlaybackBackgroundStyle.BLURRED_ARTWORK,
            dynamicFlowStyle = PlaybackColorStyle.LIGHT,
            themeMode = ThemeMode.SYSTEM,
        )
        // 有歌曲时模糊封面始终走深色背景
        assertTrue(resolveXiaomiWidgetDark(blurred, cover = null, hasTrack = true, systemDark = false))
        // 无歌曲时跟随应用深浅
        assertTrue(resolveXiaomiWidgetDark(blurred, cover = null, hasTrack = false, systemDark = true))
        assertFalse(resolveXiaomiWidgetDark(blurred, cover = null, hasTrack = false, systemDark = false))
        assertFalse(
            resolveXiaomiWidgetDark(
                blurred.copy(themeMode = ThemeMode.LIGHT),
                cover = null,
                hasTrack = false,
                systemDark = true,
            ),
        )
        assertTrue(
            resolveXiaomiWidgetDark(
                blurred.copy(themeMode = ThemeMode.DARK),
                cover = null,
                hasTrack = false,
                systemDark = false,
            ),
        )
    }

    @Test
    fun paletteMatchesDarkAndLightTextColors() {
        val dark = widgetPalette(dark = true)
        assertTrue(dark.isDark)
        assertEquals(0xFFFFFFFF.toInt(), dark.title)
        assertEquals(0xD9FFFFFF.toInt(), dark.state)
        assertEquals(0xFFFFFFFF.toInt(), dark.iconTint)

        val light = widgetPalette(dark = false)
        assertFalse(light.isDark)
        assertEquals(0xFF1A1A1A.toInt(), light.title)
        assertEquals(0xB31A1A1A.toInt(), light.state)
        assertEquals(0xFF1A1A1A.toInt(), light.iconTint)
    }

    @Test
    fun variantsKeepTwoAndroidAndSixXiaomiWidgets() {
        assertEquals(
            listOf(
                PlaybackWidgetVariant.ANDROID_WIDE,
                PlaybackWidgetVariant.ANDROID_COMPACT,
                PlaybackWidgetVariant.XIAOMI_WIDE,
                PlaybackWidgetVariant.XIAOMI_COMPACT,
                PlaybackWidgetVariant.XIAOMI_DYNAMIC_WIDE,
                PlaybackWidgetVariant.XIAOMI_DYNAMIC_COMPACT,
                PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_TITLE,
                PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_COVER,
            ),
            PlaybackWidgetVariant.entries.toList(),
        )
        assertEquals(2, PlaybackWidgetVariant.entries.count { !it.xiaomi })
        assertEquals(2, PlaybackWidgetVariant.entries.count { it.xiaomi && !it.dynamic })
        assertEquals(4, PlaybackWidgetVariant.entries.count { it.dynamic })
        assertEquals(R.layout.playback_widget, PlaybackWidgetVariant.ANDROID_WIDE.layout)
        assertEquals(R.layout.playback_widget_compact, PlaybackWidgetVariant.ANDROID_COMPACT.layout)
        assertEquals(R.layout.playback_widget, PlaybackWidgetVariant.XIAOMI_WIDE.layout)
        assertEquals(R.layout.playback_widget_compact, PlaybackWidgetVariant.XIAOMI_COMPACT.layout)
        assertEquals(R.layout.widget_xiaomi_player_wide, PlaybackWidgetVariant.XIAOMI_DYNAMIC_WIDE.layout)
        assertEquals(R.layout.widget_xiaomi_player_compact, PlaybackWidgetVariant.XIAOMI_DYNAMIC_COMPACT.layout)
        assertEquals(R.layout.widget_xiaomi_player_bar_title, PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_TITLE.layout)
        assertEquals(R.layout.widget_xiaomi_player_bar_cover, PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_COVER.layout)
        assertEquals(XiaomiWidePlaybackWidgetProvider::class.java, PlaybackWidgetVariant.XIAOMI_WIDE.provider)
        assertEquals(XiaomiCompactPlaybackWidgetProvider::class.java, PlaybackWidgetVariant.XIAOMI_COMPACT.provider)
        assertEquals(
            XiaomiDynamicWidePlaybackWidgetProvider::class.java,
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_WIDE.provider,
        )
        assertEquals(
            XiaomiDynamicCompactPlaybackWidgetProvider::class.java,
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_COMPACT.provider,
        )
        assertEquals(
            XiaomiDynamicBarTitlePlaybackWidgetProvider::class.java,
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_TITLE.provider,
        )
        assertEquals(
            XiaomiDynamicBarCoverPlaybackWidgetProvider::class.java,
            PlaybackWidgetVariant.XIAOMI_DYNAMIC_BAR_COVER.provider,
        )
    }
}
