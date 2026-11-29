package com.isscdev.aerocam.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

class GridOverlayView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val paint = Paint().apply {
        color = 0x66FFFFFF
        strokeWidth = resources.displayMetrics.density
    }

    /** Rasio tinggi/lebar gambar (potret), supaya garis mengikuti area foto, bukan layar. */
    var contentRatio = 4f / 3f
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        var w = width.toFloat()
        var h = w * contentRatio
        if (h > height) {
            h = height.toFloat()
            w = h / contentRatio
        }
        val left = (width - w) / 2
        val top = (height - h) / 2
        for (i in 1..2) {
            val x = left + w * i / 3
            val y = top + h * i / 3
            canvas.drawLine(x, top, x, top + h, paint)
            canvas.drawLine(left, y, left + w, y, paint)
        }
    }
}
