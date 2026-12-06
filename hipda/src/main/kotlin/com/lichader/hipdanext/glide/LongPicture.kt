package com.lichader.hipdanext.glide

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.bumptech.glide.Glide
import com.bumptech.glide.Registry
import com.bumptech.glide.load.ImageHeaderParser
import com.bumptech.glide.load.ImageHeaderParserUtils
import com.bumptech.glide.load.Option
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.ResourceDecoder
import com.bumptech.glide.load.engine.Resource
import com.bumptech.glide.load.engine.bitmap_recycle.ArrayPool
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool
import com.bumptech.glide.util.ByteBufferUtil
import com.bumptech.glide.util.Util
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * How a thread shows a long picture: one taller than [threshold] pixels at the column's width [column] shows only its
 * top, [crop] pixels high at that width. Asked for with [OPTION], Glide decodes only that top ([PictureTopDecoder]).
 */
data class LongPicture(val column: Int, val threshold: Int, val crop: Int) {

    /** Whether a picture [width] × [height] pixels is long: at the column's width, taller than [threshold]. */
    fun isLong(width: Int, height: Int): Boolean =
        width > 0 && height.toLong() * column > threshold.toLong() * width

    companion object {
        /**
         * For a column [column] pixels wide in a window [window] pixels high: a picture is long when it would be more
         * than one and a half windows high, and then shows the top 1.2 windows of it. A picture up to 1.5 windows
         * still shows whole and is scrolled past in a swipe or two; the top shown fills the window, with the label
         * below it in view as the reader scrolls on.
         */
        fun forWindow(column: Int, window: Int) = LongPicture(column, threshold = window * 3 / 2, crop = window * 6 / 5)

        /** The request option that asks for a long picture's top; without it Glide decodes every picture whole. */
        @JvmField
        val OPTION: Option<LongPicture> = Option.memory("com.lichader.hipdanext.glide.LongPicture")
    }
}

/** The top of a long picture, which is [sourceWidth] × [sourceHeight] pixels whole. */
class PictureTop(resources: Resources, bitmap: Bitmap, val sourceWidth: Int, val sourceHeight: Int) :
    BitmapDrawable(resources, bitmap)

/**
 * Decodes only the top of a long picture asked for with [LongPicture.OPTION], from the bytes Glide already has for it:
 * [stream] reads them as a stream, [bytes] whole. Its bitmap is no larger than the column's width by the crop's
 * height. Other pictures, and requests without the option, are left to Glide's own decoders.
 */
internal class PictureTopDecoder<T : Any>(
    private val resources: Resources,
    private val pool: BitmapPool,
    private val parsers: List<ImageHeaderParser>,
    private val arrays: ArrayPool,
    private val stream: (T) -> InputStream,
    private val bytes: (T) -> ByteArray,
) : ResourceDecoder<T, PictureTop> {

    override fun handles(source: T, options: Options): Boolean {
        val rule = options.get(LongPicture.OPTION) ?: return false
        val input = stream(source)
        // A picture its EXIF data turns or flips is left to Glide, which turns it.
        if (ImageHeaderParserUtils.getOrientation(parsers, input, arrays) > ExifInterface.ORIENTATION_NORMAL) return false
        val bounds = bounds(input)
        return rule.isLong(bounds.outWidth, bounds.outHeight)
    }

    override fun decode(source: T, width: Int, height: Int, options: Options): Resource<PictureTop> {
        val rule = options.get(LongPicture.OPTION) ?: throw IOException("Not asked for a long picture's top")
        val data = bytes(source)
        val bounds = bounds(ByteArrayInputStream(data))
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Not a picture")
        val top = decodeTop(data, bounds.outWidth, bounds.outHeight, bounds.outMimeType, rule)
        return PictureTopResource(resources, top, bounds.outWidth, bounds.outHeight, pool)
    }

    /**
     * The top of the picture in [data], [width] × [height] pixels, as the crop shows it: the column's width at most,
     * never enlarged. The formats [BitmapRegionDecoder] reads are decoded in bands of the top only, each scaled into
     * the bitmap; the others, such as a GIF, whole, sampled down to no more pixels than the bitmap has.
     */
    private fun decodeTop(data: ByteArray, width: Int, height: Int, mime: String?, rule: LongPicture): Bitmap {
        // The bitmap, the crop at the column's width or at the picture's own if narrower, and the picture's rows in it.
        val outWidth = min(width, rule.column)
        val outHeight = (rule.crop.toDouble() * outWidth / rule.column).roundToInt().coerceAtLeast(1)
        val scale = outWidth.toFloat() / width
        val rows = min(height.toLong(), ceil(outHeight.toDouble() * width / outWidth).toLong()).toInt()
        val out = pool.get(outWidth, outHeight, Bitmap.Config.ARGB_8888)
        try {
            // Drawn in the picture's own pixels, scaled to the bitmap's.
            val canvas = Canvas(out).apply { scale(scale, scale) }
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            val regions = if (mime in REGION_TYPES) regionDecoder(data) else null
            if (regions != null) {
                try {
                    var sample = 1
                    while (width / (sample * 2) >= outWidth) sample *= 2
                    // The rows a band has: no more than BAND_PIXELS once sampled, and a whole number of samples.
                    val band = ((BAND_PIXELS * sample * sample / width).toInt() / sample * sample).coerceAtLeast(sample)
                    val options = BitmapFactory.Options().apply { inSampleSize = sample }
                    var y = 0
                    while (y < rows) {
                        val bottom = min(rows, y + band)
                        val part = Rect(0, y, width, bottom)
                        val bitmap = regions.decodeRegion(part, options) ?: throw IOException("Cannot decode $part")
                        canvas.drawBitmap(bitmap, null, part, paint)
                        bitmap.recycle()
                        y = bottom
                    }
                } finally {
                    regions.recycle()
                }
            } else {
                var sample = 1
                while ((width / sample).toLong() * (height / sample) > outWidth.toLong() * outHeight) sample *= 2
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size, options) ?: throw IOException("Cannot decode $mime")
                canvas.drawBitmap(bitmap, null, Rect(0, 0, width, height), paint)
                bitmap.recycle()
            }
            return out
        } catch (e: Exception) {
            pool.put(out)
            throw e
        }
    }

    companion object {
        /** The formats [BitmapRegionDecoder] decodes in parts. */
        private val REGION_TYPES = setOf("image/jpeg", "image/png", "image/webp")

        /** The most pixels a band decoded at a time has: 4 MB. */
        private const val BAND_PIXELS = 1L shl 20

        private fun bounds(input: InputStream) = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            BitmapFactory.decodeStream(input, null, this)
        }

        private fun regionDecoder(data: ByteArray): BitmapRegionDecoder? = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                BitmapRegionDecoder.newInstance(data, 0, data.size)
            } else {
                // Shared: the bytes are not changed while it reads them.
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(data, 0, data.size, true)
            }
        } catch (e: IOException) {
            null
        }

        /** For a picture as a stream. */
        fun forStream(resources: Resources, pool: BitmapPool, parsers: List<ImageHeaderParser>, arrays: ArrayPool) =
            PictureTopDecoder<InputStream>(resources, pool, parsers, arrays, { it }, { it.readBytes() })

        /** For a picture as a buffer, as Glide reads one from its disk cache. */
        fun forBuffer(resources: Resources, pool: BitmapPool, parsers: List<ImageHeaderParser>, arrays: ArrayPool) =
            PictureTopDecoder<ByteBuffer>(resources, pool, parsers, arrays, { ByteBufferUtil.toStream(it) }, { ByteBufferUtil.toBytes(it) })

        /**
         * Puts the decoders before Glide's own, for a picture's bytes from Glide's disk cache or from the download
         * itself: the request that would decode the whole picture decodes its top instead, with no request of its own.
         */
        @JvmStatic
        fun register(context: Context, glide: Glide, registry: Registry) {
            val parsers = registry.imageHeaderParsers
            registry.prepend(ByteBuffer::class.java, PictureTop::class.java, forBuffer(context.resources, glide.bitmapPool, parsers, glide.arrayPool))
            registry.prepend(InputStream::class.java, PictureTop::class.java, forStream(context.resources, glide.bitmapPool, parsers, glide.arrayPool))
        }
    }
}

/** A picture's top for Glide's memory cache: leaving it puts the bitmap back in Glide's pool. */
private class PictureTopResource(
    private val resources: Resources,
    private val bitmap: Bitmap,
    private val sourceWidth: Int,
    private val sourceHeight: Int,
    private val pool: BitmapPool,
) : Resource<PictureTop> {
    override fun getResourceClass() = PictureTop::class.java

    // A drawable of its own for each target, as Glide gives its own drawables.
    override fun get() = PictureTop(resources, bitmap, sourceWidth, sourceHeight)

    override fun getSize() = Util.getBitmapByteSize(bitmap)

    override fun recycle() = pool.put(bitmap)
}
