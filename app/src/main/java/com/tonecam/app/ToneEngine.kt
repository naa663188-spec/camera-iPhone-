package com.tonecam.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint

enum class Look(
    val label: String,
    val warmR: Float, val warmB: Float,
    val sat: Float, val vib: Float,
    val gamma: Float, val contrast: Float, val lift: Float,
    val detail: Float, val clarity: Float
) {
    STANDARD("Standard", 1.040f, 0.955f, 1.04f, 0.22f, 0.95f, 0.50f, 0.010f, 0.35f, 0.38f),
    RICH("Rich Contrast", 1.035f, 0.960f, 1.06f, 0.20f, 0.96f, 0.75f, 0.006f, 0.40f, 0.42f),
    VIBRANT("Vibrant", 1.030f, 0.965f, 1.10f, 0.45f, 0.95f, 0.55f, 0.010f, 0.35f, 0.38f),
    WARM("Warm", 1.080f, 0.905f, 1.05f, 0.22f, 0.95f, 0.50f, 0.010f, 0.35f, 0.38f),
    COOL("Cool", 0.965f, 1.040f, 1.03f, 0.20f, 0.95f, 0.50f, 0.010f, 0.35f, 0.38f)
}

object ToneEngine {

    private fun buildLut(look: Look, hdr: Boolean, night: Boolean): IntArray {
        val lut = IntArray(256)
        var contrast = if (hdr) look.contrast * 0.85f else look.contrast
        var lift = look.lift + (if (hdr) 0.012f else 0f)
        var open = if (hdr) 0.65f else 0.35f
        var gamma = look.gamma
        if (night) {
            contrast *= 0.8f
            lift += 0.015f
            open = 1.0f
            gamma *= 0.88f
        }
        for (i in 0..255) {
            val x = i / 255f
            var y = Math.pow(x.toDouble(), gamma.toDouble()).toFloat()
            val s = y * y * (3f - 2f * y)
            y += contrast * (s - y)
            y += open * x * Math.pow((1f - x).toDouble(), 4.0).toFloat()
            y = lift + y * (1f - lift)
            lut[i] = (y.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        }
        return lut
    }

    private fun luma(p: Int): Float =
        0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)

    /** WB hangat, kurva S, vibrance, proteksi kulit, penguat langit, lalu penajaman organik. */
    fun apply(bmp: Bitmap, look: Look, hdr: Boolean, detail: Boolean, night: Boolean = false) {
        val w = bmp.width
        val h = bmp.height
        val lut = buildLut(look, hdr, night)
        val wr = look.warmR
        val wb = look.warmB
        val sat = look.sat
        val vib = look.vib
        val skyLimit = (h * 0.6f).toInt()
        val rows = 256
        val buf = IntArray(w * rows)
        var y = 0
        while (y < h) {
            val n = minOf(rows, h - y)
            bmp.getPixels(buf, 0, w, 0, y, w, n)
            for (row in 0 until n) {
                val sky = (y + row) < skyLimit
                val base = row * w
                for (x in 0 until w) {
                    val i = base + x
                    val p = buf[i]
                    var r = ((p shr 16) and 255) * wr
                    var g = ((p shr 8) and 255).toFloat()
                    var b = (p and 255) * wb
                    if (r > 255f) r = 255f
                    if (b > 255f) b = 255f
                    r = lut[r.toInt()].toFloat()
                    g = lut[g.toInt()].toFloat()
                    b = lut[b.toInt()].toFloat()
                    val l = 0.299f * r + 0.587f * g + 0.114f * b
                    val mx = maxOf(r, g, b)
                    val mn = minOf(r, g, b)
                    var k = sat + vib * (1f - (mx - mn) / 255f)
                    if (r > g && g > b && r > 95f && (g - b) * 3f > (r - g)) {
                        k = 1f + (k - 1f) * 0.55f   // lindungi warna kulit
                    }
                    if (sky && b > r && b > g && l > 100f) {
                        k += 0.16f                  // langit: biru lebih dalam
                        r *= 0.97f
                    }
                    r = l + (r - l) * k
                    g = l + (g - l) * k
                    b = l + (b - l) * k
                    if (r < 0f) r = 0f else if (r > 255f) r = 255f
                    if (g < 0f) g = 0f else if (g > 255f) g = 255f
                    if (b < 0f) b = 0f else if (b > 255f) b = 255f
                    buf[i] = (p and 0xFF000000.toInt()) or
                        ((r + 0.5f).toInt() shl 16) or
                        ((g + 0.5f).toInt() shl 8) or
                        (b + 0.5f).toInt()
                }
            }
            bmp.setPixels(buf, 0, w, 0, y, w, n)
            y += n
        }
        if (detail) detailPass(bmp, look)
    }

    private fun detailPass(bmp: Bitmap, look: Look) {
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
}
