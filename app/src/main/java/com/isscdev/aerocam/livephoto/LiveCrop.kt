package com.isscdev.aerocam.livephoto

import kotlin.math.abs

/** Bagian frame kamera yang masuk ke klip Live. Tanpa API Android agar bisa dites. */
data class LiveCrop(val left: Int, val top: Int, val width: Int, val height: Int) {
    companion object {
        /**
         * [left]..[bottom] adalah area potong dari kamera. Posisi dan ukuran dibuat genap karena
         * bidang warna YUV420 beresolusi setengah. Jika benar-benar dipotong, ukurannya juga
         * dibulatkan ke kelipatan 16 agar diterima lebih banyak encoder.
         */
        fun of(bufferWidth: Int, bufferHeight: Int, left: Int, top: Int, right: Int, bottom: Int): LiveCrop {
            val l = left.coerceIn(0, bufferWidth)
            val t = top.coerceIn(0, bufferHeight)
            val w = right.coerceIn(l, bufferWidth) - l
            val h = bottom.coerceIn(t, bufferHeight) - t
            val cropped = w in 1 until bufferWidth || h in 1 until bufferHeight
            if (!cropped || w < 64 || h < 64) {
                return LiveCrop(0, 0, bufferWidth and 1.inv(), bufferHeight and 1.inv())
            }
            // Selisih satu-dua piksel akibat pembulatan tidak boleh merusak potongan persegi.
            val square = abs(w - h) <= 2
            val alignedW = (if (square) minOf(w, h) else w) and 15.inv()
            val alignedH = (if (square) minOf(w, h) else h) and 15.inv()
            // Sisa pembulatan dibagi dua supaya potongan tetap di tengah.
            return LiveCrop(
                (l + (w - alignedW) / 2) and 1.inv(),
                (t + (h - alignedH) / 2) and 1.inv(),
                alignedW, alignedH
            )
        }
    }
}
