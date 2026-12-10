package com.tonecam.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.View
import android.widget.Toast
import androidx.camera.core.ImageCapture
import androidx.core.content.ContextCompat
import java.util.Locale

fun MainActivity.cycleFlash() {
    flashMode = when (flashMode) {
        ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
        ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_OFF
        else -> ImageCapture.FLASH_MODE_AUTO
    }
    imageCapture?.flashMode = flashMode
    refreshTopBar()
}

fun MainActivity.toggleHdr() {
    hdrOn = !hdrOn
    refreshTopBar()
    bindCamera()
}

fun MainActivity.toggleLive() {
    liveOn = !liveOn
    if (liveOn) nightOn = false
    refreshTopBar()
    bindCamera()
}

fun MainActivity.toggleNight() {
    nightOn = !nightOn
    if (nightOn) liveOn = false
    refreshTopBar()
    bindCamera()
}

fun MainActivity.cycleRatio() {
    ratio = Ratio.values()[(ratio.ordinal + 1) % Ratio.values().size]
    refreshTopBar()
    applyRatioLayout()
}

fun MainActivity.toggleVideoQuality() {
    if (recording != null) return
    hdVideo = !hdVideo
    refreshModeUi()
    bindCamera()
}

fun MainActivity.setVideoMode(v: Boolean) {
    if (v == videoMode) return
    recording?.stop()
    videoMode = v
    val noAudio = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
        PackageManager.PERMISSION_GRANTED
    if (v && noAudio) audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
    refreshModeUi()
    refreshShutter()
    applyRatioLayout()
    bindCamera()
}

fun MainActivity.setZoomLevel(z: Float) {
    val max = camera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: z
    val zz = if (z > max) max else z
    zoomSel = z
    camera?.cameraControl?.setZoomRatio(zz)
    refreshZoomChips()
}

// ───────── Kecerahan ─────────
fun MainActivity.toggleEvBar() {
    if (!evSupported) {
        Toast.makeText(this, "Kecerahan tidak didukung kamera ini", Toast.LENGTH_SHORT).show()
        return
    }
    evRow.visibility = if (evRow.visibility == View.VISIBLE) View.GONE else View.VISIBLE
}

fun MainActivity.applyEv(index: Int) {
    evIndex = index
    camera?.cameraControl?.setExposureCompensationIndex(index)
    updateEvLabel()
    refreshTopBar()
}

fun MainActivity.resetEv() {
    if (!evSupported) return
    evSeek.progress = -evLower
    applyEv(0)
}

fun MainActivity.updateEvLabel() {
    val v = evIndex * evStep
    val sign = if (v > 0f) "+" else ""
    evLabel.text = "☀ " + sign + String.format(Locale.US, "%.1f", v)
}

fun MainActivity.setupExposure() {
    val st = camera?.cameraInfo?.exposureState
    if (st != null && st.isExposureCompensationSupported) {
        evLower = st.exposureCompensationRange.lower
        evUpper = st.exposureCompensationRange.upper
        evStep = st.exposureCompensationStep.toFloat()
        evSeek.max = evUpper - evLower
        evSeek.progress = -evLower
        evSupported = true
    } else {
        evSupported = false
        evRow.visibility = View.GONE
    }
    evIndex = 0
    updateEvLabel()
    refreshTopBar()
}

// ───────── Filter preview ─────────
fun previewMatrix(lk: Look): ColorMatrix {
    val m = ColorMatrix()
    m.setSaturation(lk.sat + 0.08f)
    val c = 1f + lk.contrast * 0.30f
    val t = 128f * (1f - c) - 3f
    m.postConcat(ColorMatrix(floatArrayOf(
        c, 0f, 0f, 0f, t,
        0f, c, 0f, 0f, t,
        0f, 0f, c, 0f, t,
        0f, 0f, 0f, 1f, 0f
    )))
    m.postConcat(ColorMatrix(floatArrayOf(
        lk.warmR, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, lk.warmB, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )))
    return m
}

fun MainActivity.applyPreviewFilter() {
    try {
        if (videoMode) {
            previewView.setLayerType(View.LAYER_TYPE_NONE, null)
            return
        }
        val paint = Paint()
        paint.colorFilter = ColorMatrixColorFilter(previewMatrix(look))
        previewView.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
    } catch (e: Exception) { }
}
