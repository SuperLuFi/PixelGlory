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
    private data class Component(val color: Int, val x: Double, val y: Double, val area: Int)

    fun detect(bitmap: Bitmap, screenWidth: Int, screenHeight: Int): Result {
        require(bitmap.width == screenWidth && bitmap.height == screenHeight) {
            "Ukuran screenshot ${bitmap.width}×${bitmap.height} tidak sama dengan layar fisik ${screenWidth}×${screenHeight}."
        }
        require(bitmap.width > bitmap.height) { "Screenshot harus landscape." }
        val w = bitmap.width; val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val startX = (w * 0.70).toInt()
        val targets = arrayOf(85, 170, 255)
        val comps = mutableListOf<Component>()
        for (target in targets) {
            val seen = BooleanArray(w * h)
            val queue = IntArray(w * h)
            for (y in 0 until h) for (x in startX until w) {
                val seed = y * w + x
                if (seen[seed] || !nearGray(pixels[seed], target)) continue
                var head = 0; var tail = 0; queue[tail++] = seed; seen[seed] = true
                var sx = 0L; var sy = 0L; var area = 0
                while (head < tail) {
                    val at = queue[head++]; val px = at % w; val py = at / w
                    sx += px.toLong(); sy += py.toLong(); area++
                    for (dy in -1..1) for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = px + dx; val ny = py + dy
                        if (nx < startX || nx >= w || ny < 0 || ny >= h) continue
                        val ni = ny * w + nx
                        if (!seen[ni] && nearGray(pixels[ni], target)) { seen[ni] = true; queue[tail++] = ni }
                    }
                }
                if (area >= 12 && area <= 20000) comps += Component(target, sx.toDouble()/area, sy.toDouble()/area, area)
            }
        }
        val triples = mutableListOf<Triple<Component,Component,Component>>()
        val c1 = comps.filter { it.color == 85 }
        val c2 = comps.filter { it.color == 170 }
        val c3 = comps.filter { it.color == 255 }
        for (a in c1) for (b in c2) for (c in c3) {
            val d1 = b.y-a.y; val d2 = c.y-b.y
            if (d1 <= 20 || abs(a.x-b.x) > 8 || abs(a.x-c.x) > 8) continue
            if (abs(d1-d2) / maxOf(d1,d2) <= 0.03) triples += Triple(a,b,c)
        }
        val triple = triples.maxByOrNull { it.first.area + it.second.area + it.third.area }
            ?: error("Palet tidak terdeteksi atau tidak di posisi paling atas.")
        val pitchY0 = ((triple.second.y-triple.first.y)+(triple.third.y-triple.second.y))/2.0
        val pitchX0 = pitchY0/1.174
        val ox0 = triple.first.x; val oy0 = triple.first.y-pitchY0
        // Refine using color-centre samples at predicted centres for all visible palette cells.
        val samples = mutableListOf<Triple<Double,Double,Pair<Double,Double>>>()
        for (i in 0 until 245) {
            val local=i%35; val col=local/7; val row=(i/35)*7+local%7
            val ex=ox0+col*pitchX0; val ey=oy0+row*pitchY0+(if(col%2==1) pitchY0*0.5 else 0.0)
            if(ex<startX || ex>=w || ey<0 || ey>=h) continue
            val found = findPaletteColor(pixels, w, h, ex, ey, i, pitchX0, pitchY0)
            if(found!=null) samples += Triple(col.toDouble(), row+(if(col%2==1) .5 else 0.0), Pair(found.first,found.second))
        }
        var ox=ox0; var oy=oy0; var px=pitchX0; var py=pitchY0
        if(samples.size >= 8) {
            val fitX=fit(samples.map { Triple(it.first,1.0,it.third.first) })
            val fitY=fit(samples.map { Triple(it.second,1.0,it.third.second) })
            ox=fitX.second; px=fitX.first; oy=fitY.second; py=fitY.first
        }
        val required = listOf(0,1,2,3,7,8,9,10,14,15,16,17,21,22,23,24,28,29,30,31)
        val centers=required.map { i ->
            val local=i%35; val col=local/7; val row=(i/35)*7+local%7
            val x=ox+col*px; val y=oy+row*py+(if(col%2==1) py*.5 else 0.0)
            i to Pair(x.toFloat(),y.toFloat())
        }
        val matched=centers.count { (i,pt) -> colorDistance(pixels[pt.second.roundToInt().coerceIn(0,h-1)*w+pt.first.roundToInt().coerceIn(0,w-1)], i) <= 8.0 }
        require(matched >= 19) { "Palet tidak terdeteksi atau tidak di posisi paling atas (warna cocok $matched/20)." }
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
        require(n>=2) { "Area kerja hanya memuat $n baris utuh. Minimal 2 baris." }
        return Result(ox.toFloat(),oy.toFloat(),px.toFloat(),py.toFloat(),RectF(left,top,right,lastY.toFloat()),work,n,matched,centers)
    }

    private fun nearGray(c:Int,v:Int):Boolean { val r=(c shr 16) and 255; val g=(c shr 8) and 255; val b=c and 255; return abs(r-v)<=6 && abs(g-v)<=6 && abs(b-v)<=6 }
    private fun colorDistance(c:Int,i:Int):Double { val r=(c shr 16) and 255; val g=(c shr 8) and 255; val b=c and 255; return hypot(hypot((r-ExtendedPalette.R[i]).toDouble(),(g-ExtendedPalette.G[i]).toDouble()),(b-ExtendedPalette.B[i]).toDouble()) }
    private fun findPaletteColor(
        p: IntArray, w: Int, h: Int, x: Double, y: Double, index: Int,
        pitchX: Double, pitchY: Double
    ): Pair<Double, Double>? {
        val cx = x.roundToInt()
        val cy = y.roundToInt()
        // Find a seed very close to the predicted center, then flood-fill only that
        // local hex footprint so adjacent cells/background cannot merge into it.
        val radiusX = maxOf(2, (0.12 * pitchX).roundToInt())
        val radiusY = maxOf(2, (0.12 * pitchY).roundToInt())
        var seed = -1
        var seedDistance = Double.MAX_VALUE
        for (dy in -radiusY..radiusY) for (dx in -radiusX..radiusX) {
            val xx = cx + dx; val yy = cy + dy
            if (xx !in 0 until w || yy !in 0 until h) continue
            val d = colorDistance(p[yy * w + xx], index)
            if (d <= 8.0 && d < seedDistance) { seed = yy * w + xx; seedDistance = d }
        }
        if (seed < 0) return null

        val halfX = (0.48 * pitchX).roundToInt().coerceAtLeast(1)
        val halfY = (0.48 * pitchY).roundToInt().coerceAtLeast(1)
        val minX = (cx - halfX).coerceAtLeast(0)
        val maxX = (cx + halfX).coerceAtMost(w - 1)
        val minY = (cy - halfY).coerceAtLeast(0)
        val maxY = (cy + halfY).coerceAtMost(h - 1)
        val visited = HashSet<Int>()
        val queue = ArrayDeque<Int>()
        queue.add(seed); visited.add(seed)
        var minBx = w; var maxBx = -1; var minBy = h; var maxBy = -1
        while (queue.isNotEmpty()) {
            val at = queue.removeFirst()
            val px = at % w; val py = at / w
            minBx = minOf(minBx, px); maxBx = maxOf(maxBx, px)
            minBy = minOf(minBy, py); maxBy = maxOf(maxBy, py)
            for (dy in -1..1) for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val nx = px + dx; val ny = py + dy
                if (nx !in minX..maxX || ny !in minY..maxY) continue
                val ni = ny * w + nx
                if (ni !in visited && colorDistance(p[ni], index) <= 8.0) {
                    visited.add(ni); queue.add(ni)
                }
            }
        }
        val bw = maxBx - minBx + 1
        val bh = maxBy - minBy + 1
        // A complete hex should occupy a substantial but strictly sub-cell-sized
        // bounding box. Reject clipped fragments and components merged with a panel.
        if (bw < 0.35 * pitchX || bh < 0.35 * pitchY ||
            bw > 0.98 * pitchX || bh > 0.98 * pitchY || visited.size < 12) return null
        return Pair((minBx + maxBx) / 2.0, (minBy + maxBy) / 2.0)
    }

    private fun paletteIndexAt(col: Int, row: Int): Int? {
        if (col !in 0..4 || row !in 0..51) return null
        if (row < 49) return (row / 7) * 35 + col * 7 + (row % 7)
        val counts = intArrayOf(3, 2, 2, 2, 2)
        var offset = 0
        for (c in 0 until col) offset += counts[c]
        val within = row - 49
        return if (within < counts[col]) 245 + offset + within else null
    }
    private fun fit(v:List<Triple<Double,Double,Double>>):Pair<Double,Double> { val n=v.size.toDouble(); val sx=v.sumOf{it.first}; val sy=v.sumOf{it.second}; val sxx=v.sumOf{it.first*it.first}; val sxy=v.sumOf{it.first*it.third}; val den=n*sxx-sx*sx; if(abs(den)<1e-9) return 0.0 to 0.0; val a=(n*sxy-sx*sy)/den; return a to ((sy-a*sx)/n) }
}
