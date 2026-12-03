package com.isscdev.aerocam.camera

/**
 * Filter warna foto. Setiap filter adalah satu matriks warna 4x5 (urutan baris sama dengan
 * android.graphics.ColorMatrix). Preview memakai matriks ini lewat ColorMatrixColorFilter dan
 * foto disimpan dengan rumus yang sama persis, sehingga hasil mengikuti preview.
 * Tanpa API Android agar bisa dites.
 */
enum class PhotoFilter(val key: String, val matrix: FloatArray) {
    NONE("none", identity()),
    DRAMATIC("dramatic", then(saturation(1.1f), contrast(1.22f, 0.55f))),
    WARM("warm", then(gains(1.08f, 1.02f, 0.88f), saturation(1.05f))),
    COOL("cool", then(gains(0.90f, 1.0f, 1.1f), saturation(1.03f))),
    MONO("mono", then(saturation(0f), contrast(1.12f, 0.5f)));

    val isNone: Boolean get() = this == NONE

    /** Satu piksel ARGB (non-premultiplied, alfa tetap). */
    fun apply(argb: Int): Int = FilterMath.apply(coefficients, argb)

    /** Matriks dalam bentuk bilangan bulat 8 bit pecahan untuk pemrosesan foto yang cepat. */
    internal val coefficients: IntArray = IntArray(20) { i ->
        // Kolom ke-5 adalah offset pada skala 0..255; kolom lain pengali. Keduanya dikali 256.
        Math.round(matrix[i] * 256f)
    }

    companion object {
        fun fromKey(key: String?): PhotoFilter = entries.firstOrNull { it.key == key } ?: NONE

        fun next(current: PhotoFilter): PhotoFilter = entries[(current.ordinal + 1) % entries.size]
    }
}

private fun identity() = floatArrayOf(
    1f, 0f, 0f, 0f, 0f,
    0f, 1f, 0f, 0f, 0f,
    0f, 0f, 1f, 0f, 0f,
    0f, 0f, 0f, 1f, 0f
)

/** Sama dengan ColorMatrix.setSaturation: bobot luma Rec.601. */
private fun saturation(s: Float): FloatArray {
    val ir = (1f - s) * 0.213f
    val ig = (1f - s) * 0.715f
    val ib = (1f - s) * 0.072f
    return floatArrayOf(
        ir + s, ig, ib, 0f, 0f,
        ir, ig + s, ib, 0f, 0f,
        ir, ig, ib + s, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )
}

/** Kontras terhadap titik tengah [pivot] (0..1). */
private fun contrast(c: Float, pivot: Float): FloatArray {
    val offset = 255f * pivot * (1f - c)
    return floatArrayOf(
        c, 0f, 0f, 0f, offset,
        0f, c, 0f, 0f, offset,
        0f, 0f, c, 0f, offset,
        0f, 0f, 0f, 1f, 0f
    )
}

private fun gains(r: Float, g: Float, b: Float) = floatArrayOf(
    r, 0f, 0f, 0f, 0f,
    0f, g, 0f, 0f, 0f,
    0f, 0f, b, 0f, 0f,
    0f, 0f, 0f, 1f, 0f
)

/** Hasil menerapkan [first] lebih dulu, lalu [second]. */
private fun then(first: FloatArray, second: FloatArray): FloatArray {
    val out = FloatArray(20)
    for (row in 0 until 4) {
        for (col in 0 until 5) {
            var sum = 0f
            for (k in 0 until 4) sum += second[row * 5 + k] * first[k * 5 + col]
            if (col == 4) sum += second[row * 5 + 4]
            out[row * 5 + col] = sum
        }
    }
    return out
}

object FilterMath {
    /**
     * Rumus bilangan bulat: pengali dalam 1/256, offset dalam 1/256 level warna.
     * Hasil dibulatkan dan dibatasi ke 0..255.
     */
    fun apply(c: IntArray, argb: Int): Int {
        val a = argb ushr 24
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val nr = clamp((c[0] * r + c[1] * g + c[2] * b + c[4] + 128) shr 8)
        val ng = clamp((c[5] * r + c[6] * g + c[7] * b + c[9] + 128) shr 8)
        val nb = clamp((c[10] * r + c[11] * g + c[12] * b + c[14] + 128) shr 8)
        return (a shl 24) or (nr shl 16) or (ng shl 8) or nb
    }

    private fun clamp(v: Int) = if (v < 0) 0 else if (v > 255) 255 else v

    /** Memproses [count] piksel dari [pixels] di tempat. */
    fun applyAll(c: IntArray, pixels: IntArray, count: Int) {
        for (i in 0 until count) pixels[i] = apply(c, pixels[i])
    }
}
