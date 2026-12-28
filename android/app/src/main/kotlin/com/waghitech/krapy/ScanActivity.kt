package com.waghitech.krapy

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.ImageFormat
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Size
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.min

class ScanActivity : Activity(), TextureView.SurfaceTextureListener {
    private lateinit var texture: TextureView
    private lateinit var finder: ViewfinderOverlay
    private lateinit var root: FrameLayout
    private lateinit var permissionPanel: LinearLayout
    private lateinit var scanBottomBar: LinearLayout
    private lateinit var hintText: TextView
    private var camThread: HandlerThread? = null
    private var camHandler: Handler? = null
    private var decThread: HandlerThread? = null
    private var decHandler: Handler? = null
    private var reader: ImageReader? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var previewSurface: Surface? = null
    @Volatile private var decoding = false
    @Volatile private var done = false
    private val mainHandler = Handler(android.os.Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        texture = TextureView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        finder = ViewfinderOverlay(this)
        permissionPanel = buildPermissionPanel()
        val topBar = buildTopBar()
        hintText = TextView(this).apply {
            text = getString(R.string.scan_hint)
            textSize = 14f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }
        val pasteBtn = textButton(getString(R.string.scan_paste)) { showPasteDialog() }
        scanBottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(getColor(R.color.scan_overlay)) }
            addView(hintText)
            addView(pasteBtn)
        }
        root = FrameLayout(this).apply {
            setBackgroundColor(getColor(R.color.scan_screen_bg))
            addView(texture)
            addView(finder, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ))
            addView(permissionPanel)
            addView(topBar, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            ))
            addView(scanBottomBar, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ))
        }
        applyWindowInsets(topBar, scanBottomBar)
        setContentView(root)
        decThread = HandlerThread("qr-decode").also { it.start() }
        decHandler = Handler(decThread!!.looper)
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            permissionPanel.visibility = View.GONE
            scanBottomBar.visibility = View.VISIBLE
            texture.surfaceTextureListener = this
        } else {
            permissionPanel.visibility = View.VISIBLE
            scanBottomBar.visibility = View.GONE
        }
    }

    private fun buildTopBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply { setColor(getColor(R.color.scan_overlay)) }
        }
        val back = Button(this).apply {
            text = "←"
            isAllCaps = false
            textSize = 20f
            minWidth = dp(48)
            minHeight = dp(48)
            setTextColor(0xFFFFFFFF.toInt())
            background = GradientDrawable().apply { setColor(0) }
            stateListAnimator = null
            elevation = 0f
            contentDescription = getString(R.string.scan_back_cd)
            setOnClickListener { finish() }
        }
        bar.addView(back)
        bar.addView(TextView(this).apply {
            text = getString(R.string.scan_title)
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            gravity = Gravity.CENTER_VERTICAL
        })
        return bar
    }

    private fun buildPermissionPanel(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
            setBackgroundColor(getColor(R.color.scan_screen_bg))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            addView(TextView(this@ScanActivity).apply {
                text = getString(R.string.scan_camera_need)
                textSize = 16f
                setTextColor(0xFFFFFFFF.toInt())
                gravity = Gravity.CENTER
            })
            addView(primaryButton(getString(R.string.scan_allow_camera)) {
                requestPermissions(arrayOf(Manifest.permission.CAMERA), REQ_PERM)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(20) }
            })
            addView(textButton(getString(R.string.scan_paste)) {
                showPasteDialog()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(12) }
            })
        }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        if (requestCode != REQ_PERM) return
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            permissionPanel.visibility = View.GONE
            scanBottomBar.visibility = View.VISIBLE
            texture.surfaceTextureListener = this
            if (texture.isAvailable) {
                onSurfaceTextureAvailable(texture.surfaceTexture!!, texture.width, texture.height)
            }
        }
    }

    override fun onPause() {
        closeCamera()
        super.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        decThread?.quitSafely()
        decThread = null
        decHandler = null
        super.onDestroy()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        startCamera(surface)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        closeCamera()
        return true
    }
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun showPasteDialog() {
        val input = EditText(this).apply {
            setSingleLine()
            val clip = (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
            val prefilled = clip?.getItemAt(0)?.coerceToText(this@ScanActivity)?.toString()
            if (prefilled != null && prefilled.startsWith("krapy://")) {
                setText(prefilled)
            }
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.scan_paste_title))
            .setView(input)
            .setPositiveButton(getString(R.string.action_connect)) { _, _ ->
                val text = input.text.toString().trim()
                if (text.isEmpty()) return@setPositiveButton
                deliverUri(text)
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun deliverUri(text: String) {
        if (done) return
        val trimmed = text.trim().lineSequence().first().trim()
        try {
            Pairing.validateAny(trimmed)
        } catch (e: PairingException) {
            Toast.makeText(this, getString(R.string.paste_link_invalid), Toast.LENGTH_LONG).show()
            return
        }
        succeed(trimmed)
    }

    private fun succeed(uri: String) {
        done = true
        hapticSuccess()
        setResult(RESULT_OK, Intent().putExtra("uri", uri))
        finish()
    }

    private fun hapticSuccess() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(VibratorManager::class.java)
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK),
                )
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(40)
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun startCamera(surface: SurfaceTexture) {
        val mgr = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = mgr.cameraIdList.firstOrNull { cid ->
            mgr.getCameraCharacteristics(cid).get(CameraCharacteristics.LENS_FACING) ==
                CameraCharacteristics.LENS_FACING_BACK
        } ?: run {
            Toast.makeText(this, getString(R.string.scan_no_camera), Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val chars = mgr.getCameraCharacteristics(id)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!
        val afModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: intArrayOf()
        val afMode = when {
            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE in afModes ->
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO in afModes ->
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            else -> CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
        }
        val decodeSize = closest(map.getOutputSizes(ImageFormat.YUV_420_888), 1280, 720)
        val previewSize = pickPreview(map.getOutputSizes(SurfaceTexture::class.java), decodeSize)
        surface.setDefaultBufferSize(previewSize.width, previewSize.height)
        camThread = HandlerThread("cam").also { it.start() }
        camHandler = Handler(camThread!!.looper)
        reader = ImageReader.newInstance(
            decodeSize.width,
            decodeSize.height,
            ImageFormat.YUV_420_888,
            2,
        ).apply {
            setOnImageAvailableListener({ r ->
                if (decoding || done) {
                    r.acquireLatestImage()?.close()
                    return@setOnImageAvailableListener
                }
                val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                decoding = true
                decHandler?.post {
                    try {
                        scanFrame(image)
                    } catch (_: Throwable) {
                    } finally {
                        image.close()
                        decoding = false
                    }
                }
            }, camHandler)
        }
        try {
            mgr.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (done) {
                        camera.close()
                        return
                    }
                    val st = texture.surfaceTexture
                    val r = reader
                    if (st == null || r == null) {
                        camera.close()
                        return
                    }
                    try {
                        device = camera
                        val preview = Surface(st).also { previewSurface = it }
                        val targets = listOf(preview, r.surface)
                        val executor = Executor { task -> camHandler?.post(task) }
                        val sessionConfig = SessionConfiguration(
                            SessionConfiguration.SESSION_REGULAR,
                            targets.map { OutputConfiguration(it) },
                            executor,
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(s: CameraCaptureSession) {
                                    if (done) {
                                        s.close()
                                        return
                                    }
                                    val rd = reader ?: return
                                    try {
                                        session = s
                                        val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                            addTarget(preview)
                                            addTarget(rd.surface)
                                            set(CaptureRequest.CONTROL_AF_MODE, afMode)
                                        }.build()
                                        s.setRepeatingRequest(req, null, camHandler)
                                    } catch (_: CameraAccessException) {
                                    } catch (_: IllegalStateException) {
                                    }
                                }

                                override fun onConfigureFailed(s: CameraCaptureSession) {
                                    mainHandler.post {
                                        Toast.makeText(
                                            this@ScanActivity,
                                            getString(R.string.scan_config_failed),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                        finish()
                                    }
                                }
                            },
                        )
                        camera.createCaptureSession(sessionConfig)
                    } catch (_: CameraAccessException) {
                        camera.close()
                        device = null
                    } catch (_: IllegalStateException) {
                        camera.close()
                        device = null
                    }
                }
                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    device = null
                }
                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    device = null
                    if (!done) {
                        mainHandler.post { finish() }
                    }
                }
            }, camHandler)
        } catch (_: SecurityException) {
            permissionPanel.visibility = View.VISIBLE
            scanBottomBar.visibility = View.GONE
        }
    }

    private fun scanFrame(image: Image) {
        val y = image.planes[0]
        val w = image.width
        val h = image.height
        val lum = luminance(y.buffer, y.rowStride, y.pixelStride, w, h)
        val text = decode(lum, w, h) ?: return
        if (!text.startsWith("krapy://pair")) {
            runOnUiThread {
                if (!done) {
                    hintText.text = getString(R.string.scan_not_krapy)
                    mainHandler.postDelayed({
                        if (!done) hintText.text = getString(R.string.scan_hint)
                    }, 2500)
                }
            }
            return
        }
        try {
            Pairing.parse(text)
        } catch (_: PairingException) {
            runOnUiThread {
                if (!done) {
                    hintText.text = getString(R.string.scan_not_krapy)
                    mainHandler.postDelayed({
                        if (!done) hintText.text = getString(R.string.scan_hint)
                    }, 2500)
                }
            }
            return
        }
        runOnUiThread {
            if (done) return@runOnUiThread
            succeed(text)
        }
    }

    private fun closeCamera() {
        session?.close()
        session = null
        device?.close()
        device = null
        reader?.close()
        reader = null
        previewSurface?.release()
        previewSurface = null
        camThread?.quitSafely()
        camThread = null
        camHandler = null
    }

    private fun closest(sizes: Array<Size>?, tw: Int, th: Int): Size {
        val list = sizes?.toList().orEmpty()
        if (list.isEmpty()) return Size(tw, th)
        return list.minBy { abs(it.width - tw) + abs(it.height - th) }
    }

    private fun pickPreview(sizes: Array<Size>, target: Size): Size {
        val ratio = target.width.toFloat() / target.height
        val near = sizes.filter { abs(it.width.toFloat() / it.height - ratio) < 0.03f }
        val pool = if (near.isNotEmpty()) near else sizes.toList()
        return pool.minBy { it.width * it.height }
    }

    private fun applyWindowInsets(top: View, bottom: View) {
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener { _, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                val cutout = insets.getInsets(WindowInsets.Type.displayCutout())
                val ime = insets.getInsets(WindowInsets.Type.ime())
                val bottomInset = maxOf(bars.bottom, ime.bottom)
                top.setPadding(
                    dp(8) + maxOf(bars.left, cutout.left),
                    dp(8) + maxOf(bars.top, cutout.top),
                    dp(16) + maxOf(bars.right, cutout.right),
                    dp(8),
                )
                bottom.setPadding(
                    dp(16) + maxOf(bars.left, cutout.left),
                    bottom.paddingTop,
                    dp(16) + maxOf(bars.right, cutout.right),
                    dp(12) + bottomInset,
                )
                insets
            }
        } else {
            @Suppress("DEPRECATION")
            root.setOnApplyWindowInsetsListener { _, insets ->
                val sys = insets.systemWindowInsets
                top.setPadding(dp(8) + sys.left, dp(8) + sys.top, dp(16) + sys.right, dp(8))
                bottom.setPadding(dp(16) + sys.left, bottom.paddingTop, dp(16) + sys.right, dp(12) + sys.bottom)
                insets
            }
        }
        root.requestApplyInsets()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun accentColor(): Int = getColor(R.color.accent)

    private fun primaryButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            minHeight = dp(48)
            setTextColor(getColor(R.color.on_accent))
            background = GradientDrawable().apply {
                setColor(accentColor())
                cornerRadius = dp(12).toFloat()
            }
            stateListAnimator = null
            elevation = 0f
            setOnClickListener { onClick() }
        }

    private fun textButton(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(getColor(R.color.scan_paste_link))
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(20), dp(8), dp(20), dp(12))
            setOnClickListener { onClick() }
        }

    private class ViewfinderOverlay(context: Context) : View(context) {
        private val dimPaint = Paint().apply { color = context.getColor(R.color.scan_overlay) }
        private val strokePaint = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f * context.resources.displayMetrics.density
            color = 0xFFFFFFFF.toInt()
            isAntiAlias = true
        }
        private val clearPaint = Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            isAntiAlias = true
        }
        private val frame = RectF()

        init {
            setLayerType(LAYER_TYPE_SOFTWARE, null)
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val size = min(w, h) * 0.62f
            val left = (w - size) / 2f
            val top = h * 0.28f
            frame.set(left, top, left + size, top + size)
            val radius = 24f * resources.displayMetrics.density
            canvas.drawRect(0f, 0f, w, h, dimPaint)
            canvas.drawRoundRect(frame, radius, radius, clearPaint)
            canvas.drawRoundRect(frame, radius, radius, strokePaint)
        }
    }

    companion object {
        private const val REQ_PERM = 2
    }
}