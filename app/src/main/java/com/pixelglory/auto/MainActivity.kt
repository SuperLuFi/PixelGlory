package com.pixelglory.auto

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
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

    private val pickImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Session.lastImageUri = uri.toString()
            Session.save(this)
            loadImage(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        Session.load(this)

        imgOriginal = findViewById(R.id.imgOriginal)
        imgPixel = findViewById(R.id.imgPixel)
        tileColors = findViewById(R.id.tileColors)
        tilePixels = findViewById(R.id.tilePixels)
        tileTime = findViewById(R.id.tileTime)
        toggleSize = findViewById(R.id.toggleSize)
        spLevel = findViewById(R.id.spLevel)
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

        setupSpinner(spLevel, R.array.levels)
        setupSpinner(spSampling, R.array.samplings)
        setupSpinner(spCrop, R.array.crops)
        bindFromSession()
        wireListeners()

        findViewById<MaterialButton>(R.id.btnPick).setOnClickListener {
            pickImage.launch(arrayOf("image/*"))
        }
        findViewById<MaterialButton>(R.id.btnStart).setOnClickListener { startDrawing() }

        if (Session.lastImageUri.isNotEmpty()) {
            runCatching { loadImage(Uri.parse(Session.lastImageUri)) }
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
                Session.sampling = Sampling.values()[spSampling.selectedItemPosition]
                Session.cropMode = CropMode.values()[spCrop.selectedItemPosition]
                changed()
            }

            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        spLevel.onItemSelectedListener = spinnerListener
        spSampling.onItemSelectedListener = spinnerListener
        spCrop.onItemSelectedListener = spinnerListener

        swAutoResize.setOnCheckedChangeListener { _, checked ->
            if (binding) return@setOnCheckedChangeListener
            Session.autoResize = checked
            changed()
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
                Quantizer.quantize(src, size, level, sampling, dither, auto, crop)
            }
            Session.indices = q.indices
            imgPixel.setImageBitmap(q.preview)
            tileColors.text = "${q.usedCount} / ${Palette.countForLevel(level)}"
            tilePixels.text = q.pixelCount.toString()
            tileTime.text = "~" + formatDuration(Planner.estimateSeconds(q.indices, Session.speedSeconds))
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
        service.showFloating()
        Toast.makeText(
            this,
            "Bar melayang aktif. Buka game, tandai canvas dan palet, lalu tekan play.",
            Toast.LENGTH_LONG
        ).show()
        moveTaskToBack(true)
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
