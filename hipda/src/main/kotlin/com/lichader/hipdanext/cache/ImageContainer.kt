package com.lichader.hipdanext.cache

/**
 * downloaded image cache
 */
object ImageContainer {

    private val IMAGES = LRUCache<String?, ImageInfo>(1024)

    // Synchronized: the image loader's threads and the main thread look up the same addresses, and a
    // lookup that creates an entry must not race another one (TD-31).
    @JvmStatic
    @Synchronized
    fun markImageReady(url: String?, imageInfo: ImageInfo) {
        IMAGES.put(url, imageInfo)
    }

    @JvmStatic
    @Synchronized
    fun markImageIdle(url: String?) {
        if (IMAGES.containsKey(url)) {
            IMAGES.get(url)?.setStatus(ImageInfo.IDLE)
        }
    }

    @JvmStatic
    @Synchronized
    fun getImageInfo(url: String?): ImageInfo {
        var imageInfo = IMAGES.get(url)
        if (imageInfo == null) {
            imageInfo = ImageInfo(url)
            IMAGES.put(url, imageInfo)
        }
        return imageInfo
    }

    /** Forgets every image, for when their files are deleted with the disk cache. */
    @JvmStatic
    @Synchronized
    fun clear() {
        IMAGES.clear()
    }
}
