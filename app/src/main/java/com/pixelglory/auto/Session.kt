package com.pixelglory.auto

import android.content.Context
import android.graphics.RectF

/**
 * Keadaan bersama antara MainActivity dan DrawService (satu proses).
 * Area canvas/palet disimpan di SharedPreferences dalam piksel fisik layar.
 */
object Session {
    // Hasil kuantisasi gambar saat ini (tidak disimpan ke disk).
    @Volatile var indices: IntArray? = null
    @Volatile var size: Int = 64
    @Volatile var level: Int = 4
    @Volatile var paletteMode: PaletteMode = PaletteMode.EXTENDED256
    @Volatile var matchingMetric: MatchingMetric = MatchingMetric.LAB
    @Volatile var renderMode: RenderMode = RenderMode.FAST
    @Volatile var colorBoost: Float = 0f

    // Pengaturan.
    var sampling: Sampling = Sampling.SHARP
    var ditherAmount: Float = 0.35f
    var autoResize: Boolean = true
    var cropMode: CropMode = CropMode.CENTER_SQUARE
    @Volatile var speedSeconds: Double = 0.08
    @Volatile var startDelaySeconds: Double = 1.5
    @Volatile var extendedMoveSettleMs: Long = 20
    @Volatile var extendedClickHoldMs: Long = 45
    @Volatile var extendedAfterReleaseMs: Long = 45
    @Volatile var extendedDragHoldMs: Long = 350
    @Volatile var extendedDragSettleMs: Long = 1500
    @Volatile var extendedDragDurationMs: Long = 900
    @Volatile var extendedScrollDelayMs: Long = 600
    @Volatile var extendedEaseOut: Boolean = true
    var lastImageUri: String = ""
    var themeMode: String = "system"
    var appLanguage: String = "system"
    var amoled: Boolean = false

    // Area layar (piksel fisik). null = belum diatur.
    @Volatile var canvas: RectF? = null
    @Volatile var zoom: ZoomCalibration? = null
    @Volatile var palette: RectF? = null
    @Volatile var paletteWork: RectF? = null
    @Volatile var frameOriginX: Float = 0f
    @Volatile var frameOriginY: Float = 0f
    @Volatile var framePitchX: Float = 0f
    @Volatile var framePitchY: Float = 0f
    @Volatile var calibrationScreenWidth: Int = 0
    @Volatile var calibrationScreenHeight: Int = 0
    @Volatile var overlayFolded: Boolean = false
    @Volatile var extendedTestMode: Boolean = false
    @Volatile var extendedDrawDrag: Boolean = true
    /** Opt-in only; currently gates the isolated block-zoom experiment. */
    @Volatile var blockZoomExperimentEnabled: Boolean = false

    private const val PREFS = "pixelglory"

    /** Tingkat kecepatan klik (detik jeda antar ketukan), dari paling pelan ke paling cepat. */
    val SPEED_LEVELS = doubleArrayOf(0.20, 0.12, 0.08, 0.05, 0.03)
    const val DEFAULT_SPEED_LEVEL = 2
    const val DEFAULT_SAFE_SPEED_SECONDS = 0.08
    const val DEFAULT_CLICK_HOLD_MS = 45L
    const val DEFAULT_AFTER_RELEASE_MS = 45L

    fun nearestSpeedLevel(seconds: Double): Int =
        SPEED_LEVELS.indices.minByOrNull { kotlin.math.abs(SPEED_LEVELS[it] - seconds) } ?: DEFAULT_SPEED_LEVEL

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        themeMode = runCatching { p.getString("themeMode", "system") ?: "system" }.getOrDefault("system").let { if (it in setOf("system", "light", "dark")) it else "system" }
        // One-time default migration: enable AMOLED for existing and fresh installs once.
        // Later user changes are respected because the migration flag is persisted.
        val amoledMigrated = p.getBoolean("amoled_default_migrated_v1", false)
        if (!amoledMigrated) {
            amoled = true
            p.edit().putBoolean("amoled", true).putBoolean("amoled_default_migrated_v1", true).apply()
        } else {
            amoled = runCatching { p.getBoolean("amoled", true) }.getOrDefault(true)
        }
        appLanguage = runCatching { p.getString("appLanguage", "system") ?: "system" }.getOrDefault("system").let { if (it in setOf("system", "id", "en")) it else "system" }
        size = p.getInt("gridSize", 64)
        level = p.getInt("level", 4)
        paletteMode = PaletteMode.EXTENDED256 // mode Klasik belum punya kalibrasi palet: dikunci sementara
        matchingMetric = runCatching { MatchingMetric.valueOf(p.getString("matchingMetric", "LAB") ?: "LAB") }.getOrDefault(MatchingMetric.LAB)
        renderMode = runCatching { RenderMode.valueOf(p.getString("renderMode", "FAST") ?: "FAST") }.getOrDefault(RenderMode.FAST)
        colorBoost = p.getFloat("colorBoost", 0f).coerceIn(0f, 100f)
        sampling = Sampling.values()[p.getInt("sampling", 0).coerceIn(0, 2)]
        ditherAmount = p.getFloat("dither", 0.35f)
        autoResize = p.getBoolean("autoResize", true)
        cropMode = CropMode.values()[p.getInt("crop", 0).coerceIn(0, 1)]
        speedSeconds = p.getFloat("speed", 0.08f).toDouble()
        startDelaySeconds = p.getFloat("startDelay", 1.5f).toDouble()
        extendedMoveSettleMs = p.getLong("extMoveSettle", 20L).coerceIn(5L, 200L)
        extendedClickHoldMs = p.getLong("extClickHold", 45L).coerceIn(5L, 200L)
        extendedAfterReleaseMs = p.getLong("extAfterRelease", 45L).coerceIn(5L, 200L)
        extendedDragHoldMs = p.getLong("extDragHold", 350L).coerceIn(0L, 1500L)
        extendedDragSettleMs = p.getLong("extDragSettle", 1500L).coerceIn(0L, 5000L)
        extendedDragDurationMs = p.getLong("extDragDuration", 900L).coerceIn(200L, 3000L)
        extendedScrollDelayMs = p.getLong("extScrollDelay", 600L).coerceIn(0L, 3000L)
        extendedEaseOut = p.getBoolean("extEaseOut", true)
        lastImageUri = p.getString("lastImageUri", "") ?: ""
        canvas = readRect(p, "canvas")
        zoom = readZoom(p)
        palette = readRect(p, "palette")
        paletteWork = readRect(p, "paletteWork")
        frameOriginX = p.getFloat("frameOriginX", 0f)
        frameOriginY = p.getFloat("frameOriginY", 0f)
        framePitchX = p.getFloat("framePitchX", 0f)
        framePitchY = p.getFloat("framePitchY", 0f)
        calibrationScreenWidth = p.getInt("calibrationScreenWidth", 0)
        calibrationScreenHeight = p.getInt("calibrationScreenHeight", 0)
        overlayFolded = p.getBoolean("overlayFolded", false)
        extendedTestMode = p.getBoolean("extendedTestMode", false)
        extendedDrawDrag = p.getBoolean("extDrawDrag", true)
        blockZoomExperimentEnabled = p.getBoolean("blockZoomExperimentEnabled", false)
    }

    fun save(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            putString("themeMode", themeMode)
            putBoolean("amoled", amoled)
            putString("appLanguage", appLanguage)
            putInt("gridSize", size)
            putInt("level", level)
            putString("paletteMode", paletteMode.name)
            putString("matchingMetric", matchingMetric.name)
            putString("renderMode", renderMode.name)
            putFloat("colorBoost", colorBoost)
            putInt("sampling", sampling.ordinal)
            putFloat("dither", ditherAmount)
            putBoolean("autoResize", autoResize)
            putInt("crop", cropMode.ordinal)
            putFloat("speed", speedSeconds.toFloat())
            putFloat("startDelay", startDelaySeconds.toFloat())
            putLong("extMoveSettle", extendedMoveSettleMs)
            putLong("extClickHold", extendedClickHoldMs)
            putLong("extAfterRelease", extendedAfterReleaseMs)
            putLong("extDragHold", extendedDragHoldMs)
            putLong("extDragSettle", extendedDragSettleMs)
            putLong("extDragDuration", extendedDragDurationMs)
            putLong("extScrollDelay", extendedScrollDelayMs)
            putBoolean("extEaseOut", extendedEaseOut)
            putString("lastImageUri", lastImageUri)
            writeRect(this, "canvas", canvas)
            writeZoom(this, zoom)
            writeRect(this, "palette", palette)
            writeRect(this, "paletteWork", paletteWork)
            putFloat("frameOriginX", frameOriginX)
            putFloat("frameOriginY", frameOriginY)
            putFloat("framePitchX", framePitchX)
            putFloat("framePitchY", framePitchY)
            putInt("calibrationScreenWidth", calibrationScreenWidth)
            putInt("calibrationScreenHeight", calibrationScreenHeight)
            putBoolean("overlayFolded", overlayFolded)
            putBoolean("extendedTestMode", extendedTestMode)
            putBoolean("extDrawDrag", extendedDrawDrag)
            putBoolean("blockZoomExperimentEnabled", blockZoomExperimentEnabled)
        }.apply()
    }

    private fun readZoom(p: android.content.SharedPreferences): ZoomCalibration? {
        if (!p.contains("zoom.left")) return null
        fun f(k: String) = p.getFloat("zoom.$k", 0f)
        val z = ZoomCalibration(
            f("left"), f("right"), f("topEdge"), f("bottomEdge"), f("thumbX"),
            f("trackTop"), f("trackBottom"), f("thumbTopCenterY"), f("thumbBottomCenterY"),
            f("thumbHalf"), f("unit")
        )
        return if (z.width > 0f && z.unit > 0f) z else null
    }

    private fun writeZoom(e: android.content.SharedPreferences.Editor, z: ZoomCalibration?) {
        val keys = listOf("left", "right", "topEdge", "bottomEdge", "thumbX", "trackTop", "trackBottom",
            "thumbTopCenterY", "thumbBottomCenterY", "thumbHalf", "unit")
        if (z == null) { keys.forEach { e.remove("zoom.$it") }; return }
        e.putFloat("zoom.left", z.left).putFloat("zoom.right", z.right)
            .putFloat("zoom.topEdge", z.topEdge).putFloat("zoom.bottomEdge", z.bottomEdge)
            .putFloat("zoom.thumbX", z.thumbX).putFloat("zoom.trackTop", z.trackTop)
            .putFloat("zoom.trackBottom", z.trackBottom)
            .putFloat("zoom.thumbTopCenterY", z.thumbTopCenterY)
            .putFloat("zoom.thumbBottomCenterY", z.thumbBottomCenterY)
            .putFloat("zoom.thumbHalf", z.thumbHalf).putFloat("zoom.unit", z.unit)
    }

    private fun readRect(p: android.content.SharedPreferences, key: String): RectF? {
        if (!p.contains("$key.l")) return null
        val r = RectF(
            p.getFloat("$key.l", 0f), p.getFloat("$key.t", 0f),
            p.getFloat("$key.r", 0f), p.getFloat("$key.b", 0f)
        )
        return if (r.width() > 0 && r.height() > 0) r else null
    }

    private fun writeRect(e: android.content.SharedPreferences.Editor, key: String, r: RectF?) {
        if (r == null) {
            e.remove("$key.l").remove("$key.t").remove("$key.r").remove("$key.b")
        } else {
            e.putFloat("$key.l", r.left).putFloat("$key.t", r.top)
                .putFloat("$key.r", r.right).putFloat("$key.b", r.bottom)
        }
    }
}
