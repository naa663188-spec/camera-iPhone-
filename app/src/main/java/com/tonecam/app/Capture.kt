package com.tonecam.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream

fun MainActivity.onShutter() {
    if (videoMode) {
        toggleRecord()
        return
    }
    if (nightOn) captureNight() else capture()
}

fun MainActivity.capture() {
    val ic = imageCapture ?: return
    if (busy) return
    val lk = look
    val hdr = hdrOn
    val rt = ratio
    val front = !lensBack

    var jobRef: LiveJob? = null
    if (liveOn) {
        busy = true
        shutterView.alpha = 0.5f
        val pre = synchronized(lock) { ArrayList(ring) }
        val j = LiveJob(pre, rt, lk, hdr) { done -> work.execute { finishJob(done) } }
        synchronized(lock) { job = j }
        jobRef = j
    }
    val liveJob = jobRef

    shutterView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)

    if (liveJob != null) {
        uiHandler.postDelayed({
            liveJob.postDone = true
            liveJob.tryFinish()
        }, 3500L)
    }

    ic.takePicture(io, object : ImageCapture.OnImageCapturedCallback() {
        override fun onCaptureSuccess(image: ImageProxy) {
            try {
                val rot = image.imageInfo.rotationDegrees
                val raw = image.toBitmap()
                image.close()
                val out = MediaUtil.prepare(raw, rot, front, rt)
                ToneEngine.apply(out, lk, hdr, true)
                deliver(out, liveJob)
            } catch (e: Exception) {
                fail(e)
            }
        }

        override fun onError(e: ImageCaptureException) {
            fail(e)
        }
    })
}

/** Mode Malam: 4 jepretan ditumpuk lalu bayangan diangkat. Pegang HP stabil. */
fun MainActivity.captureNight() {
    val ic = imageCapture ?: return
    if (busy) return
    busy = true
    shutterView.alpha = 0.5f
    shutterView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    val lk = look
    val rt = ratio
    val front = !lensBack
    val total = 4
    var acc: Bitmap? = null

    fun shoot(n: Int) {
        ic.takePicture(io, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try {
                    val rot = image.imageInfo.rotationDegrees
                    val raw = image.toBitmap()
                    image.close()
                    val frame = MediaUtil.prepare(raw, rot, front, rt)
                    val a = acc
                    if (a == null) {
                        acc = frame
                    } else {
                        val pt = Paint()
                        pt.alpha = 255 / (n + 1)
                        Canvas(a).drawBitmap(frame, 0f, 0f, pt)
                        frame.recycle()
                    }
                    if (n + 1 < total) {
                        shoot(n + 1)
                        return
                    }
                    val out = acc!!
                    ToneEngine.apply(out, lk, true, true, true)
                    deliver(out, null)
                } catch (e: Exception) {
                    fail(e)
                }
            }

            override fun onError(e: ImageCaptureException) {
                fail(e)
            }
        })
    }
    shoot(0)
}

fun MainActivity.deliver(out: Bitmap, jobRef: LiveJob?) {
    val baos = ByteArrayOutputStream()
    out.compress(Bitmap.CompressFormat.JPEG, 96, baos)
    val bytes = baos.toByteArray()
    val th = Bitmap.createScaledBitmap(out, 160, 160 * out.height / out.width, true)
    out.recycle()
    runOnUiThread { thumb.setImageBitmap(th) }
    if (jobRef != null) {
        jobRef.jpeg = bytes
        jobRef.tryFinish()
    } else {
        val uri = MediaUtil.saveJpeg(this, bytes)
        busy = false
        runOnUiThread {
            lastUri = uri
            shutterView.alpha = 1f
        }
    }
}

fun MainActivity.fail(e: Exception) {
    synchronized(lock) { job = null }
    busy = false
    runOnUiThread {
        shutterView.alpha = 1f
        Toast.makeText(this, "Gagal: " + e.message, Toast.LENGTH_LONG).show()
    }
}
