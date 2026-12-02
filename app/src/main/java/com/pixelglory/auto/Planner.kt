package com.pixelglory.auto

import kotlin.math.abs
import kotlin.math.max

/** Geometri heksagon palet + perencana antrean kerja (port dari geometry.py & planner.py). */

data class Vec(val x: Double, val y: Double) {
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y)
    operator fun minus(o: Vec) = Vec(x - o.x, y - o.y)
    operator fun times(s: Double) = Vec(x * s, y * s)
}

enum class WorkType { DRAG_UP, DRAG_DOWN, CLICK_COLOR, CLICK_PIXEL, WAIT }

data class WorkItem(val type: WorkType, val x: Int = 0, val y: Int = 0, val colorIndex: Int = -1)

data class DragCoordinates(
    val downStart: Vec, val downEnd: Vec,
    val upStart: Vec, val upEnd: Vec
)

object Planner {
    private fun f32(v: Double): Double = v.toFloat().toDouble()

    private fun norm(x: Double, y: Double): Vec {
        val m = Math.sqrt(x * x + y * y)
        return if (m <= 1e-7) Vec(0.0, 0.0) else Vec(x / m, y / m)
    }

    // L_DW, R_DW, L_MD, R_MD, L_UP, R_UP
    private val HEX_DIR = listOf(
        norm(-85.0, 145.0), norm(85.0, 145.0),
        norm(-170.0, 0.0), norm(170.0, 0.0),
        norm(-85.0, -145.0), norm(85.0, -145.0)
    )
    private const val L_DW = 0
    private const val R_DW = 1
    private const val L_MD = 2
    private const val R_MD = 3
    private const val R_UP = 5

    private fun yBack(len: Double) = HEX_DIR[L_DW] * len + HEX_DIR[L_MD] * len
    private fun yFront(len: Double) = HEX_DIR[R_DW] * len + HEX_DIR[R_MD] * len
    private fun xFront(len: Double) =
        HEX_DIR[R_UP] * len + HEX_DIR[R_DW] * len + HEX_DIR[R_MD] * (len * 2.0)

    private fun hexIndex(index: Int): Pair<Int, Int> {
        val col = index % 5
        val hx = if (col >= 3) col - 3 else col
        var hy = index / 5 * 2
        if (col >= 3) hy += 1
        return hx to hy
    }

    private fun colorHexPos(index: Int, center: Vec, len: Double): Vec {
        val (hx, hy) = hexIndex(index)
        return center + (yFront(len) + yBack(len)) * (hy / 2).toDouble() +
            yFront(len) * (hy % 2).toDouble() + xFront(len) * hx.toDouble()
    }

    /** Titik tengah heksagon pertama + panjang sisi, dari kotak area palet. */
    private fun hexStart(vmin: Vec, vmax: Vec): Pair<Vec, Int> {
        val dx = abs((vmin - vmax).x)
        val num = abs((vmin + Vec(1.0, 2.549999952316284) * dx).y - vmin.y)
        val center = Vec(
            vmin.x + dx * 0.14499999582767487,
            vmin.y + num * 0.04800000041723251
        )
        return center to (dx * 0.11999999731779099).toInt()
    }

    private fun canvasPixelPos(pixelIndex: Int, size: Int, cMin: Vec, cMax: Vec): Vec {
        val stepX = f32((cMax.x - cMin.x) / size.toDouble())
        val stepY = f32((cMax.y - cMin.y) / size.toDouble())
        val ox = cMin.x + stepX * 0.5
        val oy = cMin.y + stepY * 0.5
        val col = pixelIndex % size
        val row = pixelIndex / size
        return Vec(ox + stepX * col, oy + stepY * row)
    }

    fun dragCoordinates(pMin: Vec, pMax: Vec): DragCoordinates {
        val w = abs(pMax.x - pMin.x)
        val h = abs(pMax.y - pMin.y)
        // DragUp memakai lebar (w) untuk sumbu Y, persis seperti kode asli.
        return DragCoordinates(
            downStart = Vec(pMin.x + w * 0.5, pMin.y + h * 0.8),
            downEnd = Vec(pMin.x + w * 0.5, pMin.y - h * 0.2),
            upStart = Vec(pMin.x + w * 0.5, pMin.y + w * 0.2),
            upEnd = Vec(pMin.x + w * 0.5, pMin.y + w * 1.2)
        )
    }

    private val RATE_BY_LEVEL = doubleArrayOf(0.95, 1.35, 1.75, 2.15, 2.55).map { f32(it) }

    fun generateQueue(
        indices: IntArray, size: Int, level: Int,
        cMin: Vec, cMax: Vec, pMin: Vec, pMax: Vec
    ): List<WorkItem> {
        val queue = ArrayList<WorkItem>()
        queue.add(WorkItem(WorkType.DRAG_UP))

        val byColor = java.util.TreeMap<Int, MutableList<Int>>()
        for (i in indices.indices) {
            val idx = indices[i]
            if (idx >= 0) byColor.getOrPut(idx) { ArrayList() }.add(i)
        }

        val (center, length) = hexStart(pMin, pMax)
        val palW = abs(pMin.x - pMax.x)
        val rate = RATE_BY_LEVEL[level.coerceIn(1, 5) - 1]
        val scrollRefY = pMin.y + rate * palW

        var scrolled = false
        for ((colorIndex, pixels) in byColor) {
            if (pixels.isEmpty()) continue
            val hex = colorHexPos(colorIndex, center, length.toDouble())
            val hx = hex.x
            var hy = hex.y
            if (hy > pMax.y) {
                if (!scrolled) {
                    scrolled = true
                    queue.add(WorkItem(WorkType.DRAG_DOWN))
                }
                hy -= scrollRefY - pMax.y
                if (hy < pMin.y) hy = pMin.y + 4.0
            }
            val cx = Math.rint(hx).toInt()
            val cy = Math.rint(hy).toInt()
            // Klik warna 2x, klik tiap piksel 2x (untuk keandalan di game).
            queue.add(WorkItem(WorkType.CLICK_COLOR, cx, cy, colorIndex))
            queue.add(WorkItem(WorkType.CLICK_COLOR, cx, cy, colorIndex))
            for (pi in pixels) {
                val p = canvasPixelPos(pi, size, cMin, cMax)
                val px = Math.rint(p.x).toInt()
                val py = Math.rint(p.y).toInt()
                queue.add(WorkItem(WorkType.CLICK_PIXEL, px, py, colorIndex))
                queue.add(WorkItem(WorkType.CLICK_PIXEL, px, py, colorIndex))
            }
        }
        return queue
    }

    /** Perkiraan durasi menggambar (detik). */
    fun estimateSeconds(indices: IntArray, speedSeconds: Double): Double {
        val pixels = indices.count { it >= 0 }
        val colors = indices.filter { it >= 0 }.toSet().size
        if (pixels == 0) return 0.0
        val pixelS = pixels * 2 * (0.025 + speedSeconds)
        val colorS = colors * 2 * (0.035 + max(0.04, speedSeconds * 0.7))
        val drags = 1 + (if (colors > 20) 1 else 0)
        return pixelS + colorS + drags * 2.4
    }
}
