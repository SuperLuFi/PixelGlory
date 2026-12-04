package com.pixelglory.auto

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

enum class PaletteMode { CLASSIC60, EXTENDED256 }
enum class MatchingMetric { LAB, CLASSIC_RGB }
enum class Sampling { SHARP, SMOOTH, DITHER }
enum class CropMode { CENTER_SQUARE, STRETCH }
enum class RenderMode { FAST, ACCURATE }

class Quantized(
    val size: Int,
    val level: Int,
    val paletteMode: PaletteMode,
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
        autoResize: Boolean, crop: CropMode, paletteMode: PaletteMode = PaletteMode.CLASSIC60,
        metric: MatchingMetric = MatchingMetric.LAB, colorBoost: Float = 0f,
        renderMode: RenderMode = RenderMode.FAST,
        isCancelled: () -> Boolean = { false }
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
                if (isCancelled()) throw java.util.concurrent.CancellationException()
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
                if (isCancelled()) throw java.util.concurrent.CancellationException()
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

        if (paletteMode == PaletteMode.EXTENDED256 && colorBoost > 0f) {
            applySaturationBoost(rr, gg, bb, colorBoost)
        }
        val matchCache = HashMap<Int, Int>()
        // Reuse FAST shortlist buffers for the whole quantize() call; no per-color allocations.
        val fastTopIndices = if (metric == MatchingMetric.LAB && renderMode == RenderMode.FAST && paletteMode == PaletteMode.EXTENDED256) IntArray(32) else null
        val fastTopDistances = if (fastTopIndices != null) DoubleArray(32) else null
        val indices = if (sampling == Sampling.DITHER) {
            quantizeDither(rr, gg, bb, aa, target, level, dither, paletteMode, metric, renderMode, matchCache, fastTopIndices, fastTopDistances, isCancelled)
        } else {
            IntArray(n) { i ->
                if (i % target == 0 && isCancelled()) throw java.util.concurrent.CancellationException()
                if (aa[i] < ALPHA_THRESHOLD) -1 else {
                    val r = Math.rint(rr[i].coerceIn(0.0, 255.0)).toInt()
                    val g = Math.rint(gg[i].coerceIn(0.0, 255.0)).toInt()
                    val b = Math.rint(bb[i].coerceIn(0.0, 255.0)).toInt()
                    closestCached(r, g, b, level, paletteMode, metric, renderMode, matchCache, fastTopIndices, fastTopDistances)
                }
            }
        }
        return Quantized(target, level, paletteMode, indices, previewBitmap(indices, target, paletteMode))
    }

    /**
     * Edge-aware Floyd-Steinberg serpentine.
     * Error lebih banyak mengalir ke sel yang warnanya mirip; batas rambut/kulit/baju
     * tidak diburamkan oleh error dari sisi lain tepi.
     */
    private fun quantizeDither(
        r: DoubleArray, g: DoubleArray, b: DoubleArray, alpha: IntArray,
        t: Int, level: Int, amountIn: Float, mode: PaletteMode, metric: MatchingMetric,
        renderMode: RenderMode, cache: HashMap<Int, Int>,
        fastTopIndices: IntArray?, fastTopDistances: DoubleArray?,
        isCancelled: () -> Boolean = { false }
    ): IntArray {
        val amount = amountIn.coerceIn(0f, 1f).toDouble()
        val out = IntArray(t * t) { -1 }
        // Snapshot warna sebelum difusi: bobot tepi tidak boleh berubah akibat error yang disebar.
        val sourceR = r.copyOf()
        val sourceG = g.copyOf()
        val sourceB = b.copyOf()
        val sourceLab = if (mode == PaletteMode.EXTENDED256) Array(t * t) { i ->
            rgbToLab(sourceR[i].toInt().coerceIn(0, 255), sourceG[i].toInt().coerceIn(0, 255), sourceB[i].toInt().coerceIn(0, 255))
        } else null

        for (rowIndex in 0 until t) {
            if (isCancelled()) throw java.util.concurrent.CancellationException()
            val reverse = rowIndex % 2 == 1
            val start = if (reverse) t - 1 else 0
            val stop = if (reverse) -1 else t
            val step = if (reverse) -1 else 1
            val dir = if (reverse) -1 else 1
            var col = start
            while (col != stop) {
                val i = rowIndex * t + col
                if (alpha[i] < ALPHA_THRESHOLD) {
                    out[i] = -1
                    col += step
                    continue
                }
                val cr = r[i].coerceIn(0.0, 255.0)
                val cg = g[i].coerceIn(0.0, 255.0)
                val cb = b[i].coerceIn(0.0, 255.0)
                val idx = closestCached(Math.rint(cr).toInt(), Math.rint(cg).toInt(), Math.rint(cb).toInt(), level, mode, metric, renderMode, cache, fastTopIndices, fastTopDistances)
                out[i] = idx

                if (amount > 0.001) {
                    val limit = if (mode == PaletteMode.EXTENDED256) 48.0 else 35.0
                    val er = ((cr - colorR(idx, mode)) * amount).coerceIn(-limit, limit)
                    val eg = ((cg - colorG(idx, mode)) * amount).coerceIn(-limit, limit)
                    val eb = ((cb - colorB(idx, mode)) * amount).coerceIn(-limit, limit)
                    data class Neighbor(val index: Int, val base: Double)
                    val neighbors = ArrayList<Neighbor>(4)
                    val nextCol = col + dir
                    if (nextCol in 0 until t) neighbors += Neighbor(rowIndex * t + nextCol, 7.0 / 16.0)
                    val nextRow = rowIndex + 1
                    if (nextRow < t) {
                        val backCol = col - dir
                        if (backCol in 0 until t) neighbors += Neighbor(nextRow * t + backCol, 3.0 / 16.0)
                        neighbors += Neighbor(nextRow * t + col, 5.0 / 16.0)
                        if (nextCol in 0 until t) neighbors += Neighbor(nextRow * t + nextCol, 1.0 / 16.0)
                    }
                    if (neighbors.isNotEmpty()) {
                        val weights = DoubleArray(neighbors.size)
                        var weightSum = 0.0
                        for (j in neighbors.indices) {
                            val ni = neighbors[j].index
                            val edgeFactor = if (mode == PaletteMode.EXTENDED256 && sourceLab != null) {
                                // Sigma 22 ΔE: lindungi tepi kontras, tetap difusikan di area bertekstur halus.
                                val de = deltaE2000(sourceLab[i], sourceLab[ni])
                                kotlin.math.exp(-de / 22.0)
                            } else 1.0
                            weights[j] = neighbors[j].base * edgeFactor
                            weightSum += weights[j]
                        }
                        if (weightSum > 1e-9) {
                            // Jangan normalisasi ulang setelah edge gating. Bobot Floyd–Steinberg
                            // asli berjumlah <= 1; renormalisasi membuat seluruh error dipaksa
                            // masuk ke satu-dua tetangga saat melewati tepi, memicu bercak/noise.
                            for (j in neighbors.indices) {
                                val ni = neighbors[j].index
                                val f = weights[j]
                                r[ni] += er * f
                                g[ni] += eg * f
                                b[ni] += eb * f
                            }
                        }
                    }
                }
                col += step
            }
        }
        return out
    }

    private fun colorR(i: Int, mode: PaletteMode) = if (mode == PaletteMode.EXTENDED256) ExtendedPalette.R[i] else Palette.R[i]
    private fun colorG(i: Int, mode: PaletteMode) = if (mode == PaletteMode.EXTENDED256) ExtendedPalette.G[i] else Palette.G[i]
    private fun colorB(i: Int, mode: PaletteMode) = if (mode == PaletteMode.EXTENDED256) ExtendedPalette.B[i] else Palette.B[i]

    private val extendedLab by lazy {
        Array(ExtendedPalette.COUNT) { i -> rgbToLab(ExtendedPalette.R[i], ExtendedPalette.G[i], ExtendedPalette.B[i]) }
    }

    private fun closestCached(r: Int, g: Int, b: Int, level: Int, mode: PaletteMode,
                              metric: MatchingMetric, renderMode: RenderMode, cache: HashMap<Int, Int>,
                              fastTopIndices: IntArray?, fastTopDistances: DoubleArray?): Int {
        val key = (r shl 16) or (g shl 8) or b
        return cache.getOrPut(key) { closest(r, g, b, level, mode, metric, renderMode, fastTopIndices, fastTopDistances) }
    }

    private fun closest(r: Int, g: Int, b: Int, level: Int, mode: PaletteMode,
                        metric: MatchingMetric, renderMode: RenderMode,
                        fastTopIndices: IntArray?, fastTopDistances: DoubleArray?): Int {
        if (mode == PaletteMode.CLASSIC60) return Palette.closest(r, g, b, level)
        var best = 0
        var bestDist = Double.POSITIVE_INFINITY
        val targetLab = if (metric == MatchingMetric.LAB) rgbToLab(r, g, b) else doubleArrayOf(r.toDouble(), g.toDouble(), b.toDouble())
        if (metric == MatchingMetric.LAB && renderMode == RenderMode.FAST) {
            val topIndices = checkNotNull(fastTopIndices) { "FAST shortlist buffer missing" }
            val topDistances = checkNotNull(fastTopDistances) { "FAST distance buffer missing" }
            // One pass, insertion top-K. Equal distances retain smaller palette index first.
            java.util.Arrays.fill(topIndices, -1)
            java.util.Arrays.fill(topDistances, Double.POSITIVE_INFINITY)
            for (i in 0 until ExtendedPalette.COUNT) {
                val lab = extendedLab[i]
                val dl = targetLab[0] - lab[0]
                val da = targetLab[1] - lab[1]
                val db = targetLab[2] - lab[2]
                val d2 = dl * dl + da * da + db * db
                var insertAt = -1
                for (k in 0 until 32) {
                    if (d2 < topDistances[k] || (d2 == topDistances[k] && (topIndices[k] < 0 || i < topIndices[k]))) {
                        insertAt = k
                        break
                    }
                }
                if (insertAt >= 0) {
                    var k = 31
                    while (k > insertAt) {
                        topDistances[k] = topDistances[k - 1]
                        topIndices[k] = topIndices[k - 1]
                        k--
                    }
                    topDistances[insertAt] = d2
                    topIndices[insertAt] = i
                }
            }
            for (k in 0 until 32) {
                val i = topIndices[k]
                val d = deltaE2000(targetLab, extendedLab[i])
                if (d < bestDist || (d == bestDist && i < best)) { bestDist = d; best = i }
            }
            return best
        }
        // ACCURATE LAB and non-LAB paths intentionally retain full-scan behavior.
        for (i in 0 until ExtendedPalette.COUNT) {
            val lab = if (metric == MatchingMetric.LAB) extendedLab[i]
                      else doubleArrayOf(ExtendedPalette.R[i].toDouble(), ExtendedPalette.G[i].toDouble(), ExtendedPalette.B[i].toDouble())
            val d = if (metric == MatchingMetric.LAB) deltaE2000(targetLab, lab) else {
                val d0 = targetLab[0] - lab[0]
                val d1 = targetLab[1] - lab[1]
                val d2 = targetLab[2] - lab[2]
                d0 * d0 + d1 * d1 + d2 * d2
            }
            if (d < bestDist) { bestDist = d; best = i }
        }
        return best
    }

    /** CIEDE2000: jarak warna perseptual yang lebih akurat daripada Euclidean Lab biasa. */
    private fun deltaE2000(lab1: DoubleArray, lab2: DoubleArray): Double {
        val l1 = lab1[0]; val a1 = lab1[1]; val b1 = lab1[2]
        val l2 = lab2[0]; val a2 = lab2[1]; val b2 = lab2[2]
        val c1 = kotlin.math.hypot(a1, b1)
        val c2 = kotlin.math.hypot(a2, b2)
        val cBar = (c1 + c2) / 2.0
        val c7 = Math.pow(cBar, 7.0)
        val g = 0.5 * (1.0 - kotlin.math.sqrt(c7 / (c7 + Math.pow(25.0, 7.0))))
        val ap1 = (1.0 + g) * a1
        val ap2 = (1.0 + g) * a2
        val cp1 = kotlin.math.hypot(ap1, b1)
        val cp2 = kotlin.math.hypot(ap2, b2)
        fun hue(a: Double, b: Double): Double {
            if (kotlin.math.abs(a) < 1e-12 && kotlin.math.abs(b) < 1e-12) return 0.0
            val h = Math.toDegrees(kotlin.math.atan2(b, a))
            return if (h < 0.0) h + 360.0 else h
        }
        val hp1 = hue(ap1, b1)
        val hp2 = hue(ap2, b2)
        val dL = l2 - l1
        val dC = cp2 - cp1
        val dh = when {
            cp1 * cp2 < 1e-12 -> 0.0
            kotlin.math.abs(hp2 - hp1) <= 180.0 -> hp2 - hp1
            hp2 - hp1 > 180.0 -> hp2 - hp1 - 360.0
            else -> hp2 - hp1 + 360.0
        }
        val dH = 2.0 * kotlin.math.sqrt(cp1 * cp2) * kotlin.math.sin(Math.toRadians(dh / 2.0))
        val lBar = (l1 + l2) / 2.0
        val cpBar = (cp1 + cp2) / 2.0
        val hpBar = when {
            cp1 * cp2 < 1e-12 -> hp1 + hp2
            kotlin.math.abs(hp1 - hp2) <= 180.0 -> (hp1 + hp2) / 2.0
            hp1 + hp2 < 360.0 -> (hp1 + hp2 + 360.0) / 2.0
            else -> (hp1 + hp2 - 360.0) / 2.0
        }
        val t = 1.0 - 0.17 * kotlin.math.cos(Math.toRadians(hpBar - 30.0)) +
            0.24 * kotlin.math.cos(Math.toRadians(2.0 * hpBar)) +
            0.32 * kotlin.math.cos(Math.toRadians(3.0 * hpBar + 6.0)) -
            0.20 * kotlin.math.cos(Math.toRadians(4.0 * hpBar - 63.0))
        val sl = 1.0 + 0.015 * (lBar - 50.0) * (lBar - 50.0) / kotlin.math.sqrt(20.0 + (lBar - 50.0) * (lBar - 50.0))
        val sc = 1.0 + 0.045 * cpBar
        val sh = 1.0 + 0.015 * cpBar * t
        val deltaTheta = 30.0 * Math.exp(-((hpBar - 275.0) / 25.0) * ((hpBar - 275.0) / 25.0))
        val rc = 2.0 * kotlin.math.sqrt(Math.pow(cpBar, 7.0) / (Math.pow(cpBar, 7.0) + Math.pow(25.0, 7.0)))
        val rt = -rc * kotlin.math.sin(Math.toRadians(2.0 * deltaTheta))
        val x = dL / sl
        val y = dC / sc
        val z = dH / sh
        return kotlin.math.sqrt((x * x + y * y + z * z + rt * y * z).coerceAtLeast(0.0))
    }

    private fun rgbToLab(r0: Int, g0: Int, b0: Int): DoubleArray {
        fun linear(v0: Int): Double {
            val v = v0 / 255.0
            return if (v <= 0.04045) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        val r = linear(r0); val g = linear(g0); val b = linear(b0)
        val x = (r * 0.4124564 + g * 0.3575761 + b * 0.1804375) / 0.95047
        val y = r * 0.2126729 + g * 0.7151522 + b * 0.0721750
        val z = (r * 0.0193339 + g * 0.1191920 + b * 0.9503041) / 1.08883
        fun f(t: Double) = if (t > 0.008856451679) Math.cbrt(t) else 7.787037037 * t + 16.0/116.0
        val fx=f(x); val fy=f(y); val fz=f(z)
        return doubleArrayOf(116*fy-16, 500*(fx-fy), 200*(fy-fz))
    }

    /** Pillow ImageEnhance.Color parity: blend grayscale and source RGB. */
    private fun applySaturationBoost(r: DoubleArray, g: DoubleArray, b: DoubleArray, boost: Float) {
        val factor = 1.0 + boost.coerceIn(0f, 100f) / 100.0
        for (i in r.indices) {
            val gray = kotlin.math.floor(0.299 * r[i] + 0.587 * g[i] + 0.114 * b[i] + 0.5)
            r[i] = kotlin.math.floor((gray + (r[i] - gray) * factor).coerceIn(0.0, 255.0) + 0.5)
            g[i] = kotlin.math.floor((gray + (g[i] - gray) * factor).coerceIn(0.0, 255.0) + 0.5)
            b[i] = kotlin.math.floor((gray + (b[i] - gray) * factor).coerceIn(0.0, 255.0) + 0.5)
        }
    }

    /** Pratinjau hasil, diperbesar 512x512 tanpa dihaluskan (setiap sel jadi blok tajam). */
    private fun previewBitmap(indices: IntArray, size: Int, mode: PaletteMode): Bitmap {
        val small = IntArray(size * size) { i ->
            val idx = indices[i]
            if (idx < 0) 0x00000000 else if (mode == PaletteMode.EXTENDED256) ExtendedPalette.argb(idx) else Palette.argb(idx)
        }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bmp.setPixels(small, 0, size, 0, 0, size, size)
        return Bitmap.createScaledBitmap(bmp, 512, 512, false)
    }
}
