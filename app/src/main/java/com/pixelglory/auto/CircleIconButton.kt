package com.pixelglory.auto

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.min

/**
 * Tombol bar melayang. Semua ikon satu warna (putih keunguan); tombol dibedakan lewat bentuk:
 * play/pause = lingkaran, stop = kotak membulat, lambat/cepat = pil, lipat = tanda panah kecil.
 */
class CircleIconButton(ctx: Context, kind: Kind) : View(ctx) {
    enum class Kind { PLAY, PAUSE, STOP, SLOWER, FASTER, FOLD, UNFOLD }

    var kind: Kind = kind
        set(v) { field = v; invalidate() }

    /** 0..1, ditampilkan sebagai cincin di sekeliling tombol play/pause. */
    var progress: Float = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }

    private val d = resources.displayMetrics.density
    init {
        contentDescription = context.getString(when (kind) {
            Kind.PLAY, Kind.PAUSE -> R.string.overlay_play
            Kind.STOP -> R.string.overlay_stop
            Kind.SLOWER -> R.string.overlay_slower
            Kind.FASTER -> R.string.overlay_faster
            Kind.FOLD -> R.string.overlay_fold
            Kind.UNFOLD -> R.string.overlay_unfold
        })
    }
    private val tone = 0xFFEDE9FE.toInt()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tone }
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1FEDE9FE }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tone; style = Paint.Style.STROKE
        strokeWidth = 2f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99EDE9FE.toInt(); style = Paint.Style.STROKE; strokeWidth = 1.5f * d
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tone; style = Paint.Style.STROKE; strokeWidth = 3f * d; strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val inset = 2f * d
        when (kind) {
            Kind.PLAY, Kind.PAUSE -> {
                val r = min(w, h) / 2f - inset
                c.drawCircle(cx, cy, r, soft)
                c.drawCircle(cx, cy, r, outline)
                if (progress > 0f) {
                    val pad = 3f * d
                    c.drawArc(RectF(cx - r + pad, cy - r + pad, cx + r - pad, cy + r - pad), -90f, 360f * progress, false, ring)
                }
                if (kind == Kind.PLAY) {
                    path.reset()
                    path.moveTo(cx - r * 0.22f, cy - r * 0.38f)
                    path.lineTo(cx - r * 0.22f, cy + r * 0.38f)
                    path.lineTo(cx + r * 0.42f, cy)
                    path.close()
                    c.drawPath(path, fill)
                } else {
                    c.drawRect(cx - r * 0.34f, cy - r * 0.36f, cx - r * 0.10f, cy + r * 0.36f, fill)
                    c.drawRect(cx + r * 0.10f, cy - r * 0.36f, cx + r * 0.34f, cy + r * 0.36f, fill)
                }
            }
            Kind.STOP -> {
                val box = RectF(inset, inset, w - inset, h - inset)
                c.drawRoundRect(box, 9f * d, 9f * d, soft)
                c.drawRoundRect(box, 9f * d, 9f * d, outline)
                val s = min(w, h) * 0.20f
                c.drawRoundRect(cx - s, cy - s, cx + s, cy + s, 2f * d, 2f * d, fill)
            }
            Kind.SLOWER, Kind.FASTER -> {
                val box = RectF(inset, inset, w - inset, h - inset)
                c.drawRoundRect(box, h / 2f, h / 2f, soft)
                c.drawRoundRect(box, h / 2f, h / 2f, outline)
                val s = min(w, h) * 0.22f
                c.drawLine(cx - s, cy, cx + s, cy, line)
                if (kind == Kind.FASTER) c.drawLine(cx, cy - s, cx, cy + s, line)
            }
            Kind.FOLD, Kind.UNFOLD -> {
                val sx = min(w, h * 1.6f) * 0.22f
                val sy = sx * 0.55f
                val up = if (kind == Kind.FOLD) -1f else 1f
                path.reset()
                // chevron: FOLD menunjuk ke atas, UNFOLD ke bawah
                val tipY = cy + sy * up
                val baseY = cy - sy * up
                path.moveTo(cx - sx, baseY)
                path.lineTo(cx, tipY)
                path.lineTo(cx + sx, baseY)
                c.drawPath(path, line)
            }
        }
    }
}
