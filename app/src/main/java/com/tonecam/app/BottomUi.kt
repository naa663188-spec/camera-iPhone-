package com.tonecam.app

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.camera.core.ImageCapture

fun MainActivity.buildBottomPanel() {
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

    // Pilihan tone
    styleRow = LinearLayout(this)
    styleRow.gravity = Gravity.CENTER
    for (lk in Look.values()) {
        val t = label(lk.label, 13f)
        t.tag = lk
        t.setOnClickListener {
            look = lk
            refreshStyleChips()
            applyPreviewFilter()
        }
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

    // Thumbnail
    thumb = ImageView(this)
    thumb.scaleType = ImageView.ScaleType.CENTER_CROP
    val thumbBg = GradientDrawable()
    thumbBg.shape = GradientDrawable.RECTANGLE
    thumbBg.cornerRadius = dp(8).toFloat()
    thumbBg.setColor(0xFF2C2C2E.toInt())
    thumb.background = thumbBg
    thumb.setOnClickListener {
        val u = lastUri
        if (u != null) {
            val i = android.content.Intent(android.content.Intent.ACTION_VIEW)
            i.setDataAndType(u, "image/jpeg")
            i.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(i)
        }
    }
    thumb.setOnLongClickListener { playLive(); true }

    // Tombol rana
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
        if (recording == null) {
            lensBack = !lensBack
            bindCamera()
        }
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
}

fun MainActivity.refreshStyleChips() {
    for (i in 0 until styleRow.childCount) {
        val t = styleRow.getChildAt(i) as TextView
        t.setTextColor(if (t.tag == look) 0xFFFFD60A.toInt() else 0xFFAAAAAA.toInt())
    }
}

fun MainActivity.refreshZoomChips() {
    for (i in 0 until zoomRow.childCount) {
        val t = zoomRow.getChildAt(i) as TextView
        val sel = (t.tag as Float) == zoomSel
        t.setTextColor(if (sel) 0xFFFFD60A.toInt() else Color.WHITE)
    }
}

fun MainActivity.refreshModeUi() {
    for (i in 0 until modeRow.childCount) {
        val t = modeRow.getChildAt(i) as TextView
        val sel = (t.tag as Boolean) == videoMode
        t.setTextColor(if (sel) 0xFFFFD60A.toInt() else 0xFFAAAAAA.toInt())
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

fun MainActivity.refreshTopBar() {
    flashBtn.text = when (flashMode) {
        ImageCapture.FLASH_MODE_ON -> "⚡ On"
        ImageCapture.FLASH_MODE_OFF -> "⚡ Off"
        else -> "⚡ Auto"
    }
    val flashColor = if (flashMode == ImageCapture.FLASH_MODE_OFF) 0xFFAAAAAA.toInt() else 0xFFFFD60A.toInt()
    flashBtn.setTextColor(flashColor)
    liveBtn.text = if (liveOn) "◎ LIVE" else "◎ Off"
    liveBtn.setTextColor(if (liveOn) 0xFFFFD60A.toInt() else Color.WHITE)
    hdrBtn.text = if (hdrOn) "HDR On" else "HDR Off"
    hdrBtn.setTextColor(if (hdrOn) 0xFFFFD60A.toInt() else Color.WHITE)
    nightBtn.setTextColor(if (nightOn) 0xFFFFD60A.toInt() else Color.WHITE)
    evBtn.setTextColor(if (evIndex != 0) 0xFFFFD60A.toInt() else Color.WHITE)
    ratioBtn.text = ratio.label
}

fun MainActivity.refreshShutter() {
    val g = GradientDrawable()
    g.shape = GradientDrawable.OVAL
    g.setColor(if (videoMode) 0xFFFF3B30.toInt() else Color.WHITE)
    innerShutter.background = g
    val s = if (recording != null) 0.55f else 1f
    innerShutter.scaleX = s
    innerShutter.scaleY = s
    shutterView.alpha = if (busy) 0.5f else 1f
}
