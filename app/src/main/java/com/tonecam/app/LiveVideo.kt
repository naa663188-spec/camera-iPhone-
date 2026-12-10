package com.tonecam.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.io.File

class LiveJob(
    val pre: List<Bitmap>,
    val rt: Ratio,
    val lk: Look,
    val hdr: Boolean,
    private val onReady: (LiveJob) -> Unit
) {
    val post = ArrayList<Bitmap>()

    @Volatile
    var jpeg: ByteArray? = null

    @Volatile
    var postDone = false

    private var fired = false

    @Synchronized
    fun tryFinish() {
        if (!fired && jpeg != null && postDone) {
            fired = true
            onReady(this)
        }
    }
}

object LiveVideo {

    fun encode(frames: List<Bitmap>, rt: Ratio, lk: Look, hdr: Boolean, file: File): Boolean {
        val ow = LIVE_W
        val oh = when (rt) {
            Ratio.R34 -> LIVE_H
            Ratio.R916 -> 960
            Ratio.R11 -> LIVE_W
        }
        val srcRect = when (rt) {
            Ratio.R34 -> Rect(0, 0, LIVE_W, LIVE_H)
            Ratio.R916 -> Rect(67, 0, 472, LIVE_H)
            Ratio.R11 -> Rect(0, 90, LIVE_W, 630)
        }
        val dstRect = Rect(0, 0, ow, oh)

        val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, ow, oh)
        fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, 5000000)
        fmt.setInteger(MediaFormat.KEY_FRAME_RATE, LIVE_FPS)
        fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var muxer: MediaMuxer? = null
        var started = false
        try {
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()
            val mux = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux

            var track = -1
            var baseUs = -1L
            val info = MediaCodec.BufferInfo()

            fun drain(end: Boolean) {
                var tries = 0
                while (true) {
                    val idx = codec.dequeueOutputBuffer(info, 10000)
                    if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!end) return
                        tries++
                        if (tries > 300) return
                    } else if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        track = mux.addTrack(codec.outputFormat)
                        mux.start()
                        started = true
                    } else if (idx >= 0) {
                        val buf = codec.getOutputBuffer(idx)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0
                        if (buf != null && info.size > 0 && started) {
                            if (baseUs < 0) baseUs = info.presentationTimeUs
                            info.presentationTimeUs = info.presentationTimeUs - baseUs
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            mux.writeSampleData(track, buf, info)
                        }
                        codec.releaseOutputBuffer(idx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                    }
                }
            }

            val work1 = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
            val wc = Canvas(work1)
            val fp = Paint(Paint.FILTER_BITMAP_FLAG)
            val interval = 1000L / LIVE_FPS
            for (f in frames) {
                val t0 = SystemClock.elapsedRealtime()
                wc.drawBitmap(f, srcRect, dstRect, fp)
                ToneEngine.apply(work1, lk, hdr, false)
                val c = surface.lockCanvas(null)
                c.drawBitmap(work1, 0f, 0f, null)
                surface.unlockCanvasAndPost(c)
                drain(false)
                val left = interval - (SystemClock.elapsedRealtime() - t0)
                if (left > 0) Thread.sleep(left)
            }
            codec.signalEndOfInputStream()
            drain(true)
            work1.recycle()
            surface.release()
            return started
        } catch (e: Exception) {
            return false
        } finally {
            try { codec.stop() } catch (e: Exception) { }
            try { codec.release() } catch (e: Exception) { }
            try { if (started) muxer?.stop() } catch (e: Exception) { }
            try { muxer?.release() } catch (e: Exception) { }
        }
    }

    /** JPEG + video MP4 jadi satu file Motion Photo (format MicroVideo, dikenali Google Foto). */
    fun motionJpeg(jpeg: ByteArray, video: ByteArray, presentationUs: Long): ByteArray {
        val xmp = "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">" +
            "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
            "<rdf:Description rdf:about=\"\" xmlns:GCamera=\"http://ns.google.com/photos/1.0/camera/\" " +
            "GCamera:MicroVideo=\"1\" GCamera:MicroVideoVersion=\"1\" " +
            "GCamera:MicroVideoOffset=\"" + video.size + "\" " +
            "GCamera:MicroVideoPresentationTimestampUs=\"" + presentationUs + "\"/>" +
            "</rdf:RDF></x:xmpmeta>"
        val ns = "http://ns.adobe.com/xap/1.0/".toByteArray(Charsets.US_ASCII)
        val body = xmp.toByteArray(Charsets.UTF_8)
        val segLen = 2 + ns.size + 1 + body.size

        var at = 2
        if (jpeg.size > 6 && (jpeg[2].toInt() and 0xFF) == 0xFF && (jpeg[3].toInt() and 0xFF) == 0xE0) {
            at = 4 + (((jpeg[4].toInt() and 0xFF) shl 8) or (jpeg[5].toInt() and 0xFF))
        }
        val out = ByteArrayOutputStream(jpeg.size + video.size + segLen + 8)
        out.write(jpeg, 0, at)
        out.write(0xFF)
        out.write(0xE1)
        out.write((segLen shr 8) and 0xFF)
        out.write(segLen and 0xFF)
        out.write(ns)
        out.write(0)
        out.write(body)
        out.write(jpeg, at, jpeg.size - at)
        out.write(video)
        return out.toByteArray()
    }
}
