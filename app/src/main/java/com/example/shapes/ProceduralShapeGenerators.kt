package com.example.shapes

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class SphereGenerator : ShapeGenerator {
    override fun generate(pointCount: Int): ShapeCloud {
        val positions = FloatArray(pointCount * 3)
        val colors = FloatArray(pointCount * 3)
        val sizes = FloatArray(pointCount)
        val brightnesses = FloatArray(pointCount)

        val rng = Random(2025)
        val goldenAngle = PI.toFloat() * (3f - sqrt(5f))
        val outerCount = (pointCount * 0.78f).toInt()

        for (i in 0 until pointCount) {
            val isOuter = i < outerCount
            val localIdx = if (isOuter) i else i - outerCount
            val total = if (isOuter) outerCount else (pointCount - outerCount).coerceAtLeast(1)

            val yNorm = 1f - (localIdx / (total - 1f).coerceAtLeast(1f)) * 2f
            val radiusAtY = sqrt((1f - yNorm * yNorm).coerceAtLeast(0f))
            val theta = goldenAngle * localIdx

            val shellR = if (isOuter) {
                1.18f + 0.03f * sin(yNorm * 14f)
            } else {
                0.56f + rng.nextFloat() * 0.22f
            }

            val base = i * 3
            positions[base] = cos(theta) * radiusAtY * shellR
            positions[base + 1] = yNorm * shellR
            positions[base + 2] = sin(theta) * radiusAtY * shellR

            val t = ((yNorm + 1f) * 0.5f * 0.65f + (if (isOuter) 0.1f else 0.35f)).coerceIn(0f, 1f)
            PaletteColors.assignGradientColor(colors, i, t, if (isOuter) 0.2f else 0.45f)
            sizes[i] = if (isOuter) 0.85f + rng.nextFloat() * 0.45f else 0.7f + rng.nextFloat() * 0.4f
            brightnesses[i] = if (isOuter) 0.92f else 1.1f
        }
        return ShapeCloud(pointCount, positions, colors, sizes, brightnesses)
    }
}

class TorusGenerator : ShapeGenerator {
    override fun generate(pointCount: Int): ShapeCloud {
        val positions = FloatArray(pointCount * 3)
        val colors = FloatArray(pointCount * 3)
        val sizes = FloatArray(pointCount)
        val brightnesses = FloatArray(pointCount)

        val rng = Random(3031)
        val majorR = 1.02f
        val minorR = 0.42f
        val tilt = 0.42f
        val cosT = cos(tilt)
        val sinT = sin(tilt)

        for (i in 0 until pointCount) {
            val f = i.toFloat() / pointCount
            val u = f * 2f * PI.toFloat() * 37f + rng.nextFloat() * 0.08f
            val v = f * 2f * PI.toFloat() * 113f + rng.nextFloat() * 0.14f
            val shellScale = if (i % 6 == 0) 0.55f + rng.nextFloat() * 0.35f else 1.0f
            val r = minorR * shellScale

            val rawX = (majorR + r * cos(v)) * cos(u)
            val rawY = r * sin(v)
            val rawZ = (majorR + r * cos(v)) * sin(u)

            val base = i * 3
            positions[base] = rawX
            positions[base + 1] = rawY * cosT - rawZ * sinT
            positions[base + 2] = rawY * sinT + rawZ * cosT

            val colorT = ((sin(u * 2f + v) + 1f) * 0.5f).coerceIn(0f, 1f)
            PaletteColors.assignGradientColor(colors, i, colorT, if (i % 8 == 0) 0.45f else 0.18f)
            sizes[i] = 0.78f + rng.nextFloat() * 0.58f
            brightnesses[i] = 0.85f + (cos(v) * 0.25f)
        }
        return ShapeCloud(pointCount, positions, colors, sizes, brightnesses)
    }
}

class DnaHelixGenerator : ShapeGenerator {
    override fun generate(pointCount: Int): ShapeCloud {
        val positions = FloatArray(pointCount * 3)
        val colors = FloatArray(pointCount * 3)
        val sizes = FloatArray(pointCount)
        val brightnesses = FloatArray(pointCount)

        val rng = Random(4049)
        val backboneCount = (pointCount * 0.66f).toInt()
        val rungCount = pointCount - backboneCount
        val turns = 2.6f
        val height = 2.5f
        val helixRadius = 0.62f
        val tilt = 0.28f
        val cosT = cos(tilt)
        val sinT = sin(tilt)

        for (i in 0 until pointCount) {
            var x: Float
            var y: Float
            var z: Float
            var colorT: Float
            var highlight = 0.2f

            if (i < backboneCount) {
                val strand = if (i % 2 == 0) 0f else PI.toFloat()
                val t = (i / 2).toFloat() / (backboneCount / 2f).coerceAtLeast(1f)
                val angle = t * turns * 2f * PI.toFloat() + strand
                val tubeAngle = rng.nextFloat() * 2f * PI.toFloat()
                val tubeR = 0.055f * sqrt(rng.nextFloat())

                x = cos(angle) * helixRadius + cos(tubeAngle) * tubeR
                y = (t - 0.5f) * height + (rng.nextFloat() - 0.5f) * 0.03f
                z = sin(angle) * helixRadius + sin(tubeAngle) * tubeR
                colorT = if (strand == 0f) 0.12f + t * 0.25f else 0.62f + t * 0.28f
                highlight = 0.35f
            } else {
                val rungIndex = i - backboneCount
                val numRungs = 20
                val rungId = rungIndex % numRungs
                val rungT = (rungId + 0.5f) / numRungs
                val angle = rungT * turns * 2f * PI.toFloat()
                val bridge = rng.nextFloat() * 2f - 1f // -1 to +1 across diameter

                x = cos(angle) * helixRadius * bridge + (rng.nextFloat() - 0.5f) * 0.03f
                y = (rungT - 0.5f) * height + (rng.nextFloat() - 0.5f) * 0.025f
                z = sin(angle) * helixRadius * bridge + (rng.nextFloat() - 0.5f) * 0.03f
                colorT = ((bridge + 1f) * 0.5f).coerceIn(0f, 1f)
                highlight = 0.18f
            }

            // Slight aesthetic Z/X tilt
            val rx = x * cosT - y * sinT
            val ry = x * sinT + y * cosT

            val base = i * 3
            positions[base] = rx
            positions[base + 1] = ry
            positions[base + 2] = z

            PaletteColors.assignGradientColor(colors, i, colorT, highlight)
            sizes[i] = 0.78f + rng.nextFloat() * 0.52f
            brightnesses[i] = 0.88f + highlight * 0.4f
        }
        return ShapeCloud(pointCount, positions, colors, sizes, brightnesses)
    }
}

class SpiralGenerator : ShapeGenerator {
    override fun generate(pointCount: Int): ShapeCloud {
        val positions = FloatArray(pointCount * 3)
        val colors = FloatArray(pointCount * 3)
        val sizes = FloatArray(pointCount)
        val brightnesses = FloatArray(pointCount)

        val rng = Random(5051)
        val arms = 3
        for (i in 0 until pointCount) {
            val arm = i % arms
            val t = (i / arms).toFloat() / (pointCount / arms.toFloat()).coerceAtLeast(1f)
            val theta = t * 5.5f * 2f * PI.toFloat() + arm * (2f * PI.toFloat() / arms)
            val radius = 0.08f + t.pow(0.82f) * 1.45f
            val tubeSpread = (1f - t * 0.35f) * 0.08f

            val x = cos(theta) * radius + (rng.nextFloat() - 0.5f) * tubeSpread
            val y = (t - 0.5f) * 1.7f + sin(theta * 2f) * 0.08f + (rng.nextFloat() - 0.5f) * tubeSpread
            val z = sin(theta) * radius + (rng.nextFloat() - 0.5f) * tubeSpread

            val base = i * 3
            positions[base] = x
            positions[base + 1] = y
            positions[base + 2] = z

            PaletteColors.assignGradientColor(colors, i, t, (1f - t) * 0.5f)
            sizes[i] = 0.75f + (1f - t * 0.4f) * 0.55f
            brightnesses[i] = 0.82f + (1f - t) * 0.45f
        }
        return ShapeCloud(pointCount, positions, colors, sizes, brightnesses)
    }
}

class GalaxyGenerator : ShapeGenerator {
    override fun generate(pointCount: Int): ShapeCloud {
        val positions = FloatArray(pointCount * 3)
        val colors = FloatArray(pointCount * 3)
        val sizes = FloatArray(pointCount)
        val brightnesses = FloatArray(pointCount)

        val rng = Random(6067)
        val coreCount = (pointCount * 0.20f).toInt()
        val haloCount = (pointCount * 0.12f).toInt()
        val arms = 4
        val tiltX = 0.55f
        val cosT = cos(tiltX)
        val sinT = sin(tiltX)

        for (i in 0 until pointCount) {
            var x: Float
            var y: Float
            var z: Float
            var colorT: Float
            var highlight: Float

            if (i < coreCount) {
                val u = rng.nextFloat() * 2f - 1f
                val phi = rng.nextFloat() * 2f * PI.toFloat()
                val r = rng.nextFloat().pow(1.6f) * 0.42f
                val s = sqrt((1f - u * u).coerceAtLeast(0f))
                x = s * cos(phi) * r * 1.25f
                y = u * r * 0.65f
                z = s * sin(phi) * r
                colorT = 0.08f
                highlight = 0.62f
            } else if (i < coreCount + haloCount) {
                val u = rng.nextFloat() * 2f - 1f
                val phi = rng.nextFloat() * 2f * PI.toFloat()
                val r = 0.55f + rng.nextFloat() * 1.25f
                val s = sqrt((1f - u * u).coerceAtLeast(0f))
                x = s * cos(phi) * r
                y = u * r * 0.55f
                z = s * sin(phi) * r
                colorT = 0.55f + rng.nextFloat() * 0.45f
                highlight = 0.1f
            } else {
                val arm = i % arms
                val r = 0.22f + rng.nextFloat().pow(0.78f) * 1.52f
                val spinAngle = r * 2.65f + arm * (2f * PI.toFloat() / arms)
                val scatter = (rng.nextFloat() - 0.5f) * (0.14f + r * 0.14f)
                x = cos(spinAngle) * r + scatter
                y = (rng.nextFloat() - 0.5f) * (0.14f * (1.2f - r * 0.45f).coerceAtLeast(0.25f))
                z = sin(spinAngle) * r + (rng.nextFloat() - 0.5f) * (0.14f + r * 0.14f)
                colorT = ((r - 0.2f) / 1.5f).coerceIn(0f, 1f)
                highlight = if (rng.nextFloat() > 0.9f) 0.55f else 0.12f
            }

            val ry = y * cosT - z * sinT
            val rz = y * sinT + z * cosT

            val base = i * 3
            positions[base] = x
            positions[base + 1] = ry
            positions[base + 2] = rz

            PaletteColors.assignGradientColor(colors, i, colorT, highlight)
            sizes[i] = 0.65f + rng.nextFloat() * 0.72f
            brightnesses[i] = 0.78f + highlight * 0.8f
        }
        return ShapeCloud(pointCount, positions, colors, sizes, brightnesses)
    }
}
