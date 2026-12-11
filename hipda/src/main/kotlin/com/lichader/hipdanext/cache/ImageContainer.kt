package com.lichader.hipdanext.cache

import androidx.collection.LruCache

/**
 * downloaded image cache
 */
object ImageContainer {

    // The cache takes no null key: a missing address is kept under "".
    private val IMAGES = LruCache<String, ImageInfo>(1024)

    // Synchronized: the image loader's threads and the main thread look up the same addresses, and a
    // lookup that creates an entry must not race another one (TD-31).
    @Synchronized
    fun markImageReady(url: String?, imageInfo: ImageInfo) {
        IMAGES.put(url.orEmpty(), imageInfo)
    }

    @Synchronized
    fun markImageIdle(url: String?) {
        IMAGES[url.orEmpty()]?.setStatus(ImageInfo.IDLE)
    }

    @Synchronized
    fun getImageInfo(url: String?): ImageInfo {
        return IMAGES[url.orEmpty()] ?: ImageInfo(url).also { IMAGES.put(url.orEmpty(), it) }
    }

    /** Forgets every image, for when their files are deleted with the disk cache. */
    @Synchronized
    fun clear() {
        IMAGES.evictAll()
    }
}
