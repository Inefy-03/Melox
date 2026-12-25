package com.melox.player.model

import kotlin.math.roundToInt

internal const val EQUALIZER_BAND_COUNT = 10
internal val flatEqualizerGains = List(EQUALIZER_BAND_COUNT) { 0f }

enum class EqualizerPreset(internal val gains: List<Float>?) {
    CUSTOM(null),
    ROCK(listOf(4f, 1f, -2f, -0.25f, 0f, -2f, 0f, -2f, 0.5f, 4f)),
    JAZZ(listOf(0f, 0f, 0f, -1f, -1f, -3f, -0.5f, 0f, 0f, 0f)),
    POP(listOf(-2f, -0.5f, -5f, -1f, 0f, 0f, -0.5f, -3f, -0.5f, 0f)),
    CLASSICAL(listOf(0f, 0f, 0f, 0f, 0.5f, 3f, 1f, 6f, 2f, 6f)),
    HIP_HOP(listOf(3f, 0f, -3f, -0.5f, -0.5f, -3f, -0.5f, 0f, 0f, 2f)),
    BLUES(listOf(2f, 2f, -6f, -2f, 3f, 1f, 0f, 1f, 0f, 2f)),
    ELECTRONIC(listOf(3f, 1f, -1f, 0f, -0.5f, -3f, -0.5f, 0f, 0f, 0f)),
    METAL(listOf(2f, 0f, 0f, -1.25f, -1f, -4f, 0f, 0f, 0f, 0f)),
}

data class EqualizerSettings(
    val enabled: Boolean = true,
    val preset: EqualizerPreset = EqualizerPreset.CUSTOM,
    val customGains: List<Float> = flatEqualizerGains,
) {
    internal val gains: List<Float> get() = preset.gains ?: customGains
    internal val playbackGains: List<Float> get() = if (enabled) gains else flatEqualizerGains
}

internal data class EqualizerEditSession(
    val settings: EqualizerSettings,
    val hasPresetDraft: Boolean = false,
) {
    fun setEnabled(enabled: Boolean) = copy(settings = settings.copy(enabled = enabled))

    fun selectPreset(preset: EqualizerPreset): EqualizerEditSession =
        if (settings.enabled) copy(settings = settings.copy(preset = preset)) else this

    fun changeGain(band: Int, gain: Float): EqualizerEditSession {
        if (!settings.enabled) return this
        val gains = settings.gains
        val snappedGain = (gain.coerceIn(-6f, 6f) * 2).roundToInt() / 2f
        if (gains[band] == snappedGain) return this
        return copy(
            settings = settings.copy(
                preset = EqualizerPreset.CUSTOM,
                customGains = gains.toMutableList().also { it[band] = snappedGain },
            ),
            hasPresetDraft = hasPresetDraft || settings.preset != EqualizerPreset.CUSTOM,
        )
    }

    fun reset(): EqualizerEditSession =
        if (settings.enabled) EqualizerEditSession(
            settings.copy(preset = EqualizerPreset.CUSTOM, customGains = flatEqualizerGains),
        ) else this
}
