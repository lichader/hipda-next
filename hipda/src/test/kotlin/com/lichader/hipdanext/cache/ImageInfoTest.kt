package com.lichader.hipdanext.cache

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What the image viewer and the save and share actions read of a downloaded image. */
@RunWith(AndroidJUnit4::class)
class ImageInfoTest {

    private fun sized(width: Int, height: Int) = ImageInfo("https://img.invalid/a.jpg").apply {
        setWidth(width)
        setHeight(height)
    }

    @Test
    fun aNewImageKnowsOnlyItsAddress() {
        val info = ImageInfo("https://img.invalid/a.jpg")

        assertEquals("https://img.invalid/a.jpg", info.url)
        assertEquals(ImageInfo.IDLE, info.status)
        assertNull(info.path)
        assertNull(info.mime)
        assertNull(info.message)
        assertEquals(0, info.width)
        assertEquals(0, info.height)
        assertEquals(0L, info.fileSize)
        assertEquals(0, info.orientation)
        assertEquals(0, info.progress)
        assertFalse(info.isSuccess)
        assertFalse(info.isFail)
        assertFalse(info.isGif)
    }

    @Test
    fun whatTheLoaderRecordsIsReadBack() {
        val info = ImageInfo(null).apply {
            setPath("/cache/a")
            setMime("image/jpeg")
            setMessage("failed")
            setFileSize(5_000_000_000L)
            setOrientation(6)
            setProgress(40)
            setStatus(ImageInfo.FAIL)
        }

        assertNull(info.url)
        assertEquals("/cache/a", info.path)
        assertEquals("image/jpeg", info.mime)
        assertEquals("failed", info.message)
        assertEquals(5_000_000_000L, info.fileSize)
        assertEquals(6, info.orientation)
        assertEquals(40, info.progress)
        assertTrue(info.isFail)
    }

    @Test
    fun aGifIsKnownByItsType() {
        assertTrue(sized(1, 1).apply { setMime("image/gif") }.isGif)
        assertFalse(sized(1, 1).apply { setMime("image/png") }.isGif)
    }

    @Test
    fun anImageTwoAndAHalfTimesTallerThanWideIsLongUnlessItIsAGif() {
        assertTrue(sized(100, 250).isLongImage)
        assertFalse(sized(100, 249).isLongImage)
        assertFalse(sized(100, 250).apply { setMime("image/gif") }.isLongImage)
    }

    @Test
    fun aSmallImageIsShownAtItsOwnSize() {
        val info = sized(10, 20)

        assertEquals(10, info.bitmapWidth)
        assertEquals(20, info.bitmapHeight)
    }

    @Test
    fun aHugeImageIsShownAtATenthOfItsSizeAtLeast() {
        val info = sized(1_000_000, 1_000_000)

        assertEquals(100_000, info.bitmapWidth)
        assertEquals(100_000, info.bitmapHeight)
    }

    @Test
    fun anImageWithoutASizeStaysWithoutOne() {
        val info = sized(0, 0)

        assertEquals(0, info.bitmapWidth)
        assertEquals(0, info.bitmapHeight)
        // Not long: opening it at the screen's width would divide by its width of 0.
        assertFalse(info.isLongImage)
    }
}
