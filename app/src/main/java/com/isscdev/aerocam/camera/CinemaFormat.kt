package com.isscdev.aerocam.camera

import kotlin.math.roundToInt

/**
 * Aturan mode Sinematik: gambar dipotong ke bingkai lebar 2,39:1 dari klip yang benar-benar
 * direkam (bukan bilah hitam di layar). Tanpa API Android agar bisa dites.
 */
object CinemaFormat {
    const val ASPECT_WIDTH = 239
    const val ASPECT_HEIGHT = 100

    /** Lebar dibagi tinggi. */
    const val ASPECT = ASPECT_WIDTH.toFloat() / ASPECT_HEIGHT

    /** Tinggi dibagi lebar gambar saat HP tegak (bingkai dikunci mendatar, lihat engine). */
    const val PORTRAIT = 1f / ASPECT

    const val FILM_FPS = 24

    /**
     * 24 fps hanya diminta jika perangkat mencantumkannya untuk resolusi ini. Jika tidak,
     * dipakai pilihan FPS pengguna bila didukung; kalau tidak ada, null (bawaan kamera).
     */
    fun targetFps(available: List<Int>, preferred: Int): Int? = when {
        FILM_FPS in available -> FILM_FPS
        preferred in available -> preferred
        else -> null
    }

    /** Ukuran hasil rekaman dari sumber 16:9 setelah dipotong ke 2,39:1 (lebar x tinggi, tegak). */
    fun outputOf(sourceWidth: Int, sourceHeight: Int): Pair<Int, Int> {
        // Sumber tegak (mis. 1080 x 1920): lebar tetap, tinggi mengikuti rasio.
        val width = minOf(sourceWidth, sourceHeight)
        return width to (width / ASPECT).roundToInt()
    }
}
