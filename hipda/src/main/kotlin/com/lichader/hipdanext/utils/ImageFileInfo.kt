package com.lichader.hipdanext.utils

/**
 * simple bean for selected image file
 *
 * The MIME type is written with [setMime], which takes null, and read as [mime], which is never null.
 */
class ImageFileInfo {
    var filePath: String? = null
    var orientation = -1
    var fileSize: Long = 0
    private var mMime: String? = null

    val mime: String
        get() = Utils.nullToText(mMime).lowercase()

    fun setMime(mime: String?) {
        mMime = mime
    }

    val fileName: String?
        get() {
            val path = filePath
            if (path != null && path.contains("/"))
                return path.substring(path.lastIndexOf("/") + 1)
            return path
        }

    var width = 0
    var height = 0

    val isGif: Boolean
        get() = mime.contains("gif")
}
