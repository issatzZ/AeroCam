package com.isscdev.aerocam.camera

import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class LensKind { ULTRAWIDE, TELE }

/** Data satu kamera belakang, persis seperti dilaporkan hardware. */
data class LensSpec(
    val id: String,
    val focalMm: Float,
    val sensorWidthMm: Float,
    val sensorHeightMm: Float,
    val maxPixels: Long
)

/** Lensa tambahan yang punya ID kamera sendiri. [ratio] relatif terhadap lensa utama. */
data class AuxLens(val id: String, val ratio: Float, val kind: LensKind)

/** Satu tombol zoom: angka yang ditampilkan, kamera yang dipakai, dan zoom pada kamera itu. */
data class ZoomStop(val ratio: Float, val lensId: String?, val zoom: Float)

/** Aturan memilih lensa dan menyusun tombol zoom. Tanpa API Android agar bisa dites. */
object Lenses {
    /** Kamera di bawah ini umumnya sensor makro atau kedalaman, jadi tidak ditawarkan. */
    private const val MIN_PIXELS = 4_000_000L

    /** Pembesaran relatif dari sudut pandang diagonal; null jika datanya tidak wajar. */
    fun relativeZoom(main: LensSpec, other: LensSpec): Float? {
        fun reach(lens: LensSpec): Float? {
            val diagonal = sqrt(
                lens.sensorWidthMm * lens.sensorWidthMm + lens.sensorHeightMm * lens.sensorHeightMm
            )
            return if (lens.focalMm > 0f && diagonal > 0f) lens.focalMm / diagonal else null
        }
        val base = reach(main) ?: return null
        val target = reach(other) ?: return null
        return (target / base).takeIf { it.isFinite() }
    }

    /**
     * Paling banyak satu ultrawide dan satu telephoto. [mainMinZoom] di bawah 1 berarti kamera
     * utama sudah menjangkau ultrawide lewat zoom, jadi tidak perlu tombol terpisah.
     */
    fun pick(main: LensSpec, others: List<LensSpec>, mainMinZoom: Float): List<AuxLens> {
        val candidates = others
            .filter { it.id != main.id && it.maxPixels >= MIN_PIXELS }
            .mapNotNull { spec -> relativeZoom(main, spec)?.let { spec to it } }
        val result = mutableListOf<AuxLens>()
        if (mainMinZoom >= 0.95f) {
            candidates.filter { it.second in 0.3f..0.8f }.minByOrNull { it.second }?.let {
                result += AuxLens(it.first.id, round(it.second), LensKind.ULTRAWIDE)
            }
        }
        candidates.filter { it.second in 1.8f..10f }.maxByOrNull { it.first.maxPixels }?.let {
            result += AuxLens(it.first.id, round(it.second), LensKind.TELE)
        }
        return result
    }

    /** Tombol zoom hanya untuk rasio yang benar-benar bisa dipakai. */
    fun stops(mainMin: Float, mainMax: Float, lenses: List<AuxLens>): List<ZoomStop> {
        val stops = mutableListOf<ZoomStop>()
        if (mainMin < 0.95f) stops += ZoomStop(mainMin, null, mainMin)
        listOf(1f, 2f, 5f).forEach {
            if (it >= mainMin && it <= mainMax) stops += ZoomStop(it, null, it)
        }
        lenses.forEach { lens ->
            // Lensa optik menggantikan tombol zoom digital yang angkanya berdekatan.
            if (lens.kind == LensKind.TELE) {
                stops.removeAll { it.lensId == null && it.ratio > 1.05f && near(it.ratio, lens.ratio) }
            }
            stops += ZoomStop(lens.ratio, lens.id, 1f)
        }
        return stops.sortedBy { it.ratio }
    }

    /** Tombol yang menyala: pada kamera aktif, yang terbesar di bawah zoom sekarang. */
    fun activeIndex(stops: List<ZoomStop>, lensId: String?, zoom: Float): Int {
        val same = stops.indices.filter { stops[it].lensId == lensId }
        return same.lastOrNull { zoom >= stops[it].zoom - 0.05f } ?: same.firstOrNull() ?: -1
    }

    private fun near(a: Float, b: Float) = a / b in 0.85f..1.15f

    private fun round(value: Float) = (value * 10).roundToInt() / 10f
}
