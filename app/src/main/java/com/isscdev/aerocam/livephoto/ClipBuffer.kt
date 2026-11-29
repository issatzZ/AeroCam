package com.isscdev.aerocam.livephoto

/** Satu frame H.264 yang sudah di-encode. */
class Sample(val data: ByteArray, val ptsUs: Long, val keyFrame: Boolean, val moving: Boolean)

/**
 * Ring buffer frame ter-encode. Isinya selalu diawali keyframe agar bisa diputar.
 * Tidak thread-safe: hanya dipakai dari thread encoder.
 */
class ClipBuffer {
    private val samples = ArrayDeque<Sample>()

    val size: Int get() = samples.size
    val firstPtsUs: Long? get() = samples.firstOrNull()?.ptsUs

    fun add(sample: Sample) {
        if (samples.isEmpty() && !sample.keyFrame) return
        samples.addLast(sample)
    }

    /** Buang GOP lama, tetapi sisakan satu keyframe pada atau sebelum cutoffUs. */
    fun trim(cutoffUs: Long) {
        while (true) {
            var nextKey = -1
            for (i in 1 until samples.size) {
                if (samples[i].keyFrame) {
                    nextKey = i
                    break
                }
            }
            if (nextKey < 0 || samples[nextKey].ptsUs > cutoffUs) return
            repeat(nextKey) { samples.removeFirst() }
        }
    }

    /** Mulai dari keyframe terakhir pada atau sebelum startUs, berakhir di endUs. */
    fun slice(startUs: Long, endUs: Long): List<Sample> {
        var from = 0
        for (i in samples.indices) {
            val s = samples[i]
            if (s.ptsUs > startUs) break
            if (s.keyFrame) from = i
        }
        return samples.drop(from).takeWhile { it.ptsUs <= endUs }
    }

    fun clear() = samples.clear()
}
