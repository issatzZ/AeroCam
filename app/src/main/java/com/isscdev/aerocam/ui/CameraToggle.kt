package com.isscdev.aerocam.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.widget.Button
import com.isscdev.aerocam.R

/**
 * Tombol ikon di layar kamera. Warna ikon menunjukkan status: putih (mati), warna aksen
 * dengan pendar tipis (aktif), atau lencana huruf di pojok (otomatis). Latar kaca bersifat
 * pilihan dan dipasang dari luar.
 */
class CameraToggle(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    enum class Level { OFF, ON, AUTO }

    private val density = resources.displayMetrics.density
    private val accent = context.getColor(R.color.accent)
    private val onAccent = context.getColor(R.color.on_accent)
    private val white = context.getColor(R.color.white)

    private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val frame = RectF()

    private var icon: Drawable? = null
    private var level = Level.OFF
    private var label = ""
    private var mark = ""
    private var slashed = false

    init {
        isClickable = true
        isFocusable = true
    }

    fun setIcon(resource: Int) {
        icon = context.getDrawable(resource)?.mutate()
        invalidate()
    }

    /** [label] menggantikan ikon dengan bingkai rasio; [mark] adalah huruf atau angka di lencana. */
    fun show(level: Level, mark: String = "", slashed: Boolean = false, label: String = "") {
        if (level == this.level && mark == this.mark && slashed == this.slashed && label == this.label) return
        this.level = level
        this.mark = mark
        this.slashed = slashed
        this.label = label
        invalidate()
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onSizeChanged(w: Int, h: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(w, h, oldWidth, oldHeight)
        if (w > 0 && h > 0) {
            halo.shader = RadialGradient(
                w / 2f, h / 2f, minOf(w, h) / 2f,
                intArrayOf((accent and 0x00FFFFFF) or 0x4D000000, accent and 0x00FFFFFF),
                null, Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        if (level == Level.ON) canvas.drawCircle(cx, cy, minOf(cx, cy), halo)
        val content = if (level == Level.ON) accent else white

        // Bayangan satu piksel supaya ikon tetap terlihat di atas gambar terang.
        drawContent(canvas, cx, cy + density, SHADOW)
        drawContent(canvas, cx, cy, content)

        if (mark.isNotEmpty()) {
            val bx = cx + density * 11f
            val by = cy + density * 9f
            canvas.drawCircle(bx, by, density * 7f, badge)
            text.color = onAccent
            text.textSize = density * (if (mark.length > 1) 8f else 9.5f)
            canvas.drawText(mark, bx, by - (text.ascent() + text.descent()) / 2, text)
        }
    }

    private fun drawContent(canvas: Canvas, cx: Float, cy: Float, color: Int) {
        if (label.isNotEmpty()) {
            // Bentuk bingkai mengikuti rasio yang dipilih.
            val halfWidth = density * when (label) {
                "1:1" -> 13f
                "16:9" -> 12.5f
                else -> 13f
            }
            val halfHeight = density * when (label) {
                "1:1" -> 13f
                "16:9" -> 17f
                else -> 15.5f
            }
            line.color = color
            line.strokeWidth = density * 1.6f
            frame.set(cx - halfWidth, cy - halfHeight, cx + halfWidth, cy + halfHeight)
            canvas.drawRoundRect(frame, density * 6f, density * 6f, line)
            text.color = color
            text.textSize = density * (if (label.length > 3) 8.5f else 10f)
            canvas.drawText(label, cx, cy - (text.ascent() + text.descent()) / 2, text)
        } else {
            icon?.let {
                val half = (density * 13f).toInt()
                it.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
                it.setTint(color)
                it.draw(canvas)
            }
        }
        if (slashed) {
            line.color = color
            line.strokeWidth = density * 2f
            val d = density * 11f
            canvas.drawLine(cx - d, cy - d, cx + d, cy + d, line)
        }
    }

    private companion object {
        const val SHADOW = 0x66000000
    }
}
