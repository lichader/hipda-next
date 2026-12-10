package com.lichader.hipdanext.cache

import com.lichader.hipdanext.R
import com.lichader.hipdanext.utils.HiUtils

/**
 * cache small images
 */
object SmallImages {

    // Published only once filled, so another thread never sees it empty.
    @Volatile
    private var IMAGES: Map<String?, Int>? = null

    private fun getImages(): Map<String?, Int> {
        IMAGES?.let { return it }
        synchronized(SmallImages::class.java) {
            IMAGES?.let { return it }
            val images = HashMap<String?, Int>()
            images[HiUtils.ImageBaseUrl + "attachments/day_140621/1406211752793e731a4fec8f7b.png"] = R.drawable.win
            images[HiUtils.BaseUrl + "attachments/day_140621/1406211752793e731a4fec8f7b.png"] = R.drawable.win
            IMAGES = images
            return images
        }
    }

    @JvmStatic
    fun contains(url: String?): Boolean {
        return getImages().containsKey(url)
    }

    @JvmStatic
    fun getDrawable(url: String?): Int {
        return getImages()[url]!!
    }

    @JvmStatic
    fun clear() {
        IMAGES = null
    }
}
