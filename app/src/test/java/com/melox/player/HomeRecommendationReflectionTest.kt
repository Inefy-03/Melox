package com.melox.player

import com.melox.player.ui.component.home.HOME_RECOMMENDATION_REFLECTION_SIZE_PX
import com.melox.player.ui.component.home.createHomeRecommendationReflectionCacheKey
import com.melox.player.ui.screen.home.homeRecommendationBottomEdgeRow
import com.melox.player.ui.screen.home.homeRecommendationCardReady
import com.melox.player.ui.screen.home.homeRecommendationCropPlacement
import com.melox.player.ui.screen.home.homeRecommendationUsesReflection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRecommendationReflectionTest {
    @Test
    fun reflectionCacheKeyTracksArtworkIdentityAndFileVersion() {
        val baseKey = createHomeRecommendationReflectionCacheKey(
            contentUri = "content://media/audio/7",
            dateModifiedEpochSeconds = 10L,
            fileSizeBytes = 20L,
        )

        assertTrue(baseKey.contains("home-recommendation-reflection-v3"))
        assertTrue(baseKey.contains("|$HOME_RECOMMENDATION_REFLECTION_SIZE_PX|"))
        assertNotEquals(
            baseKey,
            createHomeRecommendationReflectionCacheKey(
                contentUri = "content://media/audio/7",
                dateModifiedEpochSeconds = 11L,
                fileSizeBytes = 20L,
            ),
        )
        assertNotEquals(
            baseKey,
            createHomeRecommendationReflectionCacheKey(
                contentUri = "content://media/audio/8",
                dateModifiedEpochSeconds = 10L,
                fileSizeBytes = 20L,
            ),
        )
    }

    @Test
    fun reflectionUsesTheSameCoverCropAtCacheResolution() {
        for (coverSize in listOf(220f, 240f)) {
            val clearPlacement = homeRecommendationCropPlacement(512, 512, coverSize, coverSize)
            val reflectionPlacement = homeRecommendationCropPlacement(96, 96, coverSize, coverSize)

            assertEquals(clearPlacement.top, reflectionPlacement.top, 0.001f)
            assertEquals(clearPlacement.height, reflectionPlacement.height, 0.001f)
        }
    }

    @Test
    fun edgeExtensionSamplesTheLastVisibleRowOfTheCoverCrop() {
        val square = homeRecommendationCropPlacement(512, 512, 240f, 240f)
        val portrait = homeRecommendationCropPlacement(512, 768, 240f, 240f)

        assertEquals(511, homeRecommendationBottomEdgeRow(512, square.top, square.height, 240f))
        assertEquals(639, homeRecommendationBottomEdgeRow(768, portrait.top, portrait.height, 240f))
    }

    @Test
    fun reflectionRequiresTheSettingAndBothBitmaps() {
        assertTrue(homeRecommendationUsesReflection(true, true, true))
        assertFalse(homeRecommendationUsesReflection(false, true, true))
        assertFalse(homeRecommendationUsesReflection(true, false, true))
        assertFalse(homeRecommendationUsesReflection(true, true, false))
    }

    @Test
    fun cardWaitsForEveryBitmapRequiredByTheSelectedPresentation() {
        assertTrue(homeRecommendationCardReady(false, true, false))
        assertFalse(homeRecommendationCardReady(false, false, false))
        assertTrue(homeRecommendationCardReady(true, true, true))
        assertFalse(homeRecommendationCardReady(true, true, false))
        assertFalse(homeRecommendationCardReady(true, false, true))
    }
}
