package com.isscdev.aerocam.ui

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator

/** Tombol mengecil saat ditekan lalu memantul kembali, seperti tetesan yang kenyal. */
@SuppressLint("ClickableViewAccessibility")
fun View.setLiquidPress(enabled: Boolean) {
    if (!enabled) {
        setOnTouchListener(null)
        scaleX = 1f
        scaleY = 1f
        return
    }
    setOnTouchListener { view, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN ->
                view.animate().scaleX(0.92f).scaleY(0.92f).setInterpolator(null).setDuration(90).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                view.animate().scaleX(1f).scaleY(1f)
                    .setInterpolator(OvershootInterpolator(3f)).setDuration(260).start()
        }
        // false: klik tetap diproses seperti biasa.
        false
    }
}
