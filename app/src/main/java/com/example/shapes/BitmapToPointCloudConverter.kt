package com.example.shapes

import android.graphics.Bitmap
import android.graphics.Color
import com.example.particle.PaletteTheme
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Explicit geometric reconstruction accuracy level — transparently shown to the user.
 */
enum class DepthQualityLevel(
    val badgeTitle: String,
    val description: String
) {
    LEVEL_1_DEPTH_EXTRUDED(
        "Level 1 • 2D Depth-Extruded",
        "Fast single-image edge & luminance depth relief"
    ),
    LEVEL_2_DEPTH_ASSISTED(
        "Level 2 • AI Depth-Assisted",
        "Foreground-segmented, AI volume-profiled volumetric cloud"
    ),
    LEVEL_3_TRUE_3D(
        "Level 3 • True 3D Geometry",
        "Full 360° mathematical or multi-view volumetric point cloud"
    )
}

enum class VolumeShapeModel {
    SPHERICAL,
    BILATERAL_FLAT,
    CYLINDRICAL,
    LAYERED_RELIEF
}

data class BitmapConversionConfig(
    val volumeModel: VolumeShapeModel = VolumeShapeModel.LAYERED_RELIEF,
    val depthThickness: Float = 0.55f,
    val qualityLevel: DepthQualityLevel = DepthQualityLevel.LEVEL_1_DEPTH_EXTRUDED,
    val paletteHint: PaletteTheme? = null,
    val blendSourceColor: Float = 0.72f
)

/**
 * Converts a 2D Bitmap (AI-generated, Gallery photo, or Camera capture) into a volumetric
 * 3D particle point cloud using:
 *  - Border-sampled background removal + luminance/chroma thresholding
 *  - Sobel gradient edge & curvature importance sampling (~55% contour/detail, ~45% interior volume)
 *  - Bilateral / spherical / cylindrical / layered front-back shell depth relief
 */
object BitmapToPointCloudConverter {

    fun convert(
        source: Bitmap,
        targetPoints: Int,
        config: BitmapConversionConfig = BitmapConversionConfig()
    ): ShapeCloud {
        val sampleSize = 192
        val aspect = source.width.toFloat() / source.height.coerceAtLeast(1).toFloat()
        val w = if (aspect >= 1f) sampleSize else (sampleSize * aspect).toInt().coerceAtLeast(32)
        val h = if (aspect >= 1f) (sampleSize / aspect).toInt().coerceAtLeast(32) else sampleSize
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)

        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)

        val luma = FloatArray(w * h)
        val sat = FloatArray(w * h)
        val alphaArr = FloatArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = Color.alpha(c) / 255f
            val r = Color.red(c) / 255f
            val g = Color.green(c) / 255f
            val b = Color.blue(c) / 255f
            luma[i] = (0.299f * r + 0.587f * g + 0.114f * b) * a
            val mx = maxOf(r, maxOf(g, b))
            val mn = minOf(r, minOf(g, b))
            sat[i] = if (mx > 0.001f) (mx - mn) / mx else 0f
            alphaArr[i] = a
        }

        // Estimate background signature from 1px border ring
        var bgR = 0f; var bgG = 0f; var bgB = 0f; var bgCount = 0
        for (x in 0 until w) {
            for (y in intArrayOf(0, h - 1)) {
                val c = pixels[y * w + x]
                bgR += Color.red(c) / 255f
                bgG += Color.green(c) / 255f
                bgB += Color.blue(c) / 255f
                bgCount++
            }
        }
        bgR /= bgCount.coerceAtLeast(1)
        bgG /= bgCount.coerceAtLeast(1)
        bgB /= bgCount.coerceAtLeast(1)
        val bgLuma = 0.299f * bgR + 0.587f * bgG + 0.114f * bgB

        // Foreground mask & Sobel edge magnitude
        val fgMask = BooleanArray(w * h)
        val edgeMag = FloatArray(w * h)
        val distFromCenter = FloatArray(w * h)
        val candidateIndices = ArrayList<Int>(w * h / 2)
        val edgeIndices = ArrayList<Int>(w * h / 4)

        val halfW = w * 0.5f
        val halfH = h * 0.5f

        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val idx = y * w + x
                val c = pixels[idx]
                val a = alphaArr[idx]
                if (a < 0.12f) continue

                val r = Color.red(c) / 255f
                val g = Color.green(c) / 255f
                val b = Color.blue(c) / 255f
                val colorDist = sqrt((r - bgR) * (r - bgR) + (g - bgG) * (g - bgG) + (b - bgB) * (b - bgB))
                val l = luma[idx]

                // Sobel edge gradient
                val gx = -luma[(y - 1) * w + (x - 1)] + luma[(y - 1) * w + (x + 1)] -
                    2f * luma[y * w + (x - 1)] + 2f * luma[y * w + (x + 1)] -
                    luma[(y + 1) * w + (x - 1)] + luma[(y + 1) * w + (x + 1)]
                val gy = -luma[(y - 1) * w + (x - 1)] - 2f * luma[(y - 1) * w + x] - luma[(y - 1) * w + (x + 1)] +
                    luma[(y + 1) * w + (x - 1)] + 2f * luma[(y + 1) * w + x] + luma[(y + 1) * w + (x + 1)]
                val edge = sqrt(gx * gx + gy * gy)
                edgeMag[idx] = edge

                val isNearBlackBg = bgLuma < 0.14f && l < 0.085f && edge < 0.14f
                val isSimilarToBorder = colorDist < 0.14f && edge < 0.12f && (x < w * 0.12f || x > w * 0.88f || y < h * 0.12f || y > h * 0.88f)
                val isNearWhiteBg = bgLuma > 0.85f && l > 0.90f && sat[idx] < 0.12f && edge < 0.15f

                if (!isNearBlackBg && !isSimilarToBorder && !isNearWhiteBg) {
                    fgMask[idx] = true
                    candidateIndices.add(idx)
                    if (edge > 0.16f) {
                        edgeIndices.add(idx)
                    }
                    val nx = (x - halfW) / halfW
                    val ny = (y - halfH) / halfH
                    distFromCenter[idx] = sqrt(nx * nx + ny * ny)
                }
            }
        }

        // Fallback if mask was overly strict
        if (candidateIndices.size < 40) {
            candidateIndices.clear()
            for (y in 1 until h - 1) {
                for (x in 1 until w - 1) {
                    val idx = y * w + x
                    if (luma[idx] > 0.05f || edgeMag[idx] > 0.08f) {
                        candidateIndices.add(idx)
                    }
                }
            }
        }
        if (candidateIndices.isEmpty()) {
            return SphereGenerator().generate(targetPoints)
        }

        val positions = FloatArray(targetPoints * 3)
        val colors = FloatArray(targetPoints * 3)
        val sizes = FloatArray(targetPoints)
        val brightnesses = FloatArray(targetPoints)
        val rng = Random(9137)

        val normScale = 2.35f / maxOf(w, h).toFloat()
        val depthScale = config.depthThickness.coerceIn(0.18f, 1.35f)
        val edgeFraction = if (edgeIndices.isNotEmpty()) 0.45f else 0f
        val edgeBudget = (targetPoints * edgeFraction).toInt()

        for (i in 0 until targetPoints) {
            val pixIdx = if (i < edgeBudget && edgeIndices.isNotEmpty()) {
                edgeIndices[rng.nextInt(edgeIndices.size)]
            } else {
                candidateIndices[rng.nextInt(candidateIndices.size)]
            }

            val py = pixIdx / w
            val px = pixIdx % w
            val jx = (rng.nextFloat() - 0.5f) * 0.9f
            val jy = (rng.nextFloat() - 0.5f) * 0.9f

            val x = (px + jx - halfW) * normScale
            val y = -(py + jy - halfH) * normScale

            val l = luma[pixIdx]
            val edge = edgeMag[pixIdx].coerceIn(0f, 1.5f)
            val rad = (1f - distFromCenter[pixIdx].coerceIn(0f, 1f))
            val signZ = if (i % 2 == 0) 1f else -1f

            val z = when (config.volumeModel) {
                VolumeShapeModel.SPHERICAL -> {
                    val dome = sqrt((1f - (x * x + y * y) * 0.45f).coerceIn(0.05f, 1f))
                    signZ * (dome * 0.72f + l * 0.24f) * depthScale
                }
                VolumeShapeModel.CYLINDRICAL -> {
                    val horiz = sqrt((1f - (x * x) * 0.65f).coerceIn(0.05f, 1f))
                    signZ * (horiz * 0.55f + l * 0.22f) * depthScale
                }
                VolumeShapeModel.BILATERAL_FLAT -> {
                    // Thin organic profile with subtle rib curvature & edge thickness
                    val body = (rad * 0.24f + l * 0.16f) * depthScale
                    signZ * body + sin(abs(x) * 3.1f) * 0.08f
                }
                VolumeShapeModel.LAYERED_RELIEF -> {
                    signZ * (0.14f + l * 0.36f + rad * 0.28f) * depthScale
                }
            }

            val pBase = i * 3
            positions[pBase] = x
            positions[pBase + 1] = y
            positions[pBase + 2] = z + (rng.nextFloat() - 0.5f) * 0.035f

            val c = pixels[pixIdx]
            var r = Color.red(c) / 255f
            var g = Color.green(c) / 255f
            var b = Color.blue(c) / 255f

            // Boost very dim source tones slightly so particles stay luminous in dark space
            val boost = (0.35f + l * 0.65f + edge * 0.3f).coerceIn(0.45f, 1.25f)
            r = (r * boost).coerceIn(0f, 1f)
            g = (g * boost).coerceIn(0f, 1f)
            b = (b * boost).coerceIn(0f, 1f)

            val theme = config.paletteHint
            if (theme != null && config.blendSourceColor < 0.98f) {
                val wSrc = config.blendSourceColor.coerceIn(0f, 1f)
                val (tr, tg, tb) = theme.primaryRgb
                r = r * wSrc + tr * (1f - wSrc)
                g = g * wSrc + tg * (1f - wSrc)
                b = b * wSrc + tb * (1f - wSrc)
            }

            colors[pBase] = r
            colors[pBase + 1] = g
            colors[pBase + 2] = b

            val isEdge = edge > 0.18f
            sizes[i] = if (isEdge) 0.88f + rng.nextFloat() * 0.45f else 0.70f + rng.nextFloat() * 0.42f
            brightnesses[i] = if (isEdge) 1.08f + edge * 0.25f else 0.78f + l * 0.45f
        }

        return ShapeCloud(targetPoints, positions, colors, sizes, brightnesses)
    }
}
