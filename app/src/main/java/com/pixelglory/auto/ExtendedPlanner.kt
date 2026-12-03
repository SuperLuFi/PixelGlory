package com.pixelglory.auto

import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class ExtendedCalibration(
    val pitchX: Double, val pitchY: Double,
    val originX: Double, val originY: Double,
    val dragX: Double, val dragY: Double,
    val pageDistance: Double,
    val topY: Double, val bottomY: Double,
    val palette: RectF
) {
    companion object {
        fun derive(rect: RectF): ExtendedCalibration {
            val width = rect.width().toDouble()
            val height = rect.height().toDouble()
            require(width > 20 && height > 20) { "Area palet terlalu kecil untuk Extended256." }
            val radius = (width - 10.0) / 8.0
            val px = 1.5 * radius
            val py = kotlin.math.sqrt(3.0) * radius
            val ox = rect.left + radius + 7.0
            val oy = rect.top + radius + 1.0
            return ExtendedCalibration(
                px, py, ox, oy,
                rect.centerX().toDouble(), rect.bottom - radius / 2.0,
                7.0 * py, rect.top + 8.0, rect.bottom - 8.0, RectF(rect)
            )
        }
    }
}

data class ExtendedAction(
    val kind: String,
    val page: Int,
    val x: Float = 0f,
    val y: Float = 0f,
    val colorIndex: Int = -1,
    val pixelIndex: Int = -1
)

object ExtendedPlanner {
    private val split = ExtendedPalette.SPLIT

    data class GridPos(val page: Int, val column: Int, val row: Int, val x: Double, val y: Double, val isSplit: Boolean)

    fun indexToGridPosition(index: Int, c: ExtendedCalibration): GridPos {
        require(index in 0..255) { "Indeks warna Extended256 di luar 0..255." }
        val counts = if (index < 245) intArrayOf(7,7,7,7,7) else intArrayOf(3,2,2,2,2)
        val page: Int
        var local: Int
        if (index < 245) { page = index / 35; local = index % 35 }
        else { page = 7; local = index - 245 }
        var col = 0
        for (n in counts) {
            if (local < n) break
            local -= n
            col++
        }
        require(col < 5) { "Indeks tidak cocok dengan layout Extended256." }
        val row = local + 1
        val x = c.originX + col * c.pitchX
        var y = c.originY + (row - 1) * c.pitchY
        if (col == 1 || col == 3) y += c.pitchY / 2.0
        return GridPos(page, col + 1, row, x, y, index in split)
    }

    fun drawingPositionForIndex(index: Int, c: ExtendedCalibration): GridPos {
        val p = indexToGridPosition(index, c)
        return if (p.isSplit && p.page < 7) p.copy(page = p.page + 1, y = c.originY - 0.25 * c.pitchY) else p
    }

    fun groupPixelsByPage(indices: IntArray, c: ExtendedCalibration): Map<Int, List<Int>> {
        val groups = sortedMapOf<Int, MutableList<Int>>()
        indices.forEachIndexed { pixel, color ->
            if (color >= 0) {
                val pos = indexToGridPosition(color, c)
                val page = if (pos.isSplit && pos.page < 7) pos.page + 1 else pos.page
                groups.getOrPut(page) { mutableListOf() }.add(pixel)
            }
        }
        return groups
    }

    private fun orderedRoute(groups: Map<Int, List<Int>>): List<Pair<String, Int>> {
        val route = mutableListOf("RESET_TOP" to 0, "PAGE" to 0)
        var current = 0
        for (page in groups.keys.filter { it <= 3 }.sorted()) {
            if (page != current) { route += "PAGE" to page; current = page }
        }
        val high = groups.keys.filter { it >= 4 }.sortedDescending()
        if (high.isNotEmpty()) {
            route += "RESET_BOTTOM" to 7
            current = 7
            route += "PAGE" to 7
            for (page in high) {
                if (page != current) { route += "PAGE" to page; current = page }
            }
        }
        return route
    }

    fun generateQueue(indices: IntArray, size: Int, canvas: RectF, c: ExtendedCalibration): List<ExtendedAction> {
        val groups = groupPixelsByPage(indices, c)
        val out = mutableListOf<ExtendedAction>()
        for ((kind, page) in orderedRoute(groups)) {
            out += ExtendedAction(kind, page)
            if (kind.startsWith("RESET_")) continue
            val byColor = sortedMapOf<Int, MutableList<Int>>()
            for (pixel in groups[page].orEmpty()) {
                val color = indices[pixel]
                byColor.getOrPut(color) { mutableListOf() }.add(pixel)
            }
            for ((color, pixels) in byColor) {
                val pos = drawingPositionForIndex(color, c)
                out += ExtendedAction("COLOR", page, pos.x.toFloat(), pos.y.toFloat(), color)
                for (pixel in pixels) {
                    val stepX = (canvas.width() / size).toFloat().toDouble()
                    val stepY = (canvas.height() / size).toFloat().toDouble()
                    val x = canvas.left + stepX * (pixel % size) + stepX * 0.5
                    val y = canvas.top + stepY * (pixel / size) + stepY * 0.5
                    out += ExtendedAction("PIXEL", page, x.toFloat(), y.toFloat(), color, pixel)
                }
            }
        }
        return out
    }

    fun estimateSeconds(indices: IntArray, speed: Double, c: ExtendedCalibration,
                        moveSettle: Long = 20, clickHold: Long = 45, afterRelease: Long = 45,
                        holdDrag: Long = 350, settleDrag: Long = 1500, dragDuration: Long = 900,
                        scrollDelay: Long = 600): Double {
        val painted = indices.count { it >= 0 }
        if (painted == 0) return 0.0
        val groups = groupPixelsByPage(indices, c)
        val colors = indices.filter { it >= 0 }.toSet().size
        val route = orderedRoute(groups)
        var current = 0
        var moves = 0
        var resets = 0
        for ((kind, page) in route) {
            when (kind) {
                "RESET_TOP" -> { resets++; current = 0 }
                "RESET_BOTTOM" -> { resets++; current = 7 }
                "PAGE" -> { if (page != current) moves += abs(page-current); current = page }
            }
        }
        val clickCycle = (moveSettle + clickHold + afterRelease) / 1000.0
        val pageTime = moves * 2.0 * (dragDuration/1000.0 + holdDrag/1000.0 + settleDrag/1000.0 + scrollDelay/1000.0)
        val resetTime = resets * (3 * 0.32 + 1.5)
        return resetTime + pageTime + colors * (2 * clickCycle + max(0.04, speed*0.7)) +
            painted * (2 * clickCycle + speed)
    }
}
