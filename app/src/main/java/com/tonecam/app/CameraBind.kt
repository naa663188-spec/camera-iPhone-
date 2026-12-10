package com.tonecam.app

import android.util.Size
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.core.content.ContextCompat

fun MainActivity.startCamera() {
    val f = ProcessCameraProvider.getInstance(this)
    f.addListener({
        val p = f.get()
        provider = p
        val ef = ExtensionsManager.getInstanceAsync(this, p)
        ef.addListener({
            extMgr = try { ef.get() } catch (e: Exception) { null }
            bindCamera()
        }, ContextCompat.getMainExecutor(this))
    }, ContextCompat.getMainExecutor(this))
}

fun MainActivity.buildAnalysis(): ImageAnalysis {
    val sel = ResolutionSelector.Builder()
        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        .setResolutionStrategy(
            ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
        ).build()
    val a = ImageAnalysis.Builder()
        .setResolutionSelector(sel)
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
        .build()
    a.setAnalyzer(liveExec, analyzer)
    return a
}

fun MainActivity.bindCamera() {
    val p = provider ?: return
    p.unbindAll()
    recording = null
    synchronized(lock) { ring.clear() }
    zoomSel = 1f
    refreshZoomChips()

    var selector = if (lensBack) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
    val em = extMgr
    if (!videoMode && hdrOn && !liveOn && !nightOn && em != null &&
        em.isExtensionAvailable(selector, ExtensionMode.HDR)
    ) {
        selector = em.getExtensionEnabledCameraSelector(selector, ExtensionMode.HDR)
    }

    val previewStrategy = if (videoMode) {
        AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
    } else {
        AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
    }
    val preview = Preview.Builder()
        .setResolutionSelector(
            ResolutionSelector.Builder().setAspectRatioStrategy(previewStrategy).build()
        ).build()
    preview.setSurfaceProvider(previewView.surfaceProvider)

    try {
        if (videoMode) {
            val q = if (hdVideo) Quality.HD else Quality.FHD
            val recorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(q, FallbackStrategy.lowerQualityOrHigherThan(q)))
                .build()
            val vc = VideoCapture.withOutput(recorder)
            camera = p.bindToLifecycle(this, selector, preview, vc)
            videoCapture = vc
            imageCapture = null
        } else {
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setFlashMode(flashMode)
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                        .setResolutionStrategy(
                            ResolutionStrategy(targetSize, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                        ).build()
                ).build()
            val analysis: ImageAnalysis? = if (liveOn) buildAnalysis() else null
            camera = if (analysis != null) {
                p.bindToLifecycle(this, selector, preview, capture, analysis)
            } else {
                p.bindToLifecycle(this, selector, preview, capture)
            }
            imageCapture = capture
            videoCapture = null
        }
        applyPreviewFilter()
        setupExposure()
        refreshShutter()
    } catch (e: Exception) {
        if (!videoMode && liveOn) {
            liveOn = false
            refreshTopBar()
            Toast.makeText(this, "Foto Live tidak didukung, dimatikan", Toast.LENGTH_LONG).show()
            bindCamera()
        } else {
            Toast.makeText(this, "Gagal membuka kamera: " + e.message, Toast.LENGTH_LONG).show()
        }
    }
}
