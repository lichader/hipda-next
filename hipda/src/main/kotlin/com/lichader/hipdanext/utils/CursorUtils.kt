package com.lichader.hipdanext.utils

import android.graphics.BitmapFactory
import android.text.TextUtils
import androidx.exifinterface.media.ExifInterface
import java.io.File

/**
 * http://hmkcode.com/android-display-selected-image-and-its-real-path/
 */
object CursorUtils {

    @JvmStatic
    fun getImageFileInfo(imageFile: File): ImageFileInfo? {
        if (!imageFile.exists())
            return null

        val result = ImageFileInfo()
        result.filePath = imageFile.absolutePath
        val options = BitmapFactory.Options()
        options.inJustDecodeBounds = true

        BitmapFactory.decodeFile(imageFile.absolutePath, options)
        val width = options.outWidth
        val height = options.outHeight
        val mime = Utils.nullToText(options.outMimeType)

        if (TextUtils.isEmpty(mime) || width <= 0 || height <= 0)
            return null

        result.setMime(mime)
        result.fileSize = imageFile.length()
        result.width = width
        result.height = height

        if (result.orientation == -1) {
            val orientation = getOrientationFromExif(result.filePath)
            result.orientation = orientation
        }
        return result
    }

    /**
     * The clockwise rotation, in degrees, that the image's EXIF orientation asks for and the upload
     * compressor applies: 90, 180 or 270, else 0. Images without the tag (most PNGs, every GIF) are 0.
     * Mirrored orientations are 0 as well: the compressor cannot flip, so only an unchanged upload,
     * which keeps the tag, can show them the right way round.
     */
    private fun getOrientationFromExif(path: String?): Int {
        return try {
            val exif = ExifInterface(path!!)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (e: Exception) {
            Logger.e(e)
            0
        }
    }
}
