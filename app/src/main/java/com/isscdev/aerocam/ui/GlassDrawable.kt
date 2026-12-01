package com.isscdev.aerocam.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Efek kaca cair yang digambar dengan beberapa gradien, tanpa blur per-frame:
 * isi bening, kilau di bagian atas, dan tepi yang menangkap cahaya dari sudut.
 */
class GlassDrawable(
    private val density: Float,
    private val radiusDp: Float,
    private val look: GlassLook,
    private val kind: Kind = Kind.PANEL
) : Drawable() {

    enum class Kind {
        PANEL,
        /** Tombol: berwarna biru saat terpilih. */
        CHIP,
        /** Gelembung pilihan: tidak terlihat sama sekali bila tidak dipilih atau ditekan. */
        BUBBLE,
        /** Hanya kilau tepi, untuk digambar di atas gambar. */
        RIM,
        /** Pilihan zoom: warna aksen penuh bila terpilih. */
        SOLID
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val area = RectF()
    private val inner = RectF()
    private var selected = false
    private var pressed = false
    private var opacityValue = 255

    private fun radius(rect: RectF) = minOf(radiusDp * density, rect.height() / 2, rect.width() / 2)

    override fun onBoundsChange(bounds: Rect) {
        rebuild()
    }

    override fun isStateful() = true

    override fun onStateChange(state: IntArray): Boolean {
        val nowSelected = state.contains(android.R.attr.state_selected)
        val nowPressed = state.contains(android.R.attr.state_pressed)
        if (nowSelected == selected && nowPressed == pressed) return false
        selected = nowSelected
        pressed = nowPressed
        rebuild()
        invalidateSelf()
        return true
    }

    /** Shader dibuat di sini agar draw() tidak mengalokasikan objek. */
    private fun rebuild() {
        area.set(bounds)
        if (area.isEmpty) return
        area.inset(density * 0.6f, density * 0.6f)
        inner.set(area)
        inner.inset(density * 2f, density * 2f)

        val tinted = selected && kind != Kind.PANEL
        val top = when {
            tinted -> argb(look.alpha(0x73), 0x9CCBF7)
            kind == Kind.PANEL -> argb(look.alpha(0x80), 0x2A323C)
            else -> argb(look.alpha(0x66), 0x39434F)
        }
        val bottom = when {
            tinted -> argb(look.alpha(0x4D), 0x5E93C9)
            kind == Kind.PANEL -> argb(look.alpha(0x99), 0x0C1015)
            else -> argb(look.alpha(0x73), 0x141A21)
        }
        fill.shader = gradient(area.left, area.top, area.left, area.bottom, intArrayOf(top, bottom), null)

        sheen.shader = gradient(
            area.left, area.top, area.left, area.bottom,
            intArrayOf(argb(if (pressed) 0x59 else 0x30, 0xFFFFFF), argb(0x0A, 0xFFFFFF), argb(0, 0xFFFFFF)),
            floatArrayOf(0f, 0.38f, 0.62f)
        )
        rim.strokeWidth = density * 1.1f
        rim.shader = gradient(
            area.left, area.top, area.right, area.bottom,
            intArrayOf(
                argb(0xB8, 0xFFFFFF), argb(0x24, 0xDCE8F5), argb(0x14, 0xDCE8F5), argb(0x80, 0xBFE0FF)
            ),
            floatArrayOf(0f, 0.3f, 0.68f, 1f)
        )
        glow.strokeWidth = density * 2.4f
        glow.shader = gradient(
            area.left, area.top, area.left, area.bottom,
            intArrayOf(argb(0x26, 0xFFFFFF), argb(0, 0xFFFFFF), argb(0x1F, 0xCDE6FF)),
            floatArrayOf(0f, 0.5f, 1f)
        )
        applyAlpha()
    }

    private fun gradient(
        x0: Float, y0: Float, x1: Float, y1: Float, colors: IntArray, stops: FloatArray?
    ): Shader = LinearGradient(x0, y0, x1, y1, colors, stops, Shader.TileMode.CLAMP)

    private fun argb(alpha: Int, rgb: Int) = (alpha shl 24) or rgb

    private fun applyAlpha() {
        fill.alpha = opacityValue
        sheen.alpha = opacityValue
        rim.alpha = opacityValue
        glow.alpha = opacityValue
    }

    override fun draw(canvas: Canvas) {
        if (area.isEmpty || (kind == Kind.BUBBLE && !selected && !pressed)) return
        val r = radius(area)
        if (kind == Kind.SOLID) {
            if (selected || pressed) {
                solid.color = if (selected) ACCENT else PRESSED
                canvas.drawRoundRect(area, r, r, solid)
            }
            return
        }
        if (kind == Kind.RIM) {
            canvas.drawRoundRect(area, r, r, rim)
            return
        }
        canvas.drawRoundRect(area, r, r, fill)
        if (look.flat) {
            canvas.drawRoundRect(area, r, r, rim)
            return
        }
        canvas.drawRoundRect(area, r, r, sheen)
        val ri = (r - density * 2f).coerceAtLeast(0f)
        canvas.drawRoundRect(inner, ri, ri, glow)
        canvas.drawRoundRect(area, r, r, rim)
    }

    override fun getOutline(outline: Outline) {
        val r = minOf(radiusDp * density, bounds.height() / 2f, bounds.width() / 2f)
        outline.setRoundRect(bounds, r)
    }

    override fun setAlpha(alpha: Int) {
        opacityValue = alpha
        applyAlpha()
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
        rim.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Diperlukan oleh Drawable")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        /** Sama dengan @color/accent. */
        const val ACCENT = 0xFF8FC4F5.toInt()
        const val PRESSED = 0x33FFFFFF
    }
}
