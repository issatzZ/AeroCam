package com.isscdev.aerocam.livephoto

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.math.abs

/**
 * Meng-encode frame ImageAnalysis ke H.264 dan menyimpannya di ring buffer RAM,
 * sehingga momen sebelum shutter tersedia tanpa merekam ke penyimpanan.
 * Codec dan buffer hanya disentuh dari thread [executor].
 */
class LiveFrameEncoder(
    private val mirror: Boolean,
    private val onFailure: () -> Unit
) : ImageAnalysis.Analyzer {

    val executor = Executors.newSingleThreadExecutor()

    private var codec: MediaCodec? = null
    private var format: MediaFormat? = null
    private var width = 0
    private var height = 0
    private var rotation = 0
    private var lastInputUs = 0L
    private var lastKeyRequestUs = 0L
    private var latestPtsUs = 0L
    private var failed = false
    private val buffer = ClipBuffer()
    private val motion = MotionDetector()
    private val motionByPts = HashMap<Long, Boolean>()
    private val info = MediaCodec.BufferInfo()

    private class Request(
        val preUs: Long,
        val postUs: Long,
        val pressUs: Long,
        val done: (LiveClip?) -> Unit
    ) {
        var anchorUs: Long? = null
    }

    private var request: Request? = null

    /** Pre-roll maksimum yang disimpan saat tidak ada pengambilan. */
    @Volatile
    var preRollUs = 1_500_000L

    override fun analyze(image: ImageProxy) {
        try {
            if (!failed) encode(image)
        } catch (e: Exception) {
            Log.e(TAG, "Encoder Live Photo gagal", e)
            fail()
        } finally {
            image.close()
        }
    }

    /** Dipanggil saat shutter ditekan. */
    fun arm(preUs: Long, postUs: Long, done: (LiveClip?) -> Unit) = post {
        if (request != null || failed) done(null)
        else request = Request(preUs, postUs, latestPtsUs, done)
    }

    /** Menandai momen foto utama: frame terbaru saat kamera mulai mengambil gambar. */
    fun markAnchor() = post {
        request?.let { if (it.anchorUs == null) it.anchorUs = latestPtsUs }
    }

    fun cancel() = post { finish(emit = false) }

    /** Selesaikan sekarang dengan frame yang sudah ada. */
    fun flush() = post { finish(emit = true) }

    fun shutdown() {
        post {
            finish(emit = true)
            releaseCodec()
        }
        executor.shutdown()
    }

    private fun post(block: () -> Unit) {
        try {
            executor.execute(block)
        } catch (e: RejectedExecutionException) {
            Log.w(TAG, "Encoder sudah ditutup")
        }
    }

    private fun encode(image: ImageProxy) {
        val ptsUs = image.imageInfo.timestamp / 1000
        // Batasi sekitar 30 fps.
        if (ptsUs - lastInputUs < 25_000) return

        val degrees = image.imageInfo.rotationDegrees
        // Sumbu cermin kamera depan bergantung pada orientasi, jadi buffer lama dibuang.
        if (mirror && codec != null && degrees % 180 != rotation % 180) {
            finish(emit = true)
            releaseCodec()
        }
        rotation = degrees
        // Rasio 1:1 datang sebagai area potong; rasio lain memakai seluruh frame.
        val area = image.cropRect
        val crop = LiveCrop.of(image.width, image.height, area.left, area.top, area.right, area.bottom)
        if (codec != null && (crop.width != width || crop.height != height)) {
            finish(emit = true)
            releaseCodec()
        }
        val c = codec ?: createCodec(crop.width, crop.height)

        drain(c)
        val index = c.dequeueInputBuffer(0)
        if (index < 0) return // Encoder sibuk: lewati frame agar kamera tidak tersendat.
        val target = c.getInputImage(index) ?: throw IllegalStateException("Input YUV tidak tersedia")

        val sideways = rotation % 180 != 0
        val flipRows = mirror && sideways
        val flipColumns = mirror && !sideways
        for (i in 0..2) {
            val src = image.planes[i]
            val dst = target.planes[i]
            val shift = if (i == 0) 0 else 1
            PlaneCopier.copy(
                cropped(src.buffer, src.rowStride, src.pixelStride, crop.left shr shift, crop.top shr shift),
                src.rowStride, src.pixelStride,
                dst.buffer, dst.rowStride, dst.pixelStride,
                width shr shift, height shr shift, flipRows, flipColumns
            )
        }
        // Pengaman bila encoder mengubah timestamp sehingga entri lama tidak pernah diambil.
        if (motionByPts.size > 120) motionByPts.clear()
        val luma = image.planes[0]
        motionByPts[ptsUs] = motion.isMoving(
            cropped(luma.buffer, luma.rowStride, luma.pixelStride, crop.left, crop.top),
            luma.rowStride, width, height
        )

        // Keyframe besar dan berat di-encode, jadi cukup satu per detik.
        if (Build.VERSION.SDK_INT >= 26 && ptsUs - lastKeyRequestUs >= 1_000_000) {
            lastKeyRequestUs = ptsUs
            c.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
        }
        c.queueInputBuffer(index, 0, width * height * 3 / 2, ptsUs, 0)
        lastInputUs = ptsUs
        latestPtsUs = ptsUs
        drain(c)
    }

    /** Tampilan buffer yang dimulai dari pojok area potong. */
    private fun cropped(source: ByteBuffer, rowStride: Int, pixelStride: Int, x: Int, y: Int): ByteBuffer {
        val view = source.duplicate()
        view.position(view.position() + y * rowStride + x * pixelStride)
        return view
    }

    private fun createCodec(w: Int, h: Int): MediaCodec {
        width = w
        height = h
        val config = MediaFormat.createVideoFormat(MIME, w, h).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            )
            setInteger(MediaFormat.KEY_BIT_RATE, (w * h * 6).coerceIn(2_000_000, 10_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            if (Build.VERSION.SDK_INT >= 29) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        }
        val created = MediaCodec.createEncoderByType(MIME)
        try {
            created.configure(config, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            created.start()
        } catch (e: Exception) {
            created.release()
            throw e
        }
        codec = created
        return created
    }

    private fun drain(c: MediaCodec) {
        while (true) {
            val index = c.dequeueOutputBuffer(info, 0)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                format = c.outputFormat
                continue
            }
            if (index < 0) return
            val output = c.getOutputBuffer(index)
            val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
            if (output != null && info.size > 0 && !isConfig) {
                val data = ByteArray(info.size)
                output.position(info.offset)
                output.get(data)
                val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                val moving = motionByPts.remove(info.presentationTimeUs) ?: false
                buffer.add(Sample(data, info.presentationTimeUs, key, moving))
                onSample(info.presentationTimeUs)
            }
            c.releaseOutputBuffer(index, false)
        }
    }

    private fun onSample(ptsUs: Long) {
        val active = request
        if (active == null) {
            buffer.trim(ptsUs - preRollUs)
            return
        }
        // Selama pengambilan, pre-roll dipertahankan relatif terhadap saat tombol ditekan.
        buffer.trim(active.pressUs - active.preUs)
        val anchor = active.anchorUs
        val expired = ptsUs - active.pressUs > 10_000_000
        if ((anchor != null && ptsUs >= anchor + active.postUs) || expired) finish(emit = true)
    }

    private fun finish(emit: Boolean) {
        val active = request ?: return
        request = null
        val anchor = active.anchorUs
        val outputFormat = format
        var clip: LiveClip? = null
        if (emit && anchor != null && outputFormat != null) {
            val samples = buffer.slice(anchor - active.preUs, anchor + active.postUs)
            if (samples.size >= 5) {
                val still = (anchor - samples.first().ptsUs).coerceAtLeast(0)
                clip = LiveClip(outputFormat, samples, rotation, still)
            }
        }
        active.done(clip)
    }

    private fun fail() {
        failed = true
        finish(emit = false)
        releaseCodec()
        onFailure()
    }

    private fun releaseCodec() {
        codec?.let {
            runCatching { it.stop() }
            it.release()
        }
        codec = null
        format = null
        buffer.clear()
        motionByPts.clear()
        motion.reset()
        lastInputUs = 0
        lastKeyRequestUs = 0
    }

    /** Deteksi gerak sederhana untuk mode Auto: selisih luma pada grid 32 x 24. */
    private class MotionDetector {
        private val previous = IntArray(32 * 24)
        private var ready = false

        fun reset() {
            ready = false
        }

        fun isMoving(luma: ByteBuffer, rowStride: Int, width: Int, height: Int): Boolean {
            var difference = 0
            val base = luma.position()
            for (y in 0 until 24) {
                for (x in 0 until 32) {
                    val value = luma.get(base + (y * height / 24) * rowStride + x * width / 32).toInt() and 0xFF
                    val i = y * 32 + x
                    difference += abs(value - previous[i])
                    previous[i] = value
                }
            }
            val moving = ready && difference / previous.size >= 7
            ready = true
            return moving
        }
    }

    companion object {
        private const val TAG = "LiveFrameEncoder"
        private const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC

        /** Membaca daftar codec lebih awal di background supaya pembukaan kamera tidak menunggu. */
        fun warmUp() {
            if (deviceSupported) supportsSize(640, 480)
        }

        /** Apakah encoder H.264 perangkat sanggup ukuran ini. */
        fun supportsSize(width: Int, height: Int): Boolean =
            encoders.any { it.videoCapabilities?.isSizeSupported(width, height) == true }

        /** Daftar encoder dibaca sekali saja. */
        private val encoders: List<MediaCodecInfo.CodecCapabilities> by lazy {
            runCatching {
                MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                    .filter { info -> info.isEncoder && info.supportedTypes.any { it.equals(MIME, true) } }
                    .map { it.getCapabilitiesForType(MIME) }
            }.getOrDefault(emptyList())
        }

        /** Apakah perangkat punya encoder H.264 yang menerima YUV420 pada 640x480. */
        val deviceSupported: Boolean by lazy {
            runCatching {
                MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                    info.isEncoder && info.supportedTypes.any { it.equals(MIME, true) } &&
                        info.getCapabilitiesForType(MIME).let { caps ->
                            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible in caps.colorFormats &&
                                caps.videoCapabilities?.isSizeSupported(640, 480) == true
                        }
                }
            }.getOrDefault(false)
        }
    }
}
