package com.pixelglory.auto

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.min

/** Tombol bulat bergambar untuk bar melayang: play, pause, stop, canvas, palet. */
class CircleIconButton(ctx: Context, kind: Kind) : View(ctx) {
    enum class Kind { PLAY, PAUSE, STOP, CANVAS, PALETTE, FRAME, WORK, FOLD, UNFOLD }

    var kind: Kind = kind
        set(v) { field = v; invalidate() }

    /** 0..1, ditampilkan sebagai cincin di sekeliling tombol play/pause. */
    var progress: Float = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }

    /** Titik hijau kecil: area sudah diatur. */
    var marked: Boolean = false
        set(v) { field = v; invalidate() }

    private val d = resources.displayMetrics.density
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE
        strokeWidth = 2f * d; strokeCap = Paint.Cap.ROUND
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE
        strokeWidth = 3f * d; strokeCap = Paint.Cap.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    private fun accent(): Int = when (kind) {
        Kind.PLAY -> 0xFF6C5CE7.toInt()
        Kind.PAUSE -> 0xFFF59E0B.toInt()
        Kind.STOP -> 0xFFEF4444.toInt()
        Kind.CANVAS -> 0xFF2D7FF9.toInt()
        Kind.PALETTE -> 0xFFF97316.toInt()
        Kind.FRAME -> 0xFF14B8A6.toInt()
        Kind.WORK -> 0xFF0EA5E9.toInt()
        Kind.FOLD, Kind.UNFOLD -> 0xFF64748B.toInt()
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - 2f * d
        bg.color = accent()
        c.drawCircle(cx, cy, r, bg)

        if ((kind == Kind.PLAY || kind == Kind.PAUSE) && progress > 0f) {
            val inset = 3f * d
            val oval = RectF(cx - r + inset, cy - r + inset, cx + r - inset, cy + r - inset)
            c.drawArc(oval, -90f, 360f * progress, false, ring)
        }

        when (kind) {
            Kind.PLAY -> {
                path.reset()
                path.moveTo(cx - r * 0.22f, cy - r * 0.38f)
                path.lineTo(cx - r * 0.22f, cy + r * 0.38f)
                path.lineTo(cx + r * 0.42f, cy)
                path.close()
                c.drawPath(path, fill)
            }
            Kind.PAUSE -> {
                c.drawRect(cx - r * 0.34f, cy - r * 0.36f, cx - r * 0.10f, cy + r * 0.36f, fill)
                c.drawRect(cx + r * 0.10f, cy - r * 0.36f, cx + r * 0.34f, cy + r * 0.36f, fill)
            }
            Kind.STOP -> {
                val s = r * 0.30f
                c.drawRoundRect(cx - s, cy - s, cx + s, cy + s, 2f * d, 2f * d, fill)
            }
            Kind.CANVAS -> {
                val s = r * 0.42f
                c.drawRoundRect(cx - s, cy - s, cx + s, cy + s, 2f * d, 2f * d, line)
                c.drawLine(cx, cy - s, cx, cy + s, line)
                c.drawLine(cx - s, cy, cx + s, cy, line)
            }
            Kind.FRAME, Kind.WORK, Kind.FOLD, Kind.UNFOLD -> {
                when (kind) {
                    Kind.FRAME -> {
                        c.drawRoundRect(RectF(cx-r*.42f,cy-r*.42f,cx+r*.42f,cy+r*.42f),3f*d,3f*d,line)
                        c.drawText("256", cx, cy+r*.12f, fill.apply { textSize = 9f*d; textAlign = Paint.Align.CENTER })
                    }
                    Kind.WORK -> c.drawRoundRect(RectF(cx-r*.42f,cy-r*.30f,cx+r*.42f,cy+r*.30f),3f*d,3f*d,line)
                    Kind.FOLD -> { c.drawLine(cx-r*.38f,cy-r*.22f,cx+r*.38f,cy-r*.22f,line); c.drawLine(cx-r*.38f,cy+r*.22f,cx+r*.38f,cy+r*.22f,line); c.drawLine(cx,cy-r*.22f,cx,cy+r*.22f,line) }
                    Kind.UNFOLD -> { c.drawLine(cx-r*.38f,cy-r*.22f,cx+r*.38f,cy-r*.22f,line); c.drawLine(cx-r*.38f,cy+r*.22f,cx+r*.38f,cy+r*.22f,line); c.drawLine(cx-r*.25f,cy-r*.22f,cx-r*.25f,cy+r*.22f,line); c.drawLine(cx+r*.25f,cy-r*.22f,cx+r*.25f,cy+r*.22f,line) }
                    else -> Unit
                }
            }
            Kind.PALETTE -> {
                c.drawOval(RectF(cx - r * 0.5f, cy - r * 0.4f, cx + r * 0.5f, cy + r * 0.4f), fill)
                bg.color = accent()
                c.drawCircle(cx + r * 0.18f, cy + r * 0.12f, r * 0.10f, bg)
                dot.color = 0xFFE11D48.toInt(); c.drawCircle(cx - r * 0.22f, cy - r * 0.06f, r * 0.08f, dot)
                dot.color = 0xFFFACC15.toInt(); c.drawCircle(cx - r * 0.02f, cy - r * 0.20f, r * 0.08f, dot)
                dot.color = 0xFF2D7FF9.toInt(); c.drawCircle(cx + r * 0.20f, cy - r * 0.12f, r * 0.08f, dot)
            }
        }

        if (marked) {
            dot.color = 0xFF22C55E.toInt()
            c.drawCircle(cx + r * 0.72f, cy - r * 0.72f, 4.5f * d, dot)
        }
    }
}
