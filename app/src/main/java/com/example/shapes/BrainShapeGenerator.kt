package com.example.shapes

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Generates an anatomically detailed 3D human brain point cloud featuring:
 * - Distinct left & right cerebral hemispheres separated by the longitudinal fissure
 * - Frontal, parietal, occipital, and temporal lobe proportions + Sylvian fissure indentation
 * - Multi-octave cortical gyri and sulci folds with curvature-weighted crest sampling
 * - Textured cerebellum with fine horizontal folia striations
 * - Tapering brainstem (pons + medulla)
 * - Internal corpus callosum & thalamic neural tracts for deep 3D volume
 */
class BrainShapeGenerator : ShapeGenerator {

    override fun generate(pointCount: Int): ShapeCloud {
        val positions = FloatArray(pointCount * 3)
        val colors = FloatArray(pointCount * 3)
        val sizes = FloatArray(pointCount)
        val brightnesses = FloatArray(pointCount)

        val rng = Random(4207)

        val cortexCount = (pointCount * 0.58f).toInt()
        val crestDetailCount = (pointCount * 0.14f).toInt()
        val innerCortexCount = (pointCount * 0.11f).toInt()
        val cerebellumCount = (pointCount * 0.12f).toInt()
        val brainstemCount = pointCount - cortexCount - crestDetailCount - innerCortexCount - cerebellumCount

        var idx = 0

        fun sampleCortexPoint(side: Float, onlyCrests: Boolean) {
            var attempts = 0
            while (true) {
                attempts++
                val u = (rng.nextFloat() * 2f - 1f)
                val phi = rng.nextFloat() * 2f * PI.toFloat()
                val sinTheta = sqrt((1f - u * u).coerceAtLeast(0f))

                val rawX = abs(sinTheta * cos(phi))
                val rawY = u
                val rawZ = sinTheta * sin(phi)

                var x = side * (0.042f + rawX * 0.86f)
                var y = rawY * 0.72f + 0.14f
                var z = rawZ * 1.12f

                if (y < -0.18f) {
                    y = -0.18f + (y + 0.18f) * 0.42f
                }
                if (z > 0.25f) {
                    val frontT = (z - 0.25f) / 0.87f
                    x *= (1f - 0.22f * frontT * frontT)
                    y -= 0.06f * frontT
                }

                val temporalMask = expGaussian(z - 0.08f, 0.36f) *
                    expGaussian(y + 0.12f, 0.24f) *
                    (rawX.pow(1.2f))
                x += side * temporalMask * 0.22f
                y -= temporalMask * 0.18f

                // Subtle lateral Sylvian fissure groove
                val sylvian = expGaussian(y + 0.02f - z * 0.22f, 0.08f) *
                    expGaussian(z - 0.15f, 0.42f) * rawX
                x -= side * sylvian * 0.065f

                val medialTaper = expGaussian(rawX, 0.14f)
                y -= medialTaper * 0.06f

                // 3-octave gyri & sulci folding
                val fold1 = sin(z * 11.5f + y * 5.2f + side * 0.8f) * cos(x * 13.0f - z * 4.5f)
                val fold2 = sin(y * 16.5f - z * 9.0f + x * 6.0f) * 0.5f
                val fold3 = cos(z * 24.0f + x * 21.0f - y * 14.0f) * 0.24f
                val ridge = 1f - abs(fold1 + fold2 + fold3) * 0.62f

                if (onlyCrests && ridge < 0.64f && attempts < 8) continue

                val gyriDisp = (ridge - 0.45f) * 0.078f * (1f - medialTaper * 0.7f)
                val len = sqrt(x * x + y * y + z * z).coerceAtLeast(0.001f)
                x += (x / len) * gyriDisp
                y += (y / len) * gyriDisp
                z += (z / len) * gyriDisp

                val pBase = idx * 3
                positions[pBase] = x
                positions[pBase + 1] = y
                positions[pBase + 2] = z

                val colorT = ((z + 1.15f) / 2.3f * 0.55f + (1f - ridge) * 0.35f).coerceIn(0f, 1f)
                val crestHighlight = ((ridge - 0.48f) * 0.92f).coerceIn(0f, 0.60f)
                PaletteColors.assignGradientColor(colors, idx, colorT, crestHighlight)

                sizes[idx] = if (onlyCrests) {
                    0.68f + crestHighlight * 0.72f
                } else {
                    0.76f + ridge.coerceIn(0f, 1f) * 0.62f
                }
                brightnesses[idx] = if (onlyCrests) {
                    0.92f + crestHighlight * 0.95f
                } else {
                    0.72f + crestHighlight * 0.88f
                }
                idx++
                break
            }
        }

        // 1. Cerebral Cortex base surface
        for (i in 0 until cortexCount) {
            sampleCortexPoint(side = if (i % 2 == 0) 1f else -1f, onlyCrests = false)
        }

        // 1b. Curvature-weighted cortical ridge sampling for razor-sharp gyri contours
        for (i in 0 until crestDetailCount) {
            sampleCortexPoint(side = if (i % 2 == 0) 1f else -1f, onlyCrests = true)
        }

        // 2. Subcortical / Corpus Callosum neural tracts
        for (i in 0 until innerCortexCount) {
            val archT = rng.nextFloat() * PI.toFloat()
            val spreadX = (rng.nextFloat() * 2f - 1f) * 0.55f
            val rArch = 0.34f + rng.nextFloat() * 0.24f
            val x = spreadX
            val y = sin(archT) * rArch * 0.85f + 0.02f
            val z = cos(archT) * rArch * 1.15f + 0.05f

            val pBase = idx * 3
            positions[pBase] = x + (rng.nextFloat() - 0.5f) * 0.07f
            positions[pBase + 1] = y + (rng.nextFloat() - 0.5f) * 0.07f
            positions[pBase + 2] = z + (rng.nextFloat() - 0.5f) * 0.07f

            PaletteColors.assignGradientColor(colors, idx, 0.15f + rng.nextFloat() * 0.25f, 0.45f)
            sizes[idx] = 0.70f + rng.nextFloat() * 0.46f
            brightnesses[idx] = 1.05f
            idx++
        }

        // 3. Cerebellum with horizontal folia striations
        for (i in 0 until cerebellumCount) {
            val side = if (i % 2 == 0) 1f else -1f
            val u = rng.nextFloat() * 2f - 1f
            val phi = rng.nextFloat() * 2f * PI.toFloat()
            val s = sqrt((1f - u * u).coerceAtLeast(0f))

            val rx = abs(s * cos(phi))
            val ry = u
            val rz = s * sin(phi)

            val folia = sin(ry * 28f) * 0.024f
            val x = side * (0.03f + rx * 0.48f) + side * folia * 0.5f
            val y = -0.34f + ry * 0.23f + folia
            val z = -0.56f + rz * 0.30f

            val pBase = idx * 3
            positions[pBase] = x
            positions[pBase + 1] = y
            positions[pBase + 2] = z

            PaletteColors.assignGradientColor(colors, idx, 0.65f + (folia + 0.025f) * 4f, 0.18f)
            sizes[idx] = 0.70f + rng.nextFloat() * 0.42f
            brightnesses[idx] = 0.86f
            idx++
        }

        // 4. Brainstem (pons + tapering medulla)
        for (i in 0 until brainstemCount) {
            val h = rng.nextFloat()
            val theta = rng.nextFloat() * 2f * PI.toFloat()
            val ponsBulge = expGaussian(h - 0.24f, 0.18f) * 0.06f
            val radius = (0.145f * (1f - h * 0.42f) + ponsBulge) * (0.75f + 0.25f * rng.nextFloat())

            val x = cos(theta) * radius
            val y = -0.22f - h * 0.66f
            val z = -0.18f - h * 0.14f + sin(theta) * radius + ponsBulge * 0.7f

            val pBase = idx * 3
            positions[pBase] = x
            positions[pBase + 1] = y
            positions[pBase + 2] = z

            PaletteColors.assignGradientColor(colors, idx, 0.45f + h * 0.45f, 0.22f)
            sizes[idx] = 0.66f + rng.nextFloat() * 0.40f
            brightnesses[idx] = 0.80f
            idx++
        }

        return ShapeCloud(pointCount, positions, colors, sizes, brightnesses)
    }

    private fun expGaussian(x: Float, sigma: Float): Float {
        val ratio = x / sigma
        return exp(-ratio * ratio)
    }
}
