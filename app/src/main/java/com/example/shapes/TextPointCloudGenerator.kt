package com.example.shapes

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.BidiFormatter
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.max
import kotlin.random.Random

/**
 * Converts custom text strings into an auto-centered, auto-scaled volumetric 3D particle point cloud.
 * Uses Android StaticLayout + BidiFormatter so Latin text works immediately and Persian/Arabic
 * right-to-left (RTL) scripts shape and align naturally.
 */
class TextPointCloudGenerator(
    private val rawText: String = "NEURO"
) : ShapeGenerator {

    companion object {
        private val RTL_REGEX = Regex("[\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF\\uFB50-\\uFDFF\\uFE70-\\uFEFF]")

        fun isRightToLeft(text: String): Boolean = RTL_REGEX.containsMatchIn(text)
    }

    override fun generate(pointCount: Int): ShapeCloud {
        val cleanText = rawText.trim().ifEmpty { "NEURO" }.take(24)
        val positions = FloatArray(pointCount * 3)
        val colors = FloatArray(pointCount * 3)
        val sizes = FloatArray(pointCount)
        val brightnesses = FloatArray(pointCount)
        val rng = Random(cleanText.hashCode())

        val bitmapWidth = 768
        val bitmapHeight = 256
        val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.BLACK)

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = computeOptimalTextSize(cleanText, bitmapWidth - 48f)
        }

        // Bidi / RTL-ready text shaping via StaticLayout
        val shapedText = if (isRightToLeft(cleanText)) {
            BidiFormatter.getInstance(true).unicodeWrap(cleanText)
        } else {
            cleanText
        }

        val layout = StaticLayout.Builder
            .obtain(shapedText, 0, shapedText.length, textPaint, bitmapWidth - 32)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setMaxLines(2)
            .build()

        canvas.save()
        val verticalOffset = ((bitmapHeight - layout.height) / 2f).coerceAtLeast(8f)
        canvas.translate(16f, verticalOffset)
        layout.draw(canvas)
        canvas.restore()

        val pixels = IntArray(bitmapWidth * bitmapHeight)
        bitmap.getPixels(pixels, 0, bitmapWidth, 0, 0, bitmapWidth, bitmapHeight)
        bitmap.recycle()

        // Collect lit pixel coordinates & bounding box for exact centering/scaling
        val litX = IntArray(pixels.size / 2)
        val litY = IntArray(pixels.size / 2)
        var litCount = 0
        var minX = bitmapWidth
        var maxX = 0
        var minY = bitmapHeight
        var maxY = 0

        for (y in 0 until bitmapHeight) {
            val rowOffset = y * bitmapWidth
            for (x in 0 until bitmapWidth) {
                val pixel = pixels[rowOffset + x]
                val lum = (pixel shr 16) and 0xFF
                if (lum > 72 && litCount < litX.size) {
                    litX[litCount] = x
                    litY[litCount] = y
                    litCount++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (litCount == 0) {
            // Safe geometric fallback if text rendered zero pixels
            return SphereGenerator().generate(pointCount)
        }

        val spanX = max(1, maxX - minX).toFloat()
        val spanY = max(1, maxY - minY).toFloat()
        val centerX = (minX + maxX) * 0.5f
        val centerY = (minY + maxY) * 0.5f
        val targetWidth = 3.05f
        val scale = (targetWidth / spanX).coerceAtMost(1.35f / spanY)

        val extrudeLayers = 5
        val depthThickness = 0.28f

        for (i in 0 until pointCount) {
            val sampleIdx = (i * 29 + rng.nextInt(litCount)) % litCount
            val px = litX[sampleIdx].toFloat()
            val py = litY[sampleIdx].toFloat()

            val normX = (px - centerX) * scale + (rng.nextFloat() - 0.5f) * 0.014f
            val normY = -(py - centerY) * scale + (rng.nextFloat() - 0.5f) * 0.014f
            val layer = i % extrudeLayers
            val zNorm = ((layer.toFloat() / (extrudeLayers - 1)) - 0.5f) * depthThickness +
                (rng.nextFloat() - 0.5f) * 0.02f

            val base = i * 3
            positions[base] = normX
            positions[base + 1] = normY
            positions[base + 2] = zNorm

            val colorT = ((normX / 3.0f) + 0.5f).coerceIn(0f, 1f)
            val frontHighlight = if (zNorm > 0.05f) 0.35f else 0.05f
            PaletteColors.assignGradientColor(colors, i, colorT, frontHighlight)
            sizes[i] = 0.74f + rng.nextFloat() * 0.44f
            brightnesses[i] = if (zNorm > 0f) 1.05f else 0.72f
        }

        return ShapeCloud(pointCount, positions, colors, sizes, brightnesses)
    }

    private fun computeOptimalTextSize(text: String, maxWidth: Float): Float {
        return when {
            text.length <= 4 -> 148f
            text.length <= 8 -> 112f
            text.length <= 13 -> 82f
            else -> (maxWidth / (text.length * 0.58f)).coerceIn(44f, 72f)
        }
    }
}
