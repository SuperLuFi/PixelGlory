package com.pixelglory.auto

import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Screenshot-only Extended256 palette detector. Coordinates are physical screenshot pixels. */
object PaletteDetector {
    data class Result(
        val originX: Float, val originY: Float, val pitchX: Float, val pitchY: Float,
        val palette: RectF, val work: RectF, val rows: Int,
        val matched: Int, val centers: List<Pair<Int, Pair<Float, Float>>>
    )

    data class DebugPoint(
        val index: Int, val x: Float, val y: Float,
        val actualRgb: String, val expectedRgb: String, val distance: Double
    )

    class DetectionException(
        message: String,
        val debugText: String,
        val debugPoints: List<DebugPoint>
    ) : IllegalArgumentException(message)

    private data class Component(val color: Int, val x: Double, val y: Double, val area: Int)
    private data class Candidate(
        val a: Component, val b: Component, val c: Component,
        val originX: Double, val originY: Double, val pitchX: Double, val pitchY: Double,
        val points: List<DebugPoint>, val matched: Int
    )

    fun detect(bitmap: Bitmap, screenWidth: Int, screenHeight: Int): Result {
        if (bitmap.width != screenWidth || bitmap.height != screenHeight) {
            val message = "Ukuran screenshot ${bitmap.width}×${bitmap.height} tidak sama dengan layar fisik ${screenWidth}×${screenHeight}."
            throw DetectionException(message, "Bitmap: ${bitmap.width}x${bitmap.height}; layar fisik: ${screenWidth}x${screenHeight}\nDeteksi komponen dan titik validasi tidak dijalankan karena ukuran berbeda.", emptyList())
        }
        if (bitmap.width <= bitmap.height) {
            throw DetectionException("Screenshot harus landscape.", "Bitmap: ${bitmap.width}x${bitmap.height}; layar fisik: ${screenWidth}x${screenHeight}\nDeteksi komponen dan titik validasi tidak dijalankan karena orientasi bukan landscape.", emptyList())
        }
        val w = bitmap.width; val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val startX = (w * 0.70).toInt()
        val targets = intArrayOf(85, 170, 255)
        val comps = mutableListOf<Component>()
        for (target in targets) {
            val seen = BooleanArray(w * h)
            val queue = IntArray(w * h)
            for (y in 0 until h) for (x in startX until w) {
                val seed = y * w + x
                if (seen[seed] || !nearGray(pixels[seed], target)) continue
                var head = 0; var tail = 0
                queue[tail++] = seed; seen[seed] = true
                var sx = 0L; var sy = 0L; var area = 0
                while (head < tail) {
                    val at = queue[head++]; val px = at % w; val py = at / w
                    sx += px.toLong(); sy += py.toLong(); area++
                    for (dy in -1..1) for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = px + dx; val ny = py + dy
                        if (nx < startX || nx >= w || ny < 0 || ny >= h) continue
                        val ni = ny * w + nx
                        if (!seen[ni] && nearGray(pixels[ni], target)) {
                            seen[ni] = true; queue[tail++] = ni
                        }
                    }
                }
                if (area >= 12 && area <= 20000) {
                    comps += Component(target, sx.toDouble() / area, sy.toDouble() / area, area)
                }
            }
        }

        val c1 = comps.filter { it.color == 85 }
        val c2 = comps.filter { it.color == 170 }
        val c3 = comps.filter { it.color == 255 }
        val triples = mutableListOf<Candidate>()
        val required = listOf(0,1,2,3,7,8,9,10,14,15,16,17,21,22,23,24,28,29,30,31)
        for (a in c1) for (b in c2) for (c in c3) {
            val d1 = b.y - a.y; val d2 = c.y - b.y
            if (d1 <= 20.0 || abs(a.x - b.x) > 8.0 || abs(a.x - c.x) > 8.0) continue
            if (abs(d1 - d2) / maxOf(d1, d2) > 0.03) continue
            val pitchY = (d1 + d2) / 2.0
            val pitchX = pitchY / 1.174
            val originX = a.x
            val originY = a.y - pitchY
            val points = required.map { index ->
                val local = index % 35
                val col = local / 7
                val row = (index / 35) * 7 + local % 7
                val x = originX + col * pitchX
                val y = originY + row * pitchY + if (col % 2 == 1) pitchY * 0.5 else 0.0
                val xi = x.roundToInt().coerceIn(0, w - 1)
                val yi = y.roundToInt().coerceIn(0, h - 1)
                val actual = pixels[yi * w + xi]
                val distance = colorDistance(actual, index)
                DebugPoint(index, x.toFloat(), y.toFloat(), rgb(actual), expectedRgb(index), distance)
            }
            triples += Candidate(a, b, c, originX, originY, pitchX, pitchY, points, points.count { it.distance <= 8.0 })
        }

        val best = triples.maxByOrNull { it.matched }
        if (best == null) {
            val debug = buildString {
                appendLine("Palette detection gagal: tidak ditemukan triple komponen 85/170/255.")
                appendLine("Bitmap: ${w}x${h}; layar: ${screenWidth}x${screenHeight}; area pencarian x=$startX..${w - 1}")
                appendLine("Komponen 85: ${c1.size}; 170: ${c2.size}; 255: ${c3.size}")
                appendLine("Posisi komponen (x,y,area):")
                (c1 + c2 + c3).forEach { appendLine("${it.color}: (${fmt(it.x)}, ${fmt(it.y)}), area=${it.area}") }
            }
            throw DetectionException("Palet tidak terdeteksi atau tidak di posisi paling atas.", debug, emptyList())
        }

        val tripleDebug = "Triple: 85=(${fmt(best.a.x)},${fmt(best.a.y)}), " +
            "170=(${fmt(best.b.x)},${fmt(best.b.y)}), 255=(${fmt(best.c.x)},${fmt(best.c.y)})"
        val debugReport = buildString {
            appendLine("Bitmap: ${w}x${h}; layar fisik: ${screenWidth}x${screenHeight}")
            appendLine(tripleDebug)
            appendLine("origin=(${fmt(best.originX)},${fmt(best.originY)}) pitchX=${fmt(best.pitchX)} pitchY=${fmt(best.pitchY)}")
            appendLine("Warna cocok: ${best.matched}/20")
            appendLine("Titik validasi (indeks | posisi | RGB terbaca | RGB diharapkan | jarak):")
            best.points.forEach { point ->
                appendLine("${point.index} | (${fmt(point.x.toDouble())},${fmt(point.y.toDouble())}) | ${point.actualRgb} | ${point.expectedRgb} | ${fmt(point.distance)}")
            }
        }
        if (best.matched < 19) {
            throw DetectionException(
                "Palet tidak terdeteksi atau tidak di posisi paling atas (warna cocok ${best.matched}/20).",
                debugReport, best.points
            )
        }

        val ox = best.originX; val oy = best.originY; val px = best.pitchX; val py = best.pitchY
        val centers = best.points.map { it.index to Pair(it.x, it.y) }
        val left=(ox-.65*px).toFloat(); val right=(ox+4*px+.65*px).toFloat(); val top=(oy-.47*py).toFloat()
        // Measure the actual lower edge by following the expected palette colors down
        // both staggered columns. Gaps between adjacent hexes are ignored; the first
        // row with no matching color terminates the visible run.
        var lastY = top.toDouble()
        val scanCols = intArrayOf(1, 3)
        val maxRows = 52
        for (row in 0 until maxRows) {
            var rowLastY = Double.NEGATIVE_INFINITY
            var rowValid = true
            for (col in scanCols) {
                val index = paletteIndexAt(col, row)
                if (index == null) {
                    rowValid = false
                    break
                }
                val centerY = oy + (row + 0.5) * py
                val x = (ox + col * px).roundToInt().coerceIn(0, w - 1)
                val scanStart = (centerY - 0.42 * py).roundToInt().coerceAtLeast(0)
                val scanEnd = (centerY + 0.42 * py).roundToInt().coerceAtMost(h - 1)
                var foundY = -1
                for (yy in scanStart..scanEnd) {
                    if (colorDistance(pixels[yy * w + x], index) <= 8.0) foundY = yy
                }
                if (foundY < 0) rowValid = false else rowLastY = maxOf(rowLastY, foundY.toDouble())
            }
            if (!rowValid) break
            lastY = maxOf(lastY, rowLastY)
        }
        val work=RectF(left,top,right,lastY.toFloat())
        val n=ExtendedPlanner.countCompleteRows(work,oy,py)
        if (n < 2) {
            throw DetectionException("Area kerja hanya memuat $n baris utuh. Minimal 2 baris.",
                debugReport + "\nArea kerja=${work}; N=$n", best.points)
        }
        return Result(ox.toFloat(),oy.toFloat(),px.toFloat(),py.toFloat(),RectF(left,top,right,lastY.toFloat()),work,n,best.matched,centers)
    }

    private fun nearGray(c: Int, v: Int): Boolean {
        val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
        return abs(r - v) <= 6 && abs(g - v) <= 6 && abs(b - v) <= 6
    }

    private fun colorDistance(c: Int, i: Int): Double {
        val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
        return hypot(hypot((r - ExtendedPalette.R[i]).toDouble(), (g - ExtendedPalette.G[i]).toDouble()), (b - ExtendedPalette.B[i]).toDouble())
    }

    private fun rgb(c: Int): String = "#%02X%02X%02X".format((c shr 16) and 255, (c shr 8) and 255, c and 255)
    private fun expectedRgb(i: Int): String = "#%02X%02X%02X".format(ExtendedPalette.R[i], ExtendedPalette.G[i], ExtendedPalette.B[i])
    private fun fmt(v: Double): String = "%.2f".format(v)

    private fun paletteIndexAt(col: Int, row: Int): Int? {
        if (col !in 0..4 || row !in 0..51) return null
        if (row < 49) return (row / 7) * 35 + col * 7 + (row % 7)
        val counts = intArrayOf(3, 2, 2, 2, 2)
        var offset = 0
        for (c in 0 until col) offset += counts[c]
        val within = row - 49
        return if (within < counts[col]) 245 + offset + within else null
    }
}
