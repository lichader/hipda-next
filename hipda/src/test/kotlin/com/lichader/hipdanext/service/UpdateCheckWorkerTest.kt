package com.lichader.hipdanext.service

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.lichader.hipdanext.data.update.UpdateChannel
import com.lichader.hipdanext.data.update.UpdateCheck
import com.lichader.hipdanext.data.update.UpdateChecker
import com.lichader.hipdanext.data.update.UpdateSettings
import com.lichader.hipdanext.ui.setting.SettingMainFragment
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** The daily check: announces each newer build once, and stays quiet when there is nothing to say. */
@RunWith(AndroidJUnit4::class)
class UpdateCheckWorkerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer()
    private val settings = UpdateSettings(context)
    private val notifications = shadowOf(context.getSystemService(NotificationManager::class.java))

    @Before
    fun setUp() {
        server.start()
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun manifest(versionCode: Int) = """
        {"channel": "release", "version": "2", "versionCode": $versionCode, "commit": "abc1234", "date": "2026-12-03",
         "apk": "hipda-next-2.apk", "size": 4784930, "sha256": "${"0123456789abcdef".repeat(4)}",
         "notes": [{"versionCode": $versionCode, "text": "+ 增加夜间模式"}]}
    """.trimIndent()

    private fun runWorker(installed: Int): ListenableWorker.Result {
        val checker = UpdateChecker(OkHttpClient(), installed, true) { server.url("/update.json").toString() }
        val worker = TestListenableWorkerBuilder<UpdateCheckWorker>(context)
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, params: WorkerParameters) =
                    UpdateCheckWorker(appContext, params, checker, settings)
            })
            .build()
        return runBlocking { worker.doWork() }
    }

    @Test
    fun aNewerBuildIsAnnouncedOnce() {
        server.enqueue(MockResponse().setBody(manifest(1360)))
        server.enqueue(MockResponse().setBody(manifest(1360)))

        assertEquals(ListenableWorker.Result.success(), runWorker(installed = 1351))
        val posted = notifications.allNotifications.single()
        assertEquals("HiPDA Next 有新版本", shadowOf(posted).contentTitle)
        assertEquals("正式版 2，点击查看", shadowOf(posted).contentText)
        assertTrue(shadowOf(posted.contentIntent).savedIntent.getBooleanExtra(SettingMainFragment.EXTRA_CHECK_UPDATE, false))
        assertEquals(1360, settings.notifiedVersionCode)
        assertTrue(settings.lastCheckMillis > 0)

        context.getSystemService(NotificationManager::class.java).cancelAll()
        runWorker(installed = 1351)
        assertTrue(notifications.allNotifications.isEmpty())
    }

    @Test
    fun anUpToDateBuildIsNotAnnounced() {
        server.enqueue(MockResponse().setBody(manifest(1351)))

        assertEquals(ListenableWorker.Result.success(), runWorker(installed = 1351))
        assertTrue(notifications.allNotifications.isEmpty())
    }

    @Test
    fun onlyANetworkProblemIsRetriedSoon() {
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(ListenableWorker.Result.success(), runWorker(installed = 1351))

        server.shutdown()
        assertEquals(ListenableWorker.Result.retry(), runWorker(installed = 1351))
        assertTrue(notifications.allNotifications.isEmpty())
    }

    @Test
    fun turnedOffItDoesNotCheck() {
        context.getSharedPreferences(context.packageName + "_preferences", Context.MODE_PRIVATE)
            .edit().putBoolean(UpdateSettings.KEY_AUTO_CHECK, false).commit()

        assertEquals(ListenableWorker.Result.success(), runWorker(installed = 1351))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun onlyAHigherBuildThanTheLastAnnouncedOneIsAnnounced() {
        val available = runBlocking {
            server.enqueue(MockResponse().setBody(manifest(1360)))
            UpdateChecker(OkHttpClient(), 1351, true) { server.url("/update.json").toString() }.check(
                UpdateChannel.RELEASE,
            )
        }
        assertTrue(UpdateCheckWorker.shouldNotify(available, notifiedVersionCode = 0))
        assertFalse(UpdateCheckWorker.shouldNotify(available, notifiedVersionCode = 1360))
        assertFalse(UpdateCheckWorker.shouldNotify(available, notifiedVersionCode = 1400))
        assertFalse(
            UpdateCheckWorker.shouldNotify(
                UpdateCheck.Unavailable(UpdateChannel.RELEASE, UpdateCheck.Reason.NETWORK),
                notifiedVersionCode = 0,
            ),
        )
    }
}
