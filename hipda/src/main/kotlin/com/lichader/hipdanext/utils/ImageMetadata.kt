package com.lichader.hipdanext.utils

import java.io.ByteArrayOutputStream

/**
 * Takes out of an image file the metadata that can say where, when and with what it was taken (EXIF with its GPS
 * position, XMP, IPTC, comments, PNG text chunks), without decoding it: the pixels stay exactly as they were.
 * An image sent to the forum unchanged goes through this first, as the forum keeps the file as it is and anyone can
 * download it.
 */
object ImageMetadata {

    /**
     * [bytes] without their metadata, for an image of [mime]. A JPEG keeps its colour profile and, if it is mirrored,
     * an EXIF block with only its orientation, which viewers need to show it the right way round. GIF and BMP come
     * back as they are: neither carries EXIF. Null if the JPEG or PNG can't be read, so that the caller sends it
     * another way rather than with its metadata.
     */
    fun strip(bytes: ByteArray, mime: String): ByteArray? = when {
        mime.contains("jpeg") || mime.contains("jpg") -> stripJpeg(bytes)
        mime.contains("png") -> stripPng(bytes)
        else -> bytes
    }

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF

    private fun u16(b: ByteArray, i: Int) = (u8(b, i) shl 8) or u8(b, i + 1)

    private fun startsWith(b: ByteArray, at: Int, end: Int, prefix: String): Boolean =
        end - at >= prefix.length && prefix.indices.all { b[at + it] == prefix[it].code.toByte() }

    private fun stripJpeg(b: ByteArray): ByteArray? {
        if (b.size < 4 || u8(b, 0) != 0xFF || u8(b, 1) != 0xD8) return null
        // The parts kept, as [start, end) pairs of b, in order; and the orientation, from the EXIF block left out.
        val kept = mutableListOf<IntArray>()
        var orientation = 1
        var scanned = false
        var p = 2
        while (true) {
            if (p + 2 > b.size || u8(b, p) != 0xFF) return null
            val marker = u8(b, p + 1)
            if (marker == 0xFF) { // a fill byte before a marker
                p++
                continue
            }
            if (marker == 0xD9) { // EOI: anything after it, such as a second picture, is left out
                kept += intArrayOf(p, p + 2)
                break
            }
            if (p + 4 > b.size) return null
            val length = u16(b, p + 2)
            val dataEnd = p + 2 + length
            if (length < 2 || dataEnd > b.size) return null
            var end = dataEnd
            if (marker == 0xDA) {
                end = scanEnd(b, dataEnd) ?: return null
                scanned = true
            }
            when (marker) {
                0xE1 -> exifOrientation(b, p + 4, dataEnd)?.let { orientation = it }
                0xE2 -> if (startsWith(b, p + 4, dataEnd, "ICC_PROFILE\u0000")) kept += intArrayOf(p, end)
                // APP0 (JFIF) and APP14 (Adobe) say how to read the colours; the other APPn and COM are metadata.
                0xE0, 0xEE -> kept += intArrayOf(p, end)
                in 0xE3..0xEF, 0xFE -> Unit
                else -> kept += intArrayOf(p, end)
            }
            p = end
        }
        if (!scanned) return null

        val out = ByteArrayOutputStream(b.size)
        out.write(b, 0, 2)
        var rest = kept.asSequence()
        // JFIF wants APP0 straight after SOI, so the orientation block follows it.
        val first = kept.first()
        if (u8(b, first[0] + 1) == 0xE0) {
            out.write(b, first[0], first[1] - first[0])
            rest = rest.drop(1)
        }
        if (orientation != 1) out.write(orientationExif(orientation))
        rest.forEach { out.write(b, it[0], it[1] - it[0]) }
        return out.toByteArray()
    }

    /** Where the entropy-coded data that starts at [from] ends: at the next marker that is not a restart. */
    private fun scanEnd(b: ByteArray, from: Int): Int? {
        var q = from
        while (q + 1 < b.size) {
            if (u8(b, q) == 0xFF) {
                val next = u8(b, q + 1)
                if (next != 0x00 && next != 0xFF && next !in 0xD0..0xD7) return q
                q += if (next == 0xFF) 1 else 2
            } else {
                q++
            }
        }
        return null
    }

    /** The orientation tag of the EXIF block in b[from, end), or null if it has none. */
    private fun exifOrientation(b: ByteArray, from: Int, end: Int): Int? {
        if (!startsWith(b, from, end, "Exif\u0000\u0000")) return null
        val tiff = from + 6
        if (tiff + 8 > end) return null
        val little = when {
            startsWith(b, tiff, end, "II") -> true
            startsWith(b, tiff, end, "MM") -> false
            else -> return null
        }
        fun read16(i: Int) = if (little) u8(b, i) or (u8(b, i + 1) shl 8) else u16(b, i)
        fun read32(i: Int) = if (little) read16(i) or (read16(i + 2) shl 16) else (u16(b, i) shl 16) or u16(b, i + 2)
        val ifd = tiff + read32(tiff + 4)
        if (ifd < tiff || ifd + 2 > end) return null
        val count = read16(ifd)
        for (n in 0 until count) {
            val entry = ifd + 2 + n * 12
            if (entry + 12 > end) return null
            if (read16(entry) == 0x0112) return read16(entry + 8).takeIf { it in 1..8 }
        }
        return null
    }

    /** An EXIF block (APP1) holding only [orientation]. */
    private fun orientationExif(orientation: Int): ByteArray {
        val tiff = byteArrayOf(
            'M'.code.toByte(), 'M'.code.toByte(), 0, 42, 0, 0, 0, 8, // big-endian, the first IFD at 8
            0, 1, // one entry
            0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0, // Orientation, SHORT, 1 value
            0, 0, 0, 0, // no next IFD
        )
        val data = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1) + tiff
        val length = data.size + 2
        return byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), length.toByte()) + data
    }

    /** The PNG chunks that hold metadata: EXIF, text (which XMP uses too) and the time it was last changed. */
    private val PNG_METADATA = setOf("eXIf", "tEXt", "zTXt", "iTXt", "tIME")

    private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)

    private fun stripPng(b: ByteArray): ByteArray? {
        if (b.size < 8 || !PNG_SIGNATURE.indices.all { b[it] == PNG_SIGNATURE[it] }) return null
        val out = ByteArrayOutputStream(b.size)
        out.write(b, 0, 8)
        var p = 8
        while (true) {
            if (p + 12 > b.size) return null
            val length = (u16(b, p) shl 16) or u16(b, p + 2)
            if (length < 0 || p + 12L + length > b.size) return null
            val end = p + 12 + length
            val type = String(b, p + 4, 4, Charsets.ISO_8859_1)
            if (type !in PNG_METADATA) out.write(b, p, end - p)
            if (type == "IEND") return out.toByteArray()
            p = end
        }
    }
}
