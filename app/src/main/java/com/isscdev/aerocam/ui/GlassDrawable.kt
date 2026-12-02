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
 * isi bening, bagian bawah sedikit memutih, dan tepi atas-bawah yang menangkap cahaya.
 */
class GlassDrawable(
    private val density: Float,
    private val radiusDp: Float,
    private val look: GlassLook,
    private val kind: Kind = Kind.PANEL
) : Drawable() {

    enum class Kind {
        /** Wadah besar: baris alat, lembar pengaturan. */
        PANEL,
        /** Tombol dan kapsul bening; berwarna aksen saat terpilih. */
        CHIP,
        /** Gelembung pilihan: tidak terlihat sama sekali bila tidak dipilih atau ditekan. */
        BUBBLE,
        /** Gelembung beraksen yang bergeser di pemilih mode. */
        PILL,
        /** Kapsul popup: lebih pekat agar teks terbaca di atas gambar terang. */
        POPUP,
        /** Hanya kilau tepi, untuk digambar di atas gambar. */
        RIM,
        /** Pilihan zoom: lingkaran beraksen bila terpilih. */
        LENS
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val milk = Paint(Paint.ANTI_ALIAS_FLAG)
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
        area.inset(density * 0.7f, density * 0.7f)
        inner.set(area)
        inner.inset(density * 2f, density * 2f)

        val tinted = selected && (kind == Kind.CHIP || kind == Kind.BUBBLE)
        val base = when (kind) {
            Kind.POPUP -> intArrayOf(argb(look.alpha(0xAD), 0x161B22), argb(look.alpha(0xA3), 0x222932))
            Kind.PANEL -> intArrayOf(argb(look.alpha(0x94), 0x171C23), argb(look.alpha(0x8A), 0x252D37))
            // Gelembung mode dan zoom terpilih: warna aksen khas AeroCam.
            Kind.PILL -> intArrayOf(0xFFA6DBFF.toInt(), 0xFF74C0FA.toInt())
            else -> intArrayOf(argb(look.alpha(0x59), 0x1A1F26), argb(look.alpha(0x52), 0x343C47))
        }
        if (tinted) {
            base[0] = argb(look.alpha(0x38), ACCENT_RGB)
            base[1] = argb(look.alpha(0x59), ACCENT_RGB)
        }
        fill.shader = vertical(base, null)

        milk.shader = vertical(
            intArrayOf(
                argb(if (pressed) 0x45 else 0x1F, 0xFFFFFF), argb(0x0F, 0xFFFFFF),
                argb(if (pressed) 0x3D else 0x1A, 0xFFFFFF)
            ),
            floatArrayOf(0f, 0.5f, 1f)
        )
        rim.strokeWidth = density
        rim.shader = vertical(
            intArrayOf(
                argb(0x73, 0xFFFFFF), argb(0x1F, 0xFFFFFF), argb(0x12, 0xFFFFFF), argb(0x40, 0xFFFFFF)
            ),
            floatArrayOf(0f, 0.3f, 0.72f, 1f)
        )
        glow.strokeWidth = density * 2.6f
        glow.shader = vertical(
            intArrayOf(argb(0x24, 0xFFFFFF), argb(0, 0xFFFFFF), argb(0, 0xFFFFFF), argb(0x1F, 0xDCEEFF)),
            floatArrayOf(0f, 0.36f, 0.66f, 1f)
        )
        applyAlpha()
    }

    private fun vertical(colors: IntArray, stops: FloatArray?): Shader =
        LinearGradient(area.left, area.top, area.left, area.bottom, colors, stops, Shader.TileMode.CLAMP)

    private fun argb(alpha: Int, rgb: Int) = (alpha shl 24) or rgb

    private fun applyAlpha() {
        fill.alpha = opacityValue
        milk.alpha = opacityValue
        rim.alpha = opacityValue
        glow.alpha = opacityValue
    }

    override fun draw(canvas: Canvas) {
        if (area.isEmpty || (kind == Kind.BUBBLE && !selected && !pressed)) return
        val r = radius(area)
        if (kind == Kind.LENS) {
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
        if (!look.flat) {
            canvas.drawRoundRect(area, r, r, milk)
            val ri = (r - density * 2f).coerceAtLeast(0f)
            canvas.drawRoundRect(inner, ri, ri, glow)
        }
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
        const val ACCENT_RGB = 0x82CAFF
        const val ACCENT = 0xFF82CAFF.toInt()
        const val PRESSED = 0x33FFFFFF
    }
}
