package com.isscdev.aerocam.livephoto

import kotlin.math.abs

object AudioSync {
    /**
     * Timestamp kamera dan mikrofon bisa memakai jam berbeda (monotonic vs boottime),
     * terutama bila perangkat salah melaporkannya. Pilih pergeseran yang membuat keduanya
     * berdekatan; null berarti tidak bisa disinkronkan dan klip dibuat tanpa suara.
     */
    fun clockShiftUs(videoEndUs: Long, audioEndUs: Long, bootOffsetUs: Long): Long? {
        val best = listOf(0L, bootOffsetUs, -bootOffsetUs)
            .minByOrNull { abs(audioEndUs + it - videoEndUs) } ?: return null
        return if (abs(audioEndUs + best - videoEndUs) <= 2_000_000) best else null
    }
}
