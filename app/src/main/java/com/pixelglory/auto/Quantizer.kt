package com.pixelglory.auto

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

enum class Sampling { SHARP, SMOOTH, DITHER }
enum class CropMode { CENTER_SQUARE, STRETCH }

class Quantized(
    val size: Int,
    val level: Int,
    val indices: IntArray,
    val preview: Bitmap
) {
    val usedCount: Int get() = indices.filter { it >= 0 }.toSet().size
    val pixelCount: Int get() = indices.count { it >= 0 }
}

/** Gambar -> palet Durango (port dari quantizer.py). Piksel dengan alpha < 32 = transparan (-1). */
object Quantizer {
    private const val ALPHA_THRESHOLD = 32
    val SIZES = intArrayOf(16, 32, 64, 128)

    private class Axis(val lo: Int, val weights: DoubleArray) {
        val sum: Double = weights.sum()
    }

    private fun axisWeights(n: Int, target: Int, offset: Double, region: Double): Array<Axis> {
        val step = region / target
        return Array(target) { j ->
            val a = offset + j * step
            val b = offset + (j + 1) * step
            val lo = max(0, Math.floor(a).toInt())
            val hi = min(n, Math.ceil(b).toInt())
            val w = DoubleArray(max(0, hi - lo)) { k ->
                val kk = (lo + k).toDouble()
                max(0.0, min(kk + 1.0, b) - max(kk, a))
            }
            Axis(lo, w)
        }
    }

    fun quantize(
        src: Bitmap, target: Int, level: Int, sampling: Sampling, dither: Float,
        autoResize: Boolean, crop: CropMode
    ): Quantized {
        require(target in SIZES) { "Ukuran harus 16, 32, 64, atau 128." }
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        val n = target * target
        val rr = DoubleArray(n)
        val gg = DoubleArray(n)
        val bb = DoubleArray(n)
        val aa = IntArray(n)

        val exact = (w == target && h == target)
        var offX = 0.0
        var offY = 0.0
        var regW = w.toDouble()
        var regH = h.toDouble()
        if (autoResize && !exact && crop == CropMode.CENTER_SQUARE) {
            val side = min(w, h).toDouble()
            offX = (w - side) / 2.0
            offY = (h - side) / 2.0
            regW = side
            regH = side
        }

        if (exact) {
            for (i in 0 until n) {
                val c = px[i]
                rr[i] = ((c shr 16) and 0xFF).toDouble()
                gg[i] = ((c shr 8) and 0xFF).toDouble()
                bb[i] = (c and 0xFF).toDouble()
                aa[i] = (c ushr 24) and 0xFF
            }
        } else if (!autoResize && sampling == Sampling.SHARP) {
            for (row in 0 until target) {
                val sy = min(h - 1, (h.toDouble() / target * row).toInt())
                for (col in 0 until target) {
                    val sx = min(w - 1, (w.toDouble() / target * col).toInt())
                    val c = px[sy * w + sx]
                    val i = row * target + col
                    rr[i] = ((c shr 16) and 0xFF).toDouble()
                    gg[i] = ((c shr 8) and 0xFF).toDouble()
                    bb[i] = (c and 0xFF).toDouble()
                    aa[i] = (c ushr 24) and 0xFF
                }
            }
        } else {
            val ax = axisWeights(w, target, offX, regW)
            val ay = axisWeights(h, target, offY, regH)
            for (row in 0 until target) {
                val y = ay[row]
                for (col in 0 until target) {
                    val x = ax[col]
                    var sr = 0.0; var sg = 0.0; var sb = 0.0; var sa = 0.0
                    for (yy in y.weights.indices) {
                        val wy = y.weights[yy]
                        if (wy == 0.0) continue
                        val base = (y.lo + yy) * w
                        for (xx in x.weights.indices) {
                            val wt = wy * x.weights[xx]
                            if (wt == 0.0) continue
                            val c = px[base + x.lo + xx]
                            sr += wt * ((c shr 16) and 0xFF)
                            sg += wt * ((c shr 8) and 0xFF)
                            sb += wt * (c and 0xFF)
                            sa += wt * ((c ushr 24) and 0xFF)
                        }
                    }
                    val den = y.sum * x.sum
                    val i = row * target + col
                    if (den > 0.0) {
                        rr[i] = sr / den; gg[i] = sg / den; bb[i] = sb / den
                        aa[i] = Math.rint(sa / den).toInt().coerceIn(0, 255)
                    } else {
                        rr[i] = 255.0; gg[i] = 255.0; bb[i] = 255.0; aa[i] = 255
                    }
                }
            }
        }

        val indices = if (sampling == Sampling.DITHER) {
            quantizeDither(rr, gg, bb, aa, target, level, dither)
        } else {
            IntArray(n) { i ->
                if (aa[i] < ALPHA_THRESHOLD) -1 else {
                    val r = Math.rint(rr[i].coerceIn(0.0, 255.0)).toInt()
                    val g = Math.rint(gg[i].coerceIn(0.0, 255.0)).toInt()
                    val b = Math.rint(bb[i].coerceIn(0.0, 255.0)).toInt()
                    Palette.closest(r, g, b, level)
                }
            }
        }
        return Quantized(target, level, indices, previewBitmap(indices, target))
    }

    /** Floyd-Steinberg serpentine dengan klem galat +-35. */
    private fun quantizeDither(
        r: DoubleArray, g: DoubleArray, b: DoubleArray, alpha: IntArray,
        t: Int, level: Int, amountIn: Float
    ): IntArray {
        val amount = amountIn.coerceIn(0f, 1f).toDouble()
        val out = IntArray(t * t) { -1 }
        for (m in 0 until t) {
            val reverse = (m % 2 == 1)
            val start = if (reverse) t - 1 else 0
            val stop = if (reverse) -1 else t
            val step = if (reverse) -1 else 1
            val dir = if (reverse) -1 else 1
            var n = start
            while (n != stop) {
                val i = m * t + n
                if (alpha[i] < ALPHA_THRESHOLD) {
                    out[i] = -1
                    n += step
                    continue
                }
                val cr = r[i].coerceIn(0.0, 255.0)
                val cg = g[i].coerceIn(0.0, 255.0)
                val cb = b[i].coerceIn(0.0, 255.0)
                val idx = Palette.closest(
                    Math.rint(cr).toInt(), Math.rint(cg).toInt(), Math.rint(cb).toInt(), level
                )
                out[i] = idx
                if (amount > 0.001) {
                    val er = ((cr - Palette.R[idx]) * amount).coerceIn(-35.0, 35.0)
                    val eg = ((cg - Palette.G[idx]) * amount).coerceIn(-35.0, 35.0)
                    val eb = ((cb - Palette.B[idx]) * amount).coerceIn(-35.0, 35.0)
                    fun add(row: Int, col: Int, f: Double) {
                        val k = row * t + col
                        r[k] += er * f; g[k] += eg * f; b[k] += eb * f
                    }
                    val nxt = n + dir
                    if (nxt in 0 until t) add(m, nxt, 0.4375)
                    val row = m + 1
                    if (row < t) {
                        val back = n - dir
                        if (back in 0 until t) add(row, back, 0.1875)
                        add(row, n, 0.3125)
                        if (nxt in 0 until t) add(row, nxt, 0.0625)
                    }
                }
                n += step
            }
        }
        return out
    }

    /** Pratinjau hasil, diperbesar 512x512 tanpa dihaluskan (setiap sel jadi blok tajam). */
    private fun previewBitmap(indices: IntArray, size: Int): Bitmap {
        val small = IntArray(size * size) { i ->
            val idx = indices[i]
            if (idx < 0) 0x00000000 else Palette.argb(idx)
        }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.setPixels(small, 0, size, 0, 0, size, size)
        return Bitmap.createScaledBitmap(bmp, 512, 512, false)
    }
}
