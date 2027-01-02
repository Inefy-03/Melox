package com.melox.player.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.os.Build
import android.database.ContentObserver
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.melox.player.model.AppSettings
import com.melox.player.model.DynamicColorSource
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.model.ThemeMode
import com.melox.player.model.effectiveThemeMode
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import org.json.JSONObject


private const val PLAYBACK_ARTWORK_COLOR_TRANSITION_DURATION_MILLIS = 600
private const val SYSTEM_PALETTE_SETTING = "theme_customization_overlay_packages"
private val LocalDesktopCmfSeed = staticCompositionLocalOf<Color?> { null }

internal data class ThemePaletteTarget(
    val colorSchemeMode: ColorSchemeMode,
    val keyColor: Color?,
    val isDark: Boolean,
    val animateArtworkChanges: Boolean,
    val paletteStyle: ThemePaletteStyle = ThemePaletteStyle.Cmf,
    val colorSpec: ThemeColorSpec = ThemeColorSpec.Spec2021,
)

@Composable
fun MeloxTheme(
    settings: AppSettings,
    playbackArtworkColor: Color? = null,
    content: @Composable () -> Unit,
) {
    val colorSchemeMode = settings.toColorSchemeMode(
        dynamicColorSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
    )
    val desktopSeed = rememberDesktopCmfSeed(settings.dynamicColorEnabled)
    val dynamicKeyColor = resolveDynamicColorSeed(
        dynamicColorEnabled = settings.dynamicColorEnabled,
        source = settings.dynamicColorSource,
        playbackArtworkColor = playbackArtworkColor,
        desktopColor = desktopSeed,
    )
    val isDark = isInDarkTheme(settings.themeMode)
    val paletteTarget = ThemePaletteTarget(
        colorSchemeMode = colorSchemeMode,
        keyColor = dynamicKeyColor,
        isDark = isDark,
        animateArtworkChanges =
            settings.dynamicColorEnabled &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                settings.dynamicColorSource == DynamicColorSource.PLAYBACK_ARTWORK,
        paletteStyle = settings.dynamicColorPaletteStyle,
        colorSpec = settings.dynamicColorSpec,
    )
    // Recreate the controller when the effective Miuix color source changes.
    val controller = remember(colorSchemeMode, dynamicKeyColor, paletteTarget.paletteStyle, paletteTarget.colorSpec) {
        ThemeController(
            colorSchemeMode = colorSchemeMode,
            keyColor = dynamicKeyColor,
            paletteStyle = paletteTarget.paletteStyle,
            colorSpec = paletteTarget.colorSpec,
        )
    }
    MiuixTheme(controller = controller) {
        // Keep the content tree stable and retain the controller's Monet component defaults.
        // Only artwork transitions need an independent palette snapshot.
        val targetColors = if (paletteTarget.animateArtworkChanges) {
            controller.currentColors()
        } else {
            MiuixTheme.colorScheme
        }
        val colors = rememberAnimatedThemeColors(targetColors, paletteTarget)
        MiuixTheme(colors = colors.withMonetBackground(settings.pureBlackBackground, colorSchemeMode, isDark)) {
            CompositionLocalProvider(
                LocalDesktopCmfSeed provides desktopSeed,
                LocalArtworkPalette provides settings.artworkPalette(),
                content = content,
            )
        }
    }
}

internal fun Colors.withMonetBackground(pureBlack: Boolean, mode: ColorSchemeMode, dark: Boolean): Colors =
    if (pureBlack && dark && (mode == ColorSchemeMode.MonetDark || mode == ColorSchemeMode.MonetSystem)) {
        copy(background = Color.Black, surface = Color.Black)
    } else this

/** A null result requests a dynamic foreground. */
internal fun fixedPlaybackContentColor(
    backgroundDark: Boolean,
    hasItem: Boolean,
    dynamicColorEnabled: Boolean,
    dynamicColorSupported: Boolean,
): Color? = when {
    hasItem && dynamicColorEnabled && dynamicColorSupported -> null
    backgroundDark -> Color.White
    else -> Color(0xFF282828)
}

@Composable
internal fun rememberPlaybackContentColor(
    settings: AppSettings,
    playbackArtworkColor: Color?,
    backgroundDark: Boolean,
    hasItem: Boolean,
    dynamicColorSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
    animateArtworkChanges: Boolean = true,
): Color {
    val allowMonet = !backgroundDark || settings.playbackBackgroundStyle == PlaybackBackgroundStyle.DYNAMIC_FLOW
    fixedPlaybackContentColor(backgroundDark, hasItem, settings.dynamicColorEnabled && allowMonet, dynamicColorSupported)
        ?.let { return it }

    val keyColor = resolveDynamicColorSeed(
        dynamicColorEnabled = true,
        source = settings.dynamicColorSource,
        playbackArtworkColor = playbackArtworkColor,
        desktopColor = LocalDesktopCmfSeed.current,
    )
    val mode = if (backgroundDark) ColorSchemeMode.MonetDark else ColorSchemeMode.MonetLight
    val controller = remember(mode, keyColor, settings.dynamicColorPaletteStyle, settings.dynamicColorSpec) {
        ThemeController(
            colorSchemeMode = mode,
            keyColor = keyColor,
            paletteStyle = settings.dynamicColorPaletteStyle,
            colorSpec = settings.dynamicColorSpec,
        )
    }
    val target = ThemePaletteTarget(
        colorSchemeMode = mode,
        keyColor = keyColor,
        isDark = backgroundDark,
        animateArtworkChanges = animateArtworkChanges &&
            settings.dynamicColorSource == DynamicColorSource.PLAYBACK_ARTWORK,
        paletteStyle = settings.dynamicColorPaletteStyle,
        colorSpec = settings.dynamicColorSpec,
    )
    val colors = rememberAnimatedThemeColors(controller.currentColors(), target)
    return if (backgroundDark) colors.onPrimaryContainer else colors.primary
}

@Composable
internal fun rememberAnimatedThemeColors(
    targetColors: Colors,
    target: ThemePaletteTarget,
): Colors {
    if (!target.animateArtworkChanges) return targetColors

    val transitionKey = target.copy(keyColor = null)
    var displayedColors by remember(transitionKey) {
        mutableStateOf<Colors?>(null)
    }
    var previousTarget by remember(transitionKey) {
        mutableStateOf(target)
    }
    var previousColors by remember(transitionKey) {
        mutableStateOf(targetColors)
    }

    LaunchedEffect(target) {
        val startColors = displayedColors ?: previousColors
        val shouldAnimate = target.shouldAnimateFrom(previousTarget)
        displayedColors = if (shouldAnimate) startColors else null
        previousTarget = target
        previousColors = targetColors
        if (!shouldAnimate) {
            return@LaunchedEffect
        }
        animate(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = PLAYBACK_ARTWORK_COLOR_TRANSITION_DURATION_MILLIS,
                easing = FastOutSlowInEasing,
            ),
        ) { progress, _ ->
            displayedColors = lerpThemeColors(startColors, targetColors, progress)
        }
        displayedColors = null
    }
    SideEffect {
        // Refresh the next transition's source without turning a platform palette update
        // into an artwork transition or replacing an interrupted transition's source.
        if (displayedColors == null && previousTarget == target) {
            previousColors = targetColors
        }
    }
    return displayedColors ?: if (target.shouldAnimateFrom(previousTarget)) {
        previousColors
    } else {
        targetColors
    }
}

@Composable
internal fun isInDarkTheme(themeMode: ThemeMode): Boolean =
    effectiveThemeMode(themeMode, isSystemInDarkTheme()) == ThemeMode.DARK

private fun ThemePaletteTarget.shouldAnimateFrom(previous: ThemePaletteTarget): Boolean =
    animateArtworkChanges &&
        previous.animateArtworkChanges &&
        colorSchemeMode == previous.colorSchemeMode &&
        isDark == previous.isDark &&
        keyColor != previous.keyColor

private fun lerpThemeColors(
    start: Colors,
    stop: Colors,
    fraction: Float,
): Colors = start.copy(
    primary = lerp(start.primary, stop.primary, fraction),
    onPrimary = lerp(start.onPrimary, stop.onPrimary, fraction),
    primaryVariant = lerp(start.primaryVariant, stop.primaryVariant, fraction),
    onPrimaryVariant = lerp(start.onPrimaryVariant, stop.onPrimaryVariant, fraction),
    error = lerp(start.error, stop.error, fraction),
    onError = lerp(start.onError, stop.onError, fraction),
    errorContainer = lerp(start.errorContainer, stop.errorContainer, fraction),
    onErrorContainer = lerp(start.onErrorContainer, stop.onErrorContainer, fraction),
    disabledPrimary = lerp(start.disabledPrimary, stop.disabledPrimary, fraction),
    disabledOnPrimary = lerp(start.disabledOnPrimary, stop.disabledOnPrimary, fraction),
    disabledPrimaryButton = lerp(start.disabledPrimaryButton, stop.disabledPrimaryButton, fraction),
    disabledOnPrimaryButton = lerp(start.disabledOnPrimaryButton, stop.disabledOnPrimaryButton, fraction),
    disabledPrimarySlider = lerp(start.disabledPrimarySlider, stop.disabledPrimarySlider, fraction),
    primaryContainer = lerp(start.primaryContainer, stop.primaryContainer, fraction),
    onPrimaryContainer = lerp(start.onPrimaryContainer, stop.onPrimaryContainer, fraction),
    secondary = lerp(start.secondary, stop.secondary, fraction),
    onSecondary = lerp(start.onSecondary, stop.onSecondary, fraction),
    secondaryVariant = lerp(start.secondaryVariant, stop.secondaryVariant, fraction),
    onSecondaryVariant = lerp(start.onSecondaryVariant, stop.onSecondaryVariant, fraction),
    disabledSecondary = lerp(start.disabledSecondary, stop.disabledSecondary, fraction),
    disabledOnSecondary = lerp(start.disabledOnSecondary, stop.disabledOnSecondary, fraction),
    disabledSecondaryVariant = lerp(start.disabledSecondaryVariant, stop.disabledSecondaryVariant, fraction),
    disabledOnSecondaryVariant = lerp(start.disabledOnSecondaryVariant, stop.disabledOnSecondaryVariant, fraction),
    secondaryContainer = lerp(start.secondaryContainer, stop.secondaryContainer, fraction),
    onSecondaryContainer = lerp(start.onSecondaryContainer, stop.onSecondaryContainer, fraction),
    secondaryContainerVariant = lerp(start.secondaryContainerVariant, stop.secondaryContainerVariant, fraction),
    onSecondaryContainerVariant = lerp(start.onSecondaryContainerVariant, stop.onSecondaryContainerVariant, fraction),
    tertiaryContainer = lerp(start.tertiaryContainer, stop.tertiaryContainer, fraction),
    onTertiaryContainer = lerp(start.onTertiaryContainer, stop.onTertiaryContainer, fraction),
    tertiaryContainerVariant = lerp(start.tertiaryContainerVariant, stop.tertiaryContainerVariant, fraction),
    background = lerp(start.background, stop.background, fraction),
    onBackground = lerp(start.onBackground, stop.onBackground, fraction),
    onBackgroundVariant = lerp(start.onBackgroundVariant, stop.onBackgroundVariant, fraction),
    surface = lerp(start.surface, stop.surface, fraction),
    onSurface = lerp(start.onSurface, stop.onSurface, fraction),
    surfaceVariant = lerp(start.surfaceVariant, stop.surfaceVariant, fraction),
    onSurfaceSecondary = lerp(start.onSurfaceSecondary, stop.onSurfaceSecondary, fraction),
    onSurfaceVariantSummary = lerp(start.onSurfaceVariantSummary, stop.onSurfaceVariantSummary, fraction),
    onSurfaceVariantActions = lerp(start.onSurfaceVariantActions, stop.onSurfaceVariantActions, fraction),
    disabledOnSurface = lerp(start.disabledOnSurface, stop.disabledOnSurface, fraction),
    surfaceContainer = lerp(start.surfaceContainer, stop.surfaceContainer, fraction),
    onSurfaceContainer = lerp(start.onSurfaceContainer, stop.onSurfaceContainer, fraction),
    onSurfaceContainerVariant = lerp(start.onSurfaceContainerVariant, stop.onSurfaceContainerVariant, fraction),
    surfaceContainerHigh = lerp(start.surfaceContainerHigh, stop.surfaceContainerHigh, fraction),
    onSurfaceContainerHigh = lerp(start.onSurfaceContainerHigh, stop.onSurfaceContainerHigh, fraction),
    surfaceContainerHighest = lerp(start.surfaceContainerHighest, stop.surfaceContainerHighest, fraction),
    onSurfaceContainerHighest = lerp(start.onSurfaceContainerHighest, stop.onSurfaceContainerHighest, fraction),
    outline = lerp(start.outline, stop.outline, fraction),
    dividerLine = lerp(start.dividerLine, stop.dividerLine, fraction),
    windowDimming = lerp(start.windowDimming, stop.windowDimming, fraction),
    sliderKeyPoint = lerp(start.sliderKeyPoint, stop.sliderKeyPoint, fraction),
    sliderKeyPointForeground = lerp(start.sliderKeyPointForeground, stop.sliderKeyPointForeground, fraction),
    sliderBackground = lerp(start.sliderBackground, stop.sliderBackground, fraction),
)

internal fun desktopCmfSupported(sdkInt: Int): Boolean = sdkInt >= Build.VERSION_CODES.CINNAMON_BUN

internal fun monetColorSpecOptions(style: ThemePaletteStyle): List<ThemeColorSpec> = when (style) {
    ThemePaletteStyle.Cmf -> emptyList()
    ThemePaletteStyle.TonalSpot,
    ThemePaletteStyle.Neutral,
    ThemePaletteStyle.Vibrant,
    ThemePaletteStyle.Expressive -> ThemeColorSpec.entries
    else -> listOf(ThemeColorSpec.Spec2021)
}

@Composable
private fun rememberDesktopCmfSeed(enabled: Boolean): Color? {
    if (!enabled || !desktopCmfSupported(Build.VERSION.SDK_INT)) return null
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val resolver = context.contentResolver
    fun readPaletteSetting(): String? = runCatching {
        Settings.Secure.getString(resolver, SYSTEM_PALETTE_SETTING)
    }.getOrNull()
    var paletteSetting by remember(resolver) { mutableStateOf(readPaletteSetting()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                paletteSetting = readPaletteSetting()
            }
        }
        val registered = runCatching {
            resolver.registerContentObserver(Settings.Secure.getUriFor(SYSTEM_PALETTE_SETTING), false, observer)
        }.isSuccess
        paletteSetting = readPaletteSetting()
        onDispose { if (registered) resolver.unregisterContentObserver(observer) }
    }
    return remember(context, configuration, paletteSetting) { context.desktopCmfSeed(paletteSetting) }
}

internal fun android.content.Context.desktopCmfSeed(
    paletteSetting: String? = runCatching { Settings.Secure.getString(contentResolver, SYSTEM_PALETTE_SETTING) }.getOrNull(),
): Color? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val seed = paletteSetting?.let { setting ->
        runCatching {
            val hex = JSONObject(setting).getString("android.theme.customization.system_palette")
            Color(AndroidColor.parseColor("#${hex.removePrefix("#")}"))
        }.getOrNull()
    }
    return seed ?: runCatching { Color(getColor(android.R.color.system_accent1_500)) }.getOrNull()
}

/** A null seed delegates to the Miuix platform palette. */
internal fun resolveDynamicColorSeed(
    dynamicColorEnabled: Boolean,
    source: DynamicColorSource,
    playbackArtworkColor: Color?,
    desktopColor: Color? = null,
): Color? = if (!dynamicColorEnabled) {
    null
} else {
    when (source) {
        DynamicColorSource.DESKTOP -> desktopColor
        DynamicColorSource.PLAYBACK_ARTWORK -> playbackArtworkColor ?: desktopColor
    }
}

internal fun AppSettings.toColorSchemeMode(
    dynamicColorSupported: Boolean = true,
): ColorSchemeMode = when (themeMode) {
    ThemeMode.SYSTEM -> if (dynamicColorEnabled && dynamicColorSupported) {
        ColorSchemeMode.MonetSystem
    } else {
        ColorSchemeMode.System
    }

    ThemeMode.LIGHT -> if (dynamicColorEnabled && dynamicColorSupported) {
        ColorSchemeMode.MonetLight
    } else {
        ColorSchemeMode.Light
    }

    ThemeMode.DARK -> if (dynamicColorEnabled && dynamicColorSupported) {
        ColorSchemeMode.MonetDark
    } else {
        ColorSchemeMode.Dark
    }
}
