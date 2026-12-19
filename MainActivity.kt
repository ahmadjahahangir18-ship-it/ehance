package com.cineframe.camera

import android.Manifest
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.os.Bundle
import android.provider.MediaStore
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private lateinit var preview: PreviewView
    private lateinit var root: FrameLayout
    private lateinit var status: TextView
    private lateinit var shutter: TextView
    private lateinit var flash: TextView
    private lateinit var timer: TextView
    private lateinit var zoomLabel: TextView
    private var camera: Camera? = null
    private var capture: ImageCapture? = null
    private var front = false
    private var flashMode = 0
    private var delaySeconds = 0
    private var look = 1
    private var strength = 75
    private var busy = false
    private var lastUri: android.net.Uri? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val main by lazy { ContextCompat.getMainExecutor(this) }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else status.text = "Camera permission is required"
    }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private fun label(s: String, size: Float = 14f) = TextView(this).apply {
        text = s; textSize = size; setTextColor(Color.WHITE); gravity = Gravity.CENTER
    }
    private fun bg(color: Int, radius: Int, stroke: Int = Color.TRANSPARENT) =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color); cornerRadius = dp(radius).toFloat(); setStroke(dp(1), stroke)
        }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        root = FrameLayout(this).apply { setBackgroundColor(Color.rgb(15, 17, 20)) }
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(column, FrameLayout.LayoutParams(-1, -1))
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, dp(12), 0) }
        header.addView(label("CINEFRAME", 18f).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL; letterSpacing = .16f
            setTextColor(0xffffc76b.toInt()); typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, -1, 1f))
        flash = label("Flash off")
        timer = label("Timer off")
        header.addView(flash, dp(78), -1); header.addView(timer, dp(78), -1)
        column.addView(header, -1, dp(52))
        val viewArea = FrameLayout(this)
        preview = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
        viewArea.addView(preview, FrameLayout.LayoutParams(-1, -1))
        val grid = GridViewOverlay()
        viewArea.addView(grid, FrameLayout.LayoutParams(-1, -1))
        status = label("Starting camera").apply { background = bg(0x99000000.toInt(), 16); textSize = 12f }
        viewArea.addView(status, FrameLayout.LayoutParams(-2, dp(30), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(12) })
        zoomLabel = label("1.0×").apply { background = bg(0xaa000000.toInt(), 18) }
        viewArea.addView(zoomLabel, FrameLayout.LayoutParams(dp(58), dp(34), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(12) })
        column.addView(viewArea, LinearLayout.LayoutParams(-1, 0, 1f))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(12), dp(10), dp(12), dp(10)); setBackgroundColor(0xff111318.toInt())
        }
        column.addView(panel, -1, -2)
        panel.addView(label("CINEMATIC LOOK", 11f).apply { letterSpacing = .18f; setTextColor(0xffffc76b.toInt()) }, -1, dp(22))
        val looks = LinearLayout(this).apply { gravity = Gravity.CENTER }
        panel.addView(looks, -1, dp(44))
        val names = listOf("Natural", "Cinema", "Golden", "Mono")
        val chips = names.mapIndexed { i, name ->
            label(name).apply {
                setOnClickListener { look = i; refreshLooks(looks) }
                looks.addView(this, LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
            }
        }
        refreshLooks(looks)
        val strengthRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        strengthRow.addView(label("Intensity", 12f), dp(66), -1)
        val seek = SeekBar(this).apply { max = 100; progress = strength }
        strengthRow.addView(seek, LinearLayout.LayoutParams(0, -1, 1f))
        val percent = label("75%", 12f)
        strengthRow.addView(percent, dp(38), -1)
        panel.addView(strengthRow, -1, dp(38))
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, from: Boolean) { strength = p; percent.text = "$p%" }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER }
        val gallery = label("Gallery", 13f).apply { setOnClickListener { openGallery() } }
        shutter = label("●", 36f).apply {
            background = bg(0xff34363b.toInt(), 40, 0xffffc76b.toInt())
            setTextColor(0xffffc76b.toInt()); contentDescription = "Take photo"
            setOnClickListener { takePhoto() }
        }
        val flip = label("Flip", 13f).apply { setOnClickListener {
            if (!busy) { front = !front; startCamera() }
        } }
        controls.addView(gallery, dp(78), -1)
        controls.addView(shutter, dp(70), dp(70))
        controls.addView(flip, dp(78), -1)
        panel.addView(controls, -1, dp(76))
        flash.setOnClickListener {
            flashMode = (flashMode + 1) % 3
            flash.text = listOf("Flash off", "Flash on", "Flash auto")[flashMode]
            capture?.flashMode = currentFlash()
        }
        timer.setOnClickListener {
            delaySeconds = when (delaySeconds) { 0 -> 3; 3 -> 10; else -> 0 }
            timer.text = if (delaySeconds == 0) "Timer off" else "Timer ${delaySeconds}s"
        }
        preview.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                val point = preview.meteringPointFactory.createPoint(event.x, event.y)
                camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
            }
            true
        }
        zoomLabel.setOnClickListener {
            val state = camera?.cameraInfo?.zoomState?.value ?: return@setOnClickListener
            val next = when { state.zoomRatio < 1.9f -> 2f; state.zoomRatio < 3.9f -> 4f; else -> 1f }.coerceIn(state.minZoomRatio, state.maxZoomRatio)
            camera?.cameraControl?.setZoomRatio(next)
        }
        setContentView(root)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else permission.launch(Manifest.permission.CAMERA)
    }
    private fun refreshLooks(row: LinearLayout) {
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i) as TextView
            child.background = bg(if (i == look) 0xff604720.toInt() else 0xff252830.toInt(), 18)
            child.setTextColor(if (i == look) 0xffffd38a.toInt() else Color.WHITE)
        }
    }
    private fun currentFlash() = when (flashMode) {
        1 -> ImageCapture.FLASH_MODE_ON
        2 -> ImageCapture.FLASH_MODE_AUTO
        else -> ImageCapture.FLASH_MODE_OFF
    }
    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                if (!provider.hasCamera(selector)) { front = !front; status.text = "Camera unavailable"; return@addListener }
                val live = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
                val photo = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setJpegQuality(96).setFlashMode(currentFlash()).build()
                provider.unbindAll()
                camera = provider.bindToLifecycle(this, selector, live, photo)
                capture = photo
                flash.isEnabled = camera?.cameraInfo?.hasFlashUnit() == true
                flash.alpha = if (flash.isEnabled) 1f else .45f
                camera?.cameraInfo?.zoomState?.observe(this) { zoomLabel.text = String.format(java.util.Locale.US, "%.1f×", it.zoomRatio) }
                status.text = "Tap to focus · Quality priority"
            } catch (e: Exception) { status.text = "Camera unavailable" }
        }, main)
    }
    private fun takePhoto() {
        if (busy || capture == null) return
        busy = true
        val selectedLook = look
        val selectedStrength = strength
        fun countdown(n: Int) {
            if (n > 0) {
                status.text = "Capturing in $n"
                root.postDelayed({ countdown(n - 1) }, 1000)
                return
            }
            status.text = "Processing photo…"
            val temp = File.createTempFile("cineframe", ".jpg", cacheDir)
            val useCase = capture
            if (useCase == null) { temp.delete(); busy = false; return }
            useCase.takePicture(ImageCapture.OutputFileOptions.Builder(temp).build(), main,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                        worker.execute {
                            val uri = try { saveEdited(temp, selectedLook, selectedStrength) } catch (_: Exception) { null }
                            catch (_: OutOfMemoryError) { null }
                            finally { temp.delete() }
                            main.execute {
                                busy = false
                                if (uri != null) { lastUri = uri; status.text = "Saved to Pictures/CineFrame" }
                                else status.text = "Could not save photo"
                            }
                        }
                    }
                    override fun onError(exception: ImageCaptureException) {
                        temp.delete(); busy = false; status.text = "Capture failed"
                    }
                })
        }
        countdown(delaySeconds)
    }
    private fun saveEdited(file: File, style: Int, amount: Int): android.net.Uri? {
        // ImageDecoder applies JPEG orientation. Keep the original pixel dimensions.
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val t = amount / 100f
        val matrix = ColorMatrix()
        when (style) {
            1 -> {
                val sat = ColorMatrix().apply { setSaturation(1f - .18f * t) }
                val c = 1f + .15f * t
                matrix.set(floatArrayOf(c,0f,0f,0f,-128f*(c-1f)-3f*t, 0f,c,0f,0f,-128f*(c-1f)+2f*t, 0f,0f,c,0f,-128f*(c-1f)+8f*t, 0f,0f,0f,1f,0f))
                matrix.postConcat(sat)
            }
            2 -> matrix.set(floatArrayOf(1f+.08f*t,0f,0f,0f,5f*t, 0f,1f+.02f*t,0f,0f,2f*t, 0f,0f,1f-.10f*t,0f,-4f*t, 0f,0f,0f,1f,0f))
            3 -> matrix.setSaturation(1f-t)
        }
        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
        bitmap.recycle()
        if (style == 1 && amount > 0) {
            val w = output.width.toFloat(); val h = output.height.toFloat()
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = RadialGradient(w/2, h/2, kotlin.math.sqrt(w*w+h*h)/2,
                Color.TRANSPARENT, Color.argb((45*t).roundToInt(), 0, 0, 0), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, p)
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "CineFrame_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CineFrame")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: run { output.recycle(); return null }
        try {
            resolver.openOutputStream(uri)?.use { check(output.compress(Bitmap.CompressFormat.JPEG, 96, it)) } ?: error("No output stream")
            values.clear(); values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) { resolver.delete(uri, null, null); throw e }
        finally { output.recycle() }
        return uri
    }
    private fun openGallery() {
        try {
            val uri = lastUri
            if (uri != null) startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            else startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*"))
        } catch (_: Exception) { Toast.makeText(this, "No gallery app available", Toast.LENGTH_SHORT).show() }
    }
    override fun onDestroy() { super.onDestroy(); worker.shutdown() }
    private inner class GridViewOverlay : View(this@MainActivity) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66ffffff; strokeWidth = 1f }
        override fun onDraw(canvas: Canvas) {
            for (i in 1..2) {
                canvas.drawLine(width*i/3f, 0f, width*i/3f, height.toFloat(), p)
                canvas.drawLine(0f, height*i/3f, width.toFloat(), height*i/3f, p)
            }
        }
    }
}
