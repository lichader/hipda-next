package com.lichader.hipdanext.glide

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.cache.ImageInfo
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** A picture's download progress, as the image views show it. */
@RunWith(AndroidJUnit4::class)
class ImageProgressTest {

    /** The progress [send] reports for [url]. */
    private fun progress(url: String, send: () -> Unit): List<Int> = runBlocking {
        val got = mutableListOf<Int>()
        val job = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            ImageEvents.events.filter { it.imageUrl == url }.collect {
                assertEquals(ImageInfo.IN_PROGRESS, it.status)
                got += it.progress
            }
        }
        send()
        job.cancel()
        got
    }

    @Test
    fun aDownloadOfKnownLengthReportsItsPercent() {
        val url = "https://img.invalid/known.jpg"
        assertEquals(listOf(25, 100), progress(url) {
            MyGlideModule.PROGRESS.update(url, 25, 100, false)
            MyGlideModule.PROGRESS.update(url, 100, 100, true)
        })
    }

    @Test
    fun aDownloadInChunksReportsOnlyItsEnd() {
        val url = "https://img.invalid/chunked.jpg"
        assertEquals("no negative percent", listOf(100), progress(url) {
            MyGlideModule.PROGRESS.update(url, 4096, -1, false)
            MyGlideModule.PROGRESS.update(url, 8192, -1, true)
        })
    }
}
