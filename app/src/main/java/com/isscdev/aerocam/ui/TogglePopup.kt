package com.isscdev.aerocam.ui

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.TextView
import com.isscdev.aerocam.R

/**
 * Kapsul kaca yang muncul sekejap di tengah saat status tombol berubah, lalu hilang sendiri.
 * Tepi dan tulisannya berwarna jika statusnya aktif. Tidak menangkap sentuhan.
 */
class TogglePopup(context: Context, attrs: AttributeSet?) : TextView(context, attrs) {
    private val density = resources.displayMetrics.density
    private val accent = context.getColor(R.color.accent)
    private val white = context.getColor(R.color.white)
    private var glass: GlassDrawable? = null
    private var glassLook: GlassLook? = null
    private var animated = false
    private val hide = Runnable { dismiss(animated) }

    init {
        gravity = Gravity.CENTER
        textSize = 12.5f
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.09f
        setAllCaps(true)
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        visibility = View.INVISIBLE
    }

    /**
     * [top] dihitung dari tepi atas induk, termasuk padding sistemnya. Posisi mendatar
     * diatur layout (di tengah).
     */
    fun show(message: String, active: Boolean, look: GlassLook, top: Int) {
        val host = parent as? View ?: return
        removeCallbacks(hide)
        animated = look.animate
        if (glassLook != look) {
            glassLook = look
            glass = GlassDrawable(density, RADIUS, look, GlassDrawable.Kind.POPUP).also { background = it }
            // Padding dipasang setelah latar karena mengganti latar dapat meresetnya.
            setPadding(dp(20), dp(10), dp(20), dp(10))
        }
        glass?.lit = active
        maxWidth = maxOf(dp(120), host.width - dp(32))
        text = message
        setTextColor(if (active) accent else white)
        translationY = (top - host.paddingTop).toFloat()

        val wasVisible = visibility == View.VISIBLE
        animate().cancel()
        visibility = View.VISIBLE
        if (animated) {
            // Muncul seperti tetesan yang melebar; jika sudah terlihat cukup berdenyut.
            alpha = if (wasVisible) 1f else 0f
            scaleX = if (wasVisible) 0.86f else 0.45f
            scaleY = if (wasVisible) 0.94f else 0.7f
            animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setInterpolator(OvershootInterpolator(2f)).setDuration(240)
                .withEndAction(null).start()
        } else {
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
        }
        postDelayed(hide, SHOW_MS)
    }

    fun dismiss(animate: Boolean = false) {
        removeCallbacks(hide)
        animate().cancel()
        if (animate && visibility == View.VISIBLE) {
            animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setInterpolator(null).setDuration(170)
                .withEndAction { visibility = View.INVISIBLE }.start()
        } else {
            visibility = View.INVISIBLE
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hide)
        super.onDetachedFromWindow()
    }

    private fun dp(value: Int) = (value * density).toInt()

    private companion object {
        const val RADIUS = 24f
        const val SHOW_MS = 1200L
    }
}
