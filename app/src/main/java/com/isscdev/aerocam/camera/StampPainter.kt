package com.isscdev.aerocam.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface

/** Menggambar kapsul cap info di bagian bawah foto, mengikuti orientasi tampilan foto. */
object StampPainter {
    fun draw(bitmap: Bitmap, orientation: Int, style: StampStyle, content: StampContent) {
        val (visualW, visualH) = ExifOrientation.visualSize(orientation, bitmap.width, bitmap.height)
        val box = StampGeometry.box(visualW, visualH)
        val canvas = Canvas(bitmap)
        canvas.save()
        canvas.concat(Matrix().apply { setValues(ExifOrientation.toRaw(orientation, bitmap.width, bitmap.height)) })

        val strong = Typeface.create("sans-serif-medium", Typeface.BOLD)
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val namePaint = paint(style.text, box.nameSize, strong)
        val subPaint = paint(style.sub, box.subSize, strong).apply { letterSpacing = 0.12f }
        val linePaint = paint(style.text, box.lineSize, medium)

        val lines = listOfNotNull(content.line1, content.line2)
        val rightWidth = lines.maxOfOrNull { linePaint.measureText(it) } ?: 0f
        val hasRight = lines.isNotEmpty()
        val dividerGap = box.gap

        // Dengan bacaan di kanan, kapsul selebar gambar; tanpa itu, selebar isinya saja.
        val nameRoom = if (hasRight) box.right - box.left - box.padding * 2 - rightWidth - dividerGap * 2 - box.stroke
        else box.right - box.left - box.padding * 2
        val title = fit(namePaint, content.title, nameRoom.coerceAtLeast(80f * box.unit))
        val leftWidth = maxOf(namePaint.measureText(title), subPaint.measureText(content.sub))
        val right = if (hasRight) box.right else minOf(box.right, box.left + box.padding * 2 + leftWidth)

        val rect = RectF(box.left, box.top, right, box.bottom)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.background }
        canvas.drawRoundRect(rect, box.radius, box.radius, fill)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.border
            this.style = Paint.Style.STROKE
            strokeWidth = box.stroke
        }
        val inset = box.stroke / 2f
        canvas.drawRoundRect(
            RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset),
            box.radius, box.radius, edge
        )

        val centerY = (box.top + box.bottom) / 2f
        val gapBetween = 4f * box.unit
        val blockHeight = box.nameSize + gapBetween + box.subSize
        val startY = centerY - blockHeight / 2f
        val left = box.left + box.padding
        canvas.drawText(title, left, startY + box.nameSize * 0.82f, namePaint)
        canvas.drawText(content.sub, left, startY + box.nameSize + gapBetween + box.subSize * 0.82f, subPaint)

        if (hasRight) {
            val rightEdge = box.right - box.padding
            val dividerX = rightEdge - rightWidth - dividerGap
            val divider = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = style.divider
                strokeWidth = box.stroke
            }
            canvas.drawLine(dividerX, box.top + box.height * 0.22f, dividerX, box.bottom - box.height * 0.22f, divider)
            linePaint.textAlign = Paint.Align.RIGHT
            if (lines.size == 2) {
                val spacing = 6f * box.unit
                val total = box.lineSize * 2 + spacing
                val top = centerY - total / 2f
                canvas.drawText(lines[0], rightEdge, top + box.lineSize * 0.82f, linePaint)
                canvas.drawText(lines[1], rightEdge, top + box.lineSize + spacing + box.lineSize * 0.82f, linePaint)
            } else {
                canvas.drawText(lines[0], rightEdge, centerY + box.lineSize * 0.35f, linePaint)
            }
        }
        canvas.restore()
    }

    private fun paint(color: Int, size: Float, face: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        typeface = face
    }

    /** Memotong teks dengan "…" bila tidak muat. */
    private fun fit(paint: Paint, text: String, room: Float): String {
        if (paint.measureText(text) <= room) return text
        val count = paint.breakText(text, true, room - paint.measureText("…"), null)
        return text.take(count).trimEnd() + "…"
    }
}
