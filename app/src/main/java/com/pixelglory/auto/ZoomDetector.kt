package com.pixelglory.auto

import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Kalibrasi tampilan zoom 200% untuk kanvas 128x128 (piksel fisik layar). */
data class ZoomCalibration(
    val left: Float, val right: Float, val topEdge: Float, val bottomEdge: Float,
    val thumbX: Float, val trackTop: Float, val trackBottom: Float,
    val thumbTopCenterY: Float, val thumbBottomCenterY: Float, val thumbHalf: Float,
    val unit: Float
) {
    val width: Float get() = right - left
    @Suppress("UNUSED_PARAMETER")
    fun stageRect(stage: Int): RectF = RectF(left, topEdge, right, bottomEdge)
    fun trackRect(): RectF = RectF(thumbX - 24f, trackTop, thumbX + 24f, trackBottom)
}

object ZoomDetector {
    class DetectionException(message: String, val debug: String) : IllegalArgumentException(message)
    data class Result(val zoom: ZoomCalibration, val score32: Float, val score64: Float, val score128: Float)
    private class Comp(val l: Int, val t: Int, val r: Int, val b: Int, val area: Int) {
        val w: Int get() = r - l + 1
        val h: Int get() = b - t + 1
    }
    private class Bars(val bottom: Comp, val right: Comp)

    private fun isYellow(c: Int): Boolean {
        val r = (c ushr 16) and 255; val g = (c ushr 8) and 255; val b = c and 255
        return r > 230 && g in 170..215 && b < 80
    }
    private fun isDark(c: Int): Boolean =
        ((c ushr 16) and 255) + ((c ushr 8) and 255) + (c and 255) < 260

    /** Proporsi piksel gelap pada satu baris di bagian dalam thumb/rel. */
    private fun darkFraction(pix: IntArray, w: Int, y: Int, x0: Int, x1: Int): Float {
        if (y !in 0 until (pix.size / w) || x1 <= x0) return 0f
        var dark = 0
        val count = x1 - x0
        for (x in x0 until x1) if (isDark(pix[y * w + x])) dark++
        return dark.toFloat() / count
    }
    private fun luma(c: Int): Double =
        (((c ushr 16) and 255) * 299 + ((c ushr 8) and 255) * 587 + (c and 255) * 114) / 1000.0

    fun pixelsOf(b: Bitmap): IntArray {
        val a = IntArray(b.width * b.height)
        b.getPixels(a, 0, b.width, 0, 0, b.width, b.height)
        return a
    }

    private fun yellowComponents(pix: IntArray, w: Int, h: Int, scale: Float): List<Comp> {
        val seen = ByteArray(w * h)
        val queue = IntArray(w * h)
        val out = ArrayList<Comp>()
        val minArea = max(20, (18 * scale * scale).toInt())
        for (i in pix.indices) {
            if (seen[i].toInt() != 0 || !isYellow(pix[i])) continue
            var head = 0; var tail = 0
            queue[tail++] = i; seen[i] = 1
            var l = w; var t = h; var r = 0; var b = 0; var area = 0
            while (head < tail) {
                val p = queue[head++]
                val x = p % w; val y = p / w
                area++
                if (x < l) l = x; if (x > r) r = x
                if (y < t) t = y; if (y > b) b = y
                if (x > 0) { val q = p - 1; if (seen[q].toInt() == 0 && isYellow(pix[q])) { seen[q] = 1; queue[tail++] = q } }
                if (x + 1 < w) { val q = p + 1; if (seen[q].toInt() == 0 && isYellow(pix[q])) { seen[q] = 1; queue[tail++] = q } }
                if (y > 0) { val q = p - w; if (seen[q].toInt() == 0 && isYellow(pix[q])) { seen[q] = 1; queue[tail++] = q } }
                if (y + 1 < h) { val q = p + w; if (seen[q].toInt() == 0 && isYellow(pix[q])) { seen[q] = 1; queue[tail++] = q } }
            }
            if (area >= minArea) out.add(Comp(l, t, r, b, area))
        }
        return out
    }

    private fun findBars(pix: IntArray, w: Int, h: Int, k: Float): Bars? {
        val comps = yellowComponents(pix, w, h, k)
        val minLong = max(60, (100 * k).toInt())
        val bottom = comps.filter { it.w >= minLong && it.w > 8 * it.h && it.t > h * 0.5 }.maxByOrNull { it.area }
        val right = comps.filter { it.h >= minLong && it.h > 8 * it.w && it.l > w * 0.6 && it.l < w * 0.85 }
            .maxByOrNull { it.area }
        return if (bottom != null && right != null) Bars(bottom, right) else null
    }

    fun isZoomView(pix: IntArray, w: Int, h: Int): Boolean {
        val bars = findBars(pix, w, h, w / 2576f) ?: return false
        return bars.right.h < 0.8f * bars.bottom.w
    }
    fun isZoomView(bitmap: Bitmap): Boolean = isZoomView(pixelsOf(bitmap), bitmap.width, bitmap.height)

    private fun columnProfile(pix: IntArray, w: Int, y0: Int, y1: Int): DoubleArray {
        val out = DoubleArray(w); val n = max(1, y1 - y0)
        for (y in y0 until y1) { val base = y * w; for (x in 0 until w) out[x] += luma(pix[base + x]) / n }
        return out
    }
    private fun rowProfile(pix: IntArray, w: Int, h: Int, x0: Int, x1: Int): DoubleArray {
        val out = DoubleArray(h); val n = max(1, x1 - x0)
        for (y in 0 until h) { var s = 0.0; val base = y * w; for (x in x0 until x1) s += luma(pix[base + x]); out[y] = s / n }
        return out
    }
    internal fun snapEdge(profile: DoubleArray, approx: Int, radius: Int, n: Int): Pair<Int, Double> {
        var best = approx; var bestScore = -1.0
        for (i in approx - radius..approx + radius) {
            if (i - n < 0 || i + n > profile.size) continue
            var a = 0.0; var b = 0.0
            for (j in 1..n) { a += profile[i - j]; b += profile[i + j - 1] }
            val s = abs(b - a) / n
            if (s > bestScore + 1e-9 || (abs(s - bestScore) <= 1e-9 && abs(i - approx) < abs(best - approx))) { bestScore = s; best = i }
        }
        return best to bestScore
    }
    internal fun gridAmplitude(a: DoubleArray, period: Double, k: Float): Double {
        val radius = (10 * k).roundToInt().coerceAtLeast(5)
        val prefix = DoubleArray(a.size + 1)
        for (i in a.indices) prefix[i + 1] = prefix[i] + a[i]
        val d = DoubleArray(a.size) { i ->
            val lo = max(0, i - radius); val hi = min(a.size, i + radius + 1)
            a[i] - (prefix[hi] - prefix[lo]) / (hi - lo)
        }
        var best = 0.0
        for (step in -10..10) {
            val p = period * (1.0 + step * .001); var cs = 0.0; var sn = 0.0
            for (i in d.indices) { val angle = 2.0 * PI * i / p; cs += d[i] * cos(angle); sn += d[i] * sin(angle) }
            best = max(best, 2.0 * hypot(cs, sn) / d.size)
        }
        return best
    }

    fun detectZoom(bitmap: Bitmap): Result = detectZoom(pixelsOf(bitmap), bitmap.width, bitmap.height)
    fun detectZoom(pix: IntArray, w: Int, h: Int): Result {
        if (w < 500 || h < 250) throw DetectionException("Screenshot terlalu kecil.", "Bitmap ${w}x$h")
        val k = w / 2576f
        val bars = findBars(pix, w, h, k) ?: throw DetectionException(
            "Bar kuning bawah/kanan tidak ditemukan. Pastikan ini screenshot layar gambar game.", "Screenshot ${w}x$h")
        val bottom = bars.bottom; val thumb = bars.right
        val info = "Screenshot ${w}x$h; bar bawah=(${bottom.l},${bottom.t})-(${bottom.r},${bottom.b}); " +
            "thumb kanan=(${thumb.l},${thumb.t})-(${thumb.r},${thumb.b})"
        if (thumb.h >= 0.8f * bottom.w) throw DetectionException("Zoom 200% belum aktif: thumb kanan sepanjang bar bawah (zoom 100%).", info)
        val y0 = (400 * k).toInt().coerceIn(0, h - 1); val y1 = (900 * k).toInt().coerceIn(y0 + 1, h)
        val col = columnProfile(pix, w, y0, y1)
        val radius = (8 * k).roundToInt().coerceAtLeast(2); val n = (4 * k).roundToInt().coerceAtLeast(2)
        val (leftI, _) = snapEdge(col, (bottom.l - 11.5f * k).roundToInt(), radius, n)
        val (rightI, _) = snapEdge(col, (bottom.r + 1 + 10.5f * k).roundToInt(), radius, n)
        val width = rightI - leftI; val widthK = width / k
        if (widthK < 1410f || widthK > 1472f) throw DetectionException(
            "Lebar kanvas zoom tidak masuk akal (${"%.0f".format(widthK)}, seharusnya 1410..1472).", "$info; kiri=$leftI kanan=$rightI")
        val txf = (thumb.l + thumb.r + 1) / 2f
        // Jangan mengandalkan satu kolom: tepi, highlight, dan kompresi screenshot bisa
        // memutus garis gelap pada satu piksel kolom. Gunakan voting area bagian dalam rel.
        val trackX0 = (thumb.l + max(2, (2 * k).roundToInt())).coerceAtMost(thumb.r)
        val trackX1 = (thumb.r + 1 - max(2, (2 * k).roundToInt())).coerceAtLeast(trackX0 + 1)
        val probeOffset = (4 * k).roundToInt().coerceAtLeast(2)
        val above = (thumb.t - probeOffset).coerceAtLeast(0)
        if (darkFraction(pix, w, above, trackX0, trackX1) >= 0.55f) {
            throw DetectionException("Gulir kanvas belum mentok ATAS. Gulir ke atas lalu ulangi screenshot.", info)
        }
        val belowStart = thumb.b + 1
        val belowProbe = (belowStart + probeOffset).coerceAtMost(h - 1)
        if (darkFraction(pix, w, belowProbe, trackX0, trackX1) < 0.55f) {
            throw DetectionException("Tidak ada trek gelap di bawah thumb: zoom 200% tidak aktif.", info)
        }
        // Mulai dari titik probe yang sudah melewati fringe antialias tepat di bawah thumb.
        // Mulai di thumb.b+1 membuat scan berhenti pada satu baris transisi kuning/gelap.
        var yEnd = belowProbe
        val minDarkVotes = 0.55f
        while (yEnd < h && darkFraction(pix, w, yEnd, trackX0, trackX1) >= minDarkVotes) yEnd++
        val trackBottom = yEnd.toFloat()
        val ratio = (trackBottom - thumb.t) / thumb.h
        if (ratio < 1.6f || ratio > 2.4f) throw DetectionException(
            "Panjang trek tidak sesuai (rasio trek/thumb ${"%.2f".format(ratio)}, seharusnya ±2).",
            "$info; relX=$trackX0..$trackX1; trekY=$thumb.t..$trackBottom; votes=${"%.2f".format(darkFraction(pix, w, belowProbe, trackX0, trackX1))}"
        )
        val rowP = rowProfile(pix, w, h, (leftI + 8 * k).toInt(), (rightI - 8 * k).toInt())
        val (topI, _) = snapEdge(rowP, (thumb.t + 11 * k).roundToInt(), radius, n)
        val bottomEdge = topI + width / 2f
        if (leftI < 0 || rightI > w || topI < 0 || bottomEdge > h) {
            throw DetectionException("Batas kanvas tidak terlihat utuh pada screenshot.",
                "$info; kanvas=($leftI,$topI)-($rightI,$bottomEdge); screenshot=${w}x$h")
        }
        val xa = leftI + 4; val xb = rightI - 4; val ya = topI + 4; val yb = min(h, (bottomEdge - 4f).toInt())
        if (xb - xa < 100 || yb - ya < 100) throw DetectionException("Area kanvas terlalu kecil.", info)
        val xProfile = DoubleArray(xb - xa); val yProfile = DoubleArray(yb - ya)
        for (y in ya until yb) for (x in xa until xb) { val v = luma(pix[y * w + x]); xProfile[x - xa] += v / (yb - ya); yProfile[y - ya] += v / (xb - xa) }
        val sizes = intArrayOf(32, 64, 128)
        val scores = FloatArray(3) { i -> ((gridAmplitude(xProfile, width.toDouble() / sizes[i], k) + gridAmplitude(yProfile, width.toDouble() / sizes[i], k)) / 2.0).toFloat() }
        val s32 = scores[0]; val s64 = scores[1]; val s128 = scores[2]
        if (s128 < 1.5f || s128 < 3f * max(s32, s64)) throw DetectionException(
            "Grid bukan 128x128 (skor N=32: ${"%.2f".format(s32)}, 64: ${"%.2f".format(s64)}, 128: ${"%.2f".format(s128)}).", info)
        val z = ZoomCalibration(leftI.toFloat(), rightI.toFloat(), topI.toFloat(), bottomEdge,
            txf, thumb.t.toFloat(), trackBottom, thumb.t + thumb.h / 2f, trackBottom - thumb.h / 2f,
            thumb.h / 2f, width / 128f)
        return Result(z, s32, s64, s128)
    }

    fun thumbRun(pix: IntArray, w: Int, h: Int, x: Int): IntArray? {
        if (x !in 0 until w) return null
        var bestTop = -1; var bestLen = 0; var y = 0
        while (y < h) {
            if (isYellow(pix[y * w + x])) { val s = y; while (y < h && isYellow(pix[y * w + x])) y++; if (y - s > bestLen) { bestLen = y - s; bestTop = s } }
            else y++
        }
        return if (bestLen >= 20) intArrayOf(bestTop, bestTop + bestLen) else null
    }
    fun stageOf(run: IntArray?, z: ZoomCalibration, k: Float): Int {
        if (run == null) return -1
        val len = (run[1] - run[0]).toFloat(); val expected = z.thumbHalf * 2f
        if (len < expected * 0.85f || len > expected * 1.15f) return -1
        val tol = 8f * k
        return when { abs(run[0] - z.trackTop) <= tol -> 0; abs(run[1] - z.trackBottom) <= tol -> 1; else -> -1 }
    }
    fun measureBottomEdge(pix: IntArray, w: Int, h: Int, z: ZoomCalibration, k: Float): Double? {
        val x0 = (z.left + 8 * k).toInt().coerceIn(0, w - 1); val x1 = (z.right - 8 * k).toInt().coerceIn(x0 + 1, w)
        val rp = rowProfile(pix, w, h, x0, x1)
        val radius = (0.9f * z.unit).roundToInt().coerceAtLeast(2)
        val (idx, score) = snapEdge(rp, z.bottomEdge.roundToInt(), radius, (4 * k).roundToInt().coerceAtLeast(2))
        return if (score >= 4.0) idx.toDouble() else null
    }
}
