package com.ajprodx.app

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

class Grid(val w: Int, val h: Int, val on: BooleanArray)

object DotFont {
    /** Rasterise text small without anti-aliasing, every lit pixel becomes one dot. */
    fun render(text: String, size: Float = 12f): Grid {
        val p = Paint().apply {
            color = -1; textSize = size; isAntiAlias = false
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val lines = text.split("\n")
        val fm = p.fontMetricsInt
        val lh = fm.descent - fm.ascent + 2
        val w = maxOf(1, lines.maxOf { p.measureText(it).toInt() } + 2)
        val h = lh * lines.size
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = AndroidCanvas(bmp)
        lines.forEachIndexed { i, l -> cv.drawText(l, 1f, (i * lh - fm.ascent).toFloat(), p) }
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        return Grid(w, h, BooleanArray(w * h) { (px[it] ushr 24) > 110 })
    }
}

@Composable
fun DotText(text: String, dot: Dp = 3.dp, color: Color = Color.White, reveal: Float = 1f) {
    val g = remember(text) { DotFont.render(text) }
    val d = with(LocalDensity.current) { dot.toPx() }
    Canvas(Modifier.size(dot * g.w, dot * g.h)) {
        val lim = g.w * reveal
        for (y in 0 until g.h) for (x in 0 until g.w) {
            if (g.on[y * g.w + x] && x < lim) drawCircle(color, d * 0.36f, Offset(x * d + d / 2, y * d + d / 2))
        }
    }
}
