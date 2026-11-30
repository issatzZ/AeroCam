import com.isscdev.aerocam.camera.Stabilization as S
import com.isscdev.aerocam.camera.StabilizationMode as M

private var passed = 0
private fun verify(ok: Boolean, name: String) { if (!ok) error("GAGAL: $name"); passed++ }

fun main() {
    val none = emptySet<M>()
    verify(S.choices(false, false).isEmpty(), "tanpa dukungan tidak ada pilihan")
    verify(S.choices(true, false) == listOf(S.PREF_AUTO, S.PREF_STANDARD, S.PREF_OFF), "hanya standar")
    verify(S.PREF_STANDARD !in S.choices(false, true), "standar tidak ditawarkan bila tidak ada")
    verify(S.resolve(S.PREF_AUTO, true, true, none) == M.ENHANCED, "otomatis memilih enhanced")
    verify(S.resolve(S.PREF_AUTO, true, false, none) == M.STANDARD, "otomatis memilih standar")
    verify(S.resolve(S.PREF_AUTO, false, false, none) == M.OFF, "tidak didukung berarti mati")
    verify(S.resolve(S.PREF_OFF, true, true, none) == M.OFF, "pilihan mati dihormati")
    verify(S.resolve(S.PREF_ENHANCED, true, false, none) == M.STANDARD, "enhanced tak didukung jadi otomatis")
    verify(S.resolve(S.PREF_STANDARD, true, true, none) == M.STANDARD, "standar dipilih")
    verify(S.resolve(S.PREF_AUTO, true, true, setOf(M.ENHANCED)) == M.STANDARD, "cadangan ke standar")
    verify(S.resolve(S.PREF_ENHANCED, true, true, setOf(M.ENHANCED)) == M.STANDARD, "enhanced gagal")
    verify(S.resolve(S.PREF_AUTO, true, true, setOf(M.ENHANCED, M.STANDARD)) == M.OFF, "semua gagal jadi mati")
    verify(S.resolve(S.PREF_STANDARD, true, true, setOf(M.STANDARD)) == M.OFF, "standar gagal jadi mati")
    // Rantai cadangan selalu berakhir: setiap kegagalan menambah satu mode terblokir.
    var blocked = emptySet<M>()
    var steps = 0
    while (true) {
        val mode = S.resolve(S.PREF_AUTO, true, true, blocked)
        if (mode == M.OFF) break
        blocked = blocked + mode
        steps++
    }
    verify(steps == 2, "rantai cadangan berakhir")
    println("$passed tes lulus")
}
