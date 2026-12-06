package com.lichader.hipdanext.data.site

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.site.SiteApi
import com.lichader.hipdanext.utils.HiUtils
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.UnknownHostException

/** The forum server and image host, against a fake site: nothing goes to any forum. */
@RunWith(AndroidJUnit4::class)
class DefaultForumServerRepositoryTest {

    private val settings = SingletonEntryPoint.get().settings()
    private val site = FakeSiteApi()
    private val repository = DefaultForumServerRepository(settings, site)

    @Before
    fun setUp() {
        settings.setStringValue(HiSettingsHelper.PERF_IMAGE_HOST, "")
        settings.setLongValue(HiSettingsHelper.PERF_IMAGE_HOST_UPDATE_TIME, 0)
    }

    @Test
    fun theImageHostIsReadFromTheSiteAndTheServerReset() = runTest {
        settings.forumServer = "https://forum.invalid"

        repository.update(force = false)

        assertEquals(1, site.calls)
        assertEquals(HiUtils.ForumServer, settings.forumServer)
        assertEquals("https://img.invalid", settings.imageHost)
        assertEquals("https://img.invalid/forum/", HiUtils.ImageBaseUrl)
    }

    @Test
    fun aRecentImageHostIsNotReadAgainUnlessAsked() = runTest {
        repository.update(force = false)
        repository.update(force = false)
        assertEquals(1, site.calls)

        repository.update(force = true)
        assertEquals(2, site.calls)
    }

    @Test
    fun aFailedReadStillResetsTheServer() = runTest {
        settings.forumServer = "https://forum.invalid"
        site.error = ForumException.Network(UnknownHostException())

        val error = runCatching { repository.update(force = true) }.exceptionOrNull()

        assertTrue(error is ForumException.Network)

        assertEquals(HiUtils.ForumServer, settings.forumServer)
        assertEquals("not counted as read", 0L, settings.getLongValue(HiSettingsHelper.PERF_IMAGE_HOST_UPDATE_TIME, 0))
    }

    @Test
    fun aSiteWithoutImageHostKeepsThePreviousOne() = runTest {
        settings.imageHost = "https://previous.invalid"
        site.imageHost = null

        repository.update(force = true)

        assertEquals("https://previous.invalid", settings.imageHost)
        assertEquals("https://previous.invalid/forum/", HiUtils.ImageBaseUrl)
    }

    @Test
    fun aSiteWithoutImageHostAndNoPreviousOneGetsTheDefault() = runTest {
        settings.imageHost = null
        site.imageHost = null

        repository.update(force = false)

        assertEquals(HiUtils.ImageHost, settings.imageHost)
        assertEquals(HiUtils.ImageHost + "/forum/", HiUtils.ImageBaseUrl)
        assertTrue("still counts as read", settings.getLongValue(HiSettingsHelper.PERF_IMAGE_HOST_UPDATE_TIME, 0) > 0)
    }

    private class FakeSiteApi : SiteApi {
        var calls = 0
        var imageHost: String? = "https://img.invalid"
        var error: Exception? = null
        override suspend fun imageHost(): String? {
            calls++
            error?.let { throw it }
            return imageHost
        }
    }
}
