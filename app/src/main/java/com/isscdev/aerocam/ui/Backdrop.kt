package com.isscdev.aerocam.ui

import android.graphics.Bitmap

/** Membuat latar buram dari satu cuplikan preview. Dipakai sekali saat panel dibuka. */
object Backdrop {
    private const val WIDTH = 96

    fun frost(frame: Bitmap): Bitmap? = try {
        val height = (WIDTH.toLong() * frame.height / frame.width).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(frame, WIDTH, height, true)
        val pixels = IntArray(WIDTH * height)
        small.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, height)
        BoxBlur.blur(pixels, WIDTH, height, 3, 3)
        Bitmap.createBitmap(pixels, WIDTH, height, Bitmap.Config.ARGB_8888)
    } catch (e: RuntimeException) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }
}
