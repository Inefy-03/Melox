// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.melox.player.ui.glass.internal

import kotlin.math.sqrt

/** Quintic smoothing function for the rim profile. */
internal fun smooth5Map(t: Float): Float {
    val x = (0.5f + 0.5f * t).coerceIn(0f, 1f)
    val s = x * x * x * (x * (x * 6f - 15f) + 10f)
    return (s - 0.5f) * 2f
}

/**
 * Rim-depth threshold that keeps the anti-aliased band fixed in screen pixels.
 *
 * @param band Width of the anti-aliased band, in full-resolution pixels.
 * @param edgeFullPx Rim width, in full-resolution pixels.
 */
internal fun coverageThreshold(band: Float, edgeFullPx: Float): Float {
    val ratio = (band / if (edgeFullPx > 1f) edgeFullPx else 1f).coerceIn(0f, 1f)
    return smooth5Map(sqrt(ratio))
}
