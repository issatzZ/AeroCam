package com.isscdev.aerocam.gallery

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView

/** ImageView dengan pinch-to-zoom, geser, dan ketuk dua kali. */
@SuppressLint("AppCompatCustomView")
class ZoomImageView(context: Context, attrs: AttributeSet?) : ImageView(context, attrs) {
    var zoomEnabled = true

    private var zoom = 1f
    private var offsetX = 0f
    private var offsetY = 0f
    private val transform = Matrix()

    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            zoomTo(zoom * detector.scaleFactor, detector.focusX, detector.focusY)
            return true
        }
    })

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (zoom <= 1f) return false
            offsetX -= distanceX
            offsetY -= distanceY
            applyTransform()
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            zoomTo(if (zoom > 1.01f) 1f else 2.5f, e.x, e.y)
            return true
        }
    })

    init {
        scaleType = ScaleType.MATRIX
    }

    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        reset()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        reset()
    }

    private fun reset() {
        // setImageDrawable bisa dipanggil dari konstruktor induk sebelum field siap.
        @Suppress("SENSELESS_COMPARISON")
        if (transform == null) return
        zoom = 1f
        offsetX = 0f
        offsetY = 0f
        applyTransform()
    }

    private fun fitScale(): Float {
        val d = drawable ?: return 1f
        if (d.intrinsicWidth <= 0 || d.intrinsicHeight <= 0) return 1f
        return minOf(width.toFloat() / d.intrinsicWidth, height.toFloat() / d.intrinsicHeight)
    }

    private fun zoomTo(target: Float, focusX: Float, focusY: Float) {
        val next = target.coerceIn(1f, 5f)
        val factor = next / zoom
        offsetX = focusX - (focusX - offsetX) * factor
        offsetY = focusY - (focusY - offsetY) * factor
        zoom = next
        applyTransform()
    }

    private fun applyTransform() {
        val d = drawable ?: return
        if (width == 0 || height == 0) return
        val scale = fitScale() * zoom
        offsetX = clamp(offsetX, d.intrinsicWidth * scale, width.toFloat())
        offsetY = clamp(offsetY, d.intrinsicHeight * scale, height.toFloat())
        transform.reset()
        transform.postScale(scale, scale)
        transform.postTranslate(offsetX, offsetY)
        imageMatrix = transform
    }

    private fun clamp(offset: Float, content: Float, view: Float): Float =
        if (content <= view) (view - content) / 2 else offset.coerceIn(view - content, 0f)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!zoomEnabled) return false
        pinch.onTouchEvent(event)
        gestures.onTouchEvent(event)
        // Saat diperbesar atau dicubit, ViewPager tidak boleh mengambil alih geseran.
        parent?.requestDisallowInterceptTouchEvent(event.pointerCount > 1 || zoom > 1.01f)
        return true
    }
}
