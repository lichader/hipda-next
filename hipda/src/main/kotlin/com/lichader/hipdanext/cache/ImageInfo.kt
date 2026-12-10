package com.lichader.hipdanext.cache

import com.lichader.hipdanext.utils.Utils
import java.io.File

/**
 * store loaded image's size
 *
 * Each field is read as a property and written with its setter, as Kotlin and Java callers did when this class was
 * Java (`ImageLoader` calls the setters).
 */
class ImageInfo(val url: String?) {

    private var mWidth = 0
    private var mHeight = 0
    private var mPath: String? = null
    private var mMime: String? = null
    private var mFileSize: Long = 0
    private var mOrientation = 0
    private var mProgress = 0
    private var mStatus = IDLE
    private var mMessage: String? = null

    fun setFileSize(fileSize: Long) {
        mFileSize = fileSize
    }

    fun setHeight(height: Int) {
        mHeight = height
    }

    fun setMime(mime: String?) {
        mMime = mime
    }

    fun setPath(path: String?) {
        mPath = path
    }

    fun setWidth(width: Int) {
        mWidth = width
    }

    val height: Int
        get() = mHeight

    val width: Int
        get() = mWidth

    val path: String?
        get() = mPath

    val mime: String?
        get() = mMime

    val fileSize: Long
        get() = mFileSize

    /** Downloaded, and its file is still in the disk cache, which may have evicted or cleared it (TD-31). */
    val isSuccess: Boolean
        get() = isDownloaded && File(mPath!!).isFile

    /** Downloaded, as far as is known without reading the disk: its file may have gone since ([isSuccess]). */
    val isDownloaded: Boolean
        get() = mStatus == SUCCESS && mPath != null

    val isFail: Boolean
        get() = mStatus == FAIL

    val isGif: Boolean
        get() = mMime != null && mMime!!.contains("gif")

    val isLongImage: Boolean
        get() = !isGif && mWidth > 0 && mHeight >= 2.5 * mWidth

    val orientation: Int
        get() = mOrientation

    fun setOrientation(orientation: Int) {
        mOrientation = orientation
    }

    val bitmapHeight: Int
        get() = Math.round(height * maxBitmapScaleRate)

    val bitmapWidth: Int
        get() = Math.round(width * maxBitmapScaleRate)

    val progress: Int
        get() = mProgress

    fun setProgress(progress: Int) {
        mProgress = progress
    }

    val status: Int
        get() = mStatus

    /**
     * A downloaded image stays downloaded while its file is there, whatever other requests for the
     * same address report. Once the file is gone, its state can change again, so it is fetched anew.
     */
    fun setStatus(status: Int) {
        if (status != SUCCESS && isSuccess)
            return
        mStatus = status
    }

    val message: String?
        get() = mMessage

    fun setMessage(message: String?) {
        mMessage = message
    }

    private val maxBitmapScaleRate: Float
        get() {
            val scaleW = MAX_WIDTH.toFloat() / width
            val scaleH = MAX_HEIGHT.toFloat() / height
            var scale = Math.round(Math.min(scaleH, scaleW) * 10).toFloat() / 10
            if (scale > 1)
                scale = 1f
            if (scale < 0.1)
                scale = 0.1f
            return scale
        }

    companion object {

        private val MAX_WIDTH = Math.min(getMaxBitmapWidth(), (Utils.getScreenWidth() * 0.8).toInt())
        private val MAX_HEIGHT = Utils.getScreenHeight()

        const val IDLE = 0
        const val IN_PROGRESS = 1
        const val FAIL = 2
        const val SUCCESS = 3

        private fun getMaxBitmapWidth(): Int {
            val maxMemory = Runtime.getRuntime().maxMemory()
            if (maxMemory <= 128 * 1024 * 1024) {
                return 560
            } else if (maxMemory <= 256 * 1024 * 1024) {
                return 720
            }
            return 800
        }
    }
}
