package com.example.shapes

import com.example.R

enum class ShapeType(
    val id: String,
    val titleResId: Int,
    val descResId: Int
) {
    BRAIN("brain", R.string.shape_brain, R.string.shape_brain_desc),
    SPHERE("sphere", R.string.shape_sphere, R.string.shape_sphere_desc),
    TORUS("torus", R.string.shape_torus, R.string.shape_torus_desc),
    DNA_HELIX("dna", R.string.shape_dna, R.string.shape_dna_desc),
    HUMAN_FACE("face", R.string.shape_face, R.string.shape_face_desc),
    SPIRAL("spiral", R.string.shape_spiral, R.string.shape_spiral_desc),
    TEXT_3D("text", R.string.shape_text, R.string.shape_text_desc),
    GALAXY("galaxy", R.string.shape_galaxy, R.string.shape_galaxy_desc)
}

class ShapeCloud(
    val pointCount: Int,
    val positions: FloatArray,
    val colors: FloatArray,
    val sizes: FloatArray,
    val brightnesses: FloatArray
)

interface ShapeGenerator {
    fun generate(pointCount: Int): ShapeCloud
}

object PaletteColors {
    // Cyan (#00F0FF), Electric Blue (#2979FF), Violet (#9D4EDD), Star White (#EEF6FF)
    fun assignGradientColor(
        outColors: FloatArray,
        index: Int,
        t: Float,
        highlight: Float = 0f
    ) {
        val clamped = t.coerceIn(0f, 1f)
        val r: Float
        val g: Float
        val b: Float
        if (clamped < 0.5f) {
            val u = clamped * 2f
            // Cyan -> Electric Blue
            r = lerp(0.00f, 0.16f, u)
            g = lerp(0.94f, 0.47f, u)
            b = lerp(1.00f, 1.00f, u)
        } else {
            val u = (clamped - 0.5f) * 2f
            // Electric Blue -> Violet
            r = lerp(0.16f, 0.62f, u)
            g = lerp(0.47f, 0.31f, u)
            b = lerp(1.00f, 0.87f, u)
        }

        val h = highlight.coerceIn(0f, 0.7f)
        val base = index * 3
        outColors[base] = lerp(r, 0.94f, h)
        outColors[base + 1] = lerp(g, 0.97f, h)
        outColors[base + 2] = lerp(b, 1.00f, h)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
