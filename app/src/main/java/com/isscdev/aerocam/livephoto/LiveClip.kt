package com.isscdev.aerocam.livephoto

import android.media.MediaFormat

/** Klip hasil buffer. stillUs = posisi foto utama, dihitung dari awal klip. */
class LiveClip(
    val format: MediaFormat,
    val samples: List<Sample>,
    val rotationDegrees: Int,
    val stillUs: Long,
    val audioFormat: MediaFormat? = null,
    /** Timestamp sudah disamakan dengan jam video. */
    val audio: List<Sample> = emptyList()
) {
    val hasAudio: Boolean get() = audioFormat != null && audio.isNotEmpty()

    /** Tempelkan bagian suara yang waktunya beririsan dengan video. */
    fun withAudio(newFormat: MediaFormat?, all: List<Sample>, bootOffsetUs: Long): LiveClip {
        if (newFormat == null || all.isEmpty()) return this
        val from = samples.first().ptsUs
        val to = samples.last().ptsUs
        val shift = AudioSync.clockShiftUs(to, all.last().ptsUs, bootOffsetUs) ?: return this
        val inside = all.map { Sample(it.data, it.ptsUs + shift, true, false) }
            .filter { it.ptsUs in from..to }
        return if (inside.isEmpty()) this
        else LiveClip(format, samples, rotationDegrees, stillUs, newFormat, inside)
    }

    val durationUs: Long get() = samples.last().ptsUs - samples.first().ptsUs
    val hasMotion: Boolean get() = samples.count { it.moving } >= 3
}
