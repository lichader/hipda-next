package com.lichader.hipdanext

import android.app.Application
import android.content.Intent
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.FragmentUtils
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.ThreadDetailActivity
import com.lichader.hipdanext.ui.ThreadDetailFragment
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** With the thread screen previewed, a thread opens in it from anywhere: search, links, notifications, lists. */
@RunWith(AndroidJUnit4::class)
class ThreadScreenRoutingTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    @After
    fun tearDown() {
        prefs.edit().remove(HiSettingsHelper.PERF_NEW_THREAD_SCREEN).remove(HiSettingsHelper.PERF_NEW_MAIN_SCREEN).commit()
    }

    /** Opens a thread as the other screens do, and returns the screen that was started. */
    private fun open(page: Int, floor: Int, pid: String?): Intent {
        Robolectric.buildActivity(SettingActivity::class.java).use { controller ->
            val activity = controller.create().get()
            FragmentUtils.showThreadActivity(activity, false, "3000001", "主题", page, floor, pid, 3)
            return shadowOf(activity).nextStartedActivity
        }
    }

    @Test
    fun previewedTheThreadOpensInTheNewScreen() {
        prefs.edit().putBoolean(HiSettingsHelper.PERF_NEW_THREAD_SCREEN, true).commit()

        val first = open(-1, -1, null)
        assertEquals(ThreadScreenActivity::class.java.name, first.component?.className)
        assertEquals("3000001", first.getStringExtra("tid"))
        assertEquals(1, first.getIntExtra("page", 0))
        assertFalse(first.getBooleanExtra("last_post", true))

        val last = open(ThreadDetailFragment.LAST_PAGE, -1, null)
        assertEquals(-1, last.getIntExtra("page", 0))
        assertTrue(last.getBooleanExtra("last_post", false))

        val endOfPage = open(2, ThreadDetailFragment.LAST_FLOOR_OF_PAGE, null)
        assertEquals(2, endOfPage.getIntExtra("page", 0))
        assertTrue(endOfPage.getBooleanExtra("last_post", false))

        assertEquals("a notification's post", "4000001", open(-1, -1, "4000001").getStringExtra("pid"))
    }

    @Test
    fun otherwiseTheCurrentThreadScreen() {
        assertEquals("not previewed", ThreadDetailActivity::class.java.name, open(-1, -1, null).component?.className)

        prefs.edit().putBoolean(HiSettingsHelper.PERF_NEW_THREAD_SCREEN, true).putBoolean(HiSettingsHelper.PERF_NEW_MAIN_SCREEN, false).commit()
        assertEquals("only with the new main screen", ThreadDetailActivity::class.java.name, open(-1, -1, null).component?.className)
    }
}
