package com.isscdev.aerocam.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import com.isscdev.aerocam.R

/**
 * Menutup empat sudut preview dengan warna latar sehingga gambar tampak bersudut bulat.
 * PreviewView tidak bisa dipotong langsung, dan cara ini hampir tanpa biaya.
 */
class CornerMaskView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val radius = resources.displayMetrics.density * 22f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.black) }
    private val corners = Path().apply { fillType = Path.FillType.EVEN_ODD }
    private val area = RectF()

    override fun onSizeChanged(w: Int, h: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(w, h, oldWidth, oldHeight)
        area.set(0f, 0f, w.toFloat(), h.toFloat())
        corners.rewind()
        corners.addRect(area, Path.Direction.CW)
        corners.addRoundRect(area, radius, radius, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(corners, paint)
    }
}
