import com.isscdev.aerocam.ui.BoxBlur

private var failed = 0
private fun check(name: String, ok: Boolean) {
    println((if (ok) "LULUS  " else "GAGAL  ") + name)
    if (!ok) failed++
}

fun main() {
    val flat = IntArray(12 * 8) { 0xFF336699.toInt() }
    BoxBlur.blur(flat, 12, 8, 3, 3)
    check("warna rata tidak berubah", flat.all { it == 0xFF336699.toInt() })

    val dot = IntArray(9 * 9) { 0xFF000000.toInt() }
    dot[4 * 9 + 4] = 0xFFFFFFFF.toInt()
    BoxBlur.blur(dot, 9, 9, 1, 1)
    fun red(x: Int, y: Int) = dot[y * 9 + x] shr 16 and 0xFF
    check("titik menyebar ke tetangga", red(3, 3) > 0 && red(5, 5) > 0)
    check("sebaran simetris", red(3, 4) == red(5, 4) && red(4, 3) == red(4, 5) && red(3, 4) == red(4, 3))
    check("tidak menyebar melewati radius", red(2, 4) == 0 && red(4, 6) == 0)

    val thin = IntArray(1) { 0xFFABCDEF.toInt() }
    BoxBlur.blur(thin, 1, 1, 5, 2)
    check("gambar 1x1 aman", thin[0] == 0xFFABCDEF.toInt())

    val line = IntArray(20) { if (it < 10) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    BoxBlur.blur(line, 20, 1, 3, 3)
    check("tepi tajam menjadi gradasi naik", (1 until 20).all { (line[it] and 0xFF) >= (line[it - 1] and 0xFF) })

    println(if (failed == 0) "SEMUA LULUS" else "$failed GAGAL")
    if (failed > 0) kotlin.system.exitProcess(1)
}
