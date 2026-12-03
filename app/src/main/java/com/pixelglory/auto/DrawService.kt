package com.pixelglory.auto

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max

/**
 * Service aksesibilitas: menampilkan bar melayang berisi 4 tombol (play/pause, stop, canvas, palet)
 * dan menjalankan antrean tap/seret lewat dispatchGesture().
 */
class DrawService : AccessibilityService() {

    companion object {
        @Volatile var instance: DrawService? = null
    }

    private enum class RunState { IDLE, RUNNING, PAUSED }

    private lateinit var wm: WindowManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private var bar: LinearLayout? = null
    private var barParams: WindowManager.LayoutParams? = null
    private var playBtn: CircleIconButton? = null
    private var canvasBtn: CircleIconButton? = null
    private var paletteBtn: CircleIconButton? = null
    private var stopBtn: CircleIconButton? = null
    private var selector: AreaSelectorView? = null

    private var state = RunState.IDLE
    private var pauseFlag = false
    private var job: Job? = null
    private var queue: List<WorkItem> = emptyList()
    private var extendedQueue: List<ExtendedAction> = emptyList()
    private var extendedCalibration: ExtendedCalibration? = null
    private var runPaletteMode: PaletteMode = PaletteMode.CLASSIC60
    private var dragCoords: DragCoordinates? = null
    private var resumeIndex = 0

    // Gambar/pengaturan yang dipakai run saat ini (untuk mendeteksi run basi).
    private var runIndices: IntArray? = null
    private var runSize = 0
    private var runLevel = 0

    private val density get() = resources.displayMetrics.density

    // ------------------------------------------------------------------ siklus hidup
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {
        if (state == RunState.RUNNING) pauseFlag = true
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private fun shutdown() {
        instance = null
        job?.cancel()
        hideSelector()
        hideFloating()
        scope.cancel()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    /** true jika sedang menggambar atau dijeda (ada run yang belum selesai). */
    fun isBusy(): Boolean = state != RunState.IDLE

    fun statusLabel(): String = when (state) {
        RunState.IDLE -> "siap"
        RunState.RUNNING -> if (pauseFlag) "dijeda" else "menggambar"
        RunState.PAUSED -> "dijeda"
    }

    // ------------------------------------------------------------------ bar melayang
    fun showFloating() {
        if (bar != null) return
        val d = density
        val size = (48 * d).toInt()
        val gap = (6 * d).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xCC1E1E24.toInt())
                cornerRadius = 30 * d
            }
            setPadding(gap, gap, gap, gap)
        }

        val play = CircleIconButton(this, CircleIconButton.Kind.PLAY)
        val stop = CircleIconButton(this, CircleIconButton.Kind.STOP)
        val canvas = CircleIconButton(this, CircleIconButton.Kind.CANVAS)
        val palette = CircleIconButton(this, CircleIconButton.Kind.PALETTE)
        for (b in listOf(play, stop, canvas, palette)) {
            container.addView(b, LinearLayout.LayoutParams(size, size).apply { setMargins(0, gap / 2, 0, gap / 2) })
        }
        canvas.marked = Session.canvas != null
        palette.marked = Session.palette != null

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (8 * d).toInt()
            y = (120 * d).toInt()
        }

        attachDragAndTap(play, params, onTap = { onPlayTapped() }, onLong = { stopAndClose() })
        attachDragAndTap(stop, params, onTap = { onStopTapped() })
        attachDragAndTap(canvas, params, onTap = { pickArea(isCanvas = true) })
        attachDragAndTap(palette, params, onTap = { pickArea(isCanvas = false) })

        wm.addView(container, params)
        bar = container
        barParams = params
        playBtn = play
        stopBtn = stop
        canvasBtn = canvas
        paletteBtn = palette
        refreshPlayButton()
    }

    private fun hideFloating() {
        bar?.let { runCatching { wm.removeView(it) } }
        bar = null
        barParams = null
        playBtn = null
        stopBtn = null
        canvasBtn = null
        paletteBtn = null
    }

    /** Tap = aksi; geser = pindahkan bar; tekan lama (opsional) = aksi lain. */
    private fun attachDragAndTap(
        v: View, params: WindowManager.LayoutParams,
        onTap: () -> Unit, onLong: (() -> Unit)? = null
    ) {
        val slop = 10 * density
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        var longFired = false
        val longRunnable = Runnable {
            if (!moved) {
                longFired = true
                onLong?.invoke()
            }
        }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = params.x; startY = params.y
                    moved = false; longFired = false
                    if (onLong != null) handler.postDelayed(longRunnable, 700)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!moved && (abs(dx) > slop || abs(dy) > slop)) {
                        moved = true
                        handler.removeCallbacks(longRunnable)
                    }
                    if (moved) {
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        bar?.let { runCatching { wm.updateViewLayout(it, params) } }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longRunnable)
                    if (!moved && !longFired) onTap()
                }
                MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(longRunnable)
            }
            true
        }
    }

    private fun refreshPlayButton() {
        playBtn?.kind =
            if (state == RunState.RUNNING && !pauseFlag) CircleIconButton.Kind.PAUSE
            else CircleIconButton.Kind.PLAY
    }

    // ------------------------------------------------------------------ pilih area
    private fun pickArea(isCanvas: Boolean) {
        if (state == RunState.RUNNING) {
            toast("Jeda dulu sebelum mengubah area")
            return
        }
        if (selector != null) return
        val title = if (isCanvas) "Seret untuk menandai area CANVAS" else "Seret untuk menandai area PALET WARNA"
        val accent = if (isCanvas) 0xFF2D7FF9.toInt() else 0xFFF97316.toInt()
        val initial = if (isCanvas) Session.canvas else Session.palette
        val grid = if (isCanvas) Session.size else 0

        val view = AreaSelectorView(this, title, accent, initial, grid) { result ->
            hideSelector()
            if (result != null) {
                if (isCanvas) Session.canvas = RectF(result) else Session.palette = RectF(result)
                Session.save(this)
                canvasBtn?.marked = Session.canvas != null
                paletteBtn?.marked = Session.palette != null
                // Area berubah: titik lanjut tidak berlaku lagi.
                if (state == RunState.PAUSED) resetRun()
            }
            bar?.visibility = View.VISIBLE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        bar?.visibility = View.GONE
        wm.addView(view, params)
        selector = view
    }

    private fun hideSelector() {
        selector?.let { runCatching { wm.removeView(it) } }
        selector = null
    }

    // ------------------------------------------------------------------ kontrol menggambar
    private fun onPlayTapped() {
        when (state) {
            RunState.IDLE -> startDrawing()
            RunState.RUNNING -> {
                pauseFlag = !pauseFlag
                refreshPlayButton()
            }
            RunState.PAUSED -> {
                if (isRunStale()) {
                    // Gambar/pengaturan sudah diganti: jangan lanjutkan antrean lama.
                    resetRun()
                    toast("Gambar berubah, mulai dari awal")
                    startDrawing()
                } else {
                    pauseFlag = false
                    refreshPlayButton()
                }
            }
        }
    }

    private fun isRunStale(): Boolean {
        val cur = Session.indices
        val old = runIndices
        return cur == null || old == null || !cur.contentEquals(old) ||
            Session.size != runSize || Session.level != runLevel || Session.paletteMode != runPaletteMode
    }

    private fun onStopTapped() {
        if (state == RunState.IDLE) {
            toast("Tidak ada gambar yang sedang berjalan")
            return
        }
        resetRun()
        toast("Dihentikan. Tekan play untuk mulai dari awal.")
    }

    /** Hentikan run (jika ada) dan buang progres. Aman dipanggil kapan saja. */
    fun resetRun() {
        job?.cancel()
        job = null
        state = RunState.IDLE
        pauseFlag = false
        resumeIndex = 0
        playBtn?.progress = 0f
        refreshPlayButton()
    }

    private fun stopAndClose() {
        resetRun()
        hideSelector()
        hideFloating()
        toast("Bar ditutup. Tekan Mulai di aplikasi untuk membukanya lagi.")
    }

    private fun startDrawing() {
        val indices = Session.indices
        val canvas = Session.canvas
        val palette = Session.palette
        if (indices == null) {
            toast("Buka aplikasi dan pilih gambar dulu")
            return
        }
        if (canvas == null) {
            toast("Tandai area CANVAS dulu (ikon kotak)")
            return
        }
        if (palette == null) {
            toast("Tandai area PALET dulu (ikon palet)")
            return
        }
        runPaletteMode = Session.paletteMode
        if (runPaletteMode == PaletteMode.EXTENDED256) {
            val calibration = ExtendedCalibration.derive(palette)
            extendedCalibration = calibration
            extendedQueue = ExtendedPlanner.generateQueue(indices, Session.size, canvas, calibration)
            queue = emptyList()
            dragCoords = null
        } else {
            val cMin = Vec(canvas.left.toDouble(), canvas.top.toDouble())
            val cMax = Vec(canvas.right.toDouble(), canvas.bottom.toDouble())
            val pMin = Vec(palette.left.toDouble(), palette.top.toDouble())
            val pMax = Vec(palette.right.toDouble(), palette.bottom.toDouble())
            queue = Planner.generateQueue(indices, Session.size, Session.level, cMin, cMax, pMin, pMax)
            dragCoords = Planner.dragCoordinates(pMin, pMax)
            extendedQueue = emptyList()
            extendedCalibration = null
        }
        runIndices = indices.copyOf()
        runSize = Session.size
        runLevel = Session.level
        resumeIndex = 0
        pauseFlag = false
        state = RunState.RUNNING
        refreshPlayButton()
        toast("Mulai dalam ${"%.1f".format(Session.startDelaySeconds)} dtk. Pindah ke game!")

        job = scope.launch {
            try {
                delay((Session.startDelaySeconds * 1000).toLong())
                execute()
                toast("Selesai menggambar")
                resetRun()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("DrawService", "Drawing stopped by an exception", e)
                val detail = generateSequence<Throwable>(e) { it.cause }
                    .joinToString(" <- ") { cause ->
                        "${cause.javaClass.simpleName}: ${cause.message ?: "(tanpa pesan)"}"
                    }
                toast("Berhenti: $detail")
                resetRun()
            }
        }
    }

    private suspend fun execute() {
        if (runPaletteMode == PaletteMode.EXTENDED256) {
            executeExtended()
            return
        }
        val q = queue
        val drag = dragCoords ?: return
        val total = q.size
        val delayMs = Session.speedSeconds * 1000.0
        var i = 0
        while (i < total) {
            if (pauseFlag) {
                state = RunState.PAUSED
                resumeIndex = i
                refreshPlayButton()
                while (pauseFlag) delay(50)
                state = RunState.RUNNING
                refreshPlayButton()
                resync(q, i, drag, delayMs)
            }
            val item = q[i]
            when (item.type) {
                WorkType.DRAG_UP -> dupixelDrag(drag.upStart, drag.upEnd)
                WorkType.DRAG_DOWN -> dupixelDrag(drag.downStart, drag.downEnd)
                WorkType.CLICK_COLOR -> {
                    tap(item.x.toFloat(), item.y.toFloat(), 25)
                    delay(max(40.0, delayMs * 0.7).toLong())
                }
                WorkType.CLICK_PIXEL -> {
                    tap(item.x.toFloat(), item.y.toFloat(), 15)
                    delay(delayMs.toLong())
                }
                WorkType.WAIT -> delay(delayMs.toLong())
            }
            i++
            resumeIndex = i
            playBtn?.progress = i.toFloat() / total
        }
    }

    private suspend fun executeExtended() {
        val q = extendedQueue
        val calibration = extendedCalibration ?: error("Kalibrasi Extended256 belum tersedia.")
        val total = q.size
        var currentPage = 0
        var i = 0
        val moveSettle = Session.extendedMoveSettleMs
        val clickHold = Session.extendedClickHoldMs
        val afterRelease = Session.extendedAfterReleaseMs
        val dragHold = Session.extendedDragHoldMs
        val dragSettle = Session.extendedDragSettleMs
        val dragDuration = Session.extendedDragDurationMs
        val scrollDelay = Session.extendedScrollDelayMs

        if (q.isEmpty()) return
        while (i < total) {
            if (pauseFlag) {
                state = RunState.PAUSED
                resumeIndex = i
                refreshPlayButton()
                while (pauseFlag) delay(50)
                state = RunState.RUNNING
                refreshPlayButton()
                resyncExtended(q, i, calibration, currentPage, moveSettle, clickHold, afterRelease,
                    dragHold, dragSettle, dragDuration, scrollDelay)
                currentPage = q.take(i).lastOrNull { it.kind == "PAGE" }?.page
                    ?: q.take(i).lastOrNull { it.kind == "RESET_BOTTOM" }?.let { 7 }
                    ?: 0
            }
            val item = q[i]
            when (item.kind) {
                "RESET_TOP" -> { endpointSeek(calibration, toBottom = false); currentPage = 0 }
                "RESET_BOTTOM" -> { endpointSeek(calibration, toBottom = true); currentPage = 7 }
                "PAGE" -> {
                    val delta = item.page - currentPage
                    if (delta != 0) {
                        repeat(kotlin.math.abs(delta)) {
                            controlledPageShift(calibration, towardHigher = delta > 0, durationMs = dragDuration, holdMs = dragHold, settleMs = dragSettle, scrollDelayMs = scrollDelay, easeOut = Session.extendedEaseOut)
                        }
                    }
                    currentPage = item.page
                }
                "COLOR" -> {
                    clickSafe(item.x, item.y, moveSettle, clickHold, afterRelease)
                    clickSafe(item.x, item.y, moveSettle, clickHold, afterRelease)
                    delay(max(40.0, Session.speedSeconds * 700.0).toLong())
                }
                "PIXEL" -> {
                    clickSafe(item.x, item.y, moveSettle, clickHold, afterRelease)
                    clickSafe(item.x, item.y, moveSettle, clickHold, afterRelease)
                    delay((Session.speedSeconds * 1000.0).toLong())
                }
            }
            i++
            resumeIndex = i
            playBtn?.progress = i.toFloat() / total
        }
    }

    private suspend fun resyncExtended(
        q: List<ExtendedAction>, upto: Int, c: ExtendedCalibration, page: Int,
        moveSettle: Long, clickHold: Long, afterRelease: Long,
        dragHold: Long, dragSettle: Long, dragDuration: Long, scrollDelay: Long
    ) {
        var targetPage = page
        var lastColor: ExtendedAction? = null
        for (k in 0 until upto) {
            val a = q[k]
            when (a.kind) {
                "RESET_TOP" -> targetPage = 0
                "RESET_BOTTOM" -> targetPage = 7
                "PAGE" -> targetPage = a.page
                "COLOR" -> lastColor = a
            }
        }
        if (targetPage <= 3) {
            endpointSeek(c, false)
            repeat(targetPage) { controlledPageShift(c, true, dragDuration, dragHold, dragSettle, scrollDelay, Session.extendedEaseOut) }
        } else {
            endpointSeek(c, true)
            repeat(7 - targetPage) { controlledPageShift(c, false, dragDuration, dragHold, dragSettle, scrollDelay, Session.extendedEaseOut) }
        }
        lastColor?.let {
            clickSafe(it.x, it.y, moveSettle, clickHold, afterRelease)
            clickSafe(it.x, it.y, moveSettle, clickHold, afterRelease)
        }
    }

    private suspend fun clickSafe(x: Float, y: Float, moveSettle: Long, clickHold: Long, afterRelease: Long) {
        delay(moveSettle)
        dispatchTapOrThrow(x, y, clickHold)
        delay(afterRelease)
    }

    private suspend fun controlledPageShift(
        c: ExtendedCalibration, towardHigher: Boolean,
        durationMs: Long, holdMs: Long, settleMs: Long, scrollDelayMs: Long, easeOut: Boolean
    ) {
        val rect = c.palette
        val margin = 25f
        val centerY = rect.centerY()
        val offset = (c.pageDistance / 4.0).toFloat()
        val upper = centerY - offset
        val lower = centerY + offset
        require(rect.left + margin <= c.dragX && c.dragX <= rect.right - margin &&
            upper >= rect.top + margin && lower <= rect.bottom - margin) {
            "Drag Extended256 tidak muat di dalam kotak palet dengan margin 25 px."
        }
        val from = if (towardHigher) lower else upper
        val to = if (towardHigher) upper else lower
        repeat(2) {
            controlledDrag(c.dragX.toFloat(), from, c.dragX.toFloat(), to, durationMs, holdMs, settleMs, easeOut)
            delay(scrollDelayMs)
        }
    }

    private suspend fun endpointSeek(c: ExtendedCalibration, toBottom: Boolean) {
        val start = if (toBottom) c.bottomY else c.topY
        val end = if (toBottom) c.topY else c.bottomY
        // Samakan dengan jalur Classic: tiga swipe mandiri, satu stroke per gesture.
        repeat(3) {
            swipe(c.dragX.toFloat(), start.toFloat(), c.dragX.toFloat(), end.toFloat(), 320L)
            if (it < 2) delay(40L)
        }
        delay(1500L)
    }

    private suspend fun controlledDrag(
        x1: Float, y1: Float, x2: Float, y2: Float,
        durationMs: Long, holdMs: Long, settleMs: Long, easeOut: Boolean
    ) {
        require(Build.VERSION.SDK_INT >= 26) {
            "Extended256 memerlukan Android API 26 atau lebih baru."
        }
        require(durationMs >= 3L) { "Durasi drag harus minimal 3 ms." }

        val startX = clampX(x1)
        val startY = clampY(y1)
        val endX = clampX(x2)
        val endY = clampY(y2)

        if (!easeOut) {
            dispatchSingleStroke(
                Path().apply { moveTo(startX, startY); lineTo(endX, endY) },
                durationMs
            )
        } else {
            val dx = endX - startX
            val dy = endY - startY
            val p2x = startX + dx * (2f / 3f)
            val p2y = startY + dy * (2f / 3f)
            val p5x = startX + dx * (5f / 6f)
            val p5y = startY + dy * (5f / 6f)

            // Jarak: 2/3, 1/6, 1/6. Durasi: 45%, 25%, 30%
            // sehingga kecepatan turun pada tiap segmen (ease-out).
            val d1 = max(1L, durationMs * 45L / 100L)
            val d2 = max(1L, durationMs * 25L / 100L)
            val d3 = max(1L, durationMs - d1 - d2)
            var stroke = GestureDescription.StrokeDescription(
                Path().apply { moveTo(startX, startY); lineTo(p2x, p2y) },
                0L, d1, true
            )
            dispatchStroke(stroke)

            stroke = stroke.continueStroke(
                Path().apply { moveTo(p2x, p2y); lineTo(p5x, p5y) },
                0L, d2, true
            )
            dispatchStroke(stroke)

            stroke = stroke.continueStroke(
                Path().apply { moveTo(p5x, p5y); lineTo(endX, endY) },
                0L, d3, true
            )
            dispatchStroke(stroke)

            val holdPath = Path().apply { moveTo(endX, endY); lineTo(endX, endY) }
            stroke = stroke.continueStroke(holdPath, 0L, max(1L, holdMs), false)
            dispatchStroke(stroke)
        }
        delay(settleMs)
    }

    /** Kirim satu stroke saja dalam satu GestureDescription. */
    private suspend fun dispatchStroke(stroke: GestureDescription.StrokeDescription) {
        val builder = GestureDescription.Builder()
        val strokeCount = 1
        require(strokeCount <= GestureDescription.getMaxStrokeCount()) {
            "Jumlah stroke ($strokeCount) melebihi batas Android " +
                GestureDescription.getMaxStrokeCount() + "."
        }
        builder.addStroke(stroke)
        dispatchGestureOrThrow(builder.build())
    }

    private suspend fun dispatchSingleStroke(path: Path, durationMs: Long) {
        val stroke = GestureDescription.StrokeDescription(path, 0L, max(1L, durationMs))
        dispatchStroke(stroke)
    }

    private suspend fun dispatchTapOrThrow(x: Float, y: Float, holdMs: Long) {
        val path = Path().apply { moveTo(clampX(x), clampY(y)) }
        dispatchGestureOrThrow(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, max(1L, holdMs)))
                .build()
        )
    }

    private suspend fun dispatchGestureOrThrow(gesture: GestureDescription) {
        val ok = suspendCancellableCoroutine<Boolean> { cont ->
            val callback = object : GestureResultCallback() {
                override fun onCompleted(g: GestureDescription?) { if (cont.isActive) cont.resume(true) }
                override fun onCancelled(g: GestureDescription?) { if (cont.isActive) cont.resume(false) }
            }
            val accepted = dispatchGesture(gesture, callback, null)
            if (!accepted && cont.isActive) cont.resume(false)
        }
        if (!ok) throw IllegalStateException("Android membatalkan gesture Extended256.")
    }

    /** Pulihkan keadaan game setelah jeda: gulung palet lagi + pilih ulang warna terakhir. */
    private suspend fun resync(q: List<WorkItem>, upto: Int, drag: DragCoordinates, delayMs: Double) {
        var sawDown = false
        var last: WorkItem? = null
        for (k in 0 until upto) {
            when (q[k].type) {
                WorkType.DRAG_DOWN -> sawDown = true
                WorkType.CLICK_COLOR -> last = q[k]
                else -> {}
            }
        }
        dupixelDrag(drag.upStart, drag.upEnd)
        if (sawDown) dupixelDrag(drag.downStart, drag.downEnd)
        last?.let {
            tap(it.x.toFloat(), it.y.toFloat(), 25)
            delay(max(40.0, delayMs * 0.7).toLong())
        }
    }

    /** Seret 3 kali lalu tunggu 1,5 dtk agar palet berhenti bergulir. */
    private suspend fun dupixelDrag(start: Vec, end: Vec) {
        repeat(3) {
            swipe(start.x.toFloat(), start.y.toFloat(), end.x.toFloat(), end.y.toFloat(), 320)
            delay(40)
        }
        delay(1500)
    }

    // ------------------------------------------------------------------ gesture
    private fun clampX(x: Float) = x.coerceIn(0f, (resources.displayMetrics.widthPixels - 1).toFloat())
    private fun clampY(y: Float) = y.coerceIn(0f, (resources.displayMetrics.heightPixels - 1).toFloat())

    private suspend fun tap(x: Float, y: Float, holdMs: Long) {
        val path = Path().apply { moveTo(clampX(x), clampY(y)) }
        dispatchReliably(path, holdMs)
    }

    private suspend fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {
        val path = Path().apply {
            moveTo(clampX(x1), clampY(y1))
            lineTo(clampX(x2), clampY(y2))
        }
        dispatchReliably(path, durationMs)
    }

    private suspend fun dispatchReliably(path: Path, durationMs: Long) {
        repeat(6) { attempt ->
            if (dispatch(path, durationMs)) return
            delay(30L * (attempt + 1))
        }
    }

    private suspend fun dispatch(path: Path, durationMs: Long): Boolean =
        suspendCancellableCoroutine { cont ->
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, max(1L, durationMs)))
                .build()
            val callback = object : GestureResultCallback() {
                override fun onCompleted(g: GestureDescription?) {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onCancelled(g: GestureDescription?) {
                    if (cont.isActive) cont.resume(false)
                }
            }
            val accepted = dispatchGesture(gesture, callback, null)
            if (!accepted && cont.isActive) cont.resume(false)
        }
}
