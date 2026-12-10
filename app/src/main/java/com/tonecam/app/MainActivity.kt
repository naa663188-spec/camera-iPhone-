package com.tonecam.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Size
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
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    // Target sekitar 24 MP. Kalau HP tidak menyediakan, CameraX pilih resolusi terdekat.
    val targetSize = Size(5712, 4284)

    lateinit var root: FrameLayout
    lateinit var previewView: PreviewView
    lateinit var topBar: LinearLayout
    lateinit var bottomPanel: LinearLayout
    lateinit var flashBtn: TextView
    lateinit var liveBtn: TextView
    lateinit var hdrBtn: TextView
    lateinit var nightBtn: TextView
    lateinit var evBtn: TextView
    lateinit var ratioBtn: TextView
    lateinit var qualBtn: TextView
    lateinit var thumb: ImageView
    lateinit var styleRow: LinearLayout
    lateinit var styleScroll: HorizontalScrollView
    lateinit var zoomRow: LinearLayout
    lateinit var modeRow: LinearLayout
    lateinit var evRow: LinearLayout
    lateinit var evLabel: TextView
    lateinit var evSeek: SeekBar
    lateinit var shutterView: FrameLayout
    lateinit var innerShutter: View
    lateinit var focusRing: View
    lateinit var timerView: TextView
    lateinit var overlay: FrameLayout
    lateinit var videoView: VideoView

    var provider: ProcessCameraProvider? = null
    var extMgr: ExtensionsManager? = null
    var camera: Camera? = null
    var imageCapture: ImageCapture? = null
    var videoCapture: VideoCapture<Recorder>? = null
    var recording: Recording? = null

    var lensBack = true
    var flashMode = ImageCapture.FLASH_MODE_AUTO
    var hdrOn = true
    var liveOn = true
    var nightOn = false
    var videoMode = false
    var hdVideo = false
    var ratio = Ratio.R34
    var look = Look.STANDARD
    var zoomSel = 1f
    var topInset = 0
    var lastUri: Uri? = null
    var recStartMs = 0L

    var evSupported = false
    var evLower = 0
    var evUpper = 0
    var evStep = 0f
    var evIndex = 0

    val io = Executors.newSingleThreadExecutor()
    val work = Executors.newSingleThreadExecutor()
    val liveExec = Executors.newSingleThreadExecutor()
    val lock = Any()
    val ring = ArrayList<Bitmap>()
    var job: LiveJob? = null
    var lastFrameMs = 0L
    val uiHandler = Handler(Looper.getMainLooper())

    @Volatile
    var busy = false

    val analyzer = ImageAnalysis.Analyzer { image -> handleFrame(image) }

    val tick = object : Runnable {
        override fun run() {
            val s = (SystemClock.elapsedRealtime() - recStartMs) / 1000
            timerView.text = String.format(Locale.US, "● %02d:%02d", s / 60, s % 60)
            uiHandler.postDelayed(this, 500)
        }
    }

    val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) {
                startCamera()
            } else {
                Toast.makeText(this, "Izin kamera diperlukan", Toast.LENGTH_LONG).show()
                finish()
            }
        }

    val audioLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
        buildUi()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }
}      
