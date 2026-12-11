package com.lichader.hipdanext.cache

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.R
import com.lichader.hipdanext.utils.HiUtils
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The app-wide caches of images, signatures and the pictures the app has its own copy of. */
@RunWith(AndroidJUnit4::class)
class CacheContainersTest {

    private val url = "https://img.invalid/a.jpg"

    @After
    fun tearDown() = ImageContainer.clear()

    @Test
    fun anImageIsLookedUpByItsAddress() {
        val info = ImageContainer.getImageInfo(url)

        assertSame(info, ImageContainer.getImageInfo(url))
        assertEquals(url, info.url)
        assertEquals(ImageInfo.IDLE, info.status)
    }

    @Test
    fun aReadyImageReplacesTheOneLookedUp() {
        ImageContainer.getImageInfo(url)
        val ready = ImageInfo(url)
        ImageContainer.markImageReady(url, ready)

        assertSame(ready, ImageContainer.getImageInfo(url))
    }

    @Test
    fun markingAnImageIdleResetsItsState() {
        ImageContainer.getImageInfo(url).setStatus(ImageInfo.FAIL)
        ImageContainer.markImageIdle(url)
        ImageContainer.markImageIdle("https://img.invalid/unknown.jpg")

        assertEquals(ImageInfo.IDLE, ImageContainer.getImageInfo(url).status)
    }

    @Test
    fun theLeastRecentlyUsedOf1025ImagesIsForgotten() {
        val first = ImageContainer.getImageInfo("https://img.invalid/0.jpg")
        val second = ImageContainer.getImageInfo("https://img.invalid/1.jpg")
        (2..1023).forEach { ImageContainer.getImageInfo("https://img.invalid/$it.jpg") }
        // 1024 fit; using the first leaves the second as the least recently used.
        assertSame(first, ImageContainer.getImageInfo("https://img.invalid/0.jpg"))
        ImageContainer.getImageInfo("https://img.invalid/1024.jpg")

        assertSame(first, ImageContainer.getImageInfo("https://img.invalid/0.jpg"))
        assertNotSame(second, ImageContainer.getImageInfo("https://img.invalid/1.jpg"))
    }

    @Test
    fun aSignatureIsKeptByUserAndAnUnknownOneIsEmpty() {
        SignatureContainer.putSignature("900001", "签名一句")
        SignatureContainer.putSignature("900002", null)

        assertEquals("签名一句", SignatureContainer.getSignature("900001"))
        assertEquals("", SignatureContainer.getSignature("900002"))
        assertEquals("", SignatureContainer.getSignature("900003"))
        assertEquals("", SignatureContainer.getSignature(null))
    }

    @Test
    fun aSignatureLaterMissingIsEmpty() {
        SignatureContainer.putSignature("900004", "旧签名")
        SignatureContainer.putSignature("900004", null)

        assertEquals("", SignatureContainer.getSignature("900004"))
    }

    @Test
    fun anImageWithoutAnAddressIsLookedUpToo() {
        val info = ImageContainer.getImageInfo(null)

        assertSame(info, ImageContainer.getImageInfo(null))
        ImageContainer.markImageIdle(null)
    }

    @Test
    fun theForumsWinPictureIsTheAppsOwnOnEitherHost() {
        val path = "attachments/day_140621/1406211752793e731a4fec8f7b.png"

        for (host in listOf(HiUtils.ImageBaseUrl, HiUtils.BaseUrl)) {
            assertTrue(SmallImages.contains(host + path))
            assertEquals(R.drawable.win, SmallImages.getDrawable(host + path))
        }
        assertFalse(SmallImages.contains(HiUtils.BaseUrl + "attachments/day_140621/other.png"))
    }

    @Test
    fun clearedSmallImagesAreBuiltAgainOnTheNextLookUp() {
        val win = HiUtils.ImageBaseUrl + "attachments/day_140621/1406211752793e731a4fec8f7b.png"
        SmallImages.clear()

        assertTrue(SmallImages.contains(win))
    }

    @Test
    fun aPictureTheAppHasNoCopyOfHasNoDrawable() {
        // Callers ask contains() first.
        assertThrows(NullPointerException::class.java) { SmallImages.getDrawable("https://img.invalid/other.png") }
    }
}
