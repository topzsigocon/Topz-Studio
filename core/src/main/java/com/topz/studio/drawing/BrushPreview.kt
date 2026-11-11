package com.topz.studio.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Renders a sample stroke of a brush (used by the brush library list). Uses the real stroke engine. */
object BrushPreview {
    fun render(brush: Brush, w: Int, h: Int, color: Int): Bitmap {
        val layer = PaintLayer(w, h, "preview")
        val buffer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val b = brush.copy(size = min(brush.size, h * 0.55f).coerceAtLeast(2f), eraser = false)
            if (b.smudge) {
                // two colour bands to smear across
                val c = Canvas(layer.bmp)
                val p = Paint()
                p.color = Color.argb(255, 212, 175, 55); c.drawRect(0f, 0f, w.toFloat(), h * 0.5f, p)
                p.color = Color.argb(255, 60, 110, 200); c.drawRect(0f, h * 0.5f, w.toFloat(), h.toFloat(), p)
            }
            val s = StrokeRenderer(layer, b, color, StrokeSurface(buffer, null))
            val n = 48
            val x0 = w * 0.08f; val x1 = w * 0.92f
            fun px(i: Int) = x0 + (x1 - x0) * i / n
            fun py(i: Int) = h * (if (b.smudge) 0.5f + 0.18f * sin(i * PI / n * 2).toFloat() else 0.6f - 0.25f * sin(i * PI / n * 2).toFloat())
            fun pr(i: Int) = (0.25f + 0.75f * sin(i * PI / n).toFloat()).coerceIn(0.05f, 1f)
            s.begin(px(0), py(0), pr(0))
            for (i in 1 until n) s.move(px(i), py(i), pr(i))
            s.end(px(n), py(n), pr(n))
            s.takeDirty()
            return layer.bmp
        } finally {
            buffer.recycle()
        }
    }
}
