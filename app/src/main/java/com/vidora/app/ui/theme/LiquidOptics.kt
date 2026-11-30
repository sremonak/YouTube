package com.vidora.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.hypot

/** Original procedural scene inspired by the user's blue-grey and plum glass references.
 * No reference photograph, website artwork, network asset or wallpaper permission is used. */
object LiquidOptics {
    data class Light(val x: Float, val y: Float, val radius: Float, val color: Color)
    data class Scene(val base: Color, val lights: List<Light>) {
        fun sample(x: Float, y: Float, width: Float, height: Float): Color {
            val extent = maxOf(width, height)
            return lights.fold(base) { below, light ->
                val distance = hypot(x * width - light.x * width, y * height - light.y * height)
                val attenuation = (1f - distance / (light.radius * extent)).coerceIn(0f, 1f)
                light.color.copy(alpha = light.color.alpha * attenuation).compositeOver(below)
            }
        }
        /** Test both the scene and a conservative upper-bound reflected glass highlight. */
        fun contrastSamples(): List<Color> = buildList {
            for ((width, height) in listOf(360f to 720f, 720f to 360f, 840f to 800f)) {
                for (x in 0..6) for (y in 0..6) {
                    val sample = sample(x / 6f, y / 6f, width, height)
                    add(sample)
                    val dark = base.luminance() < 0.5f
                    val frost = (if (dark) Color.Black else Color.White).copy(alpha = 0.32f).compositeOver(sample)
                    add(Color.White.copy(alpha = if (dark) 0.16f else 0.23f).compositeOver(frost))
                }
            }
        }
    }

    fun scene(background: Color): Scene = if (background.luminance() < 0.5f) Scene(
        base = lerp(background, Color(0xFF101426), 0.78f),
        lights = listOf(
            Light(0.06f, 0.18f, 0.82f, Color(0xFF4D719E).copy(alpha = 0.30f)),
            Light(0.93f, 0.58f, 0.70f, Color(0xFF78528C).copy(alpha = 0.29f)),
            Light(0.35f, 1.02f, 0.65f, Color(0xFF317D83).copy(alpha = 0.16f)),
        ),
    ) else Scene(
        base = lerp(background, Color(0xFFC3D4DF), 0.82f),
        lights = listOf(
            Light(0.04f, 0.12f, 0.85f, Color(0xFF699AA8).copy(alpha = 0.26f)),
            Light(0.98f, 0.60f, 0.75f, Color(0xFFA49ABD).copy(alpha = 0.25f)),
            Light(0.28f, 1.02f, 0.68f, Color.White.copy(alpha = 0.55f)),
        ),
    )

    /** Keep links/secondary text readable on both the coloured scene and frosted panels. */
    fun readableInk(seed: Color, scene: Scene, minimum: Float = 4.5f): Color {
        val backgrounds = scene.contrastSamples()
        val target = if (scene.base.luminance() < 0.5f) Color.White else Color.Black
        for (step in 0..100) {
            val candidate = lerp(seed, target, step / 100f)
            if (backgrounds.all { contrastRatio(candidate, it) >= minimum }) return candidate
        }
        return target
    }
}
