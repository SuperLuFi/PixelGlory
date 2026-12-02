package com.pixelglory.auto

/** Palet 60 warna Durango (port dari palette.py). */
object Palette {
    const val MAX_COLORS = 60

    private val RAW = intArrayOf(
        157, 186, 228, 246, 208, 132, 205, 218, 139, 247, 171, 171, 151, 213, 192,
        80, 109, 220, 166, 113, 20, 159, 153, 150, 184, 66, 77, 30, 137, 147,
        173, 160, 231, 236, 124, 98, 200, 192, 190, 226, 151, 230, 172, 203, 41,
        87, 71, 175, 78, 31, 12, 120, 127, 133, 131, 74, 202, 7, 82, 49,
        214, 244, 255, 255, 237, 192, 168, 168, 170, 255, 205, 205, 198, 255, 235,
        0, 114, 255, 145, 58, 20, 107, 107, 107, 141, 20, 77, 0, 122, 66,
        131, 207, 255, 255, 168, 0, 194, 195, 197, 255, 100, 100, 220, 255, 103,
        18, 39, 166, 104, 18, 9, 95, 95, 95, 122, 52, 73, 82, 153, 0,
        132, 251, 255, 255, 227, 156, 222, 222, 222, 255, 76, 248, 255, 255, 0,
        73, 37, 255, 188, 44, 0, 48, 48, 48, 231, 28, 114, 1, 150, 49,
        19, 212, 211, 255, 225, 0, 243, 243, 243, 255, 167, 250, 187, 243, 13,
        14, 42, 255, 239, 32, 32, 11, 11, 11, 179, 9, 109, 47, 199, 0
    )

    val R = IntArray(MAX_COLORS) { RAW[it * 3] }
    val G = IntArray(MAX_COLORS) { RAW[it * 3 + 1] }
    val B = IntArray(MAX_COLORS) { RAW[it * 3 + 2] }

    fun argb(index: Int): Int =
        (0xFF shl 24) or (R[index] shl 16) or (G[index] shl 8) or B[index]

    /** Level 1..5 -> 20, 30, 40, 50, 60 warna. */
    fun countForLevel(level: Int): Int = 20 + (level.coerceIn(1, 5) - 1) * 10

    /** Jarak Euclidean kuadrat di RGB; seri dimenangkan indeks terkecil. */
    fun closest(r: Int, g: Int, b: Int, level: Int): Int {
        val count = countForLevel(level)
        var best = 0
        var bestDist = Int.MAX_VALUE
        for (i in 0 until count) {
            val dr = r - R[i]
            val dg = g - G[i]
            val db = b - B[i]
            val d = dr * dr + dg * dg + db * db
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }
}
