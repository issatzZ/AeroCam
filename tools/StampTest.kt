import com.isscdev.aerocam.camera.ExifOrientation
import com.isscdev.aerocam.camera.StampGeometry
import com.isscdev.aerocam.camera.StampSpec
import com.isscdev.aerocam.camera.StampStyle
import com.isscdev.aerocam.camera.StampText

private var count = 0
private fun check(name: String, ok: Boolean) {
    count++
    if (!ok) { println("GAGAL: $name"); kotlin.system.exitProcess(1) }
}

// Jalankan: kotlinc PhotoStamp.kt StampTest.kt -include-runtime -d t.jar && java -cp t.jar StampTestKt
private fun lum(c: Int): Double {
    fun f(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
    return 0.2126 * f((c shr 16) and 0xFF) + 0.7152 * f((c shr 8) and 0xFF) + 0.0722 * f(c and 0xFF)
}
private fun over(fg: Int, base: Int): Int {
    val a = (fg ushr 24) / 255.0
    fun ch(s: Int) = Math.round(((fg shr s) and 0xFF) * a + ((base shr s) and 0xFF) * (1 - a)).toInt()
    return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}
private fun contrast(a: Int, b: Int): Double {
    val l1 = lum(a); val l2 = lum(b)
    return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
}
private fun map(m: FloatArray, x: Float, y: Float) =
    (m[0] * x + m[1] * y + m[2]) to (m[3] * x + m[4] * y + m[5])

fun main() {
    // Shutter
    check("1/100", StampText.shutter(0.01) == "1/100s")
    check("1/60 dari 0.0166", StampText.shutter(0.0166667) == "1/60s")
    check("1/8", StampText.shutter(0.125) == "1/8s")
    check("2 detik", StampText.shutter(2.0) == "2s")
    check("1.5 detik", StampText.shutter(1.5) == "1.5s")
    check("hampir satu detik", StampText.shutter(0.97) == "1s")
    check("nol/null tidak ada", StampText.shutter(0.0) == null && StampText.shutter(null) == null &&
        StampText.shutter(Double.NaN) == null && StampText.shutter(-1.0) == null)
    check("ISO", StampText.iso(645) == "ISO 645" && StampText.iso(0) == null && StampText.iso(null) == null)
    check("baris bacaan lengkap", StampText.exposureLine(0.01, 645) == "1/100s · ISO 645")
    check("hanya shutter", StampText.exposureLine(0.01, null) == "1/100s")
    check("hanya ISO", StampText.exposureLine(null, 100) == "ISO 100")
    check("tanpa data", StampText.exposureLine(null, null) == null)

    // Pembacaan EXIF
    check("eksposur desimal", StampText.parseExposure("0.01") == 0.01)
    check("eksposur pecahan", StampText.parseExposure("1/100") == 0.01)
    check("eksposur rusak", StampText.parseExposure("abc") == null && StampText.parseExposure("1/0") == null &&
        StampText.parseExposure(null) == null)
    check("ISO dibaca", StampText.parseIso("645") == 645 && StampText.parseIso("100,200") == 100 &&
        StampText.parseIso("x") == null)

    // Tanggal
    val d = StampText.parseExifDate("2026:11:30 17:07:12")
    check("tanggal dibaca", d != null && d.toList() == listOf(2026, 11, 30, 17, 7))
    check("baris tanggal", StampText.dateLine(d!!) == "30 Nov 2026 · 17:07")
    check("Mei dan Agu", StampText.dateLine(intArrayOf(2026, 5, 3, 9, 5)) == "3 Mei 2026 · 09:05" &&
        StampText.dateLine(intArrayOf(2026, 8, 31, 23, 59)) == "31 Agu 2026 · 23:59")
    check("tanggal rusak", StampText.parseExifDate("") == null && StampText.parseExifDate(null) == null &&
        StampText.parseExifDate("2026:13:01 10:00:00") == null && StampText.parseExifDate("0000:00:00 00:00:00") == null &&
        StampText.parseExifDate("2026:11:30 25:00:00") == null)

    // Nama
    check("nama kosong pakai perangkat", StampText.title("  ", "24040RN64Y") == "24040RN64Y")
    check("nama pilihan", StampText.title("Gt30 Pro Cash", "x") == "Gt30 Pro Cash")
    check("spasi dirapikan", StampText.title("  Gt30   Pro  ", "x") == "Gt30 Pro")
    check("nama dipotong", StampText.title("a".repeat(60), "x").length == StampText.MAX_NAME)

    // Isi kapsul mengikuti pilihan
    val all = StampSpec("Gt30", StampStyle.DARK, true, true)
    val c = StampText.content(all, "HP", 0.01, 645, d)
    check("isi lengkap", c.title == "Gt30" && c.sub == "AEROCAM" && c.line1 == "1/100s · ISO 645" &&
        c.line2 == "30 Nov 2026 · 17:07")
    val noExp = StampText.content(StampSpec("", StampStyle.DARK, false, true), "HP", 0.01, 645, d)
    check("tanpa eksposur", noExp.line1 == null && noExp.line2 != null && noExp.title == "HP")
    val none = StampText.content(StampSpec("", StampStyle.DARK, false, false), "HP", 0.01, 645, d)
    check("tanpa bacaan kanan", none.line1 == null && none.line2 == null)

    // Gaya: teks terbaca di atas foto putih maupun hitam
    for (s in StampStyle.entries) for (base in listOf(0xFFFFFF, 0x000000, 0x808080)) {
        val bg = over(s.background, base)
        val ratio = contrast(s.text, bg)
        check("${s.key} kontras teks di atas ${Integer.toHexString(base)} = $ratio", ratio >= 4.5)
    }
    check("kunci gaya", StampStyle.fromKey("zzz") == StampStyle.DARK && StampStyle.entries.all { StampStyle.fromKey(it.key) == it })
    check("kunci gaya unik", StampStyle.entries.map { it.key }.toSet().size == StampStyle.entries.size)

    // Ukuran kapsul
    for ((w, h) in listOf(4000 to 3000, 3000 to 4000, 3000 to 3000, 1920 to 1080, 640 to 480, 8160 to 6120)) {
        val b = StampGeometry.box(w, h)
        check("kapsul di dalam gambar ${w}x$h", b.left > 0 && b.right < w && b.top > 0 && b.bottom < h && b.height > 0)
        check("kapsul di bagian bawah ${w}x$h", b.top > h * 0.5f)
        check("kapsul tidak lebih dari seperlima tinggi ${w}x$h", b.height < minOf(w, h) * 0.2f)
    }
    val small = StampGeometry.box(1080, 1440); val big = StampGeometry.box(2160, 2880)
    check("skala linear", Math.abs(big.height / small.height - 2f) < 0.001f && Math.abs(big.nameSize / small.nameSize - 2f) < 0.001f)

    // Orientasi: titik tampilan dipetakan ke piksel mentah
    val w = 4000; val h = 3000
    check("identitas", map(ExifOrientation.toRaw(1, w, h), 10f, 20f) == (10f to 20f))
    check("1 tidak berputar", !ExifOrientation.isTurned(1) && !ExifOrientation.isTurned(3) && ExifOrientation.isTurned(6) &&
        ExifOrientation.isTurned(8))
    check("ukuran tampilan 6", ExifOrientation.visualSize(6, w, h) == (h to w))
    check("ukuran tampilan 3", ExifOrientation.visualSize(3, w, h) == (w to h))
    // Orientasi 6: pojok kiri-atas tampilan = pojok kiri-bawah mentah
    check("6: kiri-atas", map(ExifOrientation.toRaw(6, w, h), 0f, 0f) == (0f to h.toFloat()))
    // Orientasi 8: pojok kiri-atas tampilan = pojok kanan-atas mentah
    check("8: kiri-atas", map(ExifOrientation.toRaw(8, w, h), 0f, 0f) == (w.toFloat() to 0f))
    check("3: kiri-atas", map(ExifOrientation.toRaw(3, w, h), 0f, 0f) == (w.toFloat() to h.toFloat()))
    for (o in 1..8) {
        val (vw, vh) = ExifOrientation.visualSize(o, w, h)
        val m = ExifOrientation.toRaw(o, w, h)
        val corners = listOf(0f to 0f, vw.toFloat() to 0f, 0f to vh.toFloat(), vw.toFloat() to vh.toFloat())
        val mapped = corners.map { map(m, it.first, it.second) }
        check("orientasi $o: pojok jatuh di pojok mentah", mapped.all {
            (it.first == 0f || it.first == w.toFloat()) && (it.second == 0f || it.second == h.toFloat())
        })
        check("orientasi $o: keempat pojok berbeda", mapped.toSet().size == 4)
        // Bawah tampilan (kiri-bawah ke kanan-bawah) harus tepat satu sisi mentah, bukan diagonal.
        val bl = mapped[2]; val br = mapped[3]
        check("orientasi $o: sisi bawah sejajar sumbu", bl.first == br.first || bl.second == br.second)
        check("orientasi $o: matriks 9 angka", m.size == 9 && m[8] == 1f)
    }
    println("$count tes cap info lulus")
}
