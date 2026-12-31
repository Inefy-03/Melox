package com.melox.player.model

import com.melox.player.data.playlist.PlaylistSortConfig
import com.melox.player.data.library.MusicSortConfig
import com.melox.player.data.library.AlbumGridStyle
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

/** Selects which auxiliary translation language is shown beside lyrics. */
enum class LyricsTranslationLanguage {
    AUTO,
    CHINESE,
    ENGLISH,
    ALL,
}

/** Controls whether the app follows the system appearance or forces a light/dark theme. */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

internal fun effectiveThemeMode(themeMode: ThemeMode, systemDark: Boolean): ThemeMode =
    if (themeMode == ThemeMode.SYSTEM) {
        if (systemDark) ThemeMode.DARK else ThemeMode.LIGHT
    } else {
        themeMode
    }

internal const val MIN_INTERFACE_SCALE_PERCENT = 80
internal const val MAX_INTERFACE_SCALE_PERCENT = 110
internal const val DEFAULT_INTERFACE_SCALE_PERCENT = 100

internal fun normalizeInterfaceScalePercent(percent: Int): Int =
    percent.coerceIn(MIN_INTERFACE_SCALE_PERCENT, MAX_INTERFACE_SCALE_PERCENT)

/** Selects the seed used when dynamic colors are enabled. */
enum class DynamicColorSource {
    DESKTOP,
    PLAYBACK_ARTWORK,
}

/** Selects the artwork-derived background rendered behind the full player. */
enum class PlaybackBackgroundStyle {
    BLURRED_ARTWORK,
    DYNAMIC_FLOW,
}

/** Selects the clip shape used for playback artwork. */
enum class CoverShape {
    DEFAULT,
    ROUNDED_RECT,
    CIRCLE,
    IMMERSIVE,
}

/** Selects the color tone of an artwork-based playback background. */
enum class PlaybackColorStyle {
    SYSTEM,
    LIGHT,
    DARK,
    ADAPTIVE,
    ;

    fun isDark(
        systemDark: Boolean,
        appDark: Boolean = systemDark,
        artworkDark: Boolean? = null,
    ): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
        ADAPTIVE -> artworkDark ?: appDark
    }
}

fun usesDarkPlaybackBackground(
    backgroundStyle: PlaybackBackgroundStyle,
    dynamicFlowDark: Boolean,
    appDark: Boolean,
    hasItem: Boolean,
): Boolean = when {
    backgroundStyle == PlaybackBackgroundStyle.DYNAMIC_FLOW -> dynamicFlowDark
    hasItem -> true
    else -> appDark
}

/**
 * Selects the navigation bar presentation.
 *
 * [LIQUID_GLASS] is persisted like the other values; runtime support is gated by the UI layer.
 */
enum class ProgressInfo { OFF, DEVICE, QUALITY, FORMAT, BITRATE, SAMPLE_RATE }

enum class SpectrumStyle { OFF, BARS, WAVE }

enum class BottomBarStyle {
    NORMAL,
    FLOATING,
    LIQUID_GLASS,
    GLASS;

    val supportsSmallPlayerBar: Boolean
        get() = this != GLASS
}

data class NavigationStyleOptions(
    val smallPlayerBar: Boolean,
    val hideBottomBarOnSecondary: Boolean,
)

internal val BottomBarStyle.navigationOptionsStyle: BottomBarStyle
    get() = if (this == BottomBarStyle.FLOATING) BottomBarStyle.LIQUID_GLASS else this

internal val BottomBarStyle.defaultNavigationOptions: NavigationStyleOptions
    get() = NavigationStyleOptions(
        smallPlayerBar = navigationOptionsStyle == BottomBarStyle.LIQUID_GLASS,
        hideBottomBarOnSecondary = this != BottomBarStyle.GLASS,
    )

internal fun availableBottomBarStyle(style: BottomBarStyle, glassSupported: Boolean): BottomBarStyle =
    if (style == BottomBarStyle.LIQUID_GLASS && !glassSupported) BottomBarStyle.NORMAL else style

/** Maps previous theme and navigation choices to the unified Glass presentation. */
internal fun resolveStoredNavigationStyle(
    stored: String?,
    legacyStyle: String?,
    floating: Boolean?,
): BottomBarStyle = when (stored) {
    "LIQUID_GLASS" -> BottomBarStyle.LIQUID_GLASS
    "GLASS", "OS4" -> BottomBarStyle.GLASS
    "NORMAL", "OS3_FLOATING" -> BottomBarStyle.NORMAL
    else -> when {
        legacyStyle == null && floating == null && stored != "FLOATING" -> BottomBarStyle.GLASS
        floating ?: (legacyStyle != null && legacyStyle != "NORMAL") -> BottomBarStyle.LIQUID_GLASS
        else -> BottomBarStyle.NORMAL
    }
}

/** Selects the Miuix navigation host transition preset. */
enum class NavigationTransitionStyle {
    MIUIX,
    AOSP,
}

enum class LyricsPriority { EMBEDDED, LRC, TTML, OTHER }

data class LyricsOrder(
    val items: List<LyricsPriority> = LyricsPriority.entries,
    val otherFirst: LyricsFormat = LyricsFormat.YRC,
) {
    val otherFormats = LyricsFormat.entries.filterNot { it == LyricsFormat.LRC || it == LyricsFormat.TTML }
        .sortedBy { it != otherFirst }

    private fun formatsFor(item: LyricsPriority): List<LyricsFormat> = when (item) {
        LyricsPriority.EMBEDDED -> emptyList()
        LyricsPriority.LRC -> listOf(LyricsFormat.LRC)
        LyricsPriority.TTML -> listOf(LyricsFormat.TTML)
        LyricsPriority.OTHER -> otherFormats
    }

    val formats = items.flatMap(::formatsFor)
    val embeddedIndex = items.takeWhile { it != LyricsPriority.EMBEDDED }.sumOf { formatsFor(it).size }

    fun move(from: Int, to: Int): LyricsOrder {
        if (from !in items.indices || to !in items.indices || from == to) return this
        return copy(items = items.toMutableList().apply { add(to, removeAt(from)) })
    }

    companion object {
        fun restore(saved: String?, source: String? = null, format: String? = null): LyricsOrder {
            val other = LyricsFormat.entries.firstOrNull {
                it.name == format && it != LyricsFormat.LRC && it != LyricsFormat.TTML
            }
            val stored = saved.orEmpty().split(',').mapNotNull { name ->
                LyricsPriority.entries.firstOrNull { it.name == name }
            }
            val order = if (stored.isNotEmpty()) (stored + LyricsPriority.entries).distinct() else {
                val first = when {
                    other != null -> LyricsPriority.OTHER
                    format == "TTML" -> LyricsPriority.TTML
                    else -> LyricsPriority.LRC
                }
                val files = LyricsPriority.entries.filterNot { it == LyricsPriority.EMBEDDED }.sortedBy { it != first }
                if (source == "SIDECAR") files + LyricsPriority.EMBEDDED else listOf(LyricsPriority.EMBEDDED) + files
            }
            return LyricsOrder(order, other ?: LyricsFormat.YRC)
        }
    }
}

enum class JapaneseReadingStyle {
    ROMAJI,
    KANJI_ROMAJI,
    FURIGANA,
}

enum class DesktopLyricsDisplay {
    ALWAYS,
    HIDE_ON_PLAYER,
    HIDE_IN_APP,
}

internal val ArtworkLyricTextSizeRange = 12..24
internal const val DEFAULT_ARTWORK_LYRIC_TEXT_SIZE_SP = 16

enum class LyricAnimationMode {
    CURRENT_LINE,
    EXTEND_TO_ALL,
    ALWAYS,
    NEVER,
    ;

    fun usesWordAnimation(lineHasTimedWords: Boolean, documentHasTimedWords: Boolean): Boolean =
        when (this) {
            CURRENT_LINE -> lineHasTimedWords
            EXTEND_TO_ALL -> documentHasTimedWords
            ALWAYS -> true
            NEVER -> false
        }
}

fun resolveLyricAnimationMode(storedValue: String?, legacyForceWordByWord: Boolean?): LyricAnimationMode =
    if (storedValue != null) {
        LyricAnimationMode.entries.firstOrNull { it.name == storedValue }
            ?: LyricAnimationMode.CURRENT_LINE
    } else if (legacyForceWordByWord == true) {
        LyricAnimationMode.ALWAYS
    } else {
        LyricAnimationMode.CURRENT_LINE
    }

val PLAYBACK_SPEED_VALUES = (5..60).map { it * 5 / 100f }

fun normalizePlaybackSpeed(speed: Float): Float =
    speed.takeIf(PLAYBACK_SPEED_VALUES::contains) ?: 1f

const val DEFAULT_CUSTOM_BACKGROUND_BLUR_PERCENT = 0
const val DEFAULT_CUSTOM_BACKGROUND_CARD_BLUR_PERCENT = 50
const val DEFAULT_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT = 80
const val MIN_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT = 10
const val MAX_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT = 80
const val MAX_CUSTOM_BACKGROUND_DIM_PERCENT = 90

fun normalizeCustomBackgroundBlurPercent(percent: Int): Int = percent.coerceIn(0, 100)

internal fun resolveCustomBackgroundBlurPercent(storedPercent: Int?, legacyEnabled: Boolean?): Int =
    when (legacyEnabled) {
        false -> 0
        true -> normalizeCustomBackgroundBlurPercent(storedPercent ?: 50)
        null -> normalizeCustomBackgroundBlurPercent(storedPercent ?: DEFAULT_CUSTOM_BACKGROUND_BLUR_PERCENT)
    }

fun normalizeCustomBackgroundDimPercent(percent: Int): Int = percent.coerceIn(0, MAX_CUSTOM_BACKGROUND_DIM_PERCENT)

fun normalizeCustomBackgroundCardBlurPercent(percent: Int): Int = percent.coerceIn(0, 100)

fun normalizeCustomBackgroundCardOpacityPercent(percent: Int): Int =
    percent.coerceIn(MIN_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT, MAX_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT)

enum class TrackTransitionMode { DEFAULT, CROSSFADE, SMART }

data class TrackTransitionSettings(
    val mode: TrackTransitionMode = TrackTransitionMode.DEFAULT,
    val crossfadeSeconds: Int = 4,
    val smartTransitionOnRepeatOne: Boolean = true,
)

enum class TransientAudioFocusBehavior {
    KEEP_VOLUME,
    DUCK,
    PAUSE,
}

internal const val DEFAULT_REPLAY_GAIN_ENABLED = true

enum class BottomBarTab {
    HOME,
    SONGS,
    LIBRARY,
    SETTINGS,
    PLAYLISTS,
    ALBUMS,
    ARTISTS,
    FOLDERS,
}

internal const val VISIBLE_BOTTOM_BAR_TABS = 4
internal const val MIN_BOTTOM_BAR_TABS = 2
internal const val MAX_BOTTOM_BAR_TABS = 5

internal fun normalizeBottomBarOrder(tabs: List<BottomBarTab>, count: Int = VISIBLE_BOTTOM_BAR_TABS): List<BottomBarTab> =
    (tabs + BottomBarTab.entries).distinct()

internal fun parseBottomBarOrder(stored: String?, count: Int = VISIBLE_BOTTOM_BAR_TABS): List<BottomBarTab> = normalizeBottomBarOrder(
    stored?.split(',').orEmpty().mapNotNull { name -> BottomBarTab.entries.firstOrNull { it.name == name } },
)

internal fun List<BottomBarTab>.defaultHomePageChoices(count: Int = VISIBLE_BOTTOM_BAR_TABS): List<BottomBarTab> =
    take(count).filterNot { it == BottomBarTab.SETTINGS }

internal fun resolveDefaultHomePage(
    stored: String?,
    order: List<BottomBarTab>,
    count: Int = VISIBLE_BOTTOM_BAR_TABS,
): BottomBarTab {
    val choices = order.defaultHomePageChoices(count)
    return choices.firstOrNull { it.name == stored } ?: choices.first()
}

internal fun settingsEntryCandidates(visibleTabs: List<BottomBarTab>): List<BottomBarTab> =
    visibleTabs.filterNot { it == BottomBarTab.HOME || it == BottomBarTab.SETTINGS }

internal fun resolveSettingsEntryPage(
    stored: BottomBarTab?,
    visibleTabs: List<BottomBarTab>,
): BottomBarTab? {
    val candidates = settingsEntryCandidates(visibleTabs)
    return candidates.firstOrNull { it == stored } ?: candidates.firstOrNull()
}

/** User-controlled preferences stored by the settings repository. */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColorEnabled: Boolean = false,
    val dynamicColorSource: DynamicColorSource = DynamicColorSource.PLAYBACK_ARTWORK,
    val dynamicColorPaletteStyle: ThemePaletteStyle = ThemePaletteStyle.Cmf,
    val dynamicColorSpec: ThemeColorSpec = ThemeColorSpec.Spec2021,
    val customBackgroundId: String? = null,
    val customBackgroundEnabled: Boolean = true,
    val customBackgroundBlurPercent: Int = DEFAULT_CUSTOM_BACKGROUND_BLUR_PERCENT,
    val customBackgroundDimPercent: Int = 0,
    val customBackgroundCardBlurPercent: Int = DEFAULT_CUSTOM_BACKGROUND_CARD_BLUR_PERCENT,
    val customBackgroundCardOpacityPercent: Int = DEFAULT_CUSTOM_BACKGROUND_CARD_OPACITY_PERCENT,
    val playbackBackgroundStyle: PlaybackBackgroundStyle =
        PlaybackBackgroundStyle.DYNAMIC_FLOW,
    val dynamicFlowStyle: PlaybackColorStyle = PlaybackColorStyle.ADAPTIVE,
    val allowRectangularImmersiveArtwork: Boolean = true,
    val immersiveBackgroundStyle: PlaybackColorStyle = PlaybackColorStyle.ADAPTIVE,
    val showSongListArtwork: Boolean = true,
    val allowRectangularSongListArtwork: Boolean = true,
    val coverShape: CoverShape = CoverShape.DEFAULT,
    val artworkFlipAnimation: Boolean = true,
    val showSongListFileName: Boolean = false,
    val showSongListDuration: Boolean = true,
    val showListeningDuration: Boolean = false,
    val playbackSpeed: Float = 1f,
    val highPrecisionOutput: Boolean = true,
    val sleepTimerSeconds: Int = 600,
    val autoExtendSleepTimer: Boolean = false,
    val playbackPauseFade: Boolean = true,
    val trackTransition: TrackTransitionSettings = TrackTransitionSettings(),
    val audioFocusEnabled: Boolean = true,
    val transientAudioFocusBehavior: TransientAudioFocusBehavior = TransientAudioFocusBehavior.DUCK,
    val equalizer: EqualizerSettings = EqualizerSettings(),
    val replayGainEnabled: Boolean = DEFAULT_REPLAY_GAIN_ENABLED,
    val autoPlayOnStart: Boolean = false,
    val previousTrackRestarts: Boolean = false,
    val startPlaybackFromBeginning: Boolean = false,
    val terminateOnTaskRemoved: Boolean = false,
    val showNotificationPlaybackModeButton: Boolean = true,
    val showNotificationCloseButton: Boolean = true,
    val lyricFontScale: Float = 1f,
    val lyricFontWeight: Int = 400,
    val lyricAnimationMode: LyricAnimationMode = LyricAnimationMode.CURRENT_LINE,
    val lyricBlurEnabled: Boolean = false,
    val lyricAdvanceEnabled: Boolean = false,
    val centerLyrics: Boolean = false,
    val leftAlignPlayerTitle: Boolean = false,
    val hideControlsOnLyrics: Boolean = false,
    val showLyricsTranslation: Boolean = true,
    val autoLyricsReading: Boolean = true,
    val japaneseReadingStyle: JapaneseReadingStyle = JapaneseReadingStyle.ROMAJI,
    val showLyricsRomanization: Boolean = true,
    val lyricsTranslationLanguage: LyricsTranslationLanguage = LyricsTranslationLanguage.AUTO,
    val showMiniPlayerLyrics: Boolean = true,
    val progressInfo: ProgressInfo = ProgressInfo.DEVICE,
    val barProgress: Boolean = false,
    val spectrumStyle: SpectrumStyle = SpectrumStyle.OFF,
    val showArtworkLyrics: Boolean = false,
    val artworkLyricTextSizeSp: Int = DEFAULT_ARTWORK_LYRIC_TEXT_SIZE_SP,
    val showNotificationLyrics: Boolean = false,
    val lsposedLyricsEnabled: Boolean = false,
    val showDesktopLyrics: Boolean = false,
    val showDesktopLyricsTranslation: Boolean = true,
    val autoDesktopLyricsReading: Boolean = true,
    val desktopLyricsDisplay: DesktopLyricsDisplay = DesktopLyricsDisplay.ALWAYS,
    val hideDesktopLyricsWhenPaused: Boolean = false,
    val hideDesktopLyricsWithoutLyrics: Boolean = false,
    val keepPlayerScreenOn: Boolean = false,
    val desktopLyricsLocked: Boolean = false,
    val desktopLyricsTextArgb: Int = -1,
    val desktopLyricsTextSizeSp: Int = 18,
    val desktopLyricsTopOffsetDp: Int? = null,
    val showMusicTagEditor: Boolean = true,
    val showLyricoEditor: Boolean = true,
    val showLunaBeatEditor: Boolean = true,
    val showSaltAudioEditor: Boolean = true,
    val showSaltAudioAnalyzer: Boolean = true,
    val lyricsOrder: LyricsOrder = LyricsOrder(),
    val blurEnabled: Boolean = true,
    val navigationStyleOptions: Map<BottomBarStyle, NavigationStyleOptions> = emptyMap(),
    val bottomBarOrder: List<BottomBarTab> = BottomBarTab.entries,
    val bottomBarItemCount: Int = VISIBLE_BOTTOM_BAR_TABS,
    val settingsEntryPage: BottomBarTab? = null,
    val immersiveMode: Boolean = false,
    val hideStatusBar: Boolean = false,
    val navigationRailExpanded: Boolean = true,
    val predictiveBackEnabled: Boolean = true,
    val navigationTransitionStyle: NavigationTransitionStyle =
        NavigationTransitionStyle.MIUIX,
    val hapticFeedbackEnabled: Boolean = false,
    val songListPullToRefresh: Boolean = true,
    val refreshLibraryOnStart: Boolean = false,
    val skipShortAudio: Boolean = false,
    val customFolderUris: List<String> = emptyList(),
    val blockedFolderPaths: List<String> = emptyList(),
    val hiddenTrackUris: Set<String> = emptySet(),
    val musicSortFieldOrdinal: Int = 0,
    val musicSortDescending: Boolean = false,
    val librarySplitView: Boolean = false,
    val albumSortFieldOrdinal: Int = 0,
    val albumSortDescending: Boolean = false,
    val albumGridStyleOrdinal: Int = AlbumGridStyle.THREE.ordinal,
    val artistSortFieldOrdinal: Int = 0,
    val artistSortDescending: Boolean = false,
    val folderSortFieldOrdinal: Int = 0,
    val folderSortDescending: Boolean = false,
    val folderTrackSortConfigs: Map<String, MusicSortConfig> = emptyMap(),
    val playlistSortConfigs: Map<String, PlaylistSortConfig> = emptyMap(),
    val defaultHomePage: BottomBarTab = BottomBarTab.HOME,
    val selectedBottomBarStyle: BottomBarStyle? = null,
    val pureBlackBackground: Boolean = false,
    val interfaceScalePercent: Int = DEFAULT_INTERFACE_SCALE_PERCENT,
) {
    /** Backwards-compatible derived flag; only the circular shape crops playback artwork. */
    val circularArtwork: Boolean
        get() = coverShape == CoverShape.CIRCLE

    val statusBarHidden: Boolean
        get() = immersiveMode || hideStatusBar

    internal fun navigationOptionsFor(style: BottomBarStyle): NavigationStyleOptions =
        navigationStyleOptions[style.navigationOptionsStyle] ?: style.defaultNavigationOptions

    val bottomBarStyle: BottomBarStyle
        get() = selectedBottomBarStyle ?: BottomBarStyle.GLASS
}
