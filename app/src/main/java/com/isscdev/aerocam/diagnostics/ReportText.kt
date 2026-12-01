package com.isscdev.aerocam.diagnostics

/** Pengolahan teks laporan. Tanpa API Android agar bisa dites. */
object ReportText {
    private const val SEPARATOR = "\n=====\n"

    private val URIS = Regex("(content|file)://[^\\s'\"()\\[\\]{},]+")
    /** Path penyimpanan perangkat; dibaca sampai tanda kutip, titik dua, atau akhir baris. */
    private val PATHS = Regex("/(storage|sdcard|data|mnt)/[^:'\"()\\[\\]{},\\n]+")

    /** Membuang URI dan path file supaya nama atau isi folder pengguna tidak ikut terkirim. */
    fun scrub(text: String): String = PATHS.replace(URIS.replace(text, "[alamat disembunyikan]"), "[path disembunyikan]")

    /** Memotong bagian tengah agar awal jejak dan penyebab paling bawah tetap ada. */
    fun shorten(text: String, limit: Int): String {
        if (text.length <= limit) return text
        val head = limit * 2 / 3
        val tail = limit - head
        return text.take(head) + "\n... dipotong ...\n" + text.takeLast(tail)
    }

    fun entries(stored: String): List<String> =
        stored.split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }

    /** Menambah catatan baru dan hanya menyimpan [keep] yang terakhir. */
    fun append(stored: String, entry: String, keep: Int): String =
        (entries(stored) + entry.replace(SEPARATOR, "\n").trim()).takeLast(keep).joinToString(SEPARATOR)

    /** Isi catatan tanpa baris waktunya, untuk mengenali kejadian yang sama berulang. */
    fun signature(entry: String): String = entry.lineSequence().drop(1).take(2).joinToString("\n")
}
