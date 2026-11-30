package com.isscdev.aerocam.livephoto

import java.nio.ByteBuffer

/**
 * Menyalin satu bidang YUV dengan memperhatikan stride, plus pencerminan opsional.
 * Data dipindahkan per baris: akses ByteBuffer per byte terlalu lambat untuk dijalankan
 * pada setiap frame Live Photo.
 */
object PlaneCopier {
    fun copy(
        source: ByteBuffer, sourceRowStride: Int, sourcePixelStride: Int,
        target: ByteBuffer, targetRowStride: Int, targetPixelStride: Int,
        width: Int, height: Int, flipRows: Boolean, flipColumns: Boolean
    ) {
        if (width <= 0 || height <= 0) return
        val src = source.duplicate()
        val dst = target.duplicate()
        val srcBase = src.position()
        val dstBase = dst.position()
        val srcLength = (width - 1) * sourcePixelStride + 1
        val dstLength = (width - 1) * targetPixelStride + 1

        if (sourcePixelStride == 1 && targetPixelStride == 1 && !flipColumns) {
            for (row in 0 until height) {
                val srcRow = srcBase + row * sourceRowStride
                src.limit(srcRow + srcLength)
                src.position(srcRow)
                dst.position(dstBase + targetRow(row, height, flipRows) * targetRowStride)
                dst.put(src)
            }
            return
        }

        val input = ByteArray(srcLength)
        val output = ByteArray(dstLength)
        // Jika target berselang-seling, byte di sela milik bidang lain dan harus dipertahankan.
        val keepGaps = targetPixelStride > 1
        for (row in 0 until height) {
            val srcRow = srcBase + row * sourceRowStride
            val dstRow = dstBase + targetRow(row, height, flipRows) * targetRowStride
            src.limit(srcRow + srcLength)
            src.position(srcRow)
            src.get(input)
            if (keepGaps) {
                dst.position(dstRow)
                dst.get(output)
            }
            var from = 0
            var to = if (flipColumns) dstLength - 1 else 0
            val step = if (flipColumns) -targetPixelStride else targetPixelStride
            for (col in 0 until width) {
                output[to] = input[from]
                from += sourcePixelStride
                to += step
            }
            dst.position(dstRow)
            dst.put(output)
        }
    }

    private fun targetRow(row: Int, height: Int, flip: Boolean) = if (flip) height - 1 - row else row
}
