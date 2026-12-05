package com.pixelglory.auto

import kotlin.math.abs

/** Pure geometry for the opt-in 128x128 block-zoom experiment. No gestures or taps live here. */
object BlockZoomCalibration {
    const val GRID_SIZE = 128
    const val FOUR_BLOCK_SIDE = 64
    const val NINE_BLOCK_SIDE = 43 // final row/column contains 42 cells
    const val MAX_CALIBRATION_ATTEMPTS = 5
    const val MAX_ORIGIN_ERROR_PX = 3.0
    const val MAX_CELL_PITCH_ERROR_PX = 0.20

    data class Map100(val left: Double, val top: Double, val cellPitchX: Double, val cellPitchY: Double) {
        init { require(cellPitchX > 0.0 && cellPitchY > 0.0) }
    }
    data class Block(val column: Int, val row: Int, val cellLeft: Int, val cellTop: Int, val columns: Int, val rows: Int)
    data class Observation(val left: Double, val top: Double, val cellPitchX: Double, val cellPitchY: Double)
    data class Error(val originX: Double, val originY: Double, val pitchX: Double, val pitchY: Double) {
        val maxAbs: Double get() = maxOf(abs(originX), abs(originY), abs(pitchX), abs(pitchY))
    }
    data class Verification(val accepted: Boolean, val error: Error, val attempt: Int, val terminal: Boolean)

    fun blocks(side: Int = FOUR_BLOCK_SIDE): List<Block> {
        require(side in 1..GRID_SIZE)
        val out = mutableListOf<Block>()
        var top = 0; var row = 0
        while (top < GRID_SIZE) {
            val height = minOf(side, GRID_SIZE - top)
            var left = 0; var col = 0
            while (left < GRID_SIZE) {
                val width = minOf(side, GRID_SIZE - left)
                out += Block(col++, row, left, top, width, height)
                left += width
            }
            top += height; row++
        }
        return out
    }

    /** Maps a 100% screenshot cell coordinate into the expected block top-left. */
    fun expectedBlockOrigin(map: Map100, block: Block): Pair<Double, Double> =
        map.left + block.cellLeft * map.cellPitchX to map.top + block.cellTop * map.cellPitchY

    fun compare(expected: Pair<Double, Double>, expectedPitchX: Double, expectedPitchY: Double, seen: Observation): Error =
        Error(seen.left - expected.first, seen.top - expected.second,
            seen.cellPitchX - expectedPitchX, seen.cellPitchY - expectedPitchY)

    fun verify(error: Error, attempt: Int): Verification {
        require(attempt in 1..MAX_CALIBRATION_ATTEMPTS)
        val accepted = abs(error.originX) <= MAX_ORIGIN_ERROR_PX &&
            abs(error.originY) <= MAX_ORIGIN_ERROR_PX &&
            abs(error.pitchX) <= MAX_CELL_PITCH_ERROR_PX &&
            abs(error.pitchY) <= MAX_CELL_PITCH_ERROR_PX
        return Verification(accepted, error, attempt, accepted || attempt == MAX_CALIBRATION_ATTEMPTS)
    }

    /** Nine blocks are only a fallback when a 64-cell-wide block cannot fit with a readable margin. */
    fun recommendedBlockSide(visibleCellWidthAtTargetZoom: Double, minReadableCells: Double = 64.0): Int =
        if (visibleCellWidthAtTargetZoom >= minReadableCells) FOUR_BLOCK_SIDE else NINE_BLOCK_SIDE
}
