import com.isscdev.aerocam.diagnostics.ReportText

private var count = 0
private fun check(name: String, ok: Boolean) {
    count++
    if (!ok) { println("GAGAL: $name"); kotlin.system.exitProcess(1) }
}

// Jalankan: kotlinc ReportText.kt ReportTextTest.kt -include-runtime -d t.jar && java -jar t.jar
fun main() {
    val uri = ReportText.scrub("gagal membuka content://media/external/images/media/123 sekarang")
    check("uri disembunyikan", "content://" !in uri && "123" !in uri && uri.endsWith(" sekarang"))
    val path = ReportText.scrub("ENOENT: /storage/emulated/0/DCIM/Liburan Rahasia/foto saya.jpg: tidak ada")
    check("path berspasi disembunyikan", "Rahasia" !in path && "foto saya" !in path)
    check("keterangan setelah path tetap", path.endsWith(": tidak ada"))
    check("path aplikasi disembunyikan", "base.apk" !in ReportText.scrub("dari /data/app/abc/base.apk"))
    val trace = "\tat com.isscdev.aerocam.camera.CameraEngine.bind(CameraEngine.kt:120)"
    check("jejak kode tidak diubah", ReportText.scrub(trace) == trace)

    check("teks pendek utuh", ReportText.shorten("abc", 10) == "abc")
    val long = "AWAL" + "x".repeat(500) + "Caused by: AKHIR"
    val cut = ReportText.shorten(long, 120)
    check("awal dipertahankan", cut.startsWith("AWAL"))
    check("penyebab dipertahankan", cut.endsWith("Caused by: AKHIR"))
    check("lebih pendek", cut.length < 160)

    var stored = ""
    for (i in 1..6) stored = ReportText.append(stored, "waktu $i\njudul $i", 3)
    val entries = ReportText.entries(stored)
    check("hanya tiga terakhir", entries.size == 3)
    check("urutan benar", entries.first().startsWith("waktu 4") && entries.last().startsWith("waktu 6"))
    check("kosong aman", ReportText.entries("").isEmpty())
    check("pemisah di isi tidak memecah",
        ReportText.entries(ReportText.append("", "a\n=====\nb", 3)).size == 1)
    check("tanda mengabaikan waktu",
        ReportText.signature("jam 1\nBind gagal\nX") == ReportText.signature("jam 2\nBind gagal\nX"))
    check("tanda membedakan judul",
        ReportText.signature("jam 1\nBind gagal") != ReportText.signature("jam 1\nLive ditolak"))
    println("$count tes laporan lulus")
}
