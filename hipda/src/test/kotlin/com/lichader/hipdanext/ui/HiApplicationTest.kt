package com.lichader.hipdanext.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import com.lichader.hipdanext.BuildConfig
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.okhttp.CachedDns
import com.lichader.hipdanext.ui.main.MainScreenActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric

/** What the application keeps for the whole app: its context and version, the status flags, the activity counts. */
@RunWith(AndroidJUnit4::class)
class HiApplicationTest {

    private val app = ApplicationProvider.getApplicationContext<Context>() as HiApplication

    @Test
    fun theAppContextIsTheApplication() {
        assertSame(app, HiApplication.getAppContext())
        assertSame(app, app.applicationContext)
    }

    @Test
    fun theVersionIsTheBuildsVersion() {
        assertEquals(BuildConfig.VERSION_NAME, HiApplication.getAppVersion())
    }

    @Test
    fun theStatusFlagsKeepWhatIsSet() {
        try {
            HiApplication.setNotified(true)
            HiApplication.setUpdated(true)
            HiApplication.setSettingStatus(HiApplication.RECREATE)
            assertTrue(HiApplication.isNotified())
            assertTrue(HiApplication.isUpdated())
            assertEquals(HiApplication.RECREATE, HiApplication.getSettingStatus())

            HiApplication.setNotified(false)
            HiApplication.setUpdated(false)
            HiApplication.setSettingStatus(HiApplication.IDLE)
            assertFalse(HiApplication.isNotified())
            assertFalse(HiApplication.isUpdated())
            assertEquals(HiApplication.IDLE, HiApplication.getSettingStatus())
        } finally {
            HiApplication.setNotified(false)
            HiApplication.setUpdated(false)
            HiApplication.setSettingStatus(HiApplication.IDLE)
        }
        assertEquals(listOf(0, 1, 2, 3), listOf(HiApplication.IDLE, HiApplication.RELOAD, HiApplication.RECREATE, HiApplication.RESTART))
    }

    @Test
    fun aStartedActivityShowsTheAppAndAResumedOneBringsItToTheForeground() {
        assertFalse(HiApplication.isAppVisible())
        assertFalse(HiApplication.isAppInForeground())

        val activity = Robolectric.buildActivity(ComponentActivity::class.java).create().start()
        assertTrue(HiApplication.isAppVisible())
        assertFalse(HiApplication.isAppInForeground())

        activity.resume()
        assertTrue(HiApplication.isAppInForeground())

        activity.pause()
        assertFalse(HiApplication.isAppInForeground())
        assertTrue(HiApplication.isAppVisible())

        activity.stop().destroy()
        assertFalse(HiApplication.isAppVisible())
    }

    @Test
    fun closingTheMainScreenForgetsTheCachedAddresses() {
        @Suppress("UNCHECKED_CAST")
        val cache = CachedDns::class.java.getDeclaredField("mCache").apply { isAccessible = true }
            .get(SingletonEntryPoint.get().cachedDns()) as MutableMap<String, Any>
        cache["www.4d4y.com"] = Any()

        app.onActivityDestroyed(Robolectric.buildActivity(ComponentActivity::class.java).get())
        assertEquals("another screen keeps them", setOf("www.4d4y.com"), cache.keys)

        app.onActivityDestroyed(Robolectric.buildActivity(MainScreenActivity::class.java).get())
        assertTrue(cache.isEmpty())
    }

    @Test
    fun workManagerMakesWorkersWithHilt() {
        val first = (app as Configuration.Provider).workManagerConfiguration
        val second = (app as Configuration.Provider).workManagerConfiguration

        assertTrue(first.workerFactory is HiltWorkerFactory)
        assertSame(first.workerFactory, second.workerFactory)
    }
}
