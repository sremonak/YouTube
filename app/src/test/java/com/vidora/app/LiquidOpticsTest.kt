package com.vidora.app

import androidx.compose.ui.graphics.Color
import com.vidora.app.ui.theme.LiquidOptics
import com.vidora.app.ui.theme.contrastRatio
import org.junit.Assert.*
import org.junit.Test

class LiquidOpticsTest {
    @Test fun linkAndSecondaryInkStayReadableAcrossColouredScenesAndFrostedPanels() {
        for (background in listOf(Color.White, Color.Black, Color(0xFF0F0F0F))) {
            val scene = LiquidOptics.scene(background)
            for (seed in listOf(Color.Red, Color.Yellow, Color.Blue, Color.Green, Color.White, Color.Black, Color.Gray, Color(0xFFBF1E5A))) {
                val ink = LiquidOptics.readableInk(seed, scene)
                assertTrue(scene.contrastSamples().all { contrastRatio(ink, it) >= 4.5f })
            }
        }
    }
    @Test fun sceneHasVisibleColourAndPositionVariationRatherThanTheOldPlainWhiteFill() {
        val light = LiquidOptics.scene(Color.White)
        val dark = LiquidOptics.scene(Color.Black)
        assertNotEquals(Color.White, light.base)
        assertNotEquals(light.sample(0.1f, 0.1f, 360f, 720f), light.sample(0.9f, 0.9f, 360f, 720f))
        assertNotEquals(dark.sample(0.1f, 0.1f, 360f, 720f), dark.sample(0.9f, 0.9f, 360f, 720f))
        assertEquals(1f, light.base.alpha); assertEquals(1f, dark.base.alpha)
        assertTrue(light.lights.all { it.radius > 0f && it.color.alpha in 0f..1f })
    }
}
