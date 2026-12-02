package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint

enum class DocumentFilter(val displayName: String) {
    ORIGINAL("Original"),
    MAGIC_COLOR("Enhanced"),
    GRAYSCALE("Grayscale"),
    BLACK_AND_WHITE("B&W Clean")
}

object BitmapFilterUtils {

    fun applyFilter(source: Bitmap, filter: DocumentFilter): Bitmap {
        return when (filter) {
            DocumentFilter.ORIGINAL -> source
            DocumentFilter.GRAYSCALE -> toGrayscale(source)
            DocumentFilter.MAGIC_COLOR -> toMagicColor(source)
            DocumentFilter.BLACK_AND_WHITE -> toBlackAndWhite(source)
        }
    }

    private fun toGrayscale(src: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint()
        val matrix = ColorMatrix()
        matrix.setSaturation(0f)
        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(src, 0f, 0f, paint)
        return result
    }

    private fun toMagicColor(src: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint()

        // Boost contrast and brightness for clear document text and punchy colors
        val contrast = 1.35f
        val brightness = 15f
        val cm = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, brightness,
                0f, contrast, 0f, 0f, brightness,
                0f, 0f, contrast, 0f, brightness,
                0f, 0f, 0f, 1f, 0f
            )
        )
        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(src, 0f, 0f, paint)
        return result
    }

    private fun toBlackAndWhite(src: Bitmap): Bitmap {
        val width = src.width
        val height = src.height
        val grayBitmap = toGrayscale(src)
        val pixels = IntArray(width * height)
        grayBitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        // Otsu / Adaptive thresholding approximation
        var sum = 0L
        for (p in pixels) {
            sum += (p and 0xFF)
        }
        val avg = (sum / pixels.size).toInt()
        val threshold = (avg * 0.95).toInt().coerceIn(80, 185)

        for (i in pixels.indices) {
            val lum = pixels[i] and 0xFF
            pixels[i] = if (lum > threshold) Color.WHITE else Color.BLACK
        }

        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        result.setPixels(pixels, 0, width, 0, 0, width, height)
        return result
    }
}
