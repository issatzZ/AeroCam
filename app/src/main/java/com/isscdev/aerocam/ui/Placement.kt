package com.isscdev.aerocam.ui

import kotlin.math.roundToInt

/** Perhitungan posisi di layar kamera. Tanpa API Android agar bisa dites. */
data class Frame(val left: Int, val top: Int, val width: Int, val height: Int)

object Placement {
    /**
     * Bingkai preview pada layar tegak. [topLimit] adalah batas di bawah bar atas dan
     * [bottomLimit] batas di atas pemilih mode. Jika muat, preview diletakkan di antaranya,
     * sedikit lebih dekat ke atas. [portrait] = tinggi dibagi lebar gambar.
     */
    fun preview(screenWidth: Int, screenHeight: Int, topLimit: Int, bottomLimit: Int, portrait: Float): Frame {
        if (screenWidth <= 0 || screenHeight <= 0 || portrait <= 0f) return Frame(0, 0, 0, 0)
        // Bingkai lebar yang pendek (Sinematik) diletakkan di tengah area 4:3.
        if (portrait < 0.99f) {
            val area = preview(screenWidth, screenHeight, topLimit, bottomLimit, 4f / 3f)
            val height = (screenWidth * portrait).roundToInt()
            return Frame(0, area.top + (area.height - height) / 2, screenWidth, height)
        }
        // Persegi diletakkan di tengah area yang ditempati foto 4:3.
        if (portrait <= 1.01f) {
            val area = preview(screenWidth, screenHeight, topLimit, bottomLimit, 4f / 3f)
            val side = minOf(area.width, area.height)
            return Frame((screenWidth - side) / 2, area.top + (area.height - side) / 2, side, side)
        }
        val floor = topLimit.coerceIn(0, screenHeight / 3)
        val wanted = (screenWidth * portrait).roundToInt()
        val spare = bottomLimit - floor - wanted
        // Gambar yang tidak muat tetap mulai di bawah bar dan berlanjut ke belakang kontrol.
        var top = floor + if (spare > 0) (spare * 0.35f).roundToInt() else 0
        // Gambar sangat tinggi boleh naik ke belakang bar atas daripada diperkecil.
        if (top + wanted > screenHeight) top = maxOf(0, screenHeight - wanted)
        if (top + wanted <= screenHeight) return Frame(0, top, screenWidth, wanted)
        val width = (screenHeight / portrait).roundToInt()
        return Frame((screenWidth - width) / 2, 0, width, screenHeight)
    }

    /** Jarak kontrol bawah dari tepi: lega di layar tinggi, rapat di layar pendek (satuan dp). */
    fun bottomMargin(screenHeightDp: Int): Int = ((screenHeightDp - 640) / 4).coerceIn(12, 56)
}
