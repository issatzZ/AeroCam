package com.isscdev.aerocam.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.isscdev.aerocam.R

/**
 * Popup kecil yang muncul menempel pada tombol yang ditekan lalu hilang sendiri.
 * Garis tepinya berwarna jika statusnya aktif. Tidak menangkap sentuhan.
 */
class TogglePopup(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val accent = context.getColor(R.color.accent)
    private val quiet = context.getColor(R.color.outline_quiet)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.surface_solid) }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 1.2f
    }
    private val shape = Path()
    private val tipPath = Path()
    private val body = RectF()
    private var tipX = 0f
    /** true: ujung runcing di atas (popup berada di bawah tombol). */
    private var tipOnTop = true

    private val title = line(14f, R.color.white).apply {
        typeface = Typeface.DEFAULT_BOLD
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val detail = line(12f, R.color.silver)
    private val hide = Runnable { dismiss(animated) }
    private var animated = false

    init {
        orientation = VERTICAL
        setWillNotDraw(false)
        val side = dp(12)
        setPadding(side, dp(TIP + 8), side, dp(TIP + 8))
        addView(title)
        addView(detail)
        visibility = View.INVISIBLE
    }

    private fun line(sizeSp: Float, color: Int) = TextView(context).apply {
        textSize = sizeSp
        gravity = Gravity.CENTER
        setTextColor(context.getColor(color))
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
    }

    /**
     * Menampilkan popup di bawah [anchor], atau di atasnya bila [above]. Koordinat dihitung
     * terhadap induk popup, yang harus juga memuat [anchor].
     */
    fun show(anchor: View, heading: String, note: String, active: Boolean, animate: Boolean, above: Boolean = false) {
        val host = parent as? View ?: return
        removeCallbacks(hide)
        animated = animate
        tipOnTop = !above
        title.text = heading
        detail.text = note
        detail.visibility = if (note.isEmpty()) View.GONE else View.VISIBLE
        stroke.color = if (active) accent else quiet

        val popupWidth = minOf(dp(WIDTH), maxOf(dp(80), host.width - dp(16)))
        measure(
            MeasureSpec.makeMeasureSpec(popupWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        val anchorAt = IntArray(2)
        val hostAt = IntArray(2)
        anchor.getLocationInWindow(anchorAt)
        host.getLocationInWindow(hostAt)
        val center = anchorAt[0] - hostAt[0] + anchor.width / 2
        val (left, tip) = Placement.popup(center, popupWidth, host.width, dp(8), dp(22))
        tipX = tip.toFloat()
        val y = anchorAt[1] - hostAt[1] + if (above) -measuredHeight else anchor.height
        layoutParams = layoutParams.also { it.width = popupWidth }
        // Induk memberi padding sistem; posisi dihitung dari tepi dalam padding itu.
        translationX = (left - host.paddingLeft).toFloat()
        translationY = (y - host.paddingTop).toFloat()
        invalidate()

        animate().cancel()
        visibility = View.VISIBLE
        if (animate) {
            alpha = 0f
            scaleX = 0.85f
            scaleY = 0.85f
            pivotX = tipX
            pivotY = if (above) measuredHeight.toFloat() else 0f
            animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150).withEndAction(null).start()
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
            animate().alpha(0f).setDuration(140).withEndAction { visibility = View.INVISIBLE }.start()
        } else {
            visibility = View.INVISIBLE
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hide)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val tip = density * TIP
        val inset = stroke.strokeWidth
        body.set(inset, tip, width - inset, height - tip)
        val radius = density * 16f
        shape.reset()
        shape.addRoundRect(body, radius, radius, Path.Direction.CW)
        val base = if (tipOnTop) body.top else body.bottom
        val point = if (tipOnTop) body.top - tip + inset else body.bottom + tip - inset
        tipPath.reset()
        tipPath.moveTo(tipX - tip, base)
        tipPath.lineTo(tipX, point)
        tipPath.lineTo(tipX + tip, base)
        tipPath.close()
        // Digabung agar tidak ada garis di antara badan dan ujung runcing.
        shape.op(tipPath, Path.Op.UNION)
        canvas.drawPath(shape, fill)
        canvas.drawPath(shape, stroke)
    }

    private fun dp(value: Int) = (value * density).toInt()

    private companion object {
        const val WIDTH = 188
        const val TIP = 7
        const val SHOW_MS = 1800L
    }
}
