package com.pixelglory.auto

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.view.Display
import android.view.Gravity
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.ImageView
import android.widget.ProgressBar
import android.view.ViewGroup
import android.widget.FrameLayout
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.WindowCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import kotlinx.coroutines.Job
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlin.math.max

class MainActivity : AppCompatActivity() {

    private var source: Bitmap? = null
    private var job: Job? = null
    private var binding = false // true saat mengisi kontrol dari Session (hindari efek berantai)
    private var floatPreview: ImageView? = null
    private var floatPreviewFrame: FrameLayout? = null
    private var floatProgress: ProgressBar? = null
    private var pixelProgress: ProgressBar? = null
    private var renderToken: Int = 0
    private var busy: Boolean = false
    private var previewHolding = false
    private var activePreviewAnchor: View? = null
    private var lastPreview: Bitmap? = null
    private val hideFloatRunnable = Runnable { fadeOutNow() }

    private lateinit var imgOriginal: SquareImageView
    private lateinit var imgPixel: SquareImageView
    private lateinit var tileColors: TextView
    private lateinit var tilePixels: TextView
    private lateinit var tileTime: TextView
    private lateinit var toggleSize: MaterialButtonToggleGroup
    private lateinit var spLevel: Spinner
    private lateinit var spPaletteMode: Spinner
    private lateinit var spMetric: Spinner
    private lateinit var rowExtended: View
    private lateinit var sliderColorBoost: Slider
    private lateinit var sliderMoveSettle: Slider
    private lateinit var sliderClickHold: Slider
    private lateinit var sliderAfterRelease: Slider
    private lateinit var sliderDragHold: Slider
    private lateinit var sliderDragSettle: Slider
    private lateinit var swEaseOut: MaterialSwitch
    private lateinit var swExtendedTest: MaterialSwitch
    private lateinit var swDrawDrag: MaterialSwitch
    private lateinit var swBlockZoomExperiment: MaterialSwitch
    private lateinit var spSampling: Spinner
    private lateinit var spRenderMode: Spinner
    private lateinit var spCrop: Spinner
    private lateinit var rowDither: View
    private lateinit var rowCrop: View
    private lateinit var sliderDither: Slider
    private lateinit var sliderSpeed: Slider
    private lateinit var sliderDelay: Slider
    private lateinit var swAutoResize: MaterialSwitch
    private lateinit var lblSpeed: TextView
    private lateinit var lblDelay: TextView
    private lateinit var tvSpeedWarning: TextView
    private lateinit var tvStatus: TextView
    private lateinit var spSpeed: Spinner
    private lateinit var tvModeNote: TextView
    private lateinit var btnAdvanced: TextView
    private lateinit var boxAdvanced: View
    private lateinit var rowAdvExtended: View
    private lateinit var tvSettingsNotice: TextView
    private var advancedOpen = false
    private var lastSignature = ""
    private var busyNoticeShown = false

    /** Klasik (60 warna) belum punya kalibrasi palet sendiri, jadi pilihannya dikunci. */
    private val classicAvailable = false

    private val pickImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            // Gambar baru: buang antrean/progres gambar lama.
            renderToken += 1
            job?.cancel()
            setBusy(false)
            DrawService.instance?.resetRun()
            Session.lastImageUri = uri.toString()
            Session.save(this)
            loadImage(uri)
        }
    }

    private val pickScreenshot = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) detectScreen(uri)
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        // PixelGloryApp sudah memuat preferensi dan menetapkan DayNight sebelum Activity dibuat.
        val requestedDark = when (Session.themeMode) {
            "dark" -> true
            "light" -> false
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
        if (requestedDark && Session.amoled) setTheme(R.style.Theme_PixelGlory_Black)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        findViewById<android.widget.ScrollView>(R.id.scrollMain).post {
            val y = savedInstanceState?.getInt("pg_scroll_y", 0) ?: 0
            findViewById<android.widget.ScrollView>(R.id.scrollMain).scrollTo(0, y)
        }
        advancedOpen = savedInstanceState?.getBoolean("pg_advanced_open", false) ?: false
        window.statusBarColor = resolveThemeColor(R.attr.pgHeader)
        window.navigationBarColor = resolveThemeColor(R.attr.pgBg)
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.isAppearanceLightStatusBars = !night
        bars.isAppearanceLightNavigationBars = !night

        imgOriginal = findViewById(R.id.imgOriginal)
        imgPixel = findViewById(R.id.imgPixel)
        pixelProgress = findViewById(R.id.pbPixelRender)
        tileColors = findViewById(R.id.tileColors)
        tilePixels = findViewById(R.id.tilePixels)
        tileTime = findViewById(R.id.tileTime)
        toggleSize = findViewById(R.id.toggleSize)
        spLevel = findViewById(R.id.spLevel)
        spPaletteMode = findViewById(R.id.spPaletteMode)
        spMetric = findViewById(R.id.spMetric)
        rowExtended = findViewById(R.id.rowExtended)
        sliderColorBoost = findViewById(R.id.sliderColorBoost)
        sliderMoveSettle = findViewById(R.id.sliderMoveSettle)
        sliderClickHold = findViewById(R.id.sliderClickHold)
        sliderAfterRelease = findViewById(R.id.sliderAfterRelease)
        sliderDragHold = findViewById(R.id.sliderDragHold)
        sliderDragSettle = findViewById(R.id.sliderDragSettle)
        swEaseOut = findViewById(R.id.swEaseOut)
        swExtendedTest = findViewById(R.id.swExtendedTest)
        swDrawDrag = findViewById(R.id.swDrawDrag)
        swBlockZoomExperiment = findViewById(R.id.swBlockZoomExperiment)
        spSampling = findViewById(R.id.spSampling)
        spRenderMode = findViewById(R.id.spRenderMode)
        spCrop = findViewById(R.id.spCrop)
        rowDither = findViewById(R.id.rowDither)
        rowCrop = findViewById(R.id.rowCrop)
        sliderDither = findViewById(R.id.sliderDither)
        sliderSpeed = findViewById(R.id.sliderSpeed)
        sliderDelay = findViewById(R.id.sliderDelay)
        swAutoResize = findViewById(R.id.swAutoResize)
        lblSpeed = findViewById(R.id.lblSpeed)
        lblDelay = findViewById(R.id.lblDelay)
        tvSpeedWarning = findViewById(R.id.tvSpeedWarning)
        tvStatus = findViewById(R.id.tvStatus)
        spSpeed = findViewById(R.id.spSpeed)
        tvModeNote = findViewById(R.id.tvModeNote)
        btnAdvanced = findViewById(R.id.btnAdvanced)
        boxAdvanced = findViewById(R.id.boxAdvanced)
        rowAdvExtended = findViewById(R.id.rowAdvExtended)
        tvSettingsNotice = findViewById(R.id.tvSettingsNotice)
        val spThemeMode = findViewById<Spinner>(R.id.spThemeMode)
        val swAmoled = findViewById<MaterialSwitch>(R.id.swAmoled)
        val spLanguage = findViewById<Spinner>(R.id.spLanguage)
        val languageLabels = listOf(getString(R.string.lang_system), getString(R.string.lang_indonesian), getString(R.string.lang_english))
        spLanguage.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, languageLabels)
        spLanguage.setSelection(listOf("system", "id", "en").indexOf(Session.appLanguage).coerceAtLeast(0), false)
        spLanguage.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val next = listOf("system", "id", "en").getOrElse(position) { "system" }
                if (next != Session.appLanguage) {
                    Session.appLanguage = next
                    Session.save(this@MainActivity)
                    AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags(when (next) { "id" -> "id"; "en" -> "en"; else -> "" }))
                }
            }
        }
        val themeLabels = listOf(getString(R.string.theme_system), getString(R.string.theme_light), getString(R.string.theme_dark))
        spThemeMode.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, themeLabels)
        spThemeMode.setSelection(listOf("system", "light", "dark").indexOf(Session.themeMode).coerceAtLeast(0), false)
        swAmoled.isChecked = Session.amoled
        swAmoled.isEnabled = isEffectiveDark()
        spThemeMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val next = listOf("system", "light", "dark").getOrElse(position) { "system" }
                if (next != Session.themeMode) {
                    Session.themeMode = next
                    Session.save(this@MainActivity)
                    AppCompatDelegate.setDefaultNightMode(when (next) { "light" -> AppCompatDelegate.MODE_NIGHT_NO; "dark" -> AppCompatDelegate.MODE_NIGHT_YES; else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM })
                }
            }
        }
        swAmoled.setOnCheckedChangeListener { _, checked ->
            if (!isEffectiveDark()) { swAmoled.isChecked = Session.amoled; return@setOnCheckedChangeListener }
            if (Session.amoled != checked) { Session.amoled = checked; Session.save(this); recreate() }
        }

        setupSpinner(spLevel, R.array.levels)
        setupSpinner(spPaletteMode, R.array.palette_modes)
        setupSpinner(spMetric, R.array.matching_metrics)
        setupSpinner(spSampling, R.array.samplings)
        setupSpinner(spRenderMode, R.array.render_modes)
        setupSpinner(spCrop, R.array.crops)
        setupSpinner(spSpeed, R.array.speed_levels)
        bindFromSession()
        wireListeners()
        lastSignature = settingsSignature()
        btnAdvanced.setOnClickListener {
            advancedOpen = !advancedOpen
            btnAdvanced.text = if (advancedOpen) getString(R.string.advanced_up) else getString(R.string.advanced)
            updateLabels()
        }

        findViewById<MaterialButton>(R.id.btnPick).setOnClickListener {
            pickImage.launch(arrayOf("image/*"))
        }
        findViewById<MaterialButton>(R.id.btnDetectScreen).setOnClickListener {
            pickScreenshot.launch(arrayOf("image/*"))
        }
        spPaletteMode.isEnabled = classicAvailable
        tvModeNote.text = when {
            Build.VERSION.SDK_INT < 30 ->
                getString(R.string.mode_pro_note, Build.VERSION.RELEASE)
            !classicAvailable -> getString(R.string.classic_unavailable)
            else -> getString(R.string.mode_note)
        }
        updateDetectStatus()
        findViewById<MaterialButton>(R.id.btnStart).setOnClickListener { startDrawing() }
        findViewById<MaterialButton>(R.id.btnStop).setOnClickListener { stopDrawing() }
        findViewById<MaterialButton>(R.id.btnReset).setOnClickListener { resetImage() }

        if (Session.lastImageUri.isNotEmpty()) {
            runCatching { loadImage(Uri.parse(Session.lastImageUri)) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("pg_scroll_y", findViewById<android.widget.ScrollView>(R.id.scrollMain)?.scrollY ?: 0)
        outState.putBoolean("pg_advanced_open", advancedOpen)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        findViewById<MaterialSwitch>(R.id.swAmoled)?.isEnabled = isEffectiveDark()
        updateLabels()
        updateStatus()
    }

    /** Satu screenshot: palet, area kerja, canvas, dan ukuran grid sekaligus. */
    private fun detectScreen(uri: Uri) {
        lifecycleScope.launch {
            val progress = MaterialAlertDialogBuilder(this@MainActivity)
                .setMessage(getString(R.string.analyzing)).setCancelable(false).create()
            progress.show()
            var decodedForDebug: Bitmap? = null
            try {
                val decoded = withContext(Dispatchers.IO) {
                    val options = BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.ARGB_8888 }
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                } ?: error(getString(R.string.read_screenshot_failed))
                decodedForDebug = decoded
                val real = android.graphics.Point()
                @Suppress("DEPRECATION")
                (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealSize(real)
                val sw = max(real.x, real.y); val sh = minOf(real.x, real.y)
                val bw = decoded.width; val bh = decoded.height
                val pix = withContext(Dispatchers.Default) { ZoomDetector.pixelsOf(decoded) }
                val zoomView = withContext(Dispatchers.Default) { ZoomDetector.isZoomView(pix, bw, bh) }
                if (zoomView) {
                    val zr = withContext(Dispatchers.Default) { ZoomDetector.detectZoom(pix, bw, bh) }
                    val palette = withContext(Dispatchers.Default) { PaletteDetector.detect(decoded, sw, sh) }
                    progress.dismiss()
                    showZoomPreview(decoded, palette, zr, sw, sh)
                } else {
                    val palette = withContext(Dispatchers.Default) { PaletteDetector.detect(decoded, sw, sh) }
                    val canvas = withContext(Dispatchers.Default) { CanvasDetector.detect(decoded) }
                    progress.dismiss()
                    if (canvas.gridSize == 128) {
                        showDetectionError(getString(R.string.detect_zoom_required_title), getString(R.string.detect_zoom_required))
                        return@launch
                    }
                    showScreenPreview(decoded, palette, canvas, sw, sh)
                }
            } catch (e: PaletteDetector.DetectionException) {
                progress.dismiss()
                showPaletteDetectionFailure(decodedForDebug, e)
            } catch (e: CanvasDetector.DetectionException) {
                progress.dismiss()
                showDetectionError(getString(R.string.detect_canvas_failed_title), getString(detectionMessageRes(e)))
            } catch (e: ZoomDetector.DetectionException) {
                progress.dismiss()
                showDetectionError(getString(R.string.detect_zoom_failed_title), getString(detectionMessageRes(e)))
            } catch (e: Exception) {
                progress.dismiss()
                showDetectionError(getString(R.string.detect_failed_title), getString(R.string.detect_generic_help))
            }
        }
    }

    private fun detectionMessageRes(error: Throwable): Int {
        val message = error.message.orEmpty()
        return when (error) {
            is PaletteDetector.DetectionException -> when {
                message.startsWith("Ukuran screenshot") -> R.string.detect_resolution_mismatch
                message.contains("landscape", ignoreCase = true) -> R.string.detect_landscape_required
                message.startsWith("Area kerja hanya") -> R.string.detect_palette_bottom_cut
                message.contains("warna cocok") -> R.string.detect_palette_partial
                else -> R.string.detect_palette_not_visible
            }
            is CanvasDetector.DetectionException -> when {
                message.startsWith("Screenshot terlalu kecil") -> R.string.detect_screenshot_too_small
                message.startsWith("Bar kuning tidak ditemukan") -> R.string.detect_scrollbars_missing
                message.startsWith("Panjang bar") || message.startsWith("Posisi bar") -> R.string.detect_canvas_clipped
                else -> R.string.detect_grid_uncertain
            }
            is ZoomDetector.DetectionException -> when {
                message.startsWith("Screenshot terlalu kecil") -> R.string.detect_screenshot_too_small
                message.startsWith("Bar kuning") -> R.string.detect_scrollbars_missing
                message.startsWith("Zoom 200%") || message.startsWith("Tidak ada trek gelap") -> R.string.detect_zoom_not_200
                message.startsWith("Lebar kanvas") || message.startsWith("Area kanvas") || message.startsWith("Batas kanvas") -> R.string.detect_canvas_clipped_narrow
                message.startsWith("Gulir kanvas") -> R.string.detect_canvas_not_top
                message.startsWith("Panjang trek") -> R.string.detect_scrollbar_incomplete
                else -> R.string.detect_zoom_grid_uncertain
            }
            else -> R.string.detect_generic_help
        }
    }

    private fun showDetectionError(title: String, message: String) {
        MaterialAlertDialogBuilder(this).setTitle(title).setMessage(message)
            .setPositiveButton(getString(R.string.ok), null).show()
    }

    private fun showScreenPreview(
        bitmap: Bitmap, palette: PaletteDetector.Result, canvas: CanvasDetector.Result, sw: Int, sh: Int
    ) {
        val image = ImageView(this).apply { setImageBitmap(bitmap); scaleType = ImageView.ScaleType.FIT_CENTER }
        val frame = android.widget.FrameLayout(this).apply {
            addView(image, android.widget.FrameLayout.LayoutParams(-1, -1))
            addView(PalettePreviewOverlay(context, palette, bitmap.width, bitmap.height),
                android.widget.FrameLayout.LayoutParams(-1, -1))
            addView(CanvasDetectionOverlay(context, canvas.bounds, canvas.gridSize, bitmap.width, bitmap.height),
                android.widget.FrameLayout.LayoutParams(-1, -1))
        }
        val summary = TextView(this).apply {
            text = getString(R.string.detect_summary, canvas.gridSize, palette.rows, palette.matched)
            setPadding(24, 16, 24, 16)
        }
        val content = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(frame, android.widget.LinearLayout.LayoutParams(-1, (260 * resources.displayMetrics.density).toInt()))
            addView(summary)
        }
        MaterialAlertDialogBuilder(this).setTitle(getString(R.string.detection_result)).setView(content)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                DrawService.instance?.resetRun()
                Session.palette = RectF(palette.palette)
                Session.paletteWork = RectF(palette.work)
                Session.frameOriginX = palette.originX; Session.frameOriginY = palette.originY
                Session.framePitchX = palette.pitchX; Session.framePitchY = palette.pitchY
                Session.calibrationScreenWidth = sw; Session.calibrationScreenHeight = sh
                Session.canvas = RectF(canvas.bounds)
                Session.zoom = null
                Session.size = canvas.gridSize
                Session.save(this)
                bindFromSession()
                updateDetectStatus()
                requantize()
                Toast.makeText(this, getString(R.string.saved_screen_area), Toast.LENGTH_SHORT).show()
            }.setNegativeButton(getString(R.string.cancel), null).show()
    }

    private fun showZoomPreview(bitmap: Bitmap, palette: PaletteDetector.Result,
                                zr: ZoomDetector.Result, sw: Int, sh: Int) {
        val z = zr.zoom
        val image = ImageView(this).apply { setImageBitmap(bitmap); scaleType = ImageView.ScaleType.FIT_CENTER }
        val frame = FrameLayout(this).apply {
            addView(image, FrameLayout.LayoutParams(-1, -1))
            addView(PalettePreviewOverlay(context, palette, bitmap.width, bitmap.height), FrameLayout.LayoutParams(-1, -1))
            addView(CanvasDetectionOverlay(context, z.stageRect(0), 128, bitmap.width, bitmap.height, 64),
                FrameLayout.LayoutParams(-1, -1))
        }
        val summary = TextView(this).apply {
            text = getString(R.string.detect_zoom_summary, z.unit, zr.score128, palette.matched)
            setPadding(24, 16, 24, 16)
        }
        val content = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(frame, android.widget.LinearLayout.LayoutParams(-1, (260 * resources.displayMetrics.density).toInt()))
            addView(summary)
        }
        MaterialAlertDialogBuilder(this).setTitle(getString(R.string.zoom_detection_result)).setView(content)
            .setPositiveButton(getString(R.string.save)) { _, _ ->
                DrawService.instance?.resetRun()
                Session.palette = RectF(palette.palette)
                Session.paletteWork = RectF(palette.work)
                Session.frameOriginX = palette.originX; Session.frameOriginY = palette.originY
                Session.framePitchX = palette.pitchX; Session.framePitchY = palette.pitchY
                Session.calibrationScreenWidth = sw; Session.calibrationScreenHeight = sh
                Session.zoom = z
                Session.size = 128
                Session.save(this)
                bindFromSession(); updateDetectStatus(); requantize()
                Toast.makeText(this, getString(R.string.zoom_saved), Toast.LENGTH_SHORT).show()
            }.setNegativeButton(getString(R.string.cancel), null).show()
    }

    private fun isScreenReady(): Boolean {
        val base = Session.palette != null && Session.paletteWork != null && Session.framePitchX > 0f
        return base && (if (Session.size == 128) Session.zoom != null else Session.canvas != null)
    }

    private fun updateDetectStatus() {
        findViewById<TextView>(R.id.tvDetect).text =
            if (isScreenReady()) getString(R.string.screen_area_saved) else getString(R.string.screen_area_missing)
    }

    private class CanvasDetectionOverlay(context: android.content.Context, private val bounds: RectF, private val gridSize: Int,
                                         private val imageW: Int, private val imageH: Int,
                                         private val rows: Int = gridSize) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val scale = minOf(width.toFloat() / imageW, height.toFloat() / imageH)
            val ox = (width - imageW * scale) / 2f
            val oy = (height - imageH * scale) / 2f
            val l = ox + bounds.left * scale; val r = ox + bounds.right * scale
            val t = oy + bounds.top * scale; val b = oy + bounds.bottom * scale
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f; paint.color = 0xFF00E676.toInt()
            canvas.drawRect(l, t, r, b, paint)
            paint.color = 0x99FFFFFF.toInt(); paint.strokeWidth = 1f
            for (i in 1 until gridSize) { val x = l + (r - l) * i / gridSize; canvas.drawLine(x, t, x, b, paint) }
            for (j in 1 until rows) { val y = t + (b - t) * j / rows; canvas.drawLine(l, y, r, y, paint) }
            paint.style = Paint.Style.FILL; paint.color = 0xFFFFEB3B.toInt()
            listOf(l to t, r to t, l to b, r to b).forEach { (x, y) -> canvas.drawCircle(x, y, 7f, paint) }
        }
    }

    private fun showPaletteDetectionFailure(bitmap: Bitmap?, error: PaletteDetector.DetectionException) {
        val content = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        if (bitmap != null) {
            val image = ImageView(this).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val overlay = PaletteFailureOverlay(this, error.debugPoints, bitmap.width, bitmap.height)
            val frame = android.widget.FrameLayout(this).apply {
                addView(image, android.widget.FrameLayout.LayoutParams(-1, -1))
                addView(overlay, android.widget.FrameLayout.LayoutParams(-1, -1))
            }
            content.addView(frame, android.widget.LinearLayout.LayoutParams(-1, (220 * resources.displayMetrics.density).toInt()))
        }
        val report = TextView(this).apply {
            text = error.debugText
            textSize = 11f
            setTextIsSelectable(true)
            setPadding(16, 12, 16, 12)
        }
        val scroll = android.widget.ScrollView(this).apply { addView(report) }
        content.addView(scroll, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.detect_palette_failed_title))
            .setMessage(getString(detectionMessageRes(error)))
            .setView(content)
            .setNeutralButton(getString(R.string.copy_debug)) { _, _ ->
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText(getString(R.string.app_name), error.debugText))
                Toast.makeText(this, getString(R.string.debug_copied), Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton(getString(R.string.close), null)
            .show()
    }

    private class PaletteFailureOverlay(
        context: android.content.Context,
        private val points: List<PaletteDetector.DebugPoint>,
        private val imageW: Int,
        private val imageH: Int
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val scale = minOf(width.toFloat() / imageW, height.toFloat() / imageH)
            val ox = (width - imageW * scale) / 2f
            val oy = (height - imageH * scale) / 2f
            points.forEach { point ->
                val x = ox + point.x * scale
                val y = oy + point.y * scale
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f
                paint.color = if (point.distance <= 8.0) 0xFF00E676.toInt() else 0xFFFF1744.toInt()
                canvas.drawCircle(x, y, 5f, paint)
                paint.style = Paint.Style.FILL
                paint.textSize = 11f
                canvas.drawText(point.index.toString(), x + 5f, y - 4f, paint)
            }
        }
    }

    private class PalettePreviewOverlay(context: android.content.Context, private val result: PaletteDetector.Result,
                                        private val imageW: Int, private val imageH: Int) : View(context) {
        private val paint = Paint( Paint.ANTI_ALIAS_FLAG )
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val scale = minOf(width.toFloat()/imageW, height.toFloat()/imageH)
            val ox=(width-imageW*scale)/2f; val oy=(height-imageH*scale)/2f
            fun sx(x: Float) = ox + x * scale
            fun sy(y: Float) = oy + y * scale
            paint.style=Paint.Style.STROKE; paint.strokeWidth=2f; paint.color=0xFF00E676.toInt()
            canvas.drawRect(sx(result.work.left),sy(result.work.top),sx(result.work.right),sy(result.work.bottom),paint)
            paint.style=Paint.Style.FILL; paint.textSize=12f; paint.color=0xFFFFEB3B.toInt()
            result.centers.forEach { (i,p) -> val x=sx(p.first); val y=sy(p.second); canvas.drawCircle(x,y,3f,paint); canvas.drawText(i.toString(),x+3,y-3,paint) }
        }
    }

    private fun setupSpinner(sp: Spinner, arrayRes: Int) {
        val adapter = ArrayAdapter.createFromResource(this, arrayRes, android.R.layout.simple_spinner_item)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        sp.adapter = adapter
    }

    // ------------------------------------------------------------------ pengaturan
    private fun bindFromSession() {
        binding = true
        toggleSize.check(
            when (Session.size) {
                16 -> R.id.size16
                64 -> R.id.size64
                128 -> R.id.size128
                else -> R.id.size32
            }
        )
        spLevel.setSelection(Session.level.coerceIn(1, 5) - 1)
        spSpeed.setSelection(Session.nearestSpeedLevel(Session.speedSeconds))
        spPaletteMode.setSelection(Session.paletteMode.ordinal)
        spMetric.setSelection(Session.matchingMetric.ordinal)
        sliderColorBoost.value = Session.colorBoost.coerceIn(0f, 100f)
        sliderMoveSettle.value = Session.extendedMoveSettleMs.toFloat()
        sliderClickHold.value = Session.extendedClickHoldMs.toFloat()
        sliderAfterRelease.value = Session.extendedAfterReleaseMs.toFloat()
        sliderDragHold.value = Session.extendedDragHoldMs.toFloat()
        sliderDragSettle.value = Session.extendedDragSettleMs.toFloat()
        swEaseOut.isChecked = Session.extendedEaseOut
        swExtendedTest.isChecked = Session.extendedTestMode
        swDrawDrag.isChecked = Session.extendedDrawDrag
        swBlockZoomExperiment.isChecked = Session.blockZoomExperimentEnabled
        spSampling.setSelection(Session.sampling.ordinal)
        spRenderMode.setSelection(Session.renderMode.ordinal)
        spCrop.setSelection(Session.cropMode.ordinal)
        swAutoResize.isChecked = Session.autoResize
        sliderDither.value = (Math.round(Session.ditherAmount * 20) / 20f).coerceIn(0f, 1f)
        sliderSpeed.value = (Math.round(Session.speedSeconds * 100) / 100.0).toFloat().coerceIn(0.02f, 0.30f)
        sliderDelay.value = (Math.round(Session.startDelaySeconds * 2) / 2.0).toFloat().coerceIn(0f, 5f)
        updateLabels()
        binding = false
    }

    private fun updateLabels() {
        val levelVisibility = if (Session.paletteMode == PaletteMode.CLASSIC60) View.VISIBLE else View.GONE
        findViewById<View>(R.id.lblLevel).visibility = levelVisibility
        spLevel.visibility = levelVisibility
        rowExtended.visibility = if (Session.paletteMode == PaletteMode.EXTENDED256) View.VISIBLE else View.GONE
        boxAdvanced.visibility = if (advancedOpen) View.VISIBLE else View.GONE
        rowAdvExtended.visibility = if (Session.paletteMode == PaletteMode.EXTENDED256) View.VISIBLE else View.GONE
        rowDither.visibility = if (Session.sampling == Sampling.DITHER) View.VISIBLE else View.GONE
        rowCrop.visibility = if (Session.autoResize) View.VISIBLE else View.GONE
        lblSpeed.text = getString(R.string.speed_label, Session.speedSeconds)
        lblDelay.text = getString(R.string.delay_label, Session.startDelaySeconds)
        tvSpeedWarning.visibility = if (isSpeedAboveSafeLimit()) View.VISIBLE else View.GONE
        tvSpeedWarning.text = getString(R.string.speed_warning)
    }

    private fun wireListeners() {
        toggleSize.addOnButtonCheckedListener { _, id, checked ->
            if (!checked || binding) return@addOnButtonCheckedListener
            val newSize = when (id) {
                R.id.size16 -> 16
                R.id.size64 -> 64
                R.id.size128 -> 128
                else -> 32
            }
            // Ukuran konversi tidak boleh bergantung pada kalibrasi layar game.
            // Zoom 200% hanya diwajibkan saat mulai menggambar, bukan saat preview/kuantisasi.
            Session.size = newSize
            changed()
            if (newSize == 128 && Session.zoom == null) {
                Toast.makeText(this, getString(R.string.preview128_active), Toast.LENGTH_LONG).show()
            }
        }
        val spinnerListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (binding) return
                Session.level = spLevel.selectedItemPosition + 1
                Session.paletteMode = PaletteMode.values()[spPaletteMode.selectedItemPosition.coerceIn(0, 1)]
                Session.matchingMetric = MatchingMetric.values()[spMetric.selectedItemPosition.coerceIn(0, 1)]
                Session.sampling = Sampling.values()[spSampling.selectedItemPosition]
                Session.cropMode = CropMode.values()[spCrop.selectedItemPosition]
                changed()
            }

            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        spLevel.onItemSelectedListener = spinnerListener
        spPaletteMode.onItemSelectedListener = spinnerListener
        spMetric.onItemSelectedListener = spinnerListener
        spSampling.onItemSelectedListener = spinnerListener
        spCrop.onItemSelectedListener = spinnerListener
        spRenderMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (binding) return
                Session.renderMode = RenderMode.values()[pos.coerceIn(0, RenderMode.values().lastIndex)]
                changed()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        swAutoResize.setOnCheckedChangeListener { _, checked ->
            if (binding) return@setOnCheckedChangeListener
            Session.autoResize = checked
            changed()
        }
        sliderColorBoost.addOnChangeListener { _, value, _ ->
            if (binding) return@addOnChangeListener
            Session.colorBoost = value
            changed()
        }
        sliderMoveSettle.addOnChangeListener { _, value, _ ->
            if (binding) return@addOnChangeListener
            Session.extendedMoveSettleMs = value.toLong(); changed()
        }
        sliderClickHold.addOnChangeListener { _, value, _ ->
            if (binding) return@addOnChangeListener
            Session.extendedClickHoldMs = value.toLong(); changed()
        }
        sliderAfterRelease.addOnChangeListener { _, value, _ ->
            if (binding) return@addOnChangeListener
            Session.extendedAfterReleaseMs = value.toLong(); changed()
        }
        sliderDragHold.addOnChangeListener { _, value, _ ->
            if (binding) return@addOnChangeListener
            Session.extendedDragHoldMs = value.toLong(); changed()
        }
        sliderDragSettle.addOnChangeListener { _, value, _ ->
            if (binding) return@addOnChangeListener
            Session.extendedDragSettleMs = value.toLong(); changed()
        }
        swEaseOut.setOnCheckedChangeListener { _, checked ->
            if (binding) return@setOnCheckedChangeListener
            Session.extendedEaseOut = checked; changed()
        }
        swDrawDrag.setOnCheckedChangeListener { _, checked ->
            if (binding) return@setOnCheckedChangeListener
            Session.extendedDrawDrag = checked
            DrawService.instance?.resetRun() // antrean lama tidak sesuai metode baru
            changed()
        }
        swBlockZoomExperiment.setOnCheckedChangeListener { _, checked ->
            if (binding) return@setOnCheckedChangeListener
            Session.blockZoomExperimentEnabled = checked
            Session.save(this)
            // Feature gate only: the legacy 64/128 drawing pipeline is intentionally untouched.
            Toast.makeText(this, getString(if (checked) R.string.block_zoom_experiment_enabled_notice else R.string.block_zoom_experiment_disabled_notice), Toast.LENGTH_LONG).show()
        }
        swExtendedTest.setOnCheckedChangeListener { _, checked ->
            if (binding) return@setOnCheckedChangeListener
            Session.extendedTestMode = checked; Session.save(this)
        }
        sliderDither.addOnChangeListener { _, value, _ ->
            if (binding) return@addOnChangeListener
            Session.ditherAmount = value
            changed()
        }
        sliderSpeed.addOnChangeListener { _, value, _ ->
            if (binding) return@addOnChangeListener
            Session.speedSeconds = value.toDouble()
            binding = true
            spSpeed.setSelection(Session.nearestSpeedLevel(Session.speedSeconds))
            binding = false
            changed()
        }
        spSpeed.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (binding) return
                // Pilihan awal/sinkron dari slider halus tidak boleh menimpa nilai tepatnya.
                if (pos == Session.nearestSpeedLevel(Session.speedSeconds)) return
                Session.speedSeconds = Session.SPEED_LEVELS[pos]
                binding = true
                sliderSpeed.value = Session.speedSeconds.toFloat().coerceIn(0.02f, 0.30f)
                binding = false
                changed()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        sliderDelay.addOnChangeListener { _, value, _ ->
            if (binding) return@addOnChangeListener
            Session.startDelaySeconds = value.toDouble()
            changed()
        }
        wirePreviewSlider(sliderColorBoost)
        wirePreviewSlider(sliderDither)
    }

    /** Batas aman mengikuti preset Normal (80 ms) dan jeda sentuh bawaan (45+45 ms). */
    private fun isSpeedAboveSafeLimit(): Boolean =
        Session.speedSeconds < Session.DEFAULT_SAFE_SPEED_SECONDS ||
            Session.extendedClickHoldMs < Session.DEFAULT_CLICK_HOLD_MS ||
            Session.extendedAfterReleaseMs < Session.DEFAULT_AFTER_RELEASE_MS

    private fun isEffectiveDark(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun resolveThemeColor(attr: Int): Int {
        val value = android.util.TypedValue()
        theme.resolveAttribute(attr, value, true)
        return if (value.resourceId != 0) getColor(value.resourceId) else value.data
    }

    private fun ensureFloatPreview(): ImageView {
        floatPreview?.let { return it }
        val d = resources.displayMetrics.density
        val side = minOf((resources.displayMetrics.widthPixels * 0.42f).toInt(), (200 * d).toInt())
        val frame = FrameLayout(this).apply {
            setBackgroundColor(resolveThemeColor(R.attr.pgCard))
            elevation = 12 * d
            visibility = View.GONE
        }
        val iv = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            isClickable = false; isFocusable = false; isFocusableInTouchMode = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val progress = ProgressBar(this).apply {
            isIndeterminate = true
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams((40 * d).toInt(), (40 * d).toInt(), Gravity.CENTER)
        }
        frame.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, 14 * d)
            }
        }
        frame.clipToOutline = true
        frame.addView(iv, FrameLayout.LayoutParams(-1, -1))
        frame.addView(progress)
        addContentView(frame, FrameLayout.LayoutParams(side, side).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        })
        floatPreviewFrame = frame
        floatPreview = iv
        floatProgress = progress
        return iv
    }

    /** Posisi jendela melayang berlawanan sisi vertikal dari slider aktif, selalu di tengah layar. */
    private fun showFloatPreview(anchor: View) {
        if (lastPreview == null && !(busy && Session.renderMode == RenderMode.ACCURATE)) return
        val iv = ensureFloatPreview()
        val d = resources.displayMetrics.density
        val gap = (56f * d).toInt() // kira-kira 1,5 cm; beri ruang lebih agar tidak terasa menempel
        val decor = window.decorView
        val decorLoc = IntArray(2)
        val anchorLoc = IntArray(2)
        decor.getLocationOnScreen(decorLoc)
        anchor.getLocationOnScreen(anchorLoc)
        val decorHeight = decor.height.coerceAtLeast(resources.displayMetrics.heightPixels)
        val decorWidth = decor.width.coerceAtLeast(resources.displayMetrics.widthPixels)
        val frame = floatPreviewFrame ?: return
        val side = (frame.layoutParams?.width ?: minOf((decorWidth * 0.42f).toInt(), (200 * d).toInt()))
        val anchorCenterY = anchorLoc[1] + anchor.height / 2
        val screenCenterY = decorLoc[1] + decorHeight / 2
        val anchorAboveCenter = anchorCenterY < screenCenterY
        val safeTop = ViewCompat.getRootWindowInsets(decor)
            ?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        val safeBottom = ViewCompat.getRootWindowInsets(decor)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        val anchorTopInDecor = anchorLoc[1] - decorLoc[1]
        val anchorBottomInDecor = anchorTopInDecor + anchor.height
        val desiredTop = if (anchorAboveCenter) anchorBottomInDecor + gap
            else anchorTopInDecor - gap - side
        val minTop = safeTop + (8 * d).toInt()
        val maxTop = (decorHeight - safeBottom - side - (8 * d).toInt()).coerceAtLeast(minTop)
        val top = desiredTop.coerceIn(minTop, maxTop)
        val lp = frame.layoutParams as FrameLayout.LayoutParams
        lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.leftMargin = 0
        lp.rightMargin = 0
        lp.topMargin = top
        lp.bottomMargin = 0
        frame.layoutParams = lp
        iv.setImageBitmap(lastPreview)
        floatProgress?.visibility = if (busy) View.VISIBLE else View.GONE
        iv.alpha = if (busy) 0.4f else 1f
        frame.removeCallbacks(hideFloatRunnable)
        frame.animate().cancel()
        frame.alpha = 1f
        frame.visibility = View.VISIBLE
    }

    /** Tahan sebentar setelah jari lepas supaya hasil terbaru sempat tampil, lalu pudar. */
    private fun fadeOutFloatPreview() {
        if (busy) return
        val frame = floatPreviewFrame ?: return
        frame.removeCallbacks(hideFloatRunnable)
        frame.postDelayed(hideFloatRunnable, 700L)
    }

    private fun fadeOutNow() {
        val frame = floatPreviewFrame ?: return
        if (previewHolding || busy) return
        frame.animate().cancel()
        frame.animate().alpha(0f).setDuration(450L).withEndAction {
            if (!previewHolding && !busy) frame.visibility = View.GONE
        }.start()
    }

    private fun beginPreviewHold(slider: Slider) {
        previewHolding = true
        activePreviewAnchor = slider
        showFloatPreview(slider)
    }

    private fun endPreviewHold() {
        if (!previewHolding) return
        previewHolding = false
        activePreviewAnchor = null
        fadeOutFloatPreview()
    }

    private fun wirePreviewSlider(slider: Slider) {
        // Muncul begitu jari menyentuh slider (tanpa menunggu digeser), hilang setelah dilepas.
        slider.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> beginPreviewHold(slider)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> endPreviewHold()
            }
            false
        }
        slider.addOnChangeListener { s, _, fromUser ->
            if (binding || !fromUser) return@addOnChangeListener
            if (previewHolding) {
                activePreviewAnchor = s
                showFloatPreview(s)
            } else {
                // Perubahan tanpa sentuhan (mis. keyboard/aksesibilitas): tampilkan sebentar.
                showFloatPreview(s)
                fadeOutFloatPreview()
            }
        }
    }

    private fun setBusy(value: Boolean) {
        busy = value
        pixelProgress?.visibility = if (value) View.VISIBLE else View.GONE
        imgPixel.alpha = if (value) 0.4f else 1f
        floatProgress?.visibility = if (value) View.VISIBLE else View.GONE
        floatPreview?.alpha = if (value) 0.4f else 1f
        floatPreviewFrame?.alpha = 1f
        if (value && Session.renderMode == RenderMode.ACCURATE) {
            if (previewHolding) activePreviewAnchor?.let { showFloatPreview(it) }
        } else if (!value && !previewHolding) {
            fadeOutFloatPreview()
        }
    }

    private fun confirm128() {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.mode128_title))
            .setMessage(
                getString(R.string.mode128_body)
            )
            .setPositiveButton(getString(R.string.upload_screenshot_action)) { _, _ ->
                Session.size = 128
                changed()
                pickScreenshot.launch(arrayOf("image/*"))
            }
            .setNegativeButton(getString(R.string.cancel)) { _, _ -> bindFromSession() }
            .setOnCancelListener { bindFromSession() }
            .show()
    }

    private fun changed() {
        updateLabels()
        Session.save(this)
        requantize()
        notifySettingsChanged()
    }

    private fun settingsSignature(): String = listOf(
        Session.size, Session.level, Session.paletteMode, Session.matchingMetric, Session.colorBoost,
        Session.sampling, Session.ditherAmount, Session.renderMode, Session.autoResize, Session.cropMode, Session.speedSeconds,
        Session.startDelaySeconds, Session.extendedMoveSettleMs, Session.extendedClickHoldMs,
        Session.extendedAfterReleaseMs, Session.extendedDragHoldMs, Session.extendedDragSettleMs,
        Session.extendedDragDurationMs, Session.extendedScrollDelayMs, Session.extendedEaseOut,
        Session.extendedTestMode, Session.extendedDrawDrag
    ).joinToString("|")

    /** Beri tahu pengguna: tersimpan, atau (saat run berjalan) baru berlaku di run berikutnya. */
    private fun notifySettingsChanged() {
        val signature = settingsSignature()
        if (signature == lastSignature) return
        lastSignature = signature
        val busy = DrawService.instance?.isBusy() == true
        if (busy) {
            tvSettingsNotice.text = getString(R.string.settings_changed)
            if (!busyNoticeShown) {
                busyNoticeShown = true
                Toast.makeText(this, getString(R.string.settings_changed_toast),
                    Toast.LENGTH_LONG).show()
            }
        } else {
            busyNoticeShown = false
            tvSettingsNotice.text = getString(R.string.saved)
        }
    }

    // ------------------------------------------------------------------ gambar
    private fun loadImage(uri: Uri) {
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) { decode(uri) }
            if (bmp == null) {
                Toast.makeText(this@MainActivity, getString(R.string.open_image_failed), Toast.LENGTH_SHORT).show()
                return@launch
            }
            source = bmp
            imgOriginal.setImageBitmap(bmp)
            requantize()
        }
    }

    private fun decode(uri: Uri): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        if (bmp != null) {
            val orientation = contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
            val m = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            }
            if (!m.isIdentity) {
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
        }
        bmp
    } catch (e: Exception) {
        null
    }

    private fun requantize() {
        val src = source ?: return
        job?.cancel()
        renderToken += 1
        val myToken = renderToken
        if (Session.renderMode == RenderMode.ACCURATE) setBusy(true) else setBusy(false)
        job = lifecycleScope.launch {
            try {
                delay(150)
                val size = Session.size
                val level = Session.level
                val sampling = Session.sampling
                val dither = Session.ditherAmount
                val auto = Session.autoResize
                val crop = Session.cropMode
                val paletteMode = Session.paletteMode
                val metric = Session.matchingMetric
                val colorBoost = Session.colorBoost
                val renderMode = Session.renderMode
                val q = withContext(Dispatchers.Default) {
                    val running = coroutineContext[Job]
                    Quantizer.quantize(src, size, level, sampling, dither, auto, crop,
                        paletteMode, metric, colorBoost, renderMode,
                        isCancelled = { running?.isActive == false })
                }
                if (myToken != renderToken) return@launch
                Session.indices = q.indices
                imgPixel.setImageBitmap(q.preview)
                lastPreview = q.preview
                if (previewHolding) activePreviewAnchor?.let { showFloatPreview(it) }
                else floatPreview?.let { if (it.visibility == View.VISIBLE) it.setImageBitmap(q.preview) }
                val colorLimit = if (paletteMode == PaletteMode.EXTENDED256) 256 else Palette.countForLevel(level)
                tileColors.text = "${q.usedCount} / $colorLimit"
                tilePixels.text = q.pixelCount.toString()
                tileTime.text = "~" + formatDuration(Estimate.totalSeconds())
            } finally {
                if (myToken == renderToken) setBusy(false)
            }
        }
    }

    private fun formatDuration(sec: Double): String {
        val s = sec.toInt()
        val h = s / 3600
        val m = (s % 3600) / 60
        val ss = s % 60
        return when {
            h > 0 -> resources.getQuantityString(R.plurals.duration_hours_minutes, h, h, m)
            m > 0 -> resources.getQuantityString(R.plurals.duration_minutes_seconds, m, m, ss)
            else -> resources.getQuantityString(R.plurals.duration_seconds, ss, ss)
        }
    }

    // ------------------------------------------------------------------ mulai
    private fun startDrawing() {
        if (Session.indices == null) {
            Toast.makeText(this, getString(R.string.choose_image_first), Toast.LENGTH_SHORT).show()
            return
        }
        if (!isScreenReady()) {
            val message = if (Session.size == 128 && Session.zoom == null)
                getString(R.string.preview128_active)
            else getString(R.string.upload_game_screenshot)
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            return
        }
        if (Session.paletteMode == PaletteMode.EXTENDED256 && Build.VERSION.SDK_INT < 30) {
            MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.mode_pro_unavailable))
                .setMessage(getString(R.string.mode_pro_android, Build.VERSION.RELEASE))
                .setPositiveButton(getString(R.string.ok), null).show()
            return
        }
        val service = DrawService.instance
        if (service == null) {
            showServiceDialog()
            return
        }
        Session.save(this)
        service.resetRun() // selalu mulai dari gambar yang sekarang, bukan antrean lama
        service.showFloating()
        Toast.makeText(
            this,
            getString(R.string.floating_active),
            Toast.LENGTH_LONG
        ).show()
        moveTaskToBack(true)
    }

    // ------------------------------------------------------------------ stop / reset
    /** Hentikan gambar yang sedang berjalan/dijeda dan buang progresnya. */
    private fun stopDrawing() {
        val service = DrawService.instance
        val msg = when {
            service == null -> getString(R.string.service_off)
            !service.isBusy() -> getString(R.string.nothing_running)
            else -> {
                service.resetRun()
                getString(R.string.stopped_restart)
            }
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        updateStatus()
    }

    /** Kosongkan gambar terpilih (dan hentikan gambar yang berjalan) supaya bisa mulai gambar baru. */
    private fun resetImage() {
        renderToken += 1
        job?.cancel()
        setBusy(false)
        DrawService.instance?.resetRun()
        source = null
        Session.indices = null
        Session.lastImageUri = ""
        Session.save(this)
        imgOriginal.setImageDrawable(null)
        imgPixel.setImageDrawable(null)
        tileColors.text = "—"
        tilePixels.text = "—"
        tileTime.text = "—"
        updateStatus()
        Toast.makeText(this, getString(R.string.reset_done), Toast.LENGTH_SHORT).show()
    }

    private fun updateStatus() {
        val s = DrawService.instance
        if (s == null) {
            tvStatus.text = getString(R.string.service_off)
            tvStatus.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.dot_off, 0, 0, 0)
        } else {
            tvStatus.text = getString(R.string.service_active, s.statusLabel())
            tvStatus.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.dot_on, 0, 0, 0)
        }
    }

    private fun showServiceDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.enable_accessibility))
            .setMessage(
                getString(R.string.service_accessibility_message)
            )
            .setPositiveButton(getString(R.string.accessibility_settings)) { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNeutralButton(getString(R.string.app_info)) { _, _ ->
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                )
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }
}
