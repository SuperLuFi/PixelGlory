package com.pixelglory.auto

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Lapisan layar penuh untuk menandai area (canvas atau palet).
 * Seret di layar untuk menggambar kotak baru, atau seret salah satu sudut untuk menyesuaikan.
 * Semua koordinat kotak = piksel fisik layar (sama dengan koordinat gesture).
 * [onResult] dipanggil dengan kotak (dikonfirmasi) atau null (dibatalkan).
 */
class AreaSelectorView(
    ctx: Context,
    private val title: String,
    private val accent: Int,
    initial: RectF?,
    private val gridCount: Int,
    private val onResult: (RectF?) -> Unit,
    private val statusText: ((RectF?) -> String)? = null
) : View(ctx) {

    private val d = resources.displayMetrics.density
    private var rect: RectF? = initial?.let { RectF(it) }
    private var anchorX = 0f
    private var anchorY = 0f
    private var dragging = false
    private val loc = IntArray(2)

    private val dim = Paint().apply { color = 0x66000000 }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accent; style = Paint.Style.STROKE; strokeWidth = 3f * d
    }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = (accent and 0x00FFFFFF) or 0x88000000.toInt(); strokeWidth = 1f
    }
    private val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val handleStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accent; style = Paint.Style.STROKE; strokeWidth = 3f * d
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textSize = 16f * d; textAlign = Paint.Align.CENTER
        setShadowLayer(4f * d, 0f, 0f, 0xFF000000.toInt())
    }
    private val btnPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE
        strokeWidth = 3.5f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }

    private val btnR get() = 28f * d
    private val btnY get() = 112f * d
    private fun okCenter() = PointF(width / 2f + 56f * d, btnY)
    private fun cancelCenter() = PointF(width / 2f - 56f * d, btnY)

    override fun onDraw(c: Canvas) {
        getLocationOnScreen(loc)
        val w = width.toFloat()
        val h = height.toFloat()
        val r = rect
        if (r == null) {
            c.drawRect(0f, 0f, w, h, dim)
        } else {
            val l = r.left - loc[0]; val t = r.top - loc[1]
            val rr = r.right - loc[0]; val b = r.bottom - loc[1]
            c.drawRect(0f, 0f, w, t, dim)
            c.drawRect(0f, b, w, h, dim)
            c.drawRect(0f, t, l, b, dim)
            c.drawRect(rr, t, w, b, dim)

            if (gridCount > 1) {
                val cw = (rr - l) / gridCount
                val ch = (b - t) / gridCount
                if (cw >= 6f * d && ch >= 6f * d) {
                    for (i in 1 until gridCount) {
                        c.drawLine(l + cw * i, t, l + cw * i, b, grid)
                        c.drawLine(l, t + ch * i, rr, t + ch * i, grid)
                    }
                }
            }
            c.drawRect(l, t, rr, b, stroke)
            for ((hx, hy) in listOf(l to t, rr to t, l to b, rr to b)) {
                c.drawCircle(hx, hy, 11f * d, handleFill)
                c.drawCircle(hx, hy, 11f * d, handleStroke)
            }
            val label = "${r.width().toInt()} × ${r.height().toInt()} px"
            val ly = if (t > 40f * d) t - 12f * d else b + 28f * d
            c.drawText(label, (l + rr) / 2f, ly, text)
        }

        c.drawText(title, w / 2f, 56f * d, text)
        statusText?.invoke(rect)?.takeIf { it.isNotBlank() }?.let {
            c.drawText(it, w / 2f, 82f * d, text)
        }

        val cc = cancelCenter()
        btnPaint.color = 0xFFE11D48.toInt()
        c.drawCircle(cc.x, cc.y, btnR, btnPaint)
        c.drawLine(cc.x - 9f * d, cc.y - 9f * d, cc.x + 9f * d, cc.y + 9f * d, icon)
        c.drawLine(cc.x - 9f * d, cc.y + 9f * d, cc.x + 9f * d, cc.y - 9f * d, icon)

        val oc = okCenter()
        btnPaint.color = 0xFF22C55E.toInt()
        c.drawCircle(oc.x, oc.y, btnR, btnPaint)
        c.drawLine(oc.x - 10f * d, oc.y, oc.x - 3f * d, oc.y + 8f * d, icon)
        c.drawLine(oc.x - 3f * d, oc.y + 8f * d, oc.x + 11f * d, oc.y - 8f * d, icon)
    }

    private fun hit(lx: Float, ly: Float, p: PointF) = hypot(lx - p.x, ly - p.y) <= btnR + 6f * d

    override fun onTouchEvent(e: MotionEvent): Boolean {
        getLocationOnScreen(loc)
        val rx = e.rawX.coerceIn(loc[0].toFloat(), (loc[0] + width).toFloat())
        val ry = e.rawY.coerceIn(loc[1].toFloat(), (loc[1] + height).toFloat())
        val lx = e.rawX - loc[0]
        val ly = e.rawY - loc[1]

        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (hit(lx, ly, okCenter())) {
                    val r = rect
                    if (r != null && r.width() >= 20f * d && r.height() >= 20f * d) {
                        val result = RectF(r)
                        post { onResult(result) }
                    } else {
                        Toast.makeText(context, "Seret dulu untuk menandai area", Toast.LENGTH_SHORT).show()
                    }
                    return true
                }
                if (hit(lx, ly, cancelCenter())) {
                    post { onResult(null) }
                    return true
                }
                val r = rect
                val opp = r?.let { oppositeOfNearestCorner(it, rx, ry) }
                if (opp != null) {
                    anchorX = opp.x; anchorY = opp.y
                } else {
                    anchorX = rx; anchorY = ry
                    rect = RectF(rx, ry, rx, ry)
                }
                dragging = true
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (dragging) {
                rect = RectF(min(anchorX, rx), min(anchorY, ry), max(anchorX, rx), max(anchorY, ry))
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    private fun oppositeOfNearestCorner(r: RectF, x: Float, y: Float): PointF? {
        val corners = listOf(
            PointF(r.left, r.top) to PointF(r.right, r.bottom),
            PointF(r.right, r.top) to PointF(r.left, r.bottom),
            PointF(r.left, r.bottom) to PointF(r.right, r.top),
            PointF(r.right, r.bottom) to PointF(r.left, r.top)
        )
        var best: PointF? = null
        var bestDist = 44f * d
        for ((corner, opposite) in corners) {
            val dist = hypot(corner.x - x, corner.y - y)
            if (dist <= bestDist) {
                bestDist = dist
                best = opposite
            }
        }
        return best
    }
}
