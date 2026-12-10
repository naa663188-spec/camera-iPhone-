package com.tonecam.app

import android.Manifest
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Size
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

enum class Ratio(val label: String, val w: Int, val h: Int) {
    R34("3:4", 3, 4), R916("9:16", 9, 16), R11("1:1", 1, 1)
}

class MainActivity : AppCompatActivity() {

    companion object {
        const val LIVE_W = 540
        const val LIVE_H = 720
        const val LIVE_FPS = 15
        const val PRE_FRAMES = 22
        const val POST_FRAMES = 22
    }

    private val targetSize = Size(5712, 4284)

    private lateinit var root: FrameLayout
    private lateinit var previewView: PreviewView
    private lateinit var topBar: LinearLayout
    private lateinit var bottomPanel: LinearLayout
    private lateinit var flashBtn: TextView
    private lateinit var liveBtn: TextView
    private lateinit var hdrBtn: TextView
    private lateinit var nightBtn: TextView
    private lateinit var evBtn: TextView
    private lateinit var ratioBtn: TextView
    private lateinit var qualBtn: TextView
    private lateinit var thumb: ImageView
    private lateinit var styleRow: LinearLayout
    private lateinit var styleScroll: HorizontalScrollView
    private lateinit var zoomRow: LinearLayout
    private lateinit var modeRow: LinearLayout
    private lateinit var evRow: LinearLayout
    private lateinit var evLabel: TextView
    private lateinit var evSeek: SeekBar
    private lateinit var shutterView: FrameLayout
    private lateinit var innerShutter: View
    private lateinit var focusRing: View
    private lateinit var timerView: TextView
    private lateinit var overlay: FrameLayout
    private lateinit var videoView: VideoView

    private var provider: ProcessCameraProvider? = null
    private var extMgr: ExtensionsManager? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null

    private var lensBack = true
    private var flashMode = ImageCapture.FLASH_MODE_AUTO
    private var hdrOn = true
    private var liveOn = true
    private var nightOn = false
    private var videoMode = false
    private var hdVideo = false
    private var ratio = Ratio.R34
    private var look = Look.STANDARD
    private var zoomSel = 1f
    private var topInset = 0
    private var lastUri: Uri? = null
    private var recStartMs = 0L

    private var evSupported = false
    private var evLower = 0
    private var evUpper = 0
    private var evStep = 0f
    private var evIndex = 0

    private val io = Executors.newSingleThreadExecutor()
    private val work = Executors.newSingleThreadExecutor()
    private val liveExec = Executors.newSingleThreadExecutor()
    private val lock = Any()
    private val ring = ArrayList<Bitmap>()
    private var job: LiveJob? = null
    private var lastFrameMs = 0L
    private val uiHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var busy = false

    private val analyzer = ImageAnalysis.Analyzer { image -> handleFrame(image) }

    private val tick = object : Runnable {
        override fun run() {
            val s = (SystemClock.elapsedRealtime() - recStartMs) / 1000
            timerView.text = String.format(Locale.US, "● %02d:%02d", s / 60, s % 60)
            uiHandler.postDelayed(this, 500)
        }
    }

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) startCamera() else {
                Toast.makeText(this, "Izin kamera diperlukan", Toast.LENGTH_LONG).show()
                finish()
            }
        }

    private val audioLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
        buildUi()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) startCamera() else permLauncher.launch(Manifest.permission.CAMERA)
    }

    // ───────────────────────── UI ─────────────────────────
    private fun label(text: String, size: Float = 15f, color: Int = Color.WHITE, pad: Int = 14): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(pad), dp(8), dp(pad), dp(8))
        return t
    }

    private fun circleBg(color: Int): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(color)
        return g
    }

    private fun buildUi() {
        root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        previewView = PreviewView(this)
        previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        previewView.scaleType = PreviewView.ScaleType.FILL_CENTER
        root.addView(previewView)

        focusRing = View(this)
        val ringBg = GradientDrawable()
        ringBg.setColor(Color.TRANSPARENT)
        ringBg.setStroke(dp(2), 0xFFFFD60A.toInt())
        focusRing.background = ringBg
        focusRing.alpha = 0f
        root.addView(focusRing, FrameLayout.LayoutParams(dp(72), dp(72)))

        timerView = label("● 00:00", 14f, 0xFFFF3B30.toInt(), 10)
        timerView.visibility = View.GONE
        val tlp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        tlp.topMargin = dp(96)
        root.addView(timerView, tlp)

        // Top bar
        flashBtn = label("⚡ Auto", 13f, Color.WHITE, 2)
        flashBtn.setOnClickListener { cycleFlash() }
        liveBtn = label("◎ LIVE", 13f, Color.WHITE, 2)
        liveBtn.setOnClickListener { toggleLive() }
        hdrBtn = label("HDR", 13f, Color.WHITE, 2)
        hdrBtn.setOnClickListener { toggleHdr() }
        nightBtn = label("☾", 16f, Color.WHITE, 2)
        nightBtn.setOnClickListener { toggleNight() }
        evBtn = label("☀", 18f, Color.WHITE, 2)
        evBtn.setOnClickListener { toggleEvBar() }
        evBtn.setOnLongClickListener { resetEv(); true }
        ratioBtn = label(ratio.label, 13f, Color.WHITE, 2)
        ratioBtn.setOnClickListener { cycleRatio() }
        qualBtn = label("1080p", 13f, Color.WHITE, 2)
        qualBtn.setOnClickListener { toggleVideoQuality() }

        topBar = LinearLayout(this)
        topBar.orientation = LinearLayout.HORIZONTAL
        topBar.gravity = Gravity.CENTER
        topBar.setBackgroundColor(Color.BLACK)
        topBar.addView(flashBtn, LinearLayout.LayoutParams(0, -2, 1.2f))
        topBar.addView(liveBtn, LinearLayout.LayoutParams(0, -2, 1.2f))
        topBar.addView(hdrBtn, LinearLayout.LayoutParams(0, -2, 1.2f))
        topBar.addView(nightBtn, LinearLayout.LayoutParams(0, -2, 0.8f))
        topBar.addView(evBtn, LinearLayout.LayoutParams(0, -2, 0.8f))
        topBar.addView(ratioBtn, LinearLayout.LayoutParams(0, -2, 1f))
        topBar.addView(qualBtn, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(topBar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        // Kecerahan
        evLabel = label("☀ 0.0", 13f, 0xFFFFD60A.toInt(), 8)
        evSeek = SeekBar(this)
        evSeek.progressTintList = ColorStateList.valueOf(0xFFFFD60A.toInt())
        evSeek.thumbTintList = ColorStateList.valueOf(0xFFFFD60A.toInt())
        evSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) applyEv(progress + evLower)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        evRow = LinearLayout(this)
        evRow.orientation = LinearLayout.HORIZONTAL
        evRow.gravity = Gravity.CENTER_VERTICAL
        evRow.setPadding(dp(16), 0, dp(16), 0)
        evRow.visibility = View.GONE
        evRow.addView(evLabel)
        evRow.addView(evSeek, LinearLayout.LayoutParams(0, -2, 1f))

        // Zoom
        zoomRow = LinearLayout(this)
        zoomRow.gravity = Gravity.CENTER
        for (z in listOf(1f, 2f, 5f, 10f)) {
            val t = label(z.toInt().toString() + "×", 14f)
            t.tag = z
            t.setOnClickListener { setZoomLevel(z) }
            zoomRow.addView(t)
        }

        // Tone
        styleRow = LinearLayout(this)
        styleRow.gravity = Gravity.CENTER
        for (lk in Look.values()) {
            val t = label(lk.label, 13f)
            t.tag = lk
            t.setOnClickListener { look = lk; refreshStyleChips(); applyPreviewFilter() }
            styleRow.addView(t)
        }
        styleScroll = HorizontalScrollView(this)
        styleScroll.isHorizontalScrollBarEnabled = false
        styleScroll.addView(styleRow)

        // Mode FOTO / VIDEO
        modeRow = LinearLayout(this)
        modeRow.gravity = Gravity.CENTER
        val mPhoto = label("FOTO", 13f)
        mPhoto.tag = false
        mPhoto.setOnClickListener { setVideoMode(false) }
        val mVideo = label("VIDEO", 13f)
        mVideo.tag = true
        mVideo.setOnClickListener { setVideoMode(true) }
        modeRow.addView(mPhoto)
        modeRow.addView(mVideo)

        thumb = ImageView(this)
        thumb.scaleType = ImageView.ScaleType.CENTER_CROP
        val thumbBg = GradientDrawable()
        thumbBg.shape = GradientDrawable.RECTANGLE
        thumbBg.cornerRadius = dp(8).toFloat()
        thumbBg.setColor(0xFF2C2C2E.toInt())
        thumb.background = thumbBg
        thumb.setOnClickListener {
            lastUri?.let {
                val i = Intent(Intent.ACTION_VIEW)
                i.setDataAndType(it, "image/jpeg")
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(i)
            }
        }
        thumb.setOnLongClickListener { playLive(); true }

        shutterView = FrameLayout(this)
        val ringView = View(this)
        val ringShape = GradientDrawable()
        ringShape.shape = GradientDrawable.OVAL
        ringShape.setColor(Color.TRANSPARENT)
        ringShape.setStroke(dp(4), Color.WHITE)
        ringView.background = ringShape
        innerShutter = View(this)
        shutterView.addView(ringView, FrameLayout.LayoutParams(dp(78), dp(78), Gravity.CENTER))
        shutterView.addView(innerShutter, FrameLayout.LayoutParams(dp(62), dp(62), Gravity.CENTER))
        shutterView.setOnClickListener { onShutter() }

        val flip = label("⟲", 28f)
        flip.background = circleBg(0xFF2C2C2E.toInt())
        flip.setOnClickListener {
            if (recording == null) { lensBack = !lensBack; bindCamera() }
        }

        val controls = LinearLayout(this)
        controls.orientation = LinearLayout.HORIZONTAL
        controls.gravity = Gravity.CENTER_VERTICAL
        val c1 = FrameLayout(this)
        c1.addView(thumb, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER))
        val c3 = FrameLayout(this)
        c3.addView(flip, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER))
        controls.addView(c1, LinearLayout.LayoutParams(0, dp(90), 1f))
        controls.addView(shutterView, LinearLayout.LayoutParams(0, dp(90), 1f))
        controls.addView(c3, LinearLayout.LayoutParams(0, dp(90), 1f))

        bottomPanel = LinearLayout(this)
        bottomPanel.orientation = LinearLayout.VERTICAL
        bottomPanel.addView(evRow, LinearLayout.LayoutParams(-1, -2))
        bottomPanel.addView(zoomRow, LinearLayout.LayoutParams(-1, -2))
        bottomPanel.addView(styleScroll, LinearLayout.LayoutParams(-1, -2))
        bottomPanel.addView(modeRow, LinearLayout.LayoutParams(-1, -2))
        bottomPanel.addView(controls, LinearLayout.LayoutParams(-1, -2))
        root.addView(bottomPanel, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        videoView = VideoView(this)
        overlay = FrameLayout(this)
        overlay.setBackgroundColor(Color.BLACK)
        overlay.visibility = View.GONE
        overlay.addView(videoView, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        overlay.setOnClickListener { stopLive() }
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))

        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topInset = bars.top
            topBar.setPadding(0, bars.top + dp(4), 0, dp(4))
            bottomPanel.setPadding(0, dp(6), 0, bars.bottom + dp(12))
            applyRatioLayout()
            insets
        }

        val scale = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                val cam = camera ?: return true
                val z = cam.cameraInfo.zoomState.value?.zoomRatio ?: 1f
                cam.cameraControl.setZoomRatio(z * d.scaleFactor)
                return true
            }
        })
        previewView.setOnTouchListener { v, e ->
            scale.onTouchEvent(e)
            if (e.action == MotionEvent.ACTION_UP && !scale.isInProgress && e.pointerCount == 1) {
                val p = previewView.meteringPointFactory.createPoint(e.x, e.y)
                camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(p).build())
                showFocus(e.x, e.y)
                v.performClick()
            }
            true
        }

        refreshStyleChips()
        refreshZoomChips()
        refreshTopBar()
        refreshModeUi()
        refreshShutter()
        applyRatioLayout()
    }

    private fun showFocus(x: Float, y: Float) {
        focusRing.x = x - dp(36)
        focusRing.y = previewView.top + y - dp(36)
        focusRing.scaleX = 1.4f
        focusRing.scaleY = 1.4f
        focusRing.alpha = 1f
        focusRing.animate().setStartDelay(0).scaleX(1f).scaleY(1f).setDuration(200)
            .withEndAction {
                focusRing.animate().setStartDelay(900).alpha(0f).setDuration(300).start()
            }.start()
    }

    private fun effectiveRatio(): Ratio = if (videoMode) Ratio.R916 else ratio

    private fun applyRatioLayout() {
        val r = effectiveRatio()
        val w = resources.displayMetrics.widthPixels
        val h = w * r.h / r.w
        val lp = FrameLayout.LayoutParams(w, h, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        val full = r == Ratio.R916
        lp.topMargin = if (full) 0 else topInset + dp(52)
        previewView.layoutParams = lp
        topBar.setBackgroundColor(if (full) 0x66000000 else Color.BLACK)
        bottomPanel.setBackgroundColor(if (full) 0x66000000 else Color.BLACK)
    }

    private fun refreshStyleChips() {
        for (i in 0 until styleRow.childCount) {
            val t = styleRow.getChildAt(i) as TextView
            t.setTextColor(if (t.tag == look) 0xFFFFD60A.toInt() else 0xFFAAAAAA.toInt())
        }
    }

    private fun refreshZoomChips() {
        for (i in 0 until zoomRow.childCount) {
            val t = zoomRow.getChildAt(i) as TextView
            val sel = (t.tag as Float) == zoomSel
            t.setTextColor(if (sel) 0xFFFFD60A.toInt() else Color.WHITE)
        }
    }

    private fun refreshModeUi() {
        for (i in 0 until modeRow.childCount) {
            val t = modeRow.getChildAt(i) as TextView
            t.setTextColor(if ((t.tag as Boolean) == videoMode) 0xFFFFD60A.toInt() else 0xFFAAAAAA.toInt())
        }
        val ph = if (videoMode) View.GONE else View.VISIBLE
        liveBtn.visibility = ph
        hdrBtn.visibility = ph
        nightBtn.visibility = ph
        ratioBtn.visibility = ph
        styleScroll.visibility = ph
        qualBtn.visibility = if (videoMode) View.VISIBLE else View.GONE
        qualBtn.text = if (hdVideo) "720p" else "1080p"
    }

    private fun refreshTopBar() {
        flashBtn.text = when (flashMode) {
            ImageCapture.FLASH_MODE_ON -> "⚡ On"
            ImageCapture.FLASH_MODE_OFF -> "⚡ Off"
            else -> "⚡ Auto"
        }
        flashBtn.setTextColor(if (flashMode == ImageCapture.FLASH_MODE_OFF) 0xFFAAAAAA.toInt() else 0xFFFFD60A.toInt())
        liveBtn.text = if (liveOn) "◎ LIVE" else "◎ Off"
        liveBtn.setTextColor(if (liveOn) 0xFFFFD60A.toInt() else Color.WHITE)
        hdrBtn.text = if (hdrOn) "HDR On" else "HDR Off"
        hdrBtn.setTextColor(if (hdrOn) 0xFFFFD60A.toInt() else Color.WHITE)
        nightBtn.setTextColor(if (nightOn) 0xFFFFD60A.toInt() else Color.WHITE)
        evBtn.setTextColor(if (evIndex != 0) 0xFFFFD60A.toInt() else Color.WHITE)
        ratioBtn.text = ratio.label
    }

    private fun refreshShutter() {
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(if (videoMode) 0xFFFF3B30.toInt() else Color.WHITE)
        innerShutter.background = g
        val s = if (recording != null) 0.55f else 1f
      
