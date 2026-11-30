package com.isscdev.aerocam.livephoto

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Menyimpan beberapa detik terakhir suara (AAC) di RAM agar suara sebelum shutter tersedia.
 * Mikrofon hanya aktif antara [start] dan [stop]. Jika mikrofon gagal, klip dibuat tanpa suara.
 */
class LiveAudioBuffer(private val bootTimeClock: Boolean) {
    private val samples = ArrayDeque<Sample>()

    @Volatile
    var format: MediaFormat? = null
        private set

    /** Penanda milik satu sesi rekam, agar thread lama tidak ikut menulis ke sesi baru. */
    @Volatile
    private var session: AtomicBoolean? = null
    private var thread: Thread? = null

    /** Hanya dipanggil setelah izin RECORD_AUDIO diberikan. */
    fun start() {
        if (session?.get() == true) return
        val alive = AtomicBoolean(true)
        session = alive
        synchronized(samples) { samples.clear() }
        val previous = thread
        thread = Thread({
            // Ditunggu di sini, bukan di main thread, sampai mikrofon lama dilepas.
            previous?.join(500)
            if (alive.get()) capture(alive)
        }, "live-audio").also { it.start() }
    }

    /** Tidak menunggu: thread rekam berhenti sendiri dalam puluhan milidetik. */
    fun stop() {
        session?.set(false)
        session = null
    }

    val latestPtsUs: Long? get() = synchronized(samples) { samples.lastOrNull()?.ptsUs }

    fun snapshot(): List<Sample> = synchronized(samples) { samples.toList() }

    @SuppressLint("MissingPermission")
    private fun capture(alive: AtomicBoolean) {
        var record: AudioRecord? = null
        var codec: MediaCodec? = null
        try {
            val minimum = AudioRecord.getMinBufferSize(
                RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            check(minimum > 0) { "Konfigurasi audio tidak didukung" }
            val input = AudioRecord(
                MediaRecorder.AudioSource.CAMCORDER, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum * 4, 16_384)
            )
            record = input
            check(input.state == AudioRecord.STATE_INITIALIZED) { "Mikrofon tidak tersedia" }

            val config = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8192)
            }
            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec = encoder
            encoder.configure(config, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            input.startRecording()

            val pcm = ByteArray(2048) // 1024 sampel, sekitar 23 ms
            val timestamp = AudioTimestamp()
            val info = MediaCodec.BufferInfo()
            var framesRead = 0L
            var lastPts = 0L
            while (alive.get()) {
                val read = input.read(pcm, 0, pcm.size)
                if (read <= 0) break
                var pts = startTimeUs(input, timestamp, framesRead, read / 2)
                if (pts <= lastPts) pts = lastPts + 1
                lastPts = pts
                framesRead += read / 2

                val index = encoder.dequeueInputBuffer(10_000)
                if (index >= 0) {
                    encoder.getInputBuffer(index)!!.apply {
                        clear()
                        put(pcm, 0, read)
                    }
                    encoder.queueInputBuffer(index, 0, read, pts, 0)
                }
                drain(encoder, info, alive)
            }
        } catch (e: Exception) {
            Log.w("LiveAudioBuffer", "Suara Live Photo tidak tersedia", e)
        } finally {
            alive.set(false)
            record?.let {
                runCatching { it.stop() }
                it.release()
            }
            codec?.let {
                runCatching { it.stop() }
                it.release()
            }
        }
    }

    /** Waktu tangkap sampel pertama potongan ini, pada jam yang sama dengan sensor kamera. */
    private fun startTimeUs(record: AudioRecord, stamp: AudioTimestamp, before: Long, frames: Int): Long {
        val timebase =
            if (bootTimeClock) AudioTimestamp.TIMEBASE_BOOTTIME else AudioTimestamp.TIMEBASE_MONOTONIC
        if (record.getTimestamp(stamp, timebase) == AudioRecord.SUCCESS) {
            return (stamp.nanoTime + (before - stamp.framePosition) * 1_000_000_000L / RATE) / 1000
        }
        val now = if (bootTimeClock) SystemClock.elapsedRealtimeNanos() else System.nanoTime()
        return now / 1000 - frames * 1_000_000L / RATE
    }

    private fun drain(encoder: MediaCodec, info: MediaCodec.BufferInfo, alive: AtomicBoolean) {
        while (true) {
            val index = encoder.dequeueOutputBuffer(info, 0)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                format = encoder.outputFormat
                continue
            }
            if (index < 0) return
            val output = encoder.getOutputBuffer(index)
            val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
            if (output != null && info.size > 0 && !isConfig) {
                val data = ByteArray(info.size)
                output.position(info.offset)
                output.get(data)
                synchronized(samples) {
                    if (!alive.get()) return@synchronized
                    samples.addLast(Sample(data, info.presentationTimeUs, keyFrame = true, moving = false))
                    // Cukup untuk pre-roll, batas tunggu pengambilan 10 detik, dan post-roll.
                    while (samples.first().ptsUs < info.presentationTimeUs - 16_000_000) {
                        samples.removeFirst()
                    }
                }
            }
            encoder.releaseOutputBuffer(index, false)
        }
    }

    private companion object {
        const val RATE = 44_100
    }
}
