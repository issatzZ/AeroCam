package com.isscdev.aerocam.livephoto

import java.nio.ByteBuffer

/** Menyalin satu bidang YUV dengan memperhatikan stride, plus pencerminan opsional. */
object PlaneCopier {
    fun copy(
        source: ByteBuffer, sourceRowStride: Int, sourcePixelStride: Int,
        target: ByteBuffer, targetRowStride: Int, targetPixelStride: Int,
        width: Int, height: Int, flipRows: Boolean, flipColumns: Boolean
    ) {
        val src = source.duplicate()
        val dst = target.duplicate()
        val srcBase = src.position()
        val dstBase = dst.position()
        val bulk = sourcePixelStride == 1 && targetPixelStride == 1 && !flipColumns
        for (row in 0 until height) {
            val srcRow = srcBase + row * sourceRowStride
            val dstRow = dstBase + (if (flipRows) height - 1 - row else row) * targetRowStride
            if (bulk) {
                src.limit(srcRow + width)
                src.position(srcRow)
                dst.position(dstRow)
                dst.put(src)
            } else {
                for (col in 0 until width) {
                    val dstCol = if (flipColumns) width - 1 - col else col
                    dst.put(dstRow + dstCol * targetPixelStride, src.get(srcRow + col * sourcePixelStride))
                }
            }
        }
    }
}
