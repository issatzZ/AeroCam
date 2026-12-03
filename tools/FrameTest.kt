import com.isscdev.aerocam.camera.PhotoRatio
import com.isscdev.aerocam.livephoto.LiveCrop
import com.isscdev.aerocam.livephoto.PlaneCopier
import com.isscdev.aerocam.ui.Frame
import com.isscdev.aerocam.ui.Placement
import java.nio.ByteBuffer

private var count = 0
private fun check(name: String, ok: Boolean) {
    count++
    if (!ok) { println("GAGAL: $name"); kotlin.system.exitProcess(1) }
}

// Jalankan: kotlinc PhotoRatio.kt LiveCrop.kt PlaneCopier.kt Placement.kt FrameTest.kt \
//   -include-runtime -d t.jar && java -jar t.jar
fun main() {
    // Rasio foto
    check("4:3 menerima sensor 4:3", PhotoRatio.STANDARD.accepts(4000, 3000))
    check("4:3 menolak 16:9", !PhotoRatio.STANDARD.accepts(1920, 1080))
    check("16:9 menerima 4000x2250", PhotoRatio.WIDE.accepts(4000, 2250))
    check("1:1 bersumber dari 4:3", PhotoRatio.SQUARE.accepts(4000, 3000))
    check("tinggi nol ditolak", !PhotoRatio.STANDARD.accepts(4000, 0))
    check("hasil persegi", PhotoRatio.SQUARE.outputOf(4000, 3000) == (3000 to 3000))
    check("hasil lain tetap", PhotoRatio.WIDE.outputOf(1920, 1080) == (1920 to 1080))

    val sizes = listOf(12000 to 9000, 4640 to 3480, 4000 to 3000, 4000 to 2250, 3264 to 2448, 1920 to 1080)
    fun pick(r: PhotoRatio, list: List<Pair<Int, Int>>) = PhotoRatio.choices(list, r, { it.first }, { it.second })
    check("pilihan 4:3", pick(PhotoRatio.STANDARD, sizes) ==
        listOf(12000 to 9000, 4640 to 3480, 4000 to 3000, 3264 to 2448))
    check("pilihan 16:9", pick(PhotoRatio.WIDE, sizes) == listOf(4000 to 2250, 1920 to 1080))
    check("1:1 melewati sumber raksasa", pick(PhotoRatio.SQUARE, sizes).first() == (4640 to 3480))
    check("1:1 tetap punya pilihan", pick(PhotoRatio.SQUARE, listOf(12000 to 9000, 8000 to 6000)) ==
        listOf(8000 to 6000))
    check("paling banyak delapan", pick(PhotoRatio.STANDARD, List(12) { 4000 to 3000 }).size == 8)

    val all = PhotoRatio.entries.toList()
    check("urutan ganti", PhotoRatio.next(PhotoRatio.STANDARD, all) == PhotoRatio.WIDE)
    check("kembali ke awal", PhotoRatio.next(PhotoRatio.SQUARE, all) == PhotoRatio.STANDARD)
    check("lewati yang tak ada", PhotoRatio.next(
        PhotoRatio.STANDARD, listOf(PhotoRatio.STANDARD, PhotoRatio.SQUARE)) == PhotoRatio.SQUARE)
    check("tidak didukung jadi 4:3",
        PhotoRatio.effective(PhotoRatio.WIDE, listOf(PhotoRatio.STANDARD)) == PhotoRatio.STANDARD)
    check("nama tersimpan", PhotoRatio.fromName("SQUARE") == PhotoRatio.SQUARE && PhotoRatio.fromName(null) == null)

    // Potongan klip Live
    check("frame penuh", LiveCrop.of(960, 720, 0, 0, 960, 720) == LiveCrop(0, 0, 960, 720))
    check("frame penuh ganjil dibuat genap", LiveCrop.of(961, 721, 0, 0, 961, 721) == LiveCrop(0, 0, 960, 720))
    check("persegi 720", LiveCrop.of(960, 720, 120, 0, 840, 720) == LiveCrop(120, 0, 720, 720))
    check("persegi 480", LiveCrop.of(640, 480, 80, 0, 560, 480) == LiveCrop(80, 0, 480, 480))
    val odd = LiveCrop.of(1440, 1080, 180, 0, 1260, 1080)
    check("kelipatan 16 dan tetap persegi", odd.width == 1072 && odd.height == 1072)
    check("posisi genap", odd.left % 2 == 0 && odd.top % 2 == 0)
    check("tetap di dalam frame", odd.left + odd.width <= 1440 && odd.top + odd.height <= 1080)
    val nearly = LiveCrop.of(960, 720, 120, 0, 840, 719)
    check("hampir persegi tetap persegi", nearly.width == nearly.height)
    check("area kosong memakai frame penuh", LiveCrop.of(640, 480, 0, 0, 0, 0) == LiveCrop(0, 0, 640, 480))
    check("area di luar batas dijepit", LiveCrop.of(640, 480, -5, -5, 900, 900) == LiveCrop(0, 0, 640, 480))

    // Menyalin dari area potong: baris sumber lebih lebar daripada gambar.
    val rowStride = 20
    val source = ByteBuffer.allocate(rowStride * 8)
    for (i in 0 until source.capacity()) source.put(i, i.toByte())
    val view = source.duplicate()
    view.position(2 * rowStride + 4)
    val target = ByteBuffer.allocate(6 * 4)
    PlaneCopier.copy(view, rowStride, 1, target, 6, 1, 6, 4, false, false)
    check("isi sesuai area potong", (0 until 4).all { y ->
        (0 until 6).all { x -> target.get(y * 6 + x) == ((y + 2) * rowStride + x + 4).toByte() }
    })
    val mirrored = ByteBuffer.allocate(6 * 4)
    PlaneCopier.copy(view, rowStride, 1, mirrored, 6, 1, 6, 4, false, true)
    check("cermin pada area potong", mirrored.get(0) == (2 * rowStride + 9).toByte())

    // Bingkai preview. Layar 393x895 dp: batas atas 102, batas bawah 673.
    val tall = Placement.preview(393, 895, 102, 673, 4f / 3f)
    check("4:3 di antara bar dan kontrol, condong ke atas", tall == Frame(0, 118, 393, 524))
    check("4:3 tidak menyentuh pemilih mode", tall.top + tall.height <= 673)
    check("persegi di tengah area 4:3", Placement.preview(393, 895, 102, 673, 1f) == Frame(0, 183, 393, 393))
    check("16:9 mulai tepat di bawah bar", Placement.preview(393, 895, 102, 673, 16f / 9f) == Frame(0, 102, 393, 699))
    check("layar pendek mulai di bawah bar", Placement.preview(360, 640, 90, 456, 4f / 3f) == Frame(0, 90, 360, 480))
    val short = Placement.preview(720, 1280, 168, 912, 16f / 9f)
    check("16:9 pas di layar 16:9", short == Frame(0, 0, 720, 1280))
    val squat = Placement.preview(800, 1000, 120, 760, 16f / 9f)
    check("layar pendek tidak keluar batas",
        squat.height <= 1000 && squat.width <= 800 && squat.left >= 0 && squat.top == 0)
    val tablet = Placement.preview(1200, 1400, 100, 1100, 4f / 3f)
    check("4:3 di layar lebar muat", tablet.top + tablet.height <= 1400 && tablet.left > 0)
    check("ukuran nol aman", Placement.preview(0, 0, 0, 0, 1f) == Frame(0, 0, 0, 0))

    // Bingkai lebar pendek (Sinematik 2,39:1) di tengah area 4:3
    val strip = Placement.preview(393, 895, 102, 673, 1f / 2.39f)
    check("strip selebar layar", strip.left == 0 && strip.width == 393 && strip.height == 164)
    check("strip di tengah area 4:3", strip.top == 118 + (524 - 164) / 2)
    check("strip di dalam batas", strip.top >= 102 && strip.top + strip.height <= 673)
    check("persegi tidak terpengaruh", Placement.preview(393, 895, 102, 673, 1f) == Frame(0, 183, 393, 393))
    check("strip di layar pendek tetap di antara bar dan kontrol",
        Placement.preview(360, 640, 90, 456, 1f / 2.39f).let { it.top >= 90 && it.top + it.height <= 456 })

    // Jarak kontrol bawah
    check("layar tinggi lega", Placement.bottomMargin(895) == 56)
    check("layar pendek rapat", Placement.bottomMargin(640) == 12)
    check("layar sedang di antaranya", Placement.bottomMargin(740) == 25)
    println("$count tes bingkai, rasio, dan potongan lulus")
}
