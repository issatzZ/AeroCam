package com.isscdev.aerocam.livephoto

/** Ukuran kelancaran satu klip, dihitung dari timestamp frame yang benar-benar tersimpan. */
class ClipStats(val fps: Int, val longestGapMs: Int) {
    fun describe(): String = "$fps fps, jeda terpanjang $longestGapMs ms"

    companion object {
        fun of(ptsUs: LongArray): ClipStats? {
            if (ptsUs.size < 2) return null
            val duration = ptsUs.last() - ptsUs.first()
            if (duration <= 0) return null
            var longest = 0L
            for (i in 1 until ptsUs.size) longest = maxOf(longest, ptsUs[i] - ptsUs[i - 1])
            val fps = ((ptsUs.size - 1) * 1_000_000.0 / duration + 0.5).toInt()
            return ClipStats(fps, ((longest + 500) / 1000).toInt())
        }
    }
}
