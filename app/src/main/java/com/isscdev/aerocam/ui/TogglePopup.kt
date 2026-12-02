package com.isscdev.aerocam.ui

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import com.isscdev.aerocam.R

/**
 * Kapsul kaca kecil yang muncul sekejap di tengah saat status tombol berubah, lalu hilang
 * sendiri. Titik berwarna menandakan status aktif. Tidak menangkap sentuhan.
 */
class TogglePopup(context: Context, attrs: AttributeSet?) : TextView(context, attrs) {
    private val density = resources.displayMetrics.density
    private val accent = context.getColor(R.color.accent)
    private var glassLook: GlassLook? = null
    private var animated = false
    private val hide = Runnable { dismiss(animated) }

    init {
        gravity = Gravity.CENTER
        textSize = 12f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(context.getColor(R.color.white))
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
            background = GlassDrawable(density, RADIUS, look, GlassDrawable.Kind.POPUP)
            // Padding dipasang setelah latar karena mengganti latar dapat meresetnya.
            setPadding(dp(12), dp(5), dp(12), dp(6))
        }
        maxWidth = maxOf(dp(120), host.width - dp(48))
        text = if (active) {
            SpannableString("$DOT  $message").apply {
                setSpan(ForegroundColorSpan(accent), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(RelativeSizeSpan(0.75f), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        } else {
            message
        }
        contentDescription = message
        val restingY = (top - host.paddingTop).toFloat()

        val wasVisible = visibility == View.VISIBLE
        animate().cancel()
        visibility = View.VISIBLE
        if (animated && !wasVisible) {
            alpha = 0f
            scaleX = 0.82f
            scaleY = 0.82f
            translationY = restingY - dp(6)
            animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(restingY)
                .setInterpolator(DecelerateInterpolator()).setDuration(160)
                .withEndAction(null).start()
        } else {
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
            translationY = restingY
        }
        postDelayed(hide, SHOW_MS)
    }

    fun dismiss(animate: Boolean = false) {
        removeCallbacks(hide)
        animate().cancel()
        if (animate && visibility == View.VISIBLE) {
            animate().alpha(0f).scaleX(0.92f).scaleY(0.92f).setDuration(150)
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
        const val RADIUS = 20f
        const val SHOW_MS = 1100L
        const val DOT = "●"
    }
}
