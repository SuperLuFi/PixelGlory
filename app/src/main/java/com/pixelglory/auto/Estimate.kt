package com.pixelglory.auto

import java.util.Locale

/** Perkiraan total waktu menggambar dari pengaturan dan kalibrasi yang tersimpan di Session. */
object Estimate {
    fun totalSeconds(speedSeconds: Double = Session.speedSeconds): Double {
        val indices = Session.indices ?: return 0.0
        if (Session.paletteMode != PaletteMode.EXTENDED256) return Planner.estimateSeconds(indices, speedSeconds)
        return runCatching {
            val p = Session.palette ?: return@runCatching 0.0
            val w = Session.paletteWork ?: return@runCatching 0.0
            val c = ExtendedCalibration.derive(
                p, w, Session.frameOriginX.toDouble(), Session.frameOriginY.toDouble(),
                Session.framePitchX.toDouble(), Session.framePitchY.toDouble(),
                Session.calibrationScreenWidth, Session.calibrationScreenHeight
            )
            val z = Session.zoom
            if (Session.size == 128 && z != null) {
                ExtendedPlanner.estimateZoomSeconds(
                    indices, speedSeconds, c,
                    Session.extendedMoveSettleMs, Session.extendedClickHoldMs, Session.extendedAfterReleaseMs,
                    Session.extendedDragHoldMs, Session.extendedDragSettleMs,
                    Session.extendedDragDurationMs, Session.extendedScrollDelayMs, Session.extendedTestMode,
                    Session.extendedDrawDrag, z.unit.toDouble()
                )
            } else {
                val cell = Session.canvas?.let { it.width().toDouble() / Session.size } ?: 0.0
                ExtendedPlanner.estimateSeconds(
                    indices, speedSeconds, c,
                    Session.extendedMoveSettleMs, Session.extendedClickHoldMs, Session.extendedAfterReleaseMs,
                    Session.extendedDragHoldMs, Session.extendedDragSettleMs,
                    Session.extendedDragDurationMs, Session.extendedScrollDelayMs, Session.extendedTestMode,
                    Session.extendedDrawDrag, cell
                )
            }
        }.getOrDefault(0.0)
    }

    /** "12:40" atau "1:05:09". */
    fun format(totalSeconds: Double, locale: Locale = Locale.getDefault()): String {
        val s = totalSeconds.toLong().coerceAtLeast(0L)
        val h = s / 3600; val m = (s % 3600) / 60; val ss = s % 60
        return if (h > 0) String.format(locale, "%d:%02d:%02d", h, m, ss) else String.format(locale, "%02d:%02d", m, ss)
    }
}
