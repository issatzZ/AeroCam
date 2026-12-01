package com.isscdev.aerocam.ui

import kotlin.math.roundToInt

/** Perhitungan posisi di layar kamera. Tanpa API Android agar bisa dites. */
data class Frame(val left: Int, val top: Int, val width: Int, val height: Int)

object Placement {
    /**
     * Bingkai preview pada layar tegak. [top] adalah batas bawah deretan tombol atas.
     * [portrait] = tinggi dibagi lebar gambar.
     */
    fun preview(screenWidth: Int, screenHeight: Int, top: Int, portrait: Float): Frame {
        if (screenWidth <= 0 || screenHeight <= 0 || portrait <= 0f) return Frame(0, 0, 0, 0)
        val safeTop = top.coerceIn(0, screenHeight / 3)
        // Persegi diletakkan di tengah area yang biasa ditempati foto 4:3.
        if (portrait <= 1.01f) {
            val area = minOf((screenWidth * 4f / 3f).roundToInt(), screenHeight - safeTop)
            val side = minOf(screenWidth, area)
            return Frame((screenWidth - side) / 2, safeTop + (area - side) / 2, side, side)
        }
        val wanted = (screenWidth * portrait).roundToInt()
        // Gambar tinggi boleh naik ke belakang tombol atas daripada diperkecil.
        val y = if (safeTop + wanted <= screenHeight) safeTop else maxOf(0, screenHeight - wanted)
        if (y + wanted <= screenHeight) return Frame(0, y, screenWidth, wanted)
        val width = (screenHeight / portrait).roundToInt()
        return Frame((screenWidth - width) / 2, 0, width, screenHeight)
    }

    /** Posisi kiri popup agar berada di bawah/atas tombol tanpa keluar layar, dan letak ujungnya. */
    fun popup(anchorCenter: Int, popupWidth: Int, parentWidth: Int, margin: Int, tipInset: Int): Pair<Int, Int> {
        val max = maxOf(margin, parentWidth - popupWidth - margin)
        val left = (anchorCenter - popupWidth / 2).coerceIn(margin, max)
        val tip = (anchorCenter - left).coerceIn(tipInset, maxOf(tipInset, popupWidth - tipInset))
        return left to tip
    }
}
