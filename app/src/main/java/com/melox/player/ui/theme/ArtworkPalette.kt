@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.melox.player.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.melox.player.model.AppSettings
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.theme.colorsFromSeed

internal data class ArtworkContainerColors(val background: Color, val foreground: Color)

internal data class ArtworkPalette(
    val style: ThemePaletteStyle = ThemePaletteStyle.Cmf,
    val spec: ThemeColorSpec = ThemeColorSpec.Spec2021,
) {
    fun lightPrimary(seed: Color): Color = colorsFromSeed(seed, spec, style, false).primary

    fun containerColors(seed: Color, dark: Boolean): ArtworkContainerColors {
        // RemoteViews needs the same Miuix seed mapping outside a composition.
        val colors = colorsFromSeed(seed, spec, style, dark)
        return ArtworkContainerColors(colors.primaryContainer, colors.onPrimaryContainer)
    }
}

internal val LocalArtworkPalette = staticCompositionLocalOf { ArtworkPalette() }

internal fun AppSettings.artworkPalette(): ArtworkPalette =
    if (dynamicColorEnabled) ArtworkPalette(dynamicColorPaletteStyle, dynamicColorSpec) else ArtworkPalette()
