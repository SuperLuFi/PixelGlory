package com.pixelglory.auto

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Membaca posisi gulir palet Extended256 dari piksel layar, sehingga ketukan warna
 * tidak bergantung pada seberapa jauh game benar-benar menggeser palet.
 * Posisi gulir dinyatakan dalam satuan baris (boleh pecahan).
 */
object PaletteScroll {
    private const val COLUMNS = 5
    private const val ROWS = 52
    private const val STEP = 0.05
    private const val MAX_ERROR = 30.0

    data class Reading(val scroll: Double, val error: Double)

    private val grid: Array<IntArray> by lazy {
        val g = Array(COLUMNS) { IntArray(ROWS) { -1 } }
        for (i in 0 until ExtendedPalette.COUNT) {
            val (column, row) = ExtendedPlanner.rowColumn(i)
            g[column][row] = i
        }
        g
    }

    private fun half(column: Int) = if (column % 2 == 1) 0.5 else 0.0

    /** @param pixel warna ARGB pada koordinat layar. Mengembalikan null jika palet tidak terbaca. */
    fun read(c: ExtendedCalibration, pixel: (Int, Int) -> Int): Reading? {
        val top = c.workArea.top + 4.0
        val bottom = c.workArea.bottom - 4.0
        val ys = generateSequence(top) { it + 4.0 }.takeWhile { it <= bottom }.toList()
        val colors = Array(COLUMNS) { col ->
            val x = (c.originX + col * c.pitchX).roundToInt()
            IntArray(ys.size) { pixel(x, ys[it].roundToInt()) }
        }
        val scores = ArrayList<Reading>()
        var s = -0.75
        while (s <= 49.75) {
            var sum = 0.0
            var count = 0
            for (col in 0 until COLUMNS) for (k in ys.indices) {
                val position = (ys[k] - c.originY) / c.pitchY + s - half(col)
                val row = floor(position + 0.5).toInt()
                if (abs(position - row) > 0.40) continue // garis batas antar hexagon
                if (row !in 0 until ROWS || grid[col][row] < 0) continue
                sum += distance(colors[col][k], grid[col][row])
                count++
            }
            if (count >= ys.size * 2) scores += Reading(s, sum / count)
            s += STEP
        }
        val best = scores.minByOrNull { it.error } ?: return null
        if (best.error > MAX_ERROR) return null
        val plateau = scores.filter { it.error <= best.error + 0.5 && abs(it.scroll - best.scroll) < 0.4 }
        return Reading(plateau.map { it.scroll }.average(), best.error)
    }

    private fun distance(argb: Int, index: Int): Double {
        val r = ((argb shr 16) and 255) - ExtendedPalette.R[index]
        val g = ((argb shr 8) and 255) - ExtendedPalette.G[index]
        val b = (argb and 255) - ExtendedPalette.B[index]
        return minOf(sqrt((r * r + g * g + b * b).toDouble()), 120.0)
    }

    /** Titik ketuk warna pada posisi gulir tertentu, atau null jika belum terlihat utuh. */
    fun tapPoint(c: ExtendedCalibration, index: Int, scroll: Double): Pair<Float, Float>? {
        val (column, row) = ExtendedPlanner.rowColumn(index)
        val x = c.originX + column * c.pitchX
        val y = c.originY + (row + half(column) - scroll) * c.pitchY
        val margin = c.pitchY * 0.25
        if (y < c.workArea.top + margin || y > c.workArea.bottom - margin) return null
        return x.toFloat() to y.toFloat()
    }

    /** Merencanakan panjang seretan dan belajar dari jarak yang benar-benar tercapai. */
    class Dragger(private val c: ExtendedCalibration) {
        private var loss = c.pitchY * 0.4 // piksel yang "hilang" per seretan

        /** Jarak jari dalam piksel; positif berarti gulir ke bawah daftar (jari naik). */
        fun distanceFor(index: Int, scroll: Double): Double {
            val (column, row) = ExtendedPlanner.rowColumn(index)
            val middle = (c.workArea.centerY() - c.originY) / c.pitchY
            val target = (row + half(column) - middle).coerceIn(0.0, 49.0)
            val delta = (target - scroll) * c.pitchY
            val limit = c.workArea.height() * 0.7
            val size = (abs(delta) + loss).coerceIn(c.pitchY * 0.9, limit)
            return if (delta >= 0) size else -size
        }

        fun learn(requested: Double, movedRows: Double) {
            val moved = abs(movedRows) * c.pitchY
            if (moved < c.pitchY * 0.2) return // mentok di ujung daftar
            val observed = (abs(requested) - moved).coerceIn(-c.pitchY * 0.5, c.pitchY * 1.2)
            loss = loss * 0.5 + observed * 0.5
        }
    }
}
