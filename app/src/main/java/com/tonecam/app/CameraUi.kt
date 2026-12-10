package com.tonecam.app

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.VideoView
import androidx.camera.core.FocusMeteringAction
import androidx.camera.view.PreviewView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

fun MainActivity.label(text: String, size: Float = 15f, color: Int = Color.WHITE, pad: Int = 14): TextView {
    val t = TextView(this)
    t.text = text
    t.textSize = size
    t.setTextColor(color)
    t.gravity = Gravity.CENTER
    t.setPadding(dp(pad), dp(8), dp(pad), dp(8))
    return t
}

fun MainActivity.circleBg(color: Int): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.OVAL
    g.setColor(color)
    return g
}

fun MainActivity.buildUi() {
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

    buildBottomPanel()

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

fun MainActivity.showFocus(x: Float, y: Float) {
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

fun MainActivity.effectiveRatio(): Ratio = if (videoMode) Ratio.R916 else ratio

fun MainActivity.applyRatioLayout() {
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
