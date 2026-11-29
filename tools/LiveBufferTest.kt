import com.isscdev.aerocam.livephoto.*
import java.nio.ByteBuffer
var passed = 0
fun check2(ok: Boolean, name: String) { if (!ok) error("FAIL: $name"); passed++ }
fun s(t: Long, k: Boolean) = Sample(ByteArray(1), t, k, false)
fun main() {
    val b = ClipBuffer()
    b.add(s(0, false)); check2(b.size == 0, "non-keyframe pertama dibuang")
    for (i in 0 until 100) b.add(s(i * 100_000L, i % 5 == 0))
    val clip = b.slice(3_200_000, 6_000_000)
    check2(clip.first().keyFrame && clip.first().ptsUs == 3_000_000L, "slice mulai di keyframe sebelumnya")
    check2(clip.last().ptsUs == 6_000_000L, "slice berakhir tepat")
    b.trim(7_300_000)
    check2(b.firstPtsUs == 7_000_000L, "trim menyisakan keyframe sebelum cutoff")
    b.trim(0); check2(b.firstPtsUs == 7_000_000L, "trim lama tidak membuang apa pun")
    check2(b.slice(0, 7_100_000).size == 2, "start sebelum isi buffer")
    b.clear(); check2(b.slice(0, 1).isEmpty(), "buffer kosong")

    // sumber 4x2, rowStride 6, pixelStride 1
    val src = ByteBuffer.wrap(byteArrayOf(1,2,3,4,0,0, 5,6,7,8))
    fun run(ts: Int, tp: Int, fr: Boolean, fc: Boolean): List<Int> {
        val out = ByteBuffer.allocateDirect(ts * 2)
        PlaneCopier.copy(src, 6, 1, out, ts, tp, 4, 2, fr, fc)
        return (0 until 2).flatMap { r -> (0 until 4).map { c -> out.get(r * ts + c * tp).toInt() } }
    }
    check2(run(5, 1, false, false) == listOf(1,2,3,4,5,6,7,8), "salin bulk dengan stride")
    check2(run(4, 1, true, false) == listOf(5,6,7,8,1,2,3,4), "balik baris")
    check2(run(4, 1, false, true) == listOf(4,3,2,1,8,7,6,5), "balik kolom")
    check2(run(8, 2, false, false) == listOf(1,2,3,4,5,6,7,8), "target interleaved")
    // sumber interleaved (pixelStride 2), baris terakhir pendek
    val uv = ByteBuffer.wrap(byteArrayOf(1,9,2,9, 3,9,4))
    val out = ByteBuffer.allocate(4)
    PlaneCopier.copy(uv, 4, 2, out, 2, 1, 2, 2, false, false)
    check2(out.array().toList() == listOf<Byte>(1,2,3,4), "sumber interleaved")
    check2(src.position() == 0 && src.limit() == 10, "buffer sumber tidak diubah")
    println("$passed tes lulus")
}
