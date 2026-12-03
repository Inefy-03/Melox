package com.melox.player

import androidx.compose.ui.graphics.Color
import com.melox.player.ui.component.playback.DynamicFlowForeground
import com.melox.player.ui.component.playback.DynamicFlowMesh
import com.melox.player.ui.component.playback.dynamicFlowBlurRadius
import com.melox.player.ui.component.playback.dynamicFlowDownsampleFactor
import com.melox.player.ui.component.playback.dynamicFlowGaussianBoxSizes
import com.melox.player.ui.component.playback.PLAYBACK_BACKGROUND_TRANSITION_DURATION_MILLIS
import com.melox.player.ui.component.playback.PLAYER_TRACK_ARTWORK_CROSSFADE_DURATION_MILLIS
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicFlowTransitionTest {
    @Test
    fun backgroundsAndForegroundArtworkUseTheSameDuration() {
        assertEquals(400, PLAYER_TRACK_ARTWORK_CROSSFADE_DURATION_MILLIS)
        assertEquals(400, PLAYBACK_BACKGROUND_TRANSITION_DURATION_MILLIS)
    }

    @Test
    fun adaptiveForegroundInterpolatesColorAndOpacityFromTheSameFraction() {
        val dark = DynamicFlowForeground(Color.White, 0f)
        val light = DynamicFlowForeground(Color(0xFF282828), 1f)
        assertEquals(dark, dark.interpolateTo(light, 0f))
        assertEquals(light, dark.interpolateTo(light, 1f))
        assertEquals(dark, dark.interpolateTo(dark, 0.5f))
        val middle = dark.interpolateTo(light, 0.5f)
        assertEquals(0.5f, middle.lightFraction, 0f)
        assertTrue(middle.color.red > light.color.red && middle.color.red < dark.color.red)
    }

    @Test
    fun meshPerturbsEdgesWithinTheOverscanSafeArea() {
        val width = 100
        val height = 80
        val vertices = FloatArray(72)
        DynamicFlowMesh(123).fillVertices(vertices, width, height, timeMillis = 12_000L)

        fun value(column: Int, row: Int, axis: Int): Float =
            vertices[(row * 6 + column) * 2 + axis]

        var edgeHasMoved = false
        for (index in 0..5) {
            assertTrue(value(index, 0, 1) in -height * 0.15f..height * 0.15f)
            assertTrue(value(index, 5, 1) in height * 0.85f..height * 1.15f)
            assertTrue(value(0, index, 0) in -width * 0.15f..width * 0.15f)
            assertTrue(value(5, index, 0) in width * 0.85f..width * 1.15f)
            edgeHasMoved = edgeHasMoved ||
                value(index, 0, 1) != 0f || value(index, 5, 1) != height.toFloat() ||
                value(0, index, 0) != 0f || value(5, index, 0) != width.toFloat()
        }
        assertTrue(edgeHasMoved)
    }

    @Test
    fun meshIsDeterministicSeedSpecificAndMovesItsInteriorOverTime() {
        val initial = FloatArray(72)
        val repeated = FloatArray(72)
        val later = FloatArray(72)
        val differentSeed = FloatArray(72)
        val mesh = DynamicFlowMesh(456)
        mesh.fillVertices(initial, 100, 80, timeMillis = 0L)
        mesh.fillVertices(repeated, 100, 80, timeMillis = 0L)
        mesh.fillVertices(later, 100, 80, timeMillis = 9_000L)
        DynamicFlowMesh(457).fillVertices(differentSeed, 100, 80, timeMillis = 0L)

        assertArrayEquals(initial, repeated, 0f)
        assertNotEquals(initial[42], later[42])
        assertTrue(initial.indices.any { initial[it] != differentSeed[it] })
        assertTrue(initial.indices.any { index ->
            val axis = index % 2
            val base = if (axis == 0) 100f * ((index / 2) % 6) / 5f
            else 80f * ((index / 2) / 6) / 5f
            kotlin.math.abs(initial[index] - base) > if (axis == 0) 6f else 4.8f
        })
    }

    @Test
    fun highDensityFramesUseMoreSamplesWithoutChangingTheirOnScreenBlurWidth() {
        assertEquals(20f, dynamicFlowDownsampleFactor(densityDpi = 420), 0f)
        assertEquals(16f, dynamicFlowDownsampleFactor(densityDpi = 419), 0f)
        assertEquals(18, dynamicFlowBlurRadius(blur = 60f, densityDpi = 420))
        assertEquals(15, dynamicFlowBlurRadius(blur = 60f, densityDpi = 419))
    }

    @Test
    fun highPrecisionDynamicFlowBlurUsesThreeGaussianApproximationPasses() {
        val boxSizes = dynamicFlowGaussianBoxSizes(radius = 18)

        assertArrayEquals(intArrayOf(21, 21, 23), boxSizes)
        assertTrue(boxSizes.all { size -> size > 0 && size % 2 == 1 })
    }
}
