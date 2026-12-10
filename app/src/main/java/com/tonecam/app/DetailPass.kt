package com.tonecam.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint

object DetailPass {

    private fun luma(p: Int): Float =
        0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)

    private fun shrink(src: Bitmap, targetW: Int): Bitmap {
        var cur = src
        while (cur.width / 2 >= targetW && cur.width / 2 >= 8) {
            val next = Bitmap.createScaledBitmap(cur, cur.width / 2, cur.height / 2, true)
            if (cur !== src) cur.recycle()
            cur = next
        }
        if (cur === src) {
            cur = Bitmap.createScaledBitmap(src, maxOf(8, src.width / 2), maxOf(8, src.height / 2), true)
        }
        return cur
    }

    fun run(bmp: Bitmap, look: Look) {
        val w = bmp.width
        val h = bmp.height
        val fineSmall = shrink(bmp, maxOf(8, w / 4))
        val largeSmall = shrink(bmp, maxOf(8, w / 24))
        val rows = 128
        val chunkF = Bitmap.createBitmap(w, rows, Bitmap.Config.ARGB_8888)
        val chunkL = Bitmap.createBitmap(w, rows, Bitmap.Config.ARGB_8888)
        val cf = Canvas(chunkF)
        val cl = Canvas(chunkL)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val mf = Matrix()
        val ml = Matrix()
        val src = IntArray(w * rows)
        val bf = IntArray(w * rows)
        val bl = IntArray(w * rows)
        val dk = look.detail
        val ck = look.clarity
        var y = 0
        while (y < h) {
            val n = minOf(rows, h - y)
            bmp.getPixels(src, 0, w, 0, y, w, n)

            mf.setScale(w.toFloat() / fineSmall.width, h.toFloat() / fineSmall.height)
            mf.postTranslate(0f, -y.toFloat())
            chunkF.eraseColor(0)
            cf.drawBitmap(fineSmall, mf, paint)
            chunkF.getPixels(bf, 0, w, 0, 0, w, n)

            ml.setScale(w.toFloat() / largeSmall.width, h.toFloat() / largeSmall.height)
            ml.postTranslate(0f, -y.toFloat())
            chunkL.eraseColor(0)
            cl.drawBitmap(largeSmall, ml, paint)
            chunkL.getPixels(bl, 0, w, 0, 0, w, n)

            for (i in 0 until w * n) {
                val p = src[i]
                val lo = luma(p)
                var d = (lo - luma(bf[i])) * dk + (lo - luma(bl[i])) * ck
                if (d > 45f) d = 45f else if (d < -45f) d = -45f
                var r = ((p shr 16) and 255) + d
                var g = ((p shr 8) and 255) + d
                var b = (p and 255) + d
                if (r < 0f) r = 0f else if (r > 255f) r = 255f
                if (g < 0f) g = 0f else if (g > 255f) g = 255f
                if (b < 0f) b = 0f else if (b > 255f) b = 255f
                src[i] = (p and 0xFF000000.toInt()) or
                    ((r + 0.5f).toInt() shl 16) or
                    ((g + 0.5f).toInt() shl 8) or
                    (b + 0.5f).toInt()
            }
            bmp.setPixels(src, 0, w, 0, y, w, n)
            y += n
        }
        chunkF.recycle()
        chunkL.recycle()
        fineSmall.recycle()
        largeSmall.recycle()
    }
}
