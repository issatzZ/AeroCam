package com.isscdev.aerocam.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.widget.Button
import com.isscdev.aerocam.R

/**
 * Tombol bulat di bagian atas layar kamera. Warnanya menunjukkan status:
 * kaca netral (mati), terisi (aktif), atau bergaris tepi (otomatis).
 */
class CameraToggle(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    enum class Level { OFF, ON, AUTO }

    private val density = resources.displayMetrics.density
    private val accent = context.getColor(R.color.accent)
    private val onAccent = context.getColor(R.color.on_accent)
    private val white = context.getColor(R.color.white)
    private val autoFill = context.getColor(R.color.surface_solid)

    private val circle = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 2f
        color = accent
    }
    private val slash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = density * 1.8f
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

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

    /** [label] menggantikan ikon; [mark] adalah huruf atau angka kecil di pojok. */
    fun show(level: Level, mark: String = "", slashed: Boolean = false, label: String = "") {
        if (level == this.level && mark == this.mark && slashed == this.slashed && label == this.label) return
        this.level = level
        this.mark = mark
        this.slashed = slashed
        this.label = label
        invalidate()
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(cx, cy) - density
        val content = when (level) {
            Level.ON -> {
                circle.color = accent
                canvas.drawCircle(cx, cy, radius, circle)
                onAccent
            }
            Level.AUTO -> {
                circle.color = autoFill
                canvas.drawCircle(cx, cy, radius, circle)
                canvas.drawCircle(cx, cy, radius - density, ring)
                accent
            }
            Level.OFF -> white
        }
        if (label.isNotEmpty()) {
            text.color = content
            text.textSize = density * 13f
            canvas.drawText(label, cx, cy - (text.ascent() + text.descent()) / 2, text)
        } else {
            icon?.let {
                val half = (density * 11f).toInt()
                it.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
                it.setTint(content)
                it.draw(canvas)
            }
        }
        if (slashed) {
            slash.color = content
            val d = density * 10f
            canvas.drawLine(cx - d, cy - d, cx + d, cy + d, slash)
        }
        if (mark.isNotEmpty()) {
            text.color = content
            text.textSize = density * 9.5f
            canvas.drawText(mark, cx + density * 11f, cy + density * 15f, text)
        }
    }
}
