package com.isscdev.aerocam.ui

/** Pilihan tampilan dari pengaturan. intensity: 0 tipis, 1 sedang, 2 pekat. */
data class GlassLook(val intensity: Int, val lightweight: Boolean, val animations: Boolean) {
    /** Mode ringan memakai kaca datar: satu isi dan satu garis tepi. */
    val flat: Boolean get() = lightweight
    val animate: Boolean get() = animations && !lightweight
    val frostedBackdrop: Boolean get() = !lightweight

    fun alpha(base: Int): Int {
        val scale = when (intensity) {
            0 -> 0.65f
            2 -> 1.45f
            else -> 1f
        }
        // Panel datar dibuat lebih pekat supaya teks tetap terbaca.
        val boost = if (flat) 1.2f else 1f
        return (base * scale * boost).toInt().coerceIn(0, 0xF2)
    }
}
