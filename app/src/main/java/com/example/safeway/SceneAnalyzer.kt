package com.example.safeway

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** Analisis gelap/terang langsung di HP (tanpa internet) + loader foto beresolusi baik. */
object SceneAnalyzer {

    data class Result(
        val avgLuma: Int,          // 0..255
        val darkPercent: Int,      // % piksel sangat gelap
        val brightLabel: String,   // label dari foto
        val lux: Int,              // pembacaan sensor cahaya HP
        val luxLabel: String,      // label dari sensor
        val suggestedCategory: String?
    ) {
        fun chatText(): String {
            val sb = StringBuilder()
            sb.append("Kecerahan foto: $brightLabel (rata-rata $avgLuma/255, $darkPercent% area sangat gelap)\n")
            sb.append("Sensor cahaya HP: $lux lux ($luxLabel)")
            if (suggestedCategory != null) {
                sb.append("\nSaran: area ini layak dilaporkan sebagai titik \"$suggestedCategory\".")
            }
            return sb.toString()
        }

        fun promptFacts(): String =
            "kecerahan foto $brightLabel (luma rata-rata $avgLuma/255, $darkPercent% piksel sangat gelap); " +
                    "sensor cahaya HP $lux lux ($luxLabel)"
    }

    /** Baca foto dari file, kecilkan agar hemat memori, dan putar sesuai EXIF. */
    fun loadBitmap(file: File, maxDim: Int = 1280): Bitmap? {
        if (!file.exists() || file.length() == 0L) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDim) sample *= 2

        val bmp = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null

        val degrees = try {
            when (ExifInterface(file.absolutePath)
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (_: Exception) {
            0
        }
        if (degrees == 0) return bmp
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }

    fun analyze(bmp: Bitmap, lux: Float): Result {
        val w = bmp.width
        val h = bmp.height
        val step = max(1, min(w, h) / 80)
        var sum = 0L
        var dark = 0
        var n = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val c = bmp.getPixel(x, y)
                val l = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)).toInt()
                sum += l
                if (l < 50) dark++
                n++
                x += step
            }
            y += step
        }
        val avg = if (n > 0) (sum / n).toInt() else 0
        val darkPct = if (n > 0) dark * 100 / n else 0

        // Kamera HP otomatis menaikkan exposure di tempat gelap, jadi ambang dibuat rendah
        val brightLabel = when {
            avg < 35 -> "Sangat gelap"
            avg < 70 -> "Gelap"
            avg < 110 -> "Redup"
            avg < 160 -> "Cukup terang"
            else -> "Terang"
        }
        val luxInt = lux.toInt()
        val luxLabel = when {
            lux < 10f -> "Sangat gelap"
            lux < 50f -> "Gelap"
            lux < 200f -> "Redup"
            lux < 1000f -> "Cukup terang"
            else -> "Terang"
        }
        val category = if (avg < 70 || darkPct >= 55) "Gelap" else null
        return Result(avg, darkPct, brightLabel, luxInt, luxLabel, category)
    }
}