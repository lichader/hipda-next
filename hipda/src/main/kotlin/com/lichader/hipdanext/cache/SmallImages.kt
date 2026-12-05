package com.lichader.hipdanext.cache

import com.lichader.hipdanext.R
import com.lichader.hipdanext.utils.HiUtils

/**
 * cache small images
 */
object SmallImages {

    private var IMAGES: MutableMap<String?, Int>? = null

    private fun getImages(): Map<String?, Int> {
        if (IMAGES == null) {
            synchronized(SmallImages::class.java) {
                if (IMAGES == null) {
                    IMAGES = HashMap()
                    IMAGES!![HiUtils.ImageBaseUrl + "attachments/day_140621/1406211752793e731a4fec8f7b.png"] = R.drawable.win
                    IMAGES!![HiUtils.BaseUrl + "attachments/day_140621/1406211752793e731a4fec8f7b.png"] = R.drawable.win
                }
            }
        }
        return IMAGES!!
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
