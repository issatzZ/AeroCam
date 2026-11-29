import com.isscdev.aerocam.livephoto.*
import java.io.File

/** Argumen: foto.jpg klip.mp4 keluaranMP.jpg */
fun main(args: Array<String>) {
    var passed = 0
    fun ok(value: Boolean, name: String) { if (!value) error("FAIL: $name"); passed++ }
    fun rejects(name: String, block: () -> Unit) = ok(runCatching(block).exceptionOrNull() is IllegalArgumentException, name)

    val jpeg = File(args[0]).readBytes()
    val video = File(args[1]).readBytes()
    File(args[2]).outputStream().use { MotionPhoto.write(jpeg, video, 1_500_000, it) }
    val motion = File(args[2]).readBytes()
    ok(motion.copyOfRange(motion.size - video.size, motion.size).contentEquals(video), "video utuh di akhir file")
    ok(MotionPhoto.extractStill(motion).contentEquals(jpeg), "foto biasa identik byte demi byte dengan asli")
    rejects("tolak XMP ganda") { MotionPhoto.write(motion, video, 0, java.io.ByteArrayOutputStream()) }
    rejects("tolak bukan JPEG") { MotionPhoto.write(video, video, 0, java.io.ByteArrayOutputStream()) }
    rejects("tolak video kosong") { MotionPhoto.write(jpeg, ByteArray(0), 0, java.io.ByteArrayOutputStream()) }
    rejects("tolak JPEG terpotong") { MotionPhoto.write(jpeg.copyOf(12), video, 0, java.io.ByteArrayOutputStream()) }
    rejects("foto biasa bukan Motion Photo") { MotionPhoto.extractStill(jpeg) }

    ok(AudioSync.clockShiftUs(10_000_000, 9_950_000, 500_000_000) == 0L, "jam sama")
    ok(AudioSync.clockShiftUs(510_000_000, 10_000_000, 500_000_000) == 500_000_000L, "kamera boottime, audio monotonic")
    ok(AudioSync.clockShiftUs(10_000_000, 510_000_000, 500_000_000) == -500_000_000L, "kebalikannya")
    ok(AudioSync.clockShiftUs(10_000_000, 90_000_000, 0) == null, "tidak bisa disinkronkan")
    println("$passed tes Motion Photo lulus")
}
