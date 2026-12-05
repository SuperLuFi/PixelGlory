package com.pixelglory.auto

import kotlin.math.abs
import kotlin.math.roundToInt

/** Pure, fail-closed planning primitives for autonomous 128x128 block drawing.
 * This file deliberately contains no Android gestures: callers must verify each
 * observation before they are allowed to dispatch a touch.
 */
object BlockZoomEngine {
    const val GRID = 128
    const val OVERLAP_CELLS = 2
    const val MAX_ZOOM_ATTEMPTS = 6
    const val MAX_BLOCK_CALIBRATION_ATTEMPTS = 5
    const val MAX_ORIGIN_ERROR_PX = 3.0
    const val MAX_PITCH_ERROR_PX = 0.20
    const val REPAIR_PASSES = 2
    const val MAX_NO_CHANGE_ATTEMPTS = 2

    enum class Stage { IDLE, PREREQUISITES, SYNC_100, ZOOM_LEARN, TILE_PLAN, NAVIGATE, DRAW, VERIFY, REPAIR, COMPLETE, FAILED, STOPPED }
    data class Tile(val index: Int, val row: Int, val column: Int, val cellLeft: Int, val cellTop: Int,
                    val columns: Int, val rows: Int)
    data class Viewport(val columns: Int, val rows: Int) {
        init { require(columns > 0 && rows > 0) }
    }
    data class Thumb(val trackStart: Double, val trackEnd: Double, val thumbStart: Double, val thumbEnd: Double) {
        init { require(trackEnd > trackStart && thumbEnd > thumbStart) }
        val travel: Double get() = (trackEnd - trackStart - (thumbEnd - thumbStart)).coerceAtLeast(0.0)
        val fraction: Double get() = if (travel <= 0.0) 0.0 else ((thumbStart - trackStart) / travel).coerceIn(0.0, 1.0)
        fun thumbStartAt(fraction: Double): Double = trackStart + travel * fraction.coerceIn(0.0, 1.0)
    }
    data class Geometry(val originX: Double, val originY: Double, val pitchX: Double, val pitchY: Double)
    data class Error(val originX: Double, val originY: Double, val pitchX: Double, val pitchY: Double)
    data class Verification(val accepted: Boolean, val terminal: Boolean, val error: Error, val attempt: Int)
    data class Progress(val stage: Stage = Stage.IDLE, val tileIndex: Int = 0, val cellIndex: Int = 0,
                        val zoomAttempts: Int = 0, val calibrationAttempts: Int = 0, val repairPass: Int = 0,
                        val consecutiveNoZoomChange: Int = 0, val failure: String? = null)

    /** Dynamic coverage: no hard-coded four/nine block assumption. Snake traversal limits long repositioning. */
    fun plan(viewport: Viewport, overlap: Int = OVERLAP_CELLS): List<Tile> {
        require(overlap >= 0)
        val effectiveOverlapX = minOf(overlap, viewport.columns - 1)
        val effectiveOverlapY = minOf(overlap, viewport.rows - 1)
        val stepX = (viewport.columns - effectiveOverlapX).coerceAtLeast(1)
        val stepY = (viewport.rows - effectiveOverlapY).coerceAtLeast(1)
        val startsX = generateSequence(0) { it + stepX }.takeWhile { it < GRID }.toList()
        val startsY = generateSequence(0) { it + stepY }.takeWhile { it < GRID }.toList()
        val out = ArrayList<Tile>()
        var index = 0
        startsY.forEachIndexed { row, top ->
            val xs = if (row % 2 == 0) startsX else startsX.asReversed()
            xs.forEachIndexed { col, left ->
                out += Tile(index++, row, col, left, top,
                    minOf(viewport.columns, GRID - left), minOf(viewport.rows, GRID - top))
            }
        }
        return out
    }

    fun verify(expected: Geometry, seen: Geometry, attempt: Int): Verification {
        require(attempt in 1..MAX_BLOCK_CALIBRATION_ATTEMPTS)
        val e = Error(seen.originX - expected.originX, seen.originY - expected.originY,
            seen.pitchX - expected.pitchX, seen.pitchY - expected.pitchY)
        val ok = abs(e.originX) <= MAX_ORIGIN_ERROR_PX && abs(e.originY) <= MAX_ORIGIN_ERROR_PX &&
            abs(e.pitchX) <= MAX_PITCH_ERROR_PX && abs(e.pitchY) <= MAX_PITCH_ERROR_PX
        return Verification(ok, ok || attempt == MAX_BLOCK_CALIBRATION_ATTEMPTS, e, attempt)
    }

    /** Thumb travel fraction to content offset; clamps rather than extrapolating beyond the track. */
    fun contentOffset(thumb: Thumb, maxContentOffset: Double): Double = thumb.fraction * maxContentOffset.coerceAtLeast(0.0)

    /** Inverse mapping used by navigation; caller must re-detect and verify after moving the thumb. */
    fun targetThumbStart(thumb: Thumb, contentOffset: Double, maxContentOffset: Double): Double {
        val fraction = if (maxContentOffset <= 0.0) 0.0 else contentOffset / maxContentOffset
        return thumb.thumbStartAt(fraction)
    }

    fun cellCenter(origin: Double, pitch: Double, cell: Int): Double {
        require(pitch > 0.0 && cell in 0 until GRID)
        return origin + (cell + 0.5) * pitch
    }

    fun nextZoomAttempt(p: Progress, changed: Boolean): Progress {
        require(p.stage == Stage.ZOOM_LEARN)
        val count = p.zoomAttempts + 1
        val noChange = if (changed) 0 else p.consecutiveNoZoomChange + 1
        return when {
            noChange >= MAX_NO_CHANGE_ATTEMPTS -> p.copy(stage = Stage.FAILED, zoomAttempts = count,
                consecutiveNoZoomChange = noChange, failure = "Zoom slider tidak menghasilkan perubahan setelah dua percobaan")
            count >= MAX_ZOOM_ATTEMPTS -> p.copy(stage = Stage.FAILED, zoomAttempts = count,
                consecutiveNoZoomChange = noChange, failure = "Batas enam percobaan zoom tercapai tanpa konfirmasi target")
            else -> p.copy(zoomAttempts = count, consecutiveNoZoomChange = noChange)
        }
    }

    fun nextCalibrationAttempt(p: Progress, accepted: Boolean): Progress {
        require(p.stage == Stage.NAVIGATE)
        val count = p.calibrationAttempts + 1
        return when {
            accepted -> p.copy(stage = Stage.DRAW, calibrationAttempts = count)
            count >= MAX_BLOCK_CALIBRATION_ATTEMPTS -> p.copy(stage = Stage.FAILED,
                calibrationAttempts = count, failure = "Kalibrasi blok gagal setelah lima percobaan")
            else -> p.copy(calibrationAttempts = count)
        }
    }

    fun stop(p: Progress): Progress = p.copy(stage = Stage.STOPPED, failure = null)
}

/** Abstraction retained so the game-specific zoom input can be replaced without changing orchestration. */
interface ZoomStrategy {
    data class Slider(val startX: Float, val startY: Float, val endX: Float, val endY: Float,
                      val thumbX: Float, val thumbY: Float, val horizontal: Boolean)
    fun detectSlider(argb: IntArray, width: Int, height: Int): Slider?
}
