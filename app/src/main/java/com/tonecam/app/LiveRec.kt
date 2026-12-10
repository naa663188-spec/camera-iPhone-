package com.tonecam.app

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.MediaStore
import android.view.View
import android.widget.Toast
import androidx.camera.core.ImageProxy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ───────── Foto Live: kumpulkan frame ─────────
fun MainActivity.handleFrame(image: ImageProxy) {
    try {
        val ms = image.imageInfo.timestamp / 1000000L
        if (ms - lastFrameMs < 60L) return
        lastFrameMs = ms
        val frame = MediaUtil.liveFrame(image, !lensBack)
        var finished: LiveJob? = null
        synchronized(lock) {
            val j = job
            if (j != null && !j.postDone) {
                j.post.add(frame)
                if (j.post.size >= POST_FRAMES) {
                    j.postDone = true
                    finished = j
                }
            } else {
                ring.add(frame)
                while (ring.size > PRE_FRAMES) ring.removeAt(0)
            }
            Unit
        }
        finished?.tryFinish()
    } catch (e: Exception) {
    } finally {
        image.close()
    }
}

// ───────── Foto Live: encode & simpan ─────────
fun MainActivity.finishJob(j: LiveJob) {
    try {
        val frames = ArrayList<android.graphics.Bitmap>()
        frames.addAll(j.pre)
        frames.addAll(j.post)
        val mp4 = File(cacheDir, "live_last.mp4")
        if (mp4.exists()) mp4.delete()
        val ok = frames.size >= 6 && LiveVideo.encode(frames, j.rt, j.lk, j.hdr, mp4)
        val jpeg = j.jpeg ?: return
        val bytes = if (ok) {
            LiveVideo.motionJpeg(jpeg, mp4.readBytes(), j.pre.size * 1000000L / LIVE_FPS)
        } else {
            jpeg
        }
        val uri = MediaUtil.saveJpeg(this, bytes)
        runOnUiThread {
            lastUri = uri
            val msg = if (ok) "Foto Live tersimpan" else "Foto tersimpan"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
    } catch (e: Exception) {
        runOnUiThread {
            Toast.makeText(this, "Gagal simpan: " + e.message, Toast.LENGTH_LONG).show()
        }
    } finally {
        synchronized(lock) { job = null }
        busy = false
        runOnUiThread { shutterView.alpha = 1f }
    }
}

// ───────── Video ─────────
fun MainActivity.toggleRecord() {
    val r = recording
    if (r != null) {
        r.stop()
        return
    }
    startRecording()
}

fun MainActivity.startRecording() {
    val vc = videoCapture ?: return
    val name = "TONECAM_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
    val cv = ContentValues()
    cv.put(MediaStore.Video.Media.DISPLAY_NAME, name)
    cv.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
    cv.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/ToneCam")
    val opts = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        .setContentValues(cv).build()
    var pending = vc.output.prepareRecording(this, opts)
    val hasAudio = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    if (hasAudio) {
        pending = pending.withAudioEnabled()
    }
    recording = pending.start(ContextCompat.getMainExecutor(this)) { ev ->
        if (ev is VideoRecordEvent.Finalize) {
            recording = null
            uiHandler.removeCallbacks(tick)
            timerView.visibility = View.GONE
            refreshShutter()
            val msg = if (ev.hasError()) "Rekaman gagal" else "Video tersimpan"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
    }
    recStartMs = SystemClock.elapsedRealtime()
    timerView.visibility = View.VISIBLE
    uiHandler.post(tick)
    refreshShutter()
}

// ───────── Putar Foto Live ─────────
fun MainActivity.playLive() {
    val f = File(cacheDir, "live_last.mp4")
    if (!f.exists()) {
        Toast.makeText(this, "Belum ada Foto Live", Toast.LENGTH_SHORT).show()
        return
    }
    overlay.visibility = View.VISIBLE
    videoView.setVideoPath(f.absolutePath)
    videoView.setOnPreparedListener { it.start() }
    videoView.setOnCompletionListener { stopLive() }
}

fun MainActivity.stopLive() {
    videoView.stopPlayback()
    overlay.visibility = View.GONE
}
