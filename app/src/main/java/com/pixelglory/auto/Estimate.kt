package com.pixelglory.auto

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
            ExtendedPlanner.estimateSeconds(
                indices, speedSeconds, c,
                Session.extendedMoveSettleMs, Session.extendedClickHoldMs, Session.extendedAfterReleaseMs,
                Session.extendedDragHoldMs, Session.extendedDragSettleMs,
                Session.extendedDragDurationMs, Session.extendedScrollDelayMs, Session.extendedTestMode,
                Session.extendedDrawDrag
            )
        }.getOrDefault(0.0)
    }

    /** "12:40" atau "1:05:09". */
    fun format(totalSeconds: Double): String {
        val s = totalSeconds.toLong().coerceAtLeast(0L)
        val h = s / 3600; val m = (s % 3600) / 60; val ss = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, ss) else "%02d:%02d".format(m, ss)
    }
}
