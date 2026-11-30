package com.isscdev.aerocam.ui

/** Box blur terpisah (horizontal lalu vertikal) untuk gambar sangat kecil. */
object BoxBlur {
    fun blur(pixels: IntArray, width: Int, height: Int, radius: Int, passes: Int) {
        require(width > 0 && height > 0 && pixels.size >= width * height)
        if (radius < 1) return
        val temp = IntArray(width * height)
        repeat(passes) {
            pass(pixels, temp, width, height, radius, 1, width)
            pass(temp, pixels, height, width, radius, width, 1)
        }
    }

    /** Merata-ratakan sepanjang satu sumbu dengan jendela geser; tepi diulang. */
    private fun pass(
        source: IntArray, target: IntArray, length: Int, lines: Int,
        radius: Int, step: Int, lineStep: Int
    ) {
        val window = radius * 2 + 1
        for (line in 0 until lines) {
            val base = line * lineStep
            var r = 0
            var g = 0
            var b = 0
            for (i in -radius..radius) {
                val c = source[base + i.coerceIn(0, length - 1) * step]
                r += c shr 16 and 0xFF
                g += c shr 8 and 0xFF
                b += c and 0xFF
            }
            for (i in 0 until length) {
                target[base + i * step] =
                    (0xFF shl 24) or (r / window shl 16) or (g / window shl 8) or (b / window)
                val add = source[base + (i + radius + 1).coerceAtMost(length - 1) * step]
                val drop = source[base + (i - radius).coerceAtLeast(0) * step]
                r += (add shr 16 and 0xFF) - (drop shr 16 and 0xFF)
                g += (add shr 8 and 0xFF) - (drop shr 8 and 0xFF)
                b += (add and 0xFF) - (drop and 0xFF)
            }
        }
    }
}
