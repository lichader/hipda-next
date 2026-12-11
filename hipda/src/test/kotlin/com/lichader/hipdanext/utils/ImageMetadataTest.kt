package com.lichader.hipdanext.utils

import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import javax.imageio.ImageIO

/** What [ImageMetadata] takes out of an image sent as it is, and what it leaves. */
@RunWith(AndroidJUnit4::class)
class ImageMetadataTest {

    private fun encoded(format: String): ByteArray {
        val image = BufferedImage(32, 24, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 32) for (y in 0 until 24) image.setRGB(x, y, (x * 8 shl 16) or (y * 10 shl 8) or 0x40)
        return ByteArrayOutputStream().also { assertTrue(ImageIO.write(image, format, it)) }.toByteArray()
    }

    private fun pixels(bytes: ByteArray): IntArray = ImageIO.read(bytes.inputStream()).let { it.getRGB(0, 0, it.width, it.height, null, 0, it.width) }

    private fun segment(marker: Int, payload: ByteArray): ByteArray {
        val length = payload.size + 2
        return byteArrayOf(0xFF.toByte(), marker.toByte(), (length shr 8).toByte(), length.toByte()) + payload
    }

    /** [jpeg] with [segments] put straight after its JFIF block. */
    private fun withSegments(jpeg: ByteArray, vararg segments: ByteArray): ByteArray {
        val afterApp0 = 4 + (((jpeg[4].toInt() and 0xFF) shl 8) or (jpeg[5].toInt() and 0xFF))
        return jpeg.copyOfRange(0, afterApp0) + segments.fold(ByteArray(0)) { all, s -> all + s } + jpeg.copyOfRange(afterApp0, jpeg.size)
    }

    private fun ByteArray.contains(text: String): Boolean = String(this, Charsets.ISO_8859_1).contains(text)

    private fun jpegWithExif(orientation: Int?): ByteArray {
        val file = kotlin.io.path.createTempFile(suffix = ".jpg").toFile()
        try {
            file.writeBytes(encoded("jpeg"))
            ExifInterface(file).apply {
                setLatLong(-37.8136, 144.9631)
                setAttribute(ExifInterface.TAG_MODEL, "Pixel 7")
                setAttribute(ExifInterface.TAG_DATETIME, "2026:12:11 10:00:00")
                if (orientation != null) setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            }.saveAttributes()
            return file.readBytes()
        } finally {
            file.delete()
        }
    }

    @Test
    fun aJpegLosesItsPlaceCameraAndTimeButNotItsPixels() {
        val jpeg = jpegWithExif(orientation = null)
        assertTrue(ExifInterface(jpeg.inputStream()).latLong != null)

        val stripped = ImageMetadata.strip(jpeg, "image/jpeg")!!

        val exif = ExifInterface(stripped.inputStream())
        assertNull(exif.latLong)
        assertNull(exif.getAttribute(ExifInterface.TAG_MODEL))
        assertNull(exif.getAttribute(ExifInterface.TAG_DATETIME))
        assertFalse(stripped.contains("Exif"))
        assertArrayEquals(pixels(jpeg), pixels(stripped))
    }

    @Test
    fun aMirroredJpegKeepsOnlyItsOrientation() {
        for (orientation in listOf(ExifInterface.ORIENTATION_FLIP_HORIZONTAL, ExifInterface.ORIENTATION_TRANSVERSE)) {
            val stripped = ImageMetadata.strip(jpegWithExif(orientation), "image/jpeg")!!

            val exif = ExifInterface(stripped.inputStream())
            assertEquals(orientation, exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
            assertNull(exif.latLong)
            assertNull(exif.getAttribute(ExifInterface.TAG_MODEL))
        }
    }

    @Test
    fun xmpIptcCommentsAndWhatFollowsTheImageGo() {
        val jpeg = withSegments(
            encoded("jpeg"),
            segment(0xE1, "http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta>GPSLatitude</x:xmpmeta>".toByteArray()),
            segment(0xED, "Photoshop 3.0\u0000IPTC-city".toByteArray()),
            segment(0xE2, "MPF\u0000second picture".toByteArray()),
            segment(0xFE, "taken at home".toByteArray()),
        ) + "a second picture with its own EXIF".toByteArray()

        val stripped = ImageMetadata.strip(jpeg, "image/jpeg")!!

        for (text in listOf("xmpmeta", "IPTC-city", "MPF", "taken at home", "second picture")) assertFalse(text, stripped.contains(text))
        assertArrayEquals(encoded("jpeg"), stripped)
    }

    @Test
    fun theColourProfileStays() {
        val icc = segment(0xE2, "ICC_PROFILE\u0000\u0001\u0001profile".toByteArray())
        val adobe = segment(0xEE, "Adobe\u0000d\u0000\u0000\u0000\u0000\u0001".toByteArray())
        val jpeg = withSegments(encoded("jpeg"), icc, adobe)

        assertArrayEquals(jpeg, ImageMetadata.strip(jpeg, "image/jpeg"))
    }

    @Test
    fun aJpegWithNothingToTakeOutIsUnchanged() {
        val jpeg = encoded("jpeg")

        assertArrayEquals(jpeg, ImageMetadata.strip(jpeg, "image/jpeg"))
    }

    @Test
    fun aJpegThatCantBeReadIsNotPassedOn() {
        val jpeg = encoded("jpeg")

        assertNull(ImageMetadata.strip(jpeg.copyOfRange(0, jpeg.size / 2), "image/jpeg"))
        assertNull(ImageMetadata.strip(jpeg.copyOfRange(0, 30), "image/jpeg"))
        assertNull(ImageMetadata.strip("not a picture".toByteArray(), "image/jpeg"))
    }

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val body = type.toByteArray(Charsets.ISO_8859_1) + data
        val crc = CRC32().apply { update(body) }.value
        val length = data.size
        return byteArrayOf((length shr 24).toByte(), (length shr 16).toByte(), (length shr 8).toByte(), length.toByte()) + body +
            byteArrayOf((crc shr 24).toByte(), (crc shr 16).toByte(), (crc shr 8).toByte(), crc.toByte())
    }

    @Test
    fun aPngLosesItsTextExifAndTimeChunks() {
        val png = encoded("png")
        val afterHeader = 8 + 25 // the signature and IHDR
        val tagged = png.copyOfRange(0, afterHeader) +
            chunk("eXIf", "MM\u0000*GPS".toByteArray()) +
            chunk("tEXt", "Comment\u0000taken at home".toByteArray()) +
            chunk("iTXt", "XML:com.adobe.xmp\u0000\u0000\u0000\u0000\u0000<x:xmpmeta/>".toByteArray()) +
            chunk("tIME", ByteArray(7)) +
            png.copyOfRange(afterHeader, png.size) + "trailing".toByteArray()

        val stripped = ImageMetadata.strip(tagged, "image/png")!!

        assertArrayEquals(png, stripped)
        assertArrayEquals(pixels(tagged), pixels(stripped))
    }

    @Test
    fun aPngThatCantBeReadIsNotPassedOn() {
        val png = encoded("png")

        assertNull(ImageMetadata.strip(png.copyOfRange(0, png.size - 6), "image/png"))
        assertNull(ImageMetadata.strip("not a picture".toByteArray(), "image/png"))
    }

    @Test
    fun gifAndBmpAreLeftAsTheyAre() {
        val gif = encoded("gif")
        val bmp = encoded("bmp")

        assertArrayEquals(gif, ImageMetadata.strip(gif, "image/gif"))
        assertArrayEquals(bmp, ImageMetadata.strip(bmp, "image/bmp"))
    }
}
