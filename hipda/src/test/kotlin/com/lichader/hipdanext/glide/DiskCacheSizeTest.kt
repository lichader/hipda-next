package com.lichader.hipdanext.glide

import org.junit.Assert.assertEquals
import org.junit.Test

/** TD-21: the image cache setting can't overflow or break Glide's start-up. */
class DiskCacheSizeTest {

    @Test
    fun theImageCacheSizeIsCountedInALongAndFallsBackToTheDefault() {
        val mb = 1024L * 1024
        assertEquals(500 * mb, MyGlideModule.diskCacheBytes("500"))
        assertEquals(4096 * mb, MyGlideModule.diskCacheBytes("4096"))
        for (bad in listOf("99999999999", "", "abc", "-1", "10", null)) {
            assertEquals(bad.toString(), 500 * mb, MyGlideModule.diskCacheBytes(bad))
        }
    }
}
