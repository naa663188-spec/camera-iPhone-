package com.tonecam.app

import android.graphics.Bitmap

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
                        k = 1f + (k - 1f) * 0.55f
                    }
                    if (sky && b > r && b > g && l > 100f) {
                        k += 0.16f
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
        if (detail) DetailPass.run(bmp, look)
    }
}
