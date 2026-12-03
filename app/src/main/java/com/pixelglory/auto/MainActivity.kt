package com.pixelglory.auto

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.Display
import android.view.WindowManager
import android.widget.ImageView
import android.view.ViewGroup
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlin.math.max

class MainActivity : AppCompatActivity() {

    private var source: Bitmap? = null
    private var job: Job? = null
    private var binding = false // true saat mengisi kontrol dari Session (hindari efek berantai)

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
    private lateinit var spSampling: Spinner
    private lateinit var spCrop: Spinner
    private lateinit var rowDither: View
    private lateinit var rowCrop: View
    private lateinit var sliderDither: Slider
    private lateinit var sliderSpeed: Slider
    private lateinit var sliderDelay: Slider
    private lateinit var swAutoResize: MaterialSwitch
    private lateinit var lblSpeed: TextView
    private lateinit var lblDelay: TextView
    private lateinit var tvStatus: TextView

    private val pickImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            // Gambar baru: buang antrean/progres gambar lama.
            DrawService.instance?.resetRun()
            Session.lastImageUri = uri.toString()
            Session.save(this)
            loadImage(uri)
        }
    }

    private val pickPaletteScreenshot = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) detectPaletteFromScreenshot(uri)
    }
    private val pickCanvasScreenshot = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) detectCanvasFromScreenshot(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = !night
        Session.load(this)

        imgOriginal = findViewById(R.id.imgOriginal)
        imgPixel = findViewById(R.id.imgPixel)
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
        spSampling = findViewById(R.id.spSampling)
        spCrop = findViewById(R.id.spCrop)
        rowDither = findViewById(R.id.rowDither)
        rowCrop = findViewById(R.id.rowCrop)
        sliderDither = findViewById(R.id.sliderDither)
        sliderSpeed = findViewById(R.id.sliderSpeed)
        sliderDelay = findViewById(R.id.sliderDelay)
        swAutoResize = findViewById(R.id.swAutoResize)
        lblSpeed = findViewById(R.id.lblSpeed)
        lblDelay = findViewById(R.id.lblDelay)
        tvStatus = findViewById(R.id.tvStatus)

        setupSpinner(spLevel, R.array.levels)
        setupSpinner(spPaletteMode, R.array.palette_modes)
        setupSpinner(spMetric, R.array.matching_metrics)
        setupSpinner(spSampling, R.array.samplings)
        setupSpinner(spCrop, R.array.crops)
        bindFromSession()
        wireListeners()

        findViewById<MaterialButton>(R.id.btnPick).setOnClickListener {
            pickImage.launch(arrayOf("image/*"))
        }
        findViewById<MaterialButton>(R.id.btnDetectPalette).setOnClickListener {
            if (Session.paletteMode != PaletteMode.EXTENDED256) {
                Toast.makeText(this, "Deteksi palet hanya untuk Extended256", Toast.LENGTH_SHORT).show()
            } else pickPaletteScreenshot.launch(arrayOf("image/*"))
        }
        findViewById<MaterialButton>(R.id.btnDetectCanvas).setOnClickListener {
            if (Session.paletteMode != PaletteMode.EXTENDED256) {
                Toast.makeText(this, "Deteksi canvas hanya untuk Extended256", Toast.LENGTH_SHORT).show()
            } else pickCanvasScreenshot.launch(arrayOf("image/*"))
        }
        findViewById<MaterialButton>(R.id.btnStart).setOnClickListener { startDrawing() }
        findViewById<MaterialButton>(R.id.btnStop).setOnClickListener { stopDrawing() }
        findViewById<MaterialButton>(R.id.btnReset).setOnClickListener { resetImage() }

        if (Session.lastImageUri.isNotEmpty()) {
            runCatching { loadImage(Uri.parse(Session.lastImageUri)) }
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun detectPaletteFromScreenshot(uri: Uri) {
        lifecycleScope.launch {
            val progress = MaterialAlertDialogBuilder(this@MainActivity).setMessage("Menganalisis screenshot palet…").setCancelable(false).create()
            progress.show()
            var decodedForDebug: Bitmap? = null
            try {
                val decoded = withContext(Dispatchers.IO) {
                    val options = BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.ARGB_8888 }
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                } ?: error("Gagal membaca screenshot.")
                decodedForDebug = decoded
                val real = android.graphics.Point()
                @Suppress("DEPRECATION")
                (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealSize(real)
                val sw = max(real.x, real.y); val sh = minOf(real.x, real.y)
                val result = withContext(Dispatchers.Default) { PaletteDetector.detect(decoded, sw, sh) }
                progress.dismiss()
                showPaletteDetectionPreview(decoded, result, sw, sh)
            } catch (e: PaletteDetector.DetectionException) {
                progress.dismiss()
                showPaletteDetectionFailure(decodedForDebug, e)
            } catch (e: Exception) {
                progress.dismiss()
                MaterialAlertDialogBuilder(this@MainActivity).setTitle("Deteksi gagal")
                    .setMessage(e.message ?: e.javaClass.simpleName).setPositiveButton("OK", null).show()
            }
        }
    }

    private fun detectCanvasFromScreenshot(uri: Uri) {
        lifecycleScope.launch {
            val progress = MaterialAlertDialogBuilder(this@MainActivity)
                .setMessage("Menganalisis batas grid canvas…").setCancelable(false).create()
            progress.show()
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    val options = BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.ARGB_8888 }
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                } ?: error("Gagal membaca screenshot.")
                val result = withContext(Dispatchers.Default) { CanvasDetector.detect(bitmap) }
                progress.dismiss()
                showCanvasDetectionPreview(bitmap, result)
            } catch (e: Exception) {
                progress.dismiss()
                MaterialAlertDialogBuilder(this@MainActivity).setTitle("Deteksi canvas gagal")
                    .setMessage((e as? CanvasDetector.DetectionException)?.let { it.message + "\n\n" + it.debug } ?: (e.message ?: e.javaClass.simpleName))
                    .setPositiveButton("OK", null).show()
            }
        }
    }

    private fun showCanvasDetectionPreview(bitmap: Bitmap, result: CanvasDetector.Result) {
        val image = ImageView(this).apply { setImageBitmap(bitmap); scaleType = ImageView.ScaleType.FIT_CENTER }
        val overlay = CanvasDetectionOverlay(this, result.bounds, result.gridSize, bitmap.width, bitmap.height)
        val frame = android.widget.FrameLayout(this).apply {
            addView(image, android.widget.FrameLayout.LayoutParams(-1, -1))
            addView(overlay, android.widget.FrameLayout.LayoutParams(-1, -1))
        }
        val summary = TextView(this).apply {
            text = "Grid ${result.gridSize}×${result.gridSize} terdeteksi\nBounds: (${result.bounds.left.toInt()}, ${result.bounds.top.toInt()}) – (${result.bounds.right.toInt()}, ${result.bounds.bottom.toInt()})\nCanvas=${result.width.toInt()}×${result.height.toInt()}  selisih rasio=${"%.2f".format(result.aspectError * 100)}%\nPitch=${"%.2f".format(result.periodX)}×${"%.2f".format(result.periodY)} px\nSkor N16=${"%.3f".format(result.score16)}  N32=${"%.3f".format(result.score32)}  N64=${"%.3f".format(result.score64)}  N128=${"%.3f".format(result.score128)}\nBar bawah=${result.bottomBar}\nBar kanan=${result.rightBar}\n\nPreview saja; kalibrasi palet dan auto-drawing tidak diubah."
            setPadding(24, 16, 24, 16)
        }
        val content = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(frame, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
            addView(summary)
        }
        MaterialAlertDialogBuilder(this).setTitle("Preview deteksi batas grid")
            .setView(content).setPositiveButton("Tutup", null).show()
    }

    private class CanvasDetectionOverlay(context: android.content.Context, private val bounds: RectF, private val gridSize: Int,
                                         private val imageW: Int, private val imageH: Int) : View(context) {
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
            for(i in 1 until gridSize){
                val x=l+(r-l)*i/gridSize; val y=t+(b-t)*i/gridSize
                canvas.drawLine(x,t,x,b,paint); canvas.drawLine(l,y,r,y,paint)
            }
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
            .setTitle("Deteksi palet gagal")
            .setMessage(error.message)
            .setView(content)
            .setNeutralButton("Salin teks debug") { _, _ ->
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("PixelGlory palette debug", error.debugText))
                Toast.makeText(this, "Teks debug disalin", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Tutup", null)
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

    private fun showPaletteDetectionPreview(bitmap: Bitmap, result: PaletteDetector.Result, sw: Int, sh: Int) {
        val image = ImageView(this).apply { setImageBitmap(bitmap); scaleType = ImageView.ScaleType.FIT_CENTER }
        val overlay = PalettePreviewOverlay(this, result, bitmap.width, bitmap.height)
        val frame = android.widget.FrameLayout(this).apply {
            addView(image, android.widget.FrameLayout.LayoutParams(-1, -1))
            addView(overlay, android.widget.FrameLayout.LayoutParams(-1, -1))
        }
        val summary = TextView(this).apply {
            text = "origin=(${"%.1f".format(result.originX)}, ${"%.1f".format(result.originY)})  pitchX=${"%.2f".format(result.pitchX)}  pitchY=${"%.2f".format(result.pitchY)}\nN=${result.rows}  warna cocok=${result.matched}/20"
            setPadding(24, 16, 24, 16)
        }
        val content = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; addView(frame, android.widget.LinearLayout.LayoutParams(-1, 0, 1f)); addView(summary) }
        MaterialAlertDialogBuilder(this).setTitle("Preview deteksi palet").setView(content)
            .setPositiveButton("OK") { _, _ ->
                Session.palette = RectF(result.palette)
                Session.paletteWork = RectF(result.work)
                Session.frameOriginX = result.originX; Session.frameOriginY = result.originY
                Session.framePitchX = result.pitchX; Session.framePitchY = result.pitchY
                Session.calibrationScreenWidth = sw; Session.calibrationScreenHeight = sh
                DrawService.instance?.resetRun()
                Session.save(this)
                requantize()
                Toast.makeText(this, "Kalibrasi palet Extended256 disimpan", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Batal", null).show()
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
        spSampling.setSelection(Session.sampling.ordinal)
        spCrop.setSelection(Session.cropMode.ordinal)
        swAutoResize.isChecked = Session.autoResize
        sliderDither.value = (Math.round(Session.ditherAmount * 20) / 20f).coerceIn(0f, 1f)
        sliderSpeed.value = (Math.round(Session.speedSeconds * 100) / 100.0).toFloat().coerceIn(0.02f, 0.30f)
        sliderDelay.value = (Math.round(Session.startDelaySeconds * 2) / 2.0).toFloat().coerceIn(0f, 5f)
        updateLabels()
        binding = false
    }

    private fun updateLabels() {
        rowExtended.visibility = if (Session.paletteMode == PaletteMode.EXTENDED256) View.VISIBLE else View.GONE
        rowDither.visibility = if (Session.sampling == Sampling.DITHER) View.VISIBLE else View.GONE
        rowCrop.visibility = if (Session.autoResize) View.VISIBLE else View.GONE
        lblSpeed.text = "Jeda antar ketukan: ${"%.2f".format(Session.speedSeconds)} dtk"
        lblDelay.text = "Hitung mundur sebelum mulai: ${"%.1f".format(Session.startDelaySeconds)} dtk"
    }

    private fun wireListeners() {
        toggleSize.addOnButtonCheckedListener { _, id, checked ->
            if (!checked || binding) return@addOnButtonCheckedListener
            Session.size = when (id) {
                R.id.size16 -> 16
                R.id.size64 -> 64
                R.id.size128 -> 128
                else -> 32
            }
            changed()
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
            changed()
        }
        sliderDelay.addOnChangeListener { _, value, _ ->
            if (binding) return@addOnChangeListener
            Session.startDelaySeconds = value.toDouble()
            changed()
        }
    }

    private fun changed() {
        updateLabels()
        Session.save(this)
        requantize()
    }

    // ------------------------------------------------------------------ gambar
    private fun loadImage(uri: Uri) {
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) { decode(uri) }
            if (bmp == null) {
                Toast.makeText(this@MainActivity, "Gagal membuka gambar", Toast.LENGTH_SHORT).show()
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
        job = lifecycleScope.launch {
            delay(150) // redam slider yang digeser cepat
            val size = Session.size
            val level = Session.level
            val sampling = Session.sampling
            val dither = Session.ditherAmount
            val auto = Session.autoResize
            val crop = Session.cropMode
            val q = withContext(Dispatchers.Default) {
                Quantizer.quantize(src, size, level, sampling, dither, auto, crop,
                    Session.paletteMode, Session.matchingMetric, Session.colorBoost)
            }
            Session.indices = q.indices
            imgPixel.setImageBitmap(q.preview)
            val colorLimit = if (Session.paletteMode == PaletteMode.EXTENDED256) 256 else Palette.countForLevel(level)
            tileColors.text = "${q.usedCount} / $colorLimit"
            tilePixels.text = q.pixelCount.toString()
            val estimate = if (Session.paletteMode == PaletteMode.EXTENDED256) {
                runCatching {
                    val p = Session.palette ?: return@runCatching 0.0
                    val w = Session.paletteWork ?: return@runCatching 0.0
                    val c = ExtendedCalibration.derive(p, w, Session.frameOriginX.toDouble(),
                        Session.frameOriginY.toDouble(), Session.framePitchX.toDouble(), Session.framePitchY.toDouble(),
                        Session.calibrationScreenWidth, Session.calibrationScreenHeight)
                    ExtendedPlanner.estimateSeconds(
                        q.indices, Session.speedSeconds, c,
                        Session.extendedMoveSettleMs, Session.extendedClickHoldMs, Session.extendedAfterReleaseMs,
                        Session.extendedDragHoldMs, Session.extendedDragSettleMs,
                        Session.extendedDragDurationMs, Session.extendedScrollDelayMs, Session.extendedTestMode
                    )
                }.getOrDefault(0.0)
            } else Planner.estimateSeconds(q.indices, Session.speedSeconds)
            tileTime.text = "~" + formatDuration(estimate)
        }
    }

    private fun formatDuration(sec: Double): String {
        val s = sec.toInt()
        val h = s / 3600
        val m = (s % 3600) / 60
        val ss = s % 60
        return when {
            h > 0 -> "${h}j ${m}m"
            m > 0 -> "${m}m ${ss}d"
            else -> "${ss}d"
        }
    }

    // ------------------------------------------------------------------ mulai
    private fun startDrawing() {
        if (Session.indices == null) {
            Toast.makeText(this, "Pilih gambar dulu", Toast.LENGTH_SHORT).show()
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
            "Bar melayang aktif. Buka game, tandai canvas dan palet, lalu tekan play.",
            Toast.LENGTH_LONG
        ).show()
        moveTaskToBack(true)
    }

    // ------------------------------------------------------------------ stop / reset
    /** Hentikan gambar yang sedang berjalan/dijeda dan buang progresnya. */
    private fun stopDrawing() {
        val service = DrawService.instance
        val msg = when {
            service == null -> "Layanan aksesibilitas belum aktif"
            !service.isBusy() -> "Tidak ada gambar yang sedang berjalan"
            else -> {
                service.resetRun()
                "Dihentikan. Tekan play di bar untuk mulai dari awal."
            }
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        updateStatus()
    }

    /** Kosongkan gambar terpilih (dan hentikan gambar yang berjalan) supaya bisa mulai gambar baru. */
    private fun resetImage() {
        job?.cancel()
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
        Toast.makeText(this, "Gambar direset. Pilih gambar baru.", Toast.LENGTH_SHORT).show()
    }

    private fun updateStatus() {
        val s = DrawService.instance
        if (s == null) {
            tvStatus.text = "Layanan aksesibilitas belum aktif"
            tvStatus.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.dot_off, 0, 0, 0)
        } else {
            tvStatus.text = "Layanan aktif · ${s.statusLabel()}"
            tvStatus.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.dot_on, 0, 0, 0)
        }
    }

    private fun showServiceDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Aktifkan layanan aksesibilitas")
            .setMessage(
                "PixelGlory mengetuk layar lewat layanan aksesibilitas.\n\n" +
                    "1. Buka pengaturan aksesibilitas, pilih PixelGlory, lalu aktifkan.\n\n" +
                    "Jika tombolnya abu-abu (Android 13+ untuk aplikasi di luar Play Store): " +
                    "buka Info aplikasi, ketuk menu ⋮ di pojok kanan atas, pilih " +
                    "\"Izinkan setelan terbatas\", lalu ulangi langkah 1."
            )
            .setPositiveButton("Pengaturan aksesibilitas") { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNeutralButton("Info aplikasi") { _, _ ->
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                )
            }
            .setNegativeButton("Batal", null)
            .show()
    }
}
