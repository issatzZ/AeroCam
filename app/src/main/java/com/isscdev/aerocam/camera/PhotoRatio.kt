package com.isscdev.aerocam.camera

/**
 * Rasio foto. 4:3 dan 16:9 memakai ukuran asli dari kamera; 1:1 dipotong dari sumber 4:3
 * oleh CameraX. Tanpa API Android agar bisa dites.
 */
enum class PhotoRatio(
    val label: String,
    /** Tinggi dibagi lebar saat HP tegak. */
    val portrait: Float
) {
    STANDARD("4:3", 4f / 3f),
    WIDE("16:9", 16f / 9f),
    SQUARE("1:1", 1f);

    /** Apakah ukuran sensor (lebar x tinggi, mendatar) bisa menjadi sumber rasio ini. */
    fun accepts(width: Int, height: Int): Boolean {
        if (height <= 0) return false
        val value = width.toFloat() / height
        return if (this == WIDE) value in 1.70f..1.82f else value in 1.30f..1.37f
    }

    /** Ukuran hasil foto dari ukuran sumber. */
    fun outputOf(width: Int, height: Int): Pair<Int, Int> =
        if (this == SQUARE) minOf(width, height).let { it to it } else width to height

    companion object {
        /**
         * Memotong foto 1:1 berarti mendekode gambar di memori. Sumber dibatasi agar foto
         * beresolusi sangat besar tidak membuat aplikasi kehabisan memori.
         */
        const val SQUARE_SOURCE_LIMIT = 17_000_000L

        private const val MAX_CHOICES = 8

        fun fromName(name: String?): PhotoRatio? = entries.firstOrNull { it.name == name }

        fun effective(wanted: PhotoRatio, available: List<PhotoRatio>): PhotoRatio =
            if (wanted in available) wanted else STANDARD

        fun next(current: PhotoRatio, available: List<PhotoRatio>): PhotoRatio {
            if (available.isEmpty()) return STANDARD
            return available[(available.indexOf(current) + 1) % available.size]
        }

        /** Pilihan resolusi untuk [ratio]; [sorted] harus urut dari yang terbesar. */
        fun <T> choices(sorted: List<T>, ratio: PhotoRatio, width: (T) -> Int, height: (T) -> Int): List<T> {
            val matching = sorted.filter { ratio.accepts(width(it), height(it)) }
            if (ratio != SQUARE) return matching.take(MAX_CHOICES)
            val safe = matching.filter { width(it).toLong() * height(it) <= SQUARE_SOURCE_LIMIT }
            // Jika semua ukuran terlalu besar, hanya yang terkecil yang ditawarkan.
            return safe.ifEmpty { matching.takeLast(1) }.take(MAX_CHOICES)
        }
    }
}
