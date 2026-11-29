package com.isscdev.aerocam.utils

import java.util.Locale
import kotlin.math.roundToInt

object Format {
    fun duration(nanos: Long): String {
        val total = nanos / 1_000_000_000L
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun zoom(ratio: Float): String {
        val tenths = (ratio * 10).roundToInt()
        return if (tenths % 10 == 0) "${tenths / 10}x"
        else String.format(Locale.US, "%.1fx", tenths / 10f)
    }
}
