package com.isscdev.aerocam.livephoto

import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * Android Motion Photo format 1.0 untuk JPEG:
 * [JPEG asli + segmen XMP][MP4]. Data gambar tidak dikompres ulang.
 * https://developer.android.com/media/platform/motion-photo-format
 */
object MotionPhoto {
    private val XMP_HEADER = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.ISO_8859_1)
    private val MPF_HEADER = "MPF\u0000".toByteArray(Charsets.ISO_8859_1)
    private const val MARKER = "Camera:MotionPhoto=\"1\""

    private class Segment(val marker: Int, val start: Int, val end: Int)

    /** Segmen header JPEG sebelum data gambar. Melempar jika bukan JPEG yang wajar. */
    private fun segments(jpeg: ByteArray): List<Segment> {
        require(jpeg.size > 4 && byte(jpeg, 0) == 0xFF && byte(jpeg, 1) == 0xD8) { "Bukan JPEG" }
        val result = mutableListOf<Segment>()
        var position = 2
        while (position + 4 <= jpeg.size) {
            require(byte(jpeg, position) == 0xFF) { "Struktur JPEG tidak dikenali" }
            val marker = byte(jpeg, position + 1)
            if (marker == 0xDA) return result // Start of Scan: header selesai.
            val length = (byte(jpeg, position + 2) shl 8) or byte(jpeg, position + 3)
            val end = position + 2 + length
            require(length >= 2 && end <= jpeg.size) { "Segmen JPEG rusak" }
            result += Segment(marker, position, end)
            position = end
        }
        throw IllegalArgumentException("Data gambar JPEG tidak ditemukan")
    }

    private fun byte(data: ByteArray, index: Int) = data[index].toInt() and 0xFF

    private fun hasPrefix(data: ByteArray, segment: Segment, prefix: ByteArray): Boolean {
        val from = segment.start + 4
        if (from + prefix.size > segment.end) return false
        return prefix.indices.all { data[from + it] == prefix[it] }
    }

    /**
     * Menulis Motion Photo. Menolak JPEG yang sudah punya XMP atau MPF (mis. Ultra HDR),
     * karena menimpanya bisa merusak data bawaan kamera.
     */
    fun write(jpeg: ByteArray, video: ByteArray, stillUs: Long, output: OutputStream) {
        val parts = segments(jpeg)
        require(parts.none { it.marker == 0xE1 && hasPrefix(jpeg, it, XMP_HEADER) }) { "JPEG sudah memiliki XMP" }
        require(parts.none { it.marker == 0xE2 && hasPrefix(jpeg, it, MPF_HEADER) }) { "JPEG multi-gambar" }
        require(video.isNotEmpty()) { "Video kosong" }

        // XMP diletakkan setelah APP0/APP1 awal (JFIF dan EXIF).
        var insertAt = 2
        for (part in parts) {
            if (part.marker == 0xE0 || part.marker == 0xE1) insertAt = part.end else break
        }
        output.write(jpeg, 0, insertAt)
        output.write(xmpSegment(video.size, stillUs))
        output.write(jpeg, insertAt, jpeg.size - insertAt)
        output.write(video)
    }

    /** Kebalikan dari [write]: mengembalikan foto biasa tanpa klip dan tanpa XMP gerak. */
    fun extractStill(motion: ByteArray): ByteArray {
        val xmp = segments(motion).firstOrNull {
            it.marker == 0xE1 && hasPrefix(motion, it, XMP_HEADER) && text(motion, it).contains(MARKER)
        } ?: throw IllegalArgumentException("Bukan Motion Photo AeroCam")
        val videoLength = Regex("Item:Semantic=\"MotionPhoto\"\\s+Item:Length=\"(\\d+)\"")
            .find(text(motion, xmp))?.groupValues?.get(1)?.toInt()
            ?: throw IllegalArgumentException("Panjang video tidak ada")
        val imageEnd = motion.size - videoLength
        require(imageEnd > xmp.end) { "Panjang video tidak valid" }
        return ByteArrayOutputStream(imageEnd).apply {
            write(motion, 0, xmp.start)
            write(motion, xmp.end, imageEnd - xmp.end)
        }.toByteArray()
    }

    private fun text(data: ByteArray, segment: Segment) =
        String(data, segment.start + 4, segment.end - segment.start - 4, Charsets.ISO_8859_1)

    private fun xmpSegment(videoLength: Int, stillUs: Long): ByteArray {
        val xmp = """<x:xmpmeta xmlns:x="adobe:ns:meta/">
 <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
  <rdf:Description rdf:about=""
    xmlns:Camera="http://ns.google.com/photos/1.0/camera/"
    xmlns:Container="http://ns.google.com/photos/1.0/container/"
    xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
    $MARKER
    Camera:MotionPhotoVersion="1"
    Camera:MotionPhotoPresentationTimestampUs="$stillUs">
   <Container:Directory>
    <rdf:Seq>
     <rdf:li rdf:parseType="Resource">
      <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary" Item:Length="0" Item:Padding="0"/>
     </rdf:li>
     <rdf:li rdf:parseType="Resource">
      <Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="$videoLength" Item:Padding="0"/>
     </rdf:li>
    </rdf:Seq>
   </Container:Directory>
  </rdf:Description>
 </rdf:RDF>
</x:xmpmeta>"""
        val body = XMP_HEADER + xmp.toByteArray(Charsets.UTF_8)
        val length = body.size + 2
        return byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), length.toByte()) + body
    }
}
