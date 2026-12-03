import com.isscdev.aerocam.camera.CinemaFormat
import com.isscdev.aerocam.camera.FilterProcessor
import com.isscdev.aerocam.camera.PhotoFilter

private var count = 0
private fun check(name: String, ok: Boolean) {
    count++
    if (!ok) { println("GAGAL: $name"); kotlin.system.exitProcess(1) }
}

// Jalankan: kotlinc PhotoFilter.kt CinemaFormat.kt FilterTest.kt -include-runtime -d t.jar && java -jar t.jar
// Dikompilasi dengan android.jar (-classpath ... -no-jdk tidak dipakai); hanya fungsi murni yang dipanggil.
private fun ch(c: Int, shift: Int) = (c shr shift) and 0xFF
private fun clamp(v: Float) = Math.round(v).coerceIn(0, 255)

/** Rujukan terpisah dari matriks: rumus per langkah dalam bilangan pecahan. */
private fun reference(filter: PhotoFilter, r: Int, g: Int, b: Int): Triple<Int, Int, Int> {
    fun sat(s: Float, t: Triple<Float, Float, Float>): Triple<Float, Float, Float> {
        val luma = 0.213f * t.first + 0.715f * t.second + 0.072f * t.third
        return Triple(luma + (t.first - luma) * s, luma + (t.second - luma) * s, luma + (t.third - luma) * s)
    }
    fun con(c: Float, pivot: Float, t: Triple<Float, Float, Float>): Triple<Float, Float, Float> {
        val o = 255f * pivot * (1 - c)
        return Triple(t.first * c + o, t.second * c + o, t.third * c + o)
    }
    fun gain(x: Float, y: Float, z: Float, t: Triple<Float, Float, Float>) =
        Triple(t.first * x, t.second * y, t.third * z)
    val p = Triple(r.toFloat(), g.toFloat(), b.toFloat())
    val out = when (filter) {
        PhotoFilter.NONE -> p
        PhotoFilter.DRAMATIC -> con(1.22f, 0.55f, sat(1.1f, p))
        PhotoFilter.WARM -> sat(1.05f, gain(1.08f, 1.02f, 0.88f, p))
        PhotoFilter.COOL -> sat(1.03f, gain(0.90f, 1.0f, 1.1f, p))
        PhotoFilter.MONO -> con(1.12f, 0.5f, sat(0f, p))
    }
    return Triple(clamp(out.first), clamp(out.second), clamp(out.third))
}

fun main() {
    // Tanpa filter, piksel tidak berubah sama sekali.
    val levels = listOf(0, 1, 37, 64, 128, 129, 200, 254, 255)
    for (r in levels) for (g in levels) for (b in levels) {
        val px = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        check("asli tidak berubah $r,$g,$b", PhotoFilter.NONE.apply(px) == px)
    }

    // Hasil rumus bilangan bulat sama dengan rumus pecahan (selisih paling banyak 1 level).
    var worst = 0
    for (f in PhotoFilter.entries) for (r in levels) for (g in levels) for (b in levels) {
        val out = f.apply((0xFF shl 24) or (r shl 16) or (g shl 8) or b)
        val ref = reference(f, r, g, b)
        val diff = maxOf(Math.abs(ch(out, 16) - ref.first), Math.abs(ch(out, 8) - ref.second),
            Math.abs(ch(out, 0) - ref.third))
        if (diff > worst) worst = diff
    }
    check("selisih paling banyak 1 level (maks $worst)", worst <= 1)

    // Alfa dipertahankan.
    check("alfa tetap", ch(PhotoFilter.WARM.apply(0x80_70_90_B0.toInt()), 24) == 0x80)

    // Sifat filter.
    val gray = (0xFF shl 24) or (120 shl 16) or (120 shl 8) or 120
    val warm = PhotoFilter.WARM.apply(gray)
    check("hangat: merah naik, biru turun", ch(warm, 16) > 120 && ch(warm, 0) < 120)
    val cool = PhotoFilter.COOL.apply(gray)
    check("dingin: biru naik, merah turun", ch(cool, 0) > 120 && ch(cool, 16) < 120)
    val vivid = (0xFF shl 24) or (200 shl 16) or (90 shl 8) or 60
    val mono = PhotoFilter.MONO.apply(vivid)
    check("mono: ketiga kanal sama", ch(mono, 16) == ch(mono, 8) && ch(mono, 8) == ch(mono, 0))
    val dramatic = PhotoFilter.DRAMATIC.apply(0xFF_C0_C0_C0.toInt())
    check("dramatis: terang jadi lebih terang", ch(dramatic, 16) > 0xC0)
    val dark = PhotoFilter.DRAMATIC.apply(0xFF_30_30_30.toInt())
    check("dramatis: gelap jadi lebih gelap", ch(dark, 16) < 0x30)
    check("hitam dan putih tetap dalam batas", PhotoFilter.DRAMATIC.apply(0xFF000000.toInt()) ushr 24 == 0xFF &&
        ch(PhotoFilter.DRAMATIC.apply(0xFFFFFFFF.toInt()), 16) == 255)

    // Matriks: 20 angka, baris alfa tidak diubah.
    for (f in PhotoFilter.entries) {
        check("${f.key}: 20 angka", f.matrix.size == 20)
        check("${f.key}: baris alfa", f.matrix.slice(15..19) == listOf(0f, 0f, 0f, 1f, 0f))
    }

    // Pilihan dan penyimpanan.
    check("urutan filter", PhotoFilter.next(PhotoFilter.NONE) == PhotoFilter.DRAMATIC)
    check("kembali ke asli", PhotoFilter.next(PhotoFilter.MONO) == PhotoFilter.NONE)
    check("kunci tak dikenal jadi asli", PhotoFilter.fromKey("xyz") == PhotoFilter.NONE &&
        PhotoFilter.fromKey(null) == PhotoFilter.NONE)
    check("kunci dibaca balik", PhotoFilter.entries.all { PhotoFilter.fromKey(it.key) == it })
    check("kunci unik", PhotoFilter.entries.map { it.key }.toSet().size == PhotoFilter.entries.size)

    // Pemrosesan blok.
    val block = IntArray(4) { 0xFF_80_80_80.toInt() }
    com.isscdev.aerocam.camera.FilterMath.applyAll(PhotoFilter.MONO.coefficients, block, 3)
    check("hanya sejumlah yang diminta", block[3] == 0xFF_80_80_80.toInt() && block[0] != 0)

    // Sinematik: FPS.
    check("24 dipilih bila ada", CinemaFormat.targetFps(listOf(24, 30, 60), 30) == 24)
    check("pilihan pengguna bila 24 tak ada", CinemaFormat.targetFps(listOf(30, 60), 60) == 60)
    check("tanpa FPS cocok = bawaan kamera", CinemaFormat.targetFps(listOf(30), 60) == null)
    check("daftar kosong = bawaan kamera", CinemaFormat.targetFps(emptyList(), 30) == null)
    check("rasio 2,39", Math.abs(CinemaFormat.ASPECT - 2.39f) < 0.001f)
    check("potongan 1080p tegak", CinemaFormat.outputOf(1080, 1920) == (1080 to 452))
    check("potongan 4K tegak", CinemaFormat.outputOf(2160, 3840) == (2160 to 904))
    check("sumber mendatar tetap lebar kecil", CinemaFormat.outputOf(1920, 1080) == (1080 to 452))
    check("tinggi bingkai tegak", Math.abs(CinemaFormat.PORTRAIT - 0.4184f) < 0.001f)

    // Penjaga memori: foto 12 MP butuh 48 MB bitmap.
    val gb = 1024L * 1024 * 1024
    check("12 MP muat di heap 512 MB", FilterProcessor.fitsInMemory(4000, 3000, 512L * 1024 * 1024))
    check("12 MP tidak muat di heap 96 MB", !FilterProcessor.fitsInMemory(4000, 3000, 96L * 1024 * 1024))
    check("50 MP tidak muat di heap 256 MB", !FilterProcessor.fitsInMemory(8160, 6120, 256L * 1024 * 1024))
    check("50 MP muat di heap 1 GB", FilterProcessor.fitsInMemory(8160, 6120, gb))
    check("ukuran nol ditolak", !FilterProcessor.fitsInMemory(0, 3000, gb))

    println("$count tes filter dan Sinematik lulus")
}
