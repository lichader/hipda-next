package com.lichader.hipdanext.glide

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.engine.bitmap_recycle.LruArrayPool
import com.bumptech.glide.load.engine.bitmap_recycle.LruBitmapPool
import com.bumptech.glide.load.resource.bitmap.DefaultImageHeaderParser
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import javax.imageio.ImageIO
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** A long picture's top, decoded alone from the picture's bytes, and pictures that aren't long, left to Glide. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LongPictureTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val pool = LruBitmapPool(256L * 1024 * 1024)
    private val streams = PictureTopDecoder.forStream(context.resources, pool, listOf(DefaultImageHeaderParser()), LruArrayPool())
    private val buffers = PictureTopDecoder.forBuffer(context.resources, pool, listOf(DefaultImageHeaderParser()), LruArrayPool())

    // A phone 1080 × 2400 pixels, its posts' column 932 wide: long past 3600 high at that width, cut to 2880.
    private val phone = LongPicture.forWindow(932, 2400)

    private fun asking(rule: LongPicture?) = Options().apply { if (rule != null) set(LongPicture.OPTION, rule) }

    private val bandColors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.CYAN)

    /** A picture [width] × [height] in bands [band] rows high, coloured as [bandColors] in turn, the last rows black. */
    private fun banded(width: Int, height: Int, band: Int, format: Bitmap.CompressFormat): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        var y = 0
        while (y < height) {
            paint.color = bandColors[(y / band) % bandColors.size]
            canvas.drawRect(0f, y.toFloat(), width.toFloat(), (y + band).toFloat(), paint)
            y += band
        }
        paint.color = Color.BLACK
        canvas.drawRect(0f, height - 1000f, width.toFloat(), height.toFloat(), paint)
        return ByteArrayOutputStream().also { bitmap.compress(format, 95, it) }.toByteArray().also { bitmap.recycle() }
    }

    private fun near(expected: Int, actual: Int) =
        abs(Color.red(expected) - Color.red(actual)) < 40 &&
            abs(Color.green(expected) - Color.green(actual)) < 40 &&
            abs(Color.blue(expected) - Color.blue(actual)) < 40

    /** The colour of the band row [row] of the picture is in, the picture scaled by [scale] in the bitmap. */
    private fun assertBand(bitmap: Bitmap, row: Int, scale: Double, band: Int) {
        val expected = bandColors[((row / scale).toInt() / band) % bandColors.size]
        val actual = bitmap.getPixel(bitmap.width / 2, row)
        assertTrue("row $row: ${Integer.toHexString(actual)}, not ${Integer.toHexString(expected)}", near(expected, actual))
    }

    @Test
    fun aPictureIsLongPastTheThreshold() {
        assertEquals(LongPicture(932, 3600, 2880), phone)
        val rule = LongPicture(column = 900, threshold = 1350, crop = 1080)
        assertFalse("1350 high at the column's width", rule.isLong(1000, 1500))
        assertTrue("1351 high", rule.isLong(1000, 1501))
        assertFalse("a narrow picture at the threshold", rule.isLong(100, 150))
        assertTrue(rule.isLong(100, 151))
        assertFalse("nothing known", rule.isLong(0, 1000))
    }

    @Test
    fun onlyTheTopOfALongPngIsDecodedAtTheColumnsWidth() {
        val png = banded(1080, 20_000, 1000, Bitmap.CompressFormat.PNG)
        assertTrue(streams.handles(ByteArrayInputStream(png), asking(phone)))
        val resource = streams.decode(ByteArrayInputStream(png), 932, 32_000, asking(phone))
        val top = resource.get()
        val bitmap = top.bitmap

        assertEquals("the column's width", 932, bitmap.width)
        assertEquals("the crop's height, not the picture's", 2880, bitmap.height)
        assertTrue("${bitmap.allocationByteCount} bytes", bitmap.allocationByteCount <= 932 * 2880 * 4)
        assertTrue("under a fifth of the whole at that width", bitmap.allocationByteCount * 5 < 932 * 17_259 * 4)
        assertEquals(bitmap.allocationByteCount, resource.size)
        assertEquals("its own size", 1080, top.sourceWidth)
        assertEquals(20_000, top.sourceHeight)

        // The picture's first 3337 rows, the top of it: red, green, blue, then yellow, at 932 / 1080 their size.
        val scale = 932.0 / 1080
        for (row in listOf(0, 400, 800, 950, 1300, 2100, 2650, 2879)) assertBand(bitmap, row, scale, 1000)
    }

    @Test
    fun aLongJpegFromGlidesDiskCacheToo() {
        val jpeg = banded(1080, 20_000, 1000, Bitmap.CompressFormat.JPEG)
        val buffer = ByteBuffer.allocateDirect(jpeg.size).put(jpeg).also { it.flip() }
        assertTrue(buffers.handles(buffer, asking(phone)))
        buffer.rewind()
        val bitmap = buffers.decode(buffer, 932, 32_000, asking(phone)).get().bitmap

        assertEquals(932, bitmap.width)
        assertEquals(2880, bitmap.height)
        for (row in listOf(10, 400, 1300, 2100, 2800)) assertBand(bitmap, row, 932.0 / 1080, 1000)
    }

    @Test
    fun aWidePictureIsSampledThenScaledToTheColumn() {
        // 1300 × 6000 in a 300 column: four times smaller in bands, then scaled the rest of the way.
        val rule = LongPicture(column = 300, threshold = 900, crop = 720)
        val png = banded(1300, 6000, 500, Bitmap.CompressFormat.PNG)
        val bitmap = streams.decode(ByteArrayInputStream(png), 300, 32_000, asking(rule)).get().bitmap

        assertEquals(300, bitmap.width)
        assertEquals(720, bitmap.height)
        for (row in listOf(20, 200, 300, 500, 700)) assertBand(bitmap, row, 300.0 / 1300, 500)
    }

    @Test
    fun aNarrowPictureIsNotEnlarged() {
        val png = banded(400, 8000, 500, Bitmap.CompressFormat.PNG)
        val bitmap = streams.decode(ByteArrayInputStream(png), 932, 32_000, asking(phone)).get().bitmap

        // Its own width, and the rows the crop shows at the column's width: 2880 × 400 / 932.
        assertEquals(400, bitmap.width)
        assertEquals(1236, bitmap.height)
        for (row in listOf(10, 600, 1200)) assertBand(bitmap, row, 1.0, 500)
    }

    @Test
    fun aLongGifIsDecodedWholeSampledDown() {
        val image = BufferedImage(540, 10_000, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().apply {
            for (y in 0 until 10_000 step 500) {
                color = java.awt.Color(bandColors[(y / 500) % bandColors.size])
                fillRect(0, y, 540, 500)
            }
            dispose()
        }
        val gif = ByteArrayOutputStream().also { assertTrue(ImageIO.write(image, "gif", it)) }.toByteArray()

        assertTrue(streams.handles(ByteArrayInputStream(gif), asking(phone)))
        val bitmap = streams.decode(ByteArrayInputStream(gif), 932, 32_000, asking(phone)).get().bitmap
        assertEquals(540, bitmap.width)
        assertEquals("the rows the crop shows, 2880 × 540 / 932", 1669, bitmap.height)
        assertTrue(bitmap.allocationByteCount <= 932 * 2880 * 4)
        for (row in listOf(100, 700, 1200, 1600)) assertBand(bitmap, row, 1.0, 500)
    }

    @Test
    fun otherPicturesAreLeftToGlide() {
        val png = banded(1080, 3000, 1000, Bitmap.CompressFormat.PNG)
        assertFalse("not long", streams.handles(ByteArrayInputStream(png), asking(phone)))
        val long = banded(400, 8000, 500, Bitmap.CompressFormat.PNG)
        assertFalse("not asked for", streams.handles(ByteArrayInputStream(long), asking(null)))
    }

    @Test
    fun leavingGlidesCachePutsTheBitmapBackInItsPool() {
        val png = banded(400, 8000, 500, Bitmap.CompressFormat.PNG)
        val resource = streams.decode(ByteArrayInputStream(png), 932, 32_000, asking(phone))
        pool.clearMemory()
        resource.recycle()
        assertEquals(resource.size.toLong(), pool.currentSize)
    }
}
