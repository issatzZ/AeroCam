import com.isscdev.aerocam.livephoto.ClipStats
import com.isscdev.aerocam.livephoto.PlaneCopier
import java.nio.ByteBuffer
import kotlin.random.Random

private var passed = 0
private fun verify(ok: Boolean, name: String) { if (!ok) error("GAGAL: $name"); passed++ }

/** Versi lama per byte, dipakai sebagai acuan hasil yang benar. */
private fun reference(
    src: ByteBuffer, srs: Int, sps: Int, dst: ByteBuffer, drs: Int, dps: Int,
    w: Int, h: Int, fr: Boolean, fc: Boolean
) {
    for (row in 0 until h) for (col in 0 until w) {
        val r = if (fr) h - 1 - row else row
        val c = if (fc) w - 1 - col else col
        dst.put(dst.position() + r * drs + c * dps, src.get(src.position() + row * srs + col * sps))
    }
}

private fun random(size: Int, rnd: Random, offset: Int = 0): ByteBuffer {
    val b = ByteBuffer.allocateDirect(size + offset)
    for (i in 0 until size + offset) b.put(i, rnd.nextInt().toByte())
    b.position(offset)
    return b
}

private fun copyOf(b: ByteBuffer): ByteBuffer {
    val out = ByteBuffer.allocateDirect(b.capacity())
    for (i in 0 until b.capacity()) out.put(i, b.get(i))
    out.position(b.position())
    return out
}

private fun same(a: ByteBuffer, b: ByteBuffer) = (0 until a.capacity()).all { a.get(it) == b.get(it) }

fun main() {
    val rnd = Random(7)
    // Hasil harus identik dengan acuan untuk berbagai stride, ukuran, offset, dan pencerminan.
    var cases = 0
    var identical = true
    repeat(3000) {
        val w = rnd.nextInt(1, 40)
        val h = rnd.nextInt(1, 20)
        val sps = rnd.nextInt(1, 3)
        val dps = rnd.nextInt(1, 3)
        val srs = (w - 1) * sps + 1 + rnd.nextInt(0, 9)
        val drs = (w - 1) * dps + 1 + rnd.nextInt(0, 9)
        // Baris terakhir sengaja pendek, seperti buffer kamera.
        val src = random((h - 1) * srs + (w - 1) * sps + 1, rnd, rnd.nextInt(0, 4))
        val dst = random((h - 1) * drs + (w - 1) * dps + 1, rnd, rnd.nextInt(0, 4))
        val expected = copyOf(dst)
        val fr = rnd.nextBoolean()
        val fc = rnd.nextBoolean()
        val before = src.position() to dst.position()
        reference(src, srs, sps, expected, drs, dps, w, h, fr, fc)
        PlaneCopier.copy(src, srs, sps, dst, drs, dps, w, h, fr, fc)
        if (!same(dst, expected) || before != (src.position() to dst.position())) identical = false
        cases++
    }
    verify(identical, "identik dengan acuan ($cases kasus)")

    // NV12: bidang U lalu V berbagi memori yang sama dan tidak boleh saling menimpa.
    val w = 32; val h = 18
    val memory = ByteBuffer.allocateDirect(w * 2 * h)
    val u = random(w * h, rnd); val v = random(w * h, rnd)
    fun view(start: Int): ByteBuffer {
        val d = memory.duplicate(); d.limit(w * 2 * h - 1 + start); d.position(start); return d.slice()
    }
    for (mirror in listOf(false, true)) {
        PlaneCopier.copy(u, w, 1, view(0), w * 2, 2, w, h, false, mirror)
        PlaneCopier.copy(v, w, 1, view(1), w * 2, 2, w, h, false, mirror)
        var ok = true
        for (row in 0 until h) for (col in 0 until w) {
            val c = if (mirror) w - 1 - col else col
            if (memory.get(row * w * 2 + c * 2) != u.get(row * w + col)) ok = false
            if (memory.get(row * w * 2 + c * 2 + 1) != v.get(row * w + col)) ok = false
        }
        verify(ok, "NV12 mirror=$mirror")
    }

    val smooth = ClipStats.of(LongArray(91) { it * 33_333L })!!
    verify(smooth.fps == 30 && smooth.longestGapMs == 33, "klip 30 fps")
    val stalled = ClipStats.of(longArrayOf(0, 33_000, 66_000, 566_000, 600_000))!!
    verify(stalled.longestGapMs == 500, "jeda panjang terdeteksi")
    verify(ClipStats.of(longArrayOf(5)) == null && ClipStats.of(longArrayOf(5, 5)) == null, "data tidak cukup")
    println("$passed tes lulus")
}
