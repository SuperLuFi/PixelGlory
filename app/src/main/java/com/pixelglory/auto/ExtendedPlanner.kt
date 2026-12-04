package com.pixelglory.auto

import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

data class ExtendedCalibration(
    val pitchX: Double, val pitchY: Double,
    val originX: Double, val originY: Double,
    val dragX: Double, val dragY: Double,
    val pageDistance: Double,
    val topY: Double, val bottomY: Double,
    val palette: RectF,
    val workArea: RectF,
    val rowsPerPage: Int,
    val screenWidth: Int,
    val screenHeight: Int
) {
    companion object {
        fun derive(rect: RectF, work: RectF, originX: Double, originY: Double,
                   pitchX: Double, pitchY: Double, screenWidth: Int, screenHeight: Int): ExtendedCalibration {
            require(rect.width() > 20 && rect.height() > 20) { "Kerangka palet terlalu kecil." }
            require(work.width() > 20 && work.height() > 20) { "Area kerja palet terlalu kecil." }
            require(pitchX > 2 && pitchY > 2) { "Pitch kerangka palet tidak valid." }
            require(kotlin.math.abs(pitchY / pitchX - 1.174) < 0.08) { "Rasio kerangka harus pitchY = 1,174 × pitchX." }
            val n = ExtendedPlanner.countCompleteRows(work, originY, pitchY)
            require(n >= 2) { "Area kerja hanya memuat $n baris utuh. Minimal 2 baris." }
            return ExtendedCalibration(pitchX, pitchY, originX, originY,
                work.centerX().toDouble(), work.centerY().toDouble(),
                n * pitchY, work.top + 8.0, work.bottom - 8.0,
                RectF(rect), RectF(work), n, screenWidth, screenHeight)
        }
    }
}

data class ExtendedAction(
    val kind: String,
    val page: Int,
    val x: Float = 0f,
    val y: Float = 0f,
    val colorIndex: Int = -1,
    val pixelIndex: Int = -1,
    // Khusus aksi DRAG: titik belok setelah (x, y) dan panjang lintasan dalam sel.
    val path: List<Pair<Float, Float>> = emptyList(),
    val length: Int = 1
)

object ExtendedPlanner {
    private val split = ExtendedPalette.SPLIT
    data class GridPos(val page: Int, val column: Int, val row: Int, val x: Double, val y: Double, val isSplit: Boolean)

    fun countCompleteRows(work: RectF, originY: Double, pitchY: Double): Int {
        var count = 0
        val margin = pitchY * 0.25
        // A row is complete only if all five staggered columns' tap footprints fit.
        for (row in 0 until 52) {
            val offsets = doubleArrayOf(0.0, 0.5, 0.0, 0.5, 0.0)
            val fits = offsets.all { offset ->
                val center = originY + (row + offset) * pitchY
                center - margin >= work.top && center + margin <= work.bottom
            }
            if (fits) count++ else break
        }
        return count
    }

    internal fun rowColumn(index: Int): Pair<Int, Int> {
        require(index in 0..255) { "Indeks warna Extended256 di luar 0..255." }
        if (index < 245) {
            val local = index % 35
            return local / 7 to ((index / 35) * 7 + local % 7)
        }
        val tail = index - 245
        val counts = intArrayOf(3, 2, 2, 2, 2)
        var p = tail
        for (col in counts.indices) {
            if (p < counts[col]) return col to (49 + p)
            p -= counts[col]
        }
        error("Indeks warna Extended256 tidak valid.")
    }

    fun indexToGridPosition(index: Int, c: ExtendedCalibration, page: Int = 0): GridPos {
        val (col, row) = rowColumn(index)
        val scrollRows = minOf(page * c.rowsPerPage, 49)
        val x = c.originX + col * c.pitchX
        var y = c.originY + row * c.pitchY - scrollRows * c.pitchY
        if (col == 1 || col == 3) y += c.pitchY / 2.0
        return GridPos(page, col + 1, row, x, y, index in split)
    }

    fun groupPixelsByPage(indices: IntArray, c: ExtendedCalibration): Map<Int, List<Int>> {
        val groups = sortedMapOf<Int, MutableList<Int>>()
        indices.forEachIndexed { pixel, color ->
            if (color >= 0) {
                val (_, row) = rowColumn(color)
                val page = row / c.rowsPerPage
                groups.getOrPut(page) { mutableListOf() }.add(pixel)
            }
        }
        return groups
    }

    private fun route(groups: Map<Int, List<Int>>): List<Pair<String, Int>> {
        val pages = groups.keys.sorted()
        val out = mutableListOf("RESET_TOP" to 0)
        // Setiap halaman berisi warna wajib punya aksi PAGE, termasuk halaman 0
        // (tanpa geseran), karena warna dan pikselnya diantrekan lewat aksi ini.
        for (page in pages) out += "PAGE" to page
        return out
    }

    /**
     * Satu kali sentuhan: [points] adalah indeks piksel titik awal dan titik belok,
     * [cells] semua piksel yang terisi, [travel] panjang lintasan dalam sel.
     */
    data class Shape(val points: List<Int>, val cells: List<Int>, val travel: Int)

    /**
     * Game mengabaikan seretan yang jaraknya pendek (terukur di HP: sekitar 3-4 sel
     * kanvas 64 hampir selalu gagal, 8 sel ke atas selalu berhasil). Karena itu sisi
     * panjang sebuah seretan harus menempuh minimal jarak ini dalam piksel layar.
     */
    private const val MIN_DRAG_PX = 75.0
    private const val MAX_AREA = 256

    fun minDragCells(cellPx: Double): Int = ceil(MIN_DRAG_PX / cellPx).toInt() + 1

    /**
     * Pecah piksel satu warna menjadi persegi/garis (diisi zig-zag sekali sentuh) dan
     * ketukan tunggal. Setiap piksel masuk tepat satu bentuk; lintasan tidak keluar persegi.
     */
    fun shapes(pixels: List<Int>, size: Int, minLong: Int): List<Shape> {
        val left = pixels.toSortedSet()
        val out = mutableListOf<Shape>()
        while (left.isNotEmpty()) {
            val p = left.first()
            var bestW = 1
            var bestH = 1
            var width = size - p % size
            var h = 1
            while (width > 0 && p / size + h <= size) {
                var run = 0
                while (run < width && (p + (h - 1) * size + run) in left) run++
                width = run
                val w = minOf(width, MAX_AREA / h)
                if (w > 0 && maxOf(w, h) >= minLong && w * h > bestW * bestH) { bestW = w; bestH = h }
                h++
            }
            val cells = ArrayList<Int>(bestW * bestH)
            for (r in 0 until bestH) for (c in 0 until bestW) cells += p + r * size + c
            left.removeAll(cells.toSet())
            if (cells.size == 1) { out += Shape(listOf(p), cells, 0); continue }
            // Sapuan mengikuti sisi panjang, bolak-balik, pindah baris di tepi persegi.
            val horizontal = bestW >= bestH
            val long = if (horizontal) bestW else bestH
            val short = if (horizontal) bestH else bestW
            val alongStep = if (horizontal) 1 else size
            val acrossStep = if (horizontal) size else 1
            val points = mutableListOf<Int>()
            for (line in 0 until short) {
                val a = p + line * acrossStep
                val b = a + (long - 1) * alongStep
                if (line % 2 == 0) { points += a; points += b } else { points += b; points += a }
            }
            out += Shape(points, cells, long * short - 1)
        }
        return out
    }

    /** Lama satu seretan, sebanding panjang lintasan. Android membatasi maksimal 60 detik. */
    fun dragDurationMs(travel: Int): Long = (travel * 40L).coerceIn(300L, 50000L)

    fun generateQueue(indices: IntArray, size: Int, canvas: RectF, c: ExtendedCalibration,
                      drag: Boolean = false): List<ExtendedAction> =
        generateStage(indices, size, canvas, size, 0, c, drag)

    /** Antrean satu tahap: [rect] menampilkan [rows] baris mulai dari baris [rowBase]. */
    fun generateStage(indices: IntArray, size: Int, rect: RectF, rows: Int, rowBase: Int,
                      c: ExtendedCalibration, drag: Boolean = false): List<ExtendedAction> {
        val groups = groupPixelsByPage(indices, c)
        val out = mutableListOf<ExtendedAction>()
        for ((kind, page) in route(groups)) {
            out += ExtendedAction(kind, page)
            if (kind == "RESET_TOP") continue
            val byColor = sortedMapOf<Int, MutableList<Int>>()
            for (pixel in groups[page].orEmpty()) {
                val color = indices[pixel]
                byColor.getOrPut(color) { mutableListOf() }.add(pixel)
            }
            for ((color, pixels) in byColor) {
                val pos = indexToGridPosition(color, c, page)
                require(pos.x >= c.workArea.left + 8 && pos.x <= c.workArea.right - 8 &&
                    pos.y >= c.workArea.top + 8 && pos.y <= c.workArea.bottom - 8) {
                    "Warna $color berada di luar area kerja palet. Periksa kalibrasi."
                }
                out += ExtendedAction("COLOR", page, pos.x.toFloat(), pos.y.toFloat(), color)
                val sx = rect.width() / size
                val sy = rect.height() / rows
                fun px(pixel: Int) = rect.left + sx * (pixel % size) + sx * .5f
                fun py(pixel: Int) = rect.top + sy * ((pixel / size) - rowBase) + sy * .5f
                if (drag) {
                    for (shape in shapes(pixels, size, minDragCells(minOf(sx, sy).toDouble()))) {
                        val first = shape.points.first()
                        if (shape.travel == 0) {
                            out += ExtendedAction("PIXEL", page, px(first), py(first), color, first)
                        } else {
                            out += ExtendedAction("DRAG", page, px(first), py(first), color, first,
                                shape.points.drop(1).map { px(it) to py(it) }, shape.travel)
                        }
                    }
                } else {
                    for (pixel in pixels) out += ExtendedAction("PIXEL", page, px(pixel), py(pixel), color, pixel)
                }
            }
        }
        return out
    }

    /** Indeks yang hanya menyisakan baris [from, to). Sisanya -1. */
    fun maskRows(indices: IntArray, size: Int, from: Int, to: Int): IntArray {
        val out = IntArray(indices.size) { -1 }
        for (i in indices.indices) if (i / size in from until to) out[i] = indices[i]
        return out
    }

    /** Mode 128: aksi VIEW(tahap) lalu antrean tahapnya. Tahap tanpa piksel dilewati. */
    fun generateZoomQueue(indices: IntArray, size: Int, z: ZoomCalibration, c: ExtendedCalibration,
                          drag: Boolean = false): List<ExtendedAction> {
        require(size == 128) { "Mode zoom hanya untuk kanvas 128." }
        val half = size / 2
        val out = mutableListOf<ExtendedAction>()
        for (stage in 0..1) {
            val part = maskRows(indices, size, stage * half, (stage + 1) * half)
            if (part.none { it >= 0 }) continue
            out += ExtendedAction("VIEW", stage)
            out += generateStage(part, size, z.stageRect(stage), half, stage * half, c, drag)
        }
        return out
    }

    /** Dua tahap + ±8 dtk untuk dua kali menggeser bar kanan. */
    fun estimateZoomSeconds(indices: IntArray, speed: Double, c: ExtendedCalibration,
                             moveSettle: Long, clickHold: Long, afterRelease: Long,
                             holdDrag: Long, settleDrag: Long, dragDuration: Long, scrollDelay: Long,
                             testMode: Boolean, drag: Boolean, cellPx: Double): Double {
        var total = 8.0
        for (stage in 0..1) {
            val part = maskRows(indices, 128, stage * 64, (stage + 1) * 64)
            if (part.none { it >= 0 }) continue
            total += estimateSeconds(part, speed, c, moveSettle, clickHold, afterRelease,
                holdDrag, settleDrag, dragDuration, scrollDelay, testMode, drag, cellPx)
        }
        return total
    }

    fun estimateSeconds(indices: IntArray, speed: Double, c: ExtendedCalibration,
        moveSettle: Long = 20, clickHold: Long = 45, afterRelease: Long = 45,
        holdDrag: Long = 350, settleDrag: Long = 1500, dragDuration: Long = 900,
        scrollDelay: Long = 600, testMode: Boolean = false, drag: Boolean = false,
        cellPx: Double = 0.0): Double {
        val painted = indices.count { it >= 0 }
        if (painted == 0) return 0.0
        val groups = groupPixelsByPage(indices, c)
        val colors = indices.filter { it >= 0 }.toSet().size
        var pageMoves = 0
        var currentPage = 0
        for (page in groups.keys.sorted()) {
            pageMoves += (page - currentPage).coerceAtLeast(0)
            currentPage = page
        }
        val moves = pageMoves * 2
        val clickCycle = (moveSettle + clickHold + afterRelease) / 1000.0
        val pageTime = moves * (dragDuration / 1000.0 + holdDrag / 1000.0 + settleDrag / 1000.0 + scrollDelay / 1000.0)
        val resetSwipes = ceil((49.0 * c.pitchY) / (c.workArea.height().toDouble() - 50.0).coerceAtLeast(1.0))
        val resetTime = (resetSwipes * 0.32 + max(0.0, resetSwipes - 1.0) * 0.04 + 1.5)
        var paint = painted * (2 * clickCycle + speed)
        if (drag) {
            val size = kotlin.math.sqrt(indices.size.toDouble()).toInt()
            paint = indices.indices.filter { indices[it] >= 0 }.groupBy { indices[it] }.values.sumOf { pixels ->
                shapes(pixels, size, minDragCells(if (cellPx > 0.0) cellPx else 715.0 / size)).sumOf { shape ->
                    if (shape.travel == 0) 2 * clickCycle + speed
                    // seretan + satu ketukan penutup di ujung lintasan
                    else 2 * clickCycle + dragDurationMs(shape.travel) / 1000.0 - clickHold / 1000.0 + speed
                }
            }
        }
        return resetTime + pageTime + colors * (2 * clickCycle + max(.04, speed * .7)) +
            if (testMode) 0.0 else paint
    }
}
