package com.tonecam.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.provider.MediaStore
import androidx.camera.core.ImageProxy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MediaUtil {

    /** Rotasi, mirror kamera depan, dan crop ke rasio (tanpa tone). */
    fun prepare(src: Bitmap, rot: Int, front: Boolean, r: Ratio): Bitmap {
        val m = Matrix()
        m.postRotate(rot.toFloat())
        if (front) m.postScale(-1f, 1f)
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        if (rotated !== src) src.recycle()

        val w = rotated.width
        val h = rotated.height
        val target = r.w.toFloat() / r.h
        val cw: Int
        val ch: Int
        if (w.toFloat() / h > target) {
            ch = h
            cw = (h * target).toInt()
        } else {
            cw = w
            ch = (w / target).toInt()
        }
        val x = (w - cw) / 2
        val y = (h - ch) / 2

        val out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(rotated, Rect(x, y, x + cw, y + ch), Rect(0, 0, cw, ch), null)
        rotated.recycle()
        return out
    }

    /** Frame kecil untuk Foto Live. */
    fun liveFrame(image: ImageProxy, front: Boolean): Bitmap {
        val rot = image.imageInfo.rotationDegrees
        val src = image.toBitmap()
        val m = Matrix()
        m.postRotate(rot.toFloat())
        if (front) m.postScale(-1f, 1f)
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        if (rotated !== src) src.recycle()
        val out = Bitmap.createBitmap(LIVE_W, LIVE_H, Bitmap.Config.ARGB_8888)
        val sc = maxOf(LIVE_W.toFloat() / rotated.width, LIVE_H.toFloat() / rotated.height)
        val dw = rotated.width * sc
        val dh = rotated.height * sc
        val dst = RectF((LIVE_W - dw) / 2f, (LIVE_H - dh) / 2f, (LIVE_W + dw) / 2f, (LIVE_H + dh) / 2f)
        Canvas(out).drawBitmap(rotated, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
        rotated.recycle()
        return out
    }

    fun saveJpeg(ctx: Context, data: ByteArray): Uri {
        val name = "TONECAM_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
        val cv = ContentValues()
        cv.put(MediaStore.Images.Media.DISPLAY_NAME, name)
        cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        cv.put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/ToneCam")
        cv.put(MediaStore.Images.Media.IS_PENDING, 1)
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
            ?: throw IllegalStateException("MediaStore gagal")
        ctx.contentResolver.openOutputStream(uri)!!.use { it.write(data) }
        cv.clear()
        cv.put(MediaStore.Images.Media.IS_PENDING, 0)
        ctx.contentResolver.update(uri, cv, null, null)
        return uri
    }
}
