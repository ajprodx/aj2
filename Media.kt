package com.ajprodx.app

import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream

object Media {
    const val MAX_JPEG = 22000     // must stay below RX_MAX in the firmware
    const val FPS = 6              // video frames per second sent to the device

    fun loadImage(c: Context, uri: Uri): Bitmap {
        val src = android.graphics.ImageDecoder.createSource(c.contentResolver, uri)
        return android.graphics.ImageDecoder.decodeBitmap(src) { d, info, _ ->
            d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            d.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / 1000))
        }
    }

    /** Fit into 320x170 on black, compress to JPEG <= MAX_JPEG. */
    fun fitJpeg(src: Bitmap, qs: IntArray): ByteArray {
        val out = Bitmap.createBitmap(320, 170, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.BLACK)
        val k = minOf(320f / src.width, 170f / src.height)
        val w = src.width * k
        val h = src.height * k
        c.drawBitmap(src, null, RectF((320 - w) / 2, (170 - h) / 2, (320 + w) / 2, (170 + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        var res = ByteArray(0)
        for (q in qs) {
            val bo = ByteArrayOutputStream()
            out.compress(Bitmap.CompressFormat.JPEG, q, bo)
            res = bo.toByteArray()
            if (res.size <= MAX_JPEG) break
        }
        return res
    }

    /** Text -> 1-bit bitmap (296 px wide, max 120 px high) with 4-byte header, same as the firmware expects. Persian/RTL works. */
    fun textBitmap(text: String): ByteArray {
        val W = 296
        val tp = TextPaint().apply { color = Color.WHITE; textSize = 22f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
        val lay = StaticLayout.Builder.obtain(text, 0, text.length, tp, W)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        val h = minOf(maxOf(lay.height, 1), 120)
        val bmp = Bitmap.createBitmap(W, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawColor(Color.BLACK)
        lay.draw(cv)
        val px = IntArray(W * h)
        bmp.getPixels(px, 0, W, 0, 0, W, h)
        val stride = (W + 7) / 8
        val out = ByteArray(4 + stride * h)
        out[0] = (W and 255).toByte(); out[1] = (W shr 8).toByte()
        out[2] = (h and 255).toByte(); out[3] = (h shr 8).toByte()
        for (y in 0 until h) for (x in 0 until W) {
            if (((px[y * W + x] shr 8) and 255) > 110) {
                val i = 4 + y * stride + (x shr 3)
                out[i] = (out[i].toInt() or (0x80 shr (x and 7))).toByte()
            }
        }
        return out
    }

    /** First 10 s of the video, streamed as JPEG frames. */
    fun video(c: Context, uri: Uri, progress: (String) -> Unit) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(c, uri)
            val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L).coerceAtMost(10000L)
            val n = (dur * FPS / 1000).toInt().coerceAtLeast(1)
            for (i in 0 until n) {
                val t0 = SystemClock.elapsedRealtime()
                val f = r.getFrameAtTime(i * 1_000_000L / FPS, MediaMetadataRetriever.OPTION_CLOSEST) ?: continue
                if (!Ble.send(3, fitJpeg(f, intArrayOf(50, 40, 30, 20)))) { progress("connection lost"); return }
                progress("video ${i + 1}/$n")
                val left = 1000L / FPS - (SystemClock.elapsedRealtime() - t0)
                if (left > 0) SystemClock.sleep(left)
            }
            progress("done")
        } finally { r.release() }
    }
}
