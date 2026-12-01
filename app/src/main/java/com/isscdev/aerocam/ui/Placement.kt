package com.isscdev.aerocam.ui

import kotlin.math.roundToInt

/** Perhitungan posisi di layar kamera. Tanpa API Android agar bisa dites. */
data class Frame(val left: Int, val top: Int, val width: Int, val height: Int)

object Placement {
    /**
     * Bingkai preview pada layar tegak. Preview diusahakan berakhir di [anchorBottom]
     * (sedikit di belakang tombol shutter) tanpa naik melewati [minTop].
     * [portrait] = tinggi dibagi lebar gambar.
     */
    fun preview(screenWidth: Int, screenHeight: Int, minTop: Int, anchorBottom: Int, portrait: Float): Frame {
        if (screenWidth <= 0 || screenHeight <= 0 || portrait <= 0f) return Frame(0, 0, 0, 0)
        // Persegi diletakkan di tengah area yang ditempati foto 4:3.
        if (portrait <= 1.01f) {
            val area = preview(screenWidth, screenHeight, minTop, anchorBottom, 4f / 3f)
            val side = minOf(area.width, area.height)
            return Frame((screenWidth - side) / 2, area.top + (area.height - side) / 2, side, side)
        }
        val floor = minTop.coerceIn(0, screenHeight / 3)
        val wanted = (screenWidth * portrait).roundToInt()
        var top = maxOf(floor, anchorBottom - wanted)
        // Gambar tinggi boleh naik ke belakang tombol atas daripada diperkecil.
        if (top + wanted > screenHeight) top = maxOf(0, screenHeight - wanted)
        if (top + wanted <= screenHeight) return Frame(0, top, screenWidth, wanted)
        val width = (screenHeight / portrait).roundToInt()
        return Frame((screenWidth - width) / 2, 0, width, screenHeight)
    }
}
