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
    @Volatile var size: Int = 32
    @Volatile var level: Int = 4

    // Pengaturan.
    var sampling: Sampling = Sampling.SHARP
    var ditherAmount: Float = 0.75f
    var autoResize: Boolean = true
    var cropMode: CropMode = CropMode.CENTER_SQUARE
    @Volatile var speedSeconds: Double = 0.08
    @Volatile var startDelaySeconds: Double = 1.5
    var lastImageUri: String = ""

    // Area layar (piksel fisik). null = belum diatur.
    @Volatile var canvas: RectF? = null
    @Volatile var palette: RectF? = null

    private const val PREFS = "pixelglory"

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        size = p.getInt("size", 32)
        level = p.getInt("level", 4)
        sampling = Sampling.values()[p.getInt("sampling", 0).coerceIn(0, 2)]
        ditherAmount = p.getFloat("dither", 0.75f)
        autoResize = p.getBoolean("autoResize", true)
        cropMode = CropMode.values()[p.getInt("crop", 0).coerceIn(0, 1)]
        speedSeconds = p.getFloat("speed", 0.08f).toDouble()
        startDelaySeconds = p.getFloat("startDelay", 1.5f).toDouble()
        lastImageUri = p.getString("lastImageUri", "") ?: ""
        canvas = readRect(p, "canvas")
        palette = readRect(p, "palette")
    }

    fun save(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            putInt("size", size)
            putInt("level", level)
            putInt("sampling", sampling.ordinal)
            putFloat("dither", ditherAmount)
            putBoolean("autoResize", autoResize)
            putInt("crop", cropMode.ordinal)
            putFloat("speed", speedSeconds.toFloat())
            putFloat("startDelay", startDelaySeconds.toFloat())
            putString("lastImageUri", lastImageUri)
            writeRect(this, "canvas", canvas)
            writeRect(this, "palette", palette)
        }.apply()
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
