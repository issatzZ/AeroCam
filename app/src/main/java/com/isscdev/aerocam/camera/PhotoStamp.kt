package com.isscdev.aerocam.camera

import java.util.Locale

/** Tampilan kapsul cap info. Warna dalam ARGB. */
enum class StampStyle(
    val key: String,
    val label: String,
    val background: Int,
    val border: Int,
    val text: Int,
    val sub: Int,
    val divider: Int
) {
    DARK("dark", "Gelap", 0xB8121418.toInt(), 0x33FFFFFF, 0xFFFFFFFF.toInt(), 0xFF82CAFF.toInt(), 0x40FFFFFF),
    LIGHT("light", "Terang", 0xD9F4F6F9.toInt(), 0x26000000, 0xFF14181E.toInt(), 0xFF1F6FB0.toInt(), 0x33000000),
    ACCENT("accent", "Biru", 0xE082CAFF.toInt(), 0x40FFFFFF, 0xFF08202F.toInt(), 0xFF08202F.toInt(), 0x3308202F);

    companion object {
        fun fromKey(key: String?): StampStyle = entries.firstOrNull { it.key == key } ?: DARK
    }
}

/** Pilihan pengguna untuk cap info. */
class StampSpec(
    val name: String,
    val style: StampStyle,
    val showExposure: Boolean,
    val showDate: Boolean
)

/** Isi teks kapsul. [line1] dan [line2] bisa kosong dan tidak digambar bila kosong. */
class StampContent(val title: String, val sub: String, val line1: String?, val line2: String?)

object StampText {
    const val APP_NAME = "AEROCAM"
    const val MAX_NAME = 28

    private val MONTHS = arrayOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")

    /** Nama pilihan pengguna; kosong berarti memakai nama perangkat. */
    fun title(custom: String, deviceName: String): String {
        val clean = custom.trim().replace(Regex("\\s+"), " ")
        val chosen = if (clean.isEmpty()) deviceName.trim() else clean
        return if (chosen.length > MAX_NAME) chosen.take(MAX_NAME).trimEnd() else chosen
    }

    /** "1/100s" untuk di bawah satu detik, "2s" atau "1.5s" untuk yang lebih lama. */
    fun shutter(seconds: Double?): String? {
        if (seconds == null || seconds.isNaN() || seconds <= 0.0) return null
        if (seconds < 0.95) return "1/${Math.round(1.0 / seconds)}s"
        val whole = Math.round(seconds)
        return if (Math.abs(seconds - whole) < 0.05) "${whole}s" else String.format(Locale.US, "%.1fs", seconds)
    }

    fun iso(value: Int?): String? = if (value == null || value <= 0) null else "ISO $value"

    fun exposureLine(seconds: Double?, iso: Int?): String? =
        listOfNotNull(shutter(seconds), iso(iso)).takeIf { it.isNotEmpty() }?.joinToString(" · ")

    /** Membaca ExposureTime EXIF: "0.01" atau "1/100". */
    fun parseExposure(raw: String?): Double? {
        val text = raw?.trim() ?: return null
        val slash = text.indexOf('/')
        return if (slash > 0) {
            val top = text.substring(0, slash).toDoubleOrNull()
            val bottom = text.substring(slash + 1).toDoubleOrNull()
            if (top != null && bottom != null && bottom != 0.0) top / bottom else null
        } else text.toDoubleOrNull()
    }

    fun parseIso(raw: String?): Int? = raw?.trim()?.substringBefore(',')?.toIntOrNull()

    /** "2026:11:30 17:07:12" menjadi [tahun, bulan, hari, jam, menit]; null bila tidak valid. */
    fun parseExifDate(raw: String?): IntArray? {
        val m = Regex("^(\\d{4}):(\\d{2}):(\\d{2})[ T](\\d{2}):(\\d{2})(?::\\d{2})?").find(raw?.trim() ?: return null)
            ?: return null
        val v = m.groupValues.drop(1).map { it.toInt() }
        if (v[1] !in 1..12 || v[2] !in 1..31 || v[3] !in 0..23 || v[4] !in 0..59 || v[0] < 1970) return null
        return v.toIntArray()
    }

    /** "30 Nov 2026 · 17:07". */
    fun dateLine(p: IntArray): String =
        String.format(Locale.US, "%d %s %d · %02d:%02d", p[2], MONTHS[p[1] - 1], p[0], p[3], p[4])

    fun content(spec: StampSpec, deviceName: String, seconds: Double?, iso: Int?, date: IntArray?): StampContent =
        StampContent(
            title = title(spec.name, deviceName),
            sub = APP_NAME,
            line1 = if (spec.showExposure) exposureLine(seconds, iso) else null,
            line2 = if (spec.showDate && date != null) dateLine(date) else null
        )
}

/** Ukuran kapsul, semuanya berskala terhadap sisi pendek gambar (acuan 1080 piksel). */
class StampBox(
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val unit: Float
) {
    val height: Float get() = bottom - top
    val radius: Float get() = height / 2f
    val padding: Float get() = 34f * unit
    val nameSize: Float get() = 33f * unit
    val subSize: Float get() = 19f * unit
    val lineSize: Float get() = 26f * unit
    val gap: Float get() = 26f * unit
    val stroke: Float get() = 2f * unit
}

object StampGeometry {
    /** Kapsul selebar gambar dikurangi margin, menempel di bawah, dalam ruang pandang (sudah ditegakkan). */
    fun box(visualWidth: Int, visualHeight: Int): StampBox {
        val unit = minOf(visualWidth, visualHeight) / 1080f
        val margin = 46f * unit
        val height = 92f * unit
        val bottom = visualHeight - 40f * unit
        return StampBox(margin, bottom - height, visualWidth - margin, bottom, unit)
    }
}

/**
 * Orientasi EXIF: gambar disimpan dalam piksel mentah dan diputar saat ditampilkan. Cap digambar
 * di ruang tampilan (tegak) lalu dipetakan ke piksel mentah dengan matriks ini.
 */
object ExifOrientation {
    fun isTurned(orientation: Int) = orientation in 5..8

    /** Ukuran gambar setelah ditegakkan: (lebar, tinggi). */
    fun visualSize(orientation: Int, rawWidth: Int, rawHeight: Int): Pair<Int, Int> =
        if (isTurned(orientation)) rawHeight to rawWidth else rawWidth to rawHeight

    /**
     * Matriks 3x3 (urutan android.graphics.Matrix: SCALE_X, SKEW_X, TRANS_X, SKEW_Y, SCALE_Y,
     * TRANS_Y, 0, 0, 1) dari titik tampilan ke titik piksel mentah.
     */
    fun toRaw(orientation: Int, rawWidth: Int, rawHeight: Int): FloatArray {
        val w = rawWidth.toFloat()
        val h = rawHeight.toFloat()
        // rawX = a*vx + c*vy + e ; rawY = b*vx + d*vy + f
        val (a, b, c, d, e, f) = when (orientation) {
            2 -> Six(-1f, 0f, 0f, 1f, w, 0f)
            3 -> Six(-1f, 0f, 0f, -1f, w, h)
            4 -> Six(1f, 0f, 0f, -1f, 0f, h)
            5 -> Six(0f, 1f, 1f, 0f, 0f, 0f)
            6 -> Six(0f, -1f, 1f, 0f, 0f, h)
            7 -> Six(0f, -1f, -1f, 0f, w, h)
            8 -> Six(0f, 1f, -1f, 0f, w, 0f)
            else -> Six(1f, 0f, 0f, 1f, 0f, 0f)
        }
        return floatArrayOf(a, c, e, b, d, f, 0f, 0f, 1f)
    }

    private data class Six(
        val a: Float, val b: Float, val c: Float, val d: Float, val e: Float, val f: Float
    )
}
