package com.example.shapes

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Generates a high-detail sculpted 3D human face and cranial contour point cloud
 * with curvature-weighted facial landmarks (brow ridge, irises, nose bridge, lips, jawline).
 */
class HumanFaceGenerator : ShapeGenerator {

    override fun generate(pointCount: Int): ShapeCloud {
        val positions = FloatArray(pointCount * 3)
        val colors = FloatArray(pointCount * 3)
        val sizes = FloatArray(pointCount)
        val brightnesses = FloatArray(pointCount)

        val rng = Random(7079)
        val faceMaskCount = (pointCount * 0.62f).toInt()
        val featureDetailCount = (pointCount * 0.16f).toInt()
        val craniumCount = pointCount - faceMaskCount - featureDetailCount

        var idx = 0

        fun emitFacePoint(onlyLandmarks: Boolean) {
            var tries = 0
            while (true) {
                tries++
                val u = rng.nextFloat() * 2f - 1f
                val v = rng.nextFloat() * 2f - 1f

                val chinTaper = if (v < 0f) 1f + v * 0.36f else 1f - v * 0.16f
                val x = u * 0.82f * chinTaper
                val y = v * 1.12f

                val normR2 = (x / (0.82f * chinTaper)).let { it * it } + (y / 1.12f).let { it * it }
                if (normR2 > 1.0f) continue

                val eyeX = abs(x) - 0.28f
                val eyeY = y - 0.19f
                val eyeDist = sqrt(eyeX * eyeX + eyeY * eyeY)
                val isIris = eyeDist in 0.030f..0.074f
                val isLip = (abs(x) < 0.24f && abs(y + 0.43f) < 0.085f)
                val isNose = (abs(x) < 0.12f && y in -0.22f..0.28f)
                val isJawEdge = normR2 in 0.78f..1.0f && y < 0.1f

                if (onlyLandmarks && !(isIris || isLip || isNose || isJawEdge) && tries < 10) {
                    continue
                }

                var z = sqrt((1f - normR2).coerceAtLeast(0f)) * 0.62f
                val brow = exp2D(x * 0.9f, y - 0.34f, 0.45f, 0.10f) * 0.11f
                val socket = -exp(-(eyeDist * eyeDist) / (0.14f * 0.14f)) * 0.16f
                val eyeball = exp(-(eyeDist * eyeDist) / (0.065f * 0.065f)) * 0.11f
                val noseRidge = exp2D(x, y - 0.04f, 0.095f, 0.26f) * 0.24f
                val noseTip = exp2D(x, y + 0.14f, 0.11f, 0.095f) * 0.18f
                val cheek = exp2D(abs(x) - 0.38f, y + 0.05f, 0.22f, 0.16f) * 0.10f
                val upperLip = exp2D(x, y + 0.39f, 0.20f, 0.045f) * 0.11f
                val lowerLip = exp2D(x, y + 0.47f, 0.17f, 0.048f) * 0.10f
                val mouthCrease = -exp2D(x, y + 0.43f, 0.19f, 0.020f) * 0.05f
                val chin = exp2D(x, y + 0.78f, 0.20f, 0.14f) * 0.10f

                z += brow + socket + eyeball + noseRidge + noseTip + cheek + upperLip + lowerLip + mouthCrease + chin

                val pBase = idx * 3
                positions[pBase] = x
                positions[pBase + 1] = y
                positions[pBase + 2] = z

                val colorT = when {
                    isIris -> 0.05f
                    isLip -> 0.72f
                    else -> ((z + 0.1f) / 1.0f * 0.45f + (1f - (y + 1.12f) / 2.24f) * 0.45f).coerceIn(0f, 1f)
                }
                val highlight = if (isIris) 0.65f else ((z - 0.35f) * 0.8f).coerceIn(0f, 0.48f)
                PaletteColors.assignGradientColor(colors, idx, colorT, highlight)
                sizes[idx] = if (isIris) 1.02f else 0.70f + rng.nextFloat() * 0.42f
                brightnesses[idx] = if (isIris) 1.35f else 0.88f + highlight * 0.52f
                idx++
                break
            }
        }

        for (i in 0 until faceMaskCount) emitFacePoint(onlyLandmarks = false)
        for (i in 0 until featureDetailCount) emitFacePoint(onlyLandmarks = true)

        for (i in idx until idx + craniumCount) {
            val u = rng.nextFloat() * 2f - 1f
            val phi = PI.toFloat() + rng.nextFloat() * PI.toFloat()
            val s = sqrt((1f - u * u).coerceAtLeast(0f))

            val x = cos(phi) * s * 0.78f
            val y = u * 1.06f + 0.06f
            val z = sin(phi) * s * 0.88f

            val pBase = i * 3
            positions[pBase] = x
            positions[pBase + 1] = y
            positions[pBase + 2] = z

            PaletteColors.assignGradientColor(colors, i, 0.58f + rng.nextFloat() * 0.38f, 0.05f)
            sizes[i] = 0.65f + rng.nextFloat() * 0.35f
            brightnesses[i] = 0.62f
        }

        return ShapeCloud(pointCount, positions, colors, sizes, brightnesses)
    }

    private fun exp2D(x: Float, y: Float, sx: Float, sy: Float): Float {
        val rx = x / sx
        val ry = y / sy
        return exp(-(rx * rx + ry * ry))
    }
}
