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
 * Tiap sudut adalah bentuk tertutup sendiri (kotak dikurangi seperempat lingkaran), jadi
 * tidak bergantung pada aturan isi Path dan tidak pernah menutupi bagian tengah gambar.
 */
class CornerMaskView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val radius = resources.displayMetrics.density * 22f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.black) }
    private val corners = Path()
    private val arc = RectF()

    override fun onSizeChanged(w: Int, h: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(w, h, oldWidth, oldHeight)
        corners.reset()
        // Terlalu kecil untuk sudut bulat: tidak ada yang digambar.
        val r = minOf(radius, w / 2f, h / 2f)
        if (r < 1f) return
        val right = w.toFloat()
        val bottom = h.toFloat()
        val d = r * 2f
        // Kiri atas
        corners.moveTo(0f, 0f)
        corners.lineTo(r, 0f)
        arc.set(0f, 0f, d, d)
        corners.arcTo(arc, 270f, -90f)
        corners.close()
        // Kanan atas
        corners.moveTo(right, 0f)
        corners.lineTo(right, r)
        arc.set(right - d, 0f, right, d)
        corners.arcTo(arc, 0f, -90f)
        corners.close()
        // Kanan bawah
        corners.moveTo(right, bottom)
        corners.lineTo(right - r, bottom)
        arc.set(right - d, bottom - d, right, bottom)
        corners.arcTo(arc, 90f, -90f)
        corners.close()
        // Kiri bawah
        corners.moveTo(0f, bottom)
        corners.lineTo(0f, bottom - r)
        arc.set(0f, bottom - d, d, bottom)
        corners.arcTo(arc, 180f, -90f)
        corners.close()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(corners, paint)
    }
}
