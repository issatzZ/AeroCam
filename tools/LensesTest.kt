import com.isscdev.aerocam.camera.AuxLens
import com.isscdev.aerocam.camera.LensKind
import com.isscdev.aerocam.camera.LensSpec
import com.isscdev.aerocam.camera.Lenses
import com.isscdev.aerocam.camera.ZoomStop

private var count = 0
private fun check(name: String, ok: Boolean) {
    count++
    if (!ok) { println("GAGAL: $name"); kotlin.system.exitProcess(1) }
}

// Jalankan: kotlinc Lenses.kt LensesTest.kt -include-runtime -d t.jar && java -jar t.jar
fun main() {
    // Angka contoh buatan yang mendekati susunan ponsel tiga kamera.
    val main = LensSpec("0", 5.4f, 7.4f, 5.6f, 50_000_000)
    val wide = LensSpec("2", 1.8f, 4.6f, 3.5f, 8_000_000)
    val tele = LensSpec("3", 9.0f, 4.6f, 3.5f, 10_000_000)
    val macro = LensSpec("4", 1.7f, 3.0f, 2.2f, 2_000_000)

    check("rasio diri sendiri 1", Lenses.relativeZoom(main, main) == 1f)
    check("data nol ditolak", Lenses.relativeZoom(main, wide.copy(focalMm = 0f)) == null)
    check("sensor nol ditolak", Lenses.relativeZoom(main, wide.copy(sensorWidthMm = 0f, sensorHeightMm = 0f)) == null)

    val picked = Lenses.pick(main, listOf(wide, tele, macro), 1f)
    check("ultrawide dan tele", picked.map { it.kind } == listOf(LensKind.ULTRAWIDE, LensKind.TELE))
    check("id benar", picked.map { it.id } == listOf("2", "3"))
    check("rasio dibulatkan", picked[0].ratio == 0.5f || picked[0].ratio == 0.6f)
    check("sensor 2MP diabaikan", Lenses.pick(main, listOf(macro), 1f).isEmpty())
    check("kamera utama tidak dihitung", Lenses.pick(main, listOf(main), 1f).isEmpty())
    check("ultrawide sudah ada di zoom utama",
        Lenses.pick(main, listOf(wide), 0.6f).isEmpty())
    check("kamera dengan sudut mirip diabaikan",
        Lenses.pick(main, listOf(main.copy(id = "9", focalMm = 5.0f)), 1f).isEmpty())

    val plain = Lenses.stops(1f, 8f, emptyList())
    check("tanpa lensa tambahan", plain.map { it.ratio } == listOf(1f, 2f, 5f))
    check("zoom terbatas", Lenses.stops(1f, 1f, emptyList()).map { it.ratio } == listOf(1f))
    check("ultrawide lewat zoom utama",
        Lenses.stops(0.6f, 4f, emptyList()).first() == ZoomStop(0.6f, null, 0.6f))

    val lenses = listOf(AuxLens("2", 0.6f, LensKind.ULTRAWIDE), AuxLens("3", 2.1f, LensKind.TELE))
    val stops = Lenses.stops(1f, 8f, lenses)
    check("urutan tombol", stops.map { it.ratio } == listOf(0.6f, 1f, 2.1f, 5f))
    check("lensa tambahan mulai dari zoom 1", stops.filter { it.lensId != null }.all { it.zoom == 1f })

    check("aktif di utama 1x", Lenses.activeIndex(stops, null, 1f) == 1)
    check("aktif di utama 3x", Lenses.activeIndex(stops, null, 3f) == 1)
    check("aktif di utama 6x", Lenses.activeIndex(stops, null, 6f) == 3)
    check("aktif di ultrawide", Lenses.activeIndex(stops, "2", 1.4f) == 0)
    check("aktif di tele", Lenses.activeIndex(stops, "3", 1f) == 2)
    check("kosong aman", Lenses.activeIndex(emptyList(), null, 1f) == -1)
    println("$count tes lensa lulus")
}
