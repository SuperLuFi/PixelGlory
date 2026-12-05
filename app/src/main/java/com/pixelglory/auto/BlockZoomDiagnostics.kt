package com.pixelglory.auto

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Bounded local diagnostics for block-zoom field trials. Screenshots are opt-in at call sites. */
class BlockZoomDiagnostics(context: Context) {
    private val root = File(context.filesDir, "block-zoom-debug").apply { mkdirs() }
    private val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    private val report = File(root, "block_zoom_$stamp.txt")
    private var screenshotCount = 0

    @Synchronized fun log(stage: BlockZoomEngine.Stage, message: String, measurements: Map<String, Any?> = emptyMap()) {
        report.appendText(buildString {
            append(System.currentTimeMillis()).append(" | ").append(stage.name).append(" | ").append(message)
            measurements.toSortedMap().forEach { (k, v) -> append(" | ").append(k).append('=').append(v) }
            append('\n')
        })
    }

    /** At most 12 JPEG captures, each capped to 1.5 MB, to avoid unbounded storage growth. */
    @Synchronized fun saveScreenshot(stage: String, bitmap: Bitmap): File? {
        if (screenshotCount >= 12) return null
        val target = File(root, "${stamp}_${screenshotCount}_${stage.replace(Regex("[^A-Za-z0-9_-]"), "_")}.jpg")
        return try {
            FileOutputStream(target).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 72, out)) return null
            }
            if (target.length() > 1_500_000L) { target.delete(); return null }
            screenshotCount++
            target
        } catch (_: Exception) { target.delete(); null }
    }

    fun reportFile(): File = report
    fun directory(): File = root
}
