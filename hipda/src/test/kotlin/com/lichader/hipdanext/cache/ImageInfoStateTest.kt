package com.lichader.hipdanext.cache

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** TD-31: a downloaded image's state follows its cached file, and lookups don't race. */
@RunWith(AndroidJUnit4::class)
class ImageInfoStateTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun downloaded(): Pair<ImageInfo, java.io.File> {
        val file = folder.newFile()
        val info = ImageInfo("https://img.invalid/${file.name}.jpg")
        info.setPath(file.path)
        info.setStatus(ImageInfo.SUCCESS)
        return info to file
    }

    @Test
    fun aDownloadedImageIgnoresLaterReportsWhileItsFileIsThere() {
        val (info, _) = downloaded()

        info.setStatus(ImageInfo.IN_PROGRESS)
        info.setStatus(ImageInfo.FAIL)

        assertTrue(info.isSuccess)
        assertEquals(ImageInfo.SUCCESS, info.status)
    }

    @Test
    fun anImageWhoseFileWasEvictedIsNoLongerDownloaded() {
        val (info, file) = downloaded()
        file.delete()

        assertFalse(info.isSuccess)
        info.setStatus(ImageInfo.FAIL)
        assertEquals(ImageInfo.FAIL, info.status)
        info.setStatus(ImageInfo.IDLE)
        assertEquals(ImageInfo.IDLE, info.status)
    }

    @Test
    fun clearingTheCacheForgetsEveryImage() {
        val before = ImageContainer.getImageInfo("https://img.invalid/a.jpg")
        ImageContainer.clear()

        assertFalse(before === ImageContainer.getImageInfo("https://img.invalid/a.jpg"))
    }

    @Test
    fun concurrentLookupsOfOneAddressShareOneEntry() {
        val threads = 8
        val pool = Executors.newFixedThreadPool(threads)
        try {
            repeat(50) { round ->
                val url = "https://img.invalid/race-$round.jpg"
                val start = CountDownLatch(1)
                val results = (1..threads).map { pool.submit<ImageInfo> { start.await(); ImageContainer.getImageInfo(url) } }
                start.countDown()
                val first = results.first().get(5, TimeUnit.SECONDS)
                results.forEach { assertSame(first, it.get(5, TimeUnit.SECONDS)) }
            }
        } finally {
            pool.shutdownNow()
        }
    }
}
