package com.isscdev.aerocam.camera

/** Mode stabilisasi elektronik yang benar-benar dipasang pada kamera. */
enum class StabilizationMode {
    OFF,
    /** Video stabilization bawaan perangkat. */
    STANDARD,
    /** Preview stabilization (Android 13+): preview dan rekaman sama-sama distabilkan. */
    ENHANCED
}

/** Aturan pemilihan mode. Tidak bergantung pada Android agar bisa diuji. */
object Stabilization {
    const val PREF_OFF = 0
    const val PREF_AUTO = 1
    const val PREF_STANDARD = 2
    const val PREF_ENHANCED = 3

    /** Pilihan yang boleh ditampilkan; kosong berarti tidak ada yang bisa diatur. */
    fun choices(standard: Boolean, enhanced: Boolean): List<Int> {
        if (!standard && !enhanced) return emptyList()
        val result = mutableListOf(PREF_AUTO)
        if (standard) result.add(PREF_STANDARD)
        if (enhanced) result.add(PREF_ENHANCED)
        result.add(PREF_OFF)
        return result
    }

    /** Pilihan tersimpan yang tidak didukung kamera ini diperlakukan sebagai Otomatis. */
    fun effectivePreference(preference: Int, standard: Boolean, enhanced: Boolean): Int =
        if (preference in choices(standard, enhanced)) preference else PREF_AUTO

    /** [blocked] berisi mode yang sudah terbukti gagal di sesi ini. */
    fun resolve(
        preference: Int, standard: Boolean, enhanced: Boolean, blocked: Set<StabilizationMode>
    ): StabilizationMode {
        val canStandard = standard && StabilizationMode.STANDARD !in blocked
        val canEnhanced = enhanced && StabilizationMode.ENHANCED !in blocked
        val automatic = when {
            canEnhanced -> StabilizationMode.ENHANCED
            canStandard -> StabilizationMode.STANDARD
            else -> StabilizationMode.OFF
        }
        return when (effectivePreference(preference, standard, enhanced)) {
            PREF_OFF -> StabilizationMode.OFF
            PREF_STANDARD -> if (canStandard) StabilizationMode.STANDARD else StabilizationMode.OFF
            else -> automatic
        }
    }
}
