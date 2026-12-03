package com.pixelglory.auto

import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.abs

/** Experimental screenshot-only detector for the inner drawing grid. */
object CanvasDetector {
    data class Result(val bounds: RectF, val width: Float, val height: Float, val aspectError: Float)
    class DetectionException(message: String, val debug: String) : IllegalArgumentException(message)

    fun detect(bitmap: Bitmap): Result {
        val w = bitmap.width; val h = bitmap.height
        if (w < 500 || h < 250) throw DetectionException("Screenshot terlalu kecil.", "Bitmap ${w}x${h}")
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        fun lum(c: Int): Int = (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000
        // The drawing canvas is expected in the central portion of the landscape game UI.
        val x0 = (w * .25f).toInt(); val x1 = (w * .66f).toInt()
        val y0 = (h * .12f).toInt(); val y1 = (h * .90f).toInt()
        val rowScore = FloatArray(y1 - y0)
        for (y in y0 until y1) {
            var dark = 0
            for (x in x0 until x1 step 2) if (lum(px[y * w + x]) < 92) dark++
            val count = ((x1 - x0 + 1) / 2)
            rowScore[y - y0] = dark.toFloat() / count
        }
        val colScore = FloatArray(x1 - x0)
        for (x in x0 until x1) {
            var dark = 0
            for (y in y0 until y1 step 2) if (lum(px[y * w + x]) < 92) dark++
            val count = ((y1 - y0 + 1) / 2)
            colScore[x - x0] = dark.toFloat() / count
        }
        fun bestRun(scores: FloatArray, threshold: Float): Pair<Int, Int>? {
            var bestStart = -1; var bestEnd = -1; var start = -1
            for (i in scores.indices) {
                if (scores[i] >= threshold) { if (start < 0) start = i }
                else if (start >= 0) {
                    if (i - start > bestEnd - bestStart) { bestStart = start; bestEnd = i }
                    start = -1
                }
            }
            if (start >= 0 && scores.size - start > bestEnd - bestStart) { bestStart = start; bestEnd = scores.size }
            return if (bestStart >= 0) bestStart to bestEnd else null
        }
        val yr = bestRun(rowScore, .58f) ?: throw DetectionException("Batas atas/bawah grid tidak ditemukan.", "Tidak ada rentang baris dengan rasio piksel gelap >= 0.58")
        val xr = bestRun(colScore, .58f) ?: throw DetectionException("Batas kiri/kanan grid tidak ditemukan.", "Tidak ada rentang kolom dengan rasio piksel gelap >= 0.58")
        val left = x0 + xr.first; val right = x0 + xr.second
        val top = y0 + yr.first; val bottom = y0 + yr.second
        val ww = (right - left).toFloat(); val hh = (bottom - top).toFloat()
        val error = abs(ww - hh) / maxOf(ww, hh)
        if (ww < w * .12f || hh < h * .20f || error > .12f) {
            throw DetectionException("Kandidat area grid tidak cukup meyakinkan.", "bounds=($left,$top)-($right,$bottom), size=${ww}x${hh}, aspectError=$error")
        }
        // Inset slightly from the detected dark region to the inner grid boundary.
        val insetX = ww * .006f; val insetY = hh * .006f
        return Result(RectF(left + insetX, top + insetY, right - insetX, bottom - insetY), ww, hh, error)
    }
}
