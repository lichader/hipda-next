package com.lichader.hipdanext

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.ui.FragmentUtils
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import com.lichader.hipdanext.utils.HiUtils
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/**
 * A thread opens in the thread screen whichever way the app asks: `FragmentUtils`, which the notices, the user page and
 * the post editor's results use, and links from inside or outside the app. ListAndThreadTest opens the main screen's lists.
 */
@RunWith(AndroidJUnit4::class)
class ThreadScreenRoutingTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    @Before
    fun setUp() = TestSetup.offline()

    @After
    fun tearDown() {
        prefs.edit().remove(OLD_THREAD_SCREEN_KEY).remove(OLD_MAIN_SCREEN_KEY).commit()
    }

    /** Opens a thread as the other screens do, and returns the screen that was started. */
    private fun open(page: Int, floor: Int, pid: String?): Intent = started {
        FragmentUtils.showThreadActivity(it, false, "3000001", "主题", page, floor, pid, 3)
    }

    /** Opens [url] as a link from inside or outside the app does, and returns the screen that was started. */
    private fun follow(url: String): Intent = started {
        FragmentUtils.show(it, FragmentUtils.parse(Intent(Intent.ACTION_VIEW, Uri.parse(url))))
    }

    private fun started(open: (SettingActivity) -> Unit): Intent =
        Robolectric.buildActivity(SettingActivity::class.java).use { controller ->
            val activity = controller.create().get()
            open(activity)
            shadowOf(activity).nextStartedActivity.also {
                assertEquals(ThreadScreenActivity::class.java.name, it.component?.className)
            }
        }

    private fun assertThread(intent: Intent, tid: String, page: Int, lastPost: Boolean, pid: String? = null) {
        assertEquals("tid", tid, intent.getStringExtra("tid"))
        assertEquals("page", page, intent.getIntExtra("page", 0))
        assertEquals("last post", lastPost, intent.getBooleanExtra("last_post", !lastPost))
        assertEquals("pid", pid, intent.getStringExtra("pid"))
    }

    @Test
    fun theListsOpenTheThreadScreenAtTheirPage() {
        assertThread(open(-1, -1, null), "3000001", 1, false)
        assertThread(open(2, -1, null), "3000001", 2, false)
        assertThread(open(ThreadScreenActivity.LAST_PAGE, -1, null), "3000001", -1, true)
        assertThread(open(ThreadScreenActivity.LAST_PAGE, ThreadScreenActivity.LAST_FLOOR_OF_PAGE, null), "3000001", -1, true)
        assertThread(open(2, ThreadScreenActivity.LAST_FLOOR_OF_PAGE, null), "3000001", 2, true)
        assertThread(open(-1, -1, "4000001"), "3000001", 1, false, "4000001")
        assertEquals("主题", open(-1, -1, null).getStringExtra("title"))
    }

    @Test
    fun linksOpenTheThreadScreenAtTheirPageOrPost() {
        val forum = HiUtils.ForumServer + "/forum/"
        assertThread(follow(forum + "viewthread.php?tid=3000001"), "3000001", 1, false)
        assertThread(follow(forum + "viewthread.php?tid=3000001&extra=page%3D1&page=3"), "3000001", 3, false)
        assertThread(follow(forum + "redirect.php?goto=lastpost&tid=3000001"), "3000001", -1, true)
        assertThread(follow(forum + "redirect.php?goto=findpost&pid=4000001&ptid=3000001"), "3000001", 1, false, "4000001")
        // A post's own address names no thread: the screen finds it from the post.
        assertThread(follow(forum + "gotopost.php?pid=4000001"), "", 1, false, "4000001")
    }

    @Test
    fun theOldSwitchesNoLongerMatter() {
        // Someone who turned the redesigned thread screen or main screen off before keeps a stale setting.
        prefs.edit().putBoolean(OLD_THREAD_SCREEN_KEY, false).putBoolean(OLD_MAIN_SCREEN_KEY, false).commit()

        assertThread(open(ThreadScreenActivity.LAST_PAGE, -1, null), "3000001", -1, true)
    }

    private companion object {
        /** The keys of 使用新帖子页, which is gone, and of 使用新界面. */
        const val OLD_THREAD_SCREEN_KEY = "PERF_NEW_THREAD_SCREEN"
        const val OLD_MAIN_SCREEN_KEY = "PERF_NEW_MAIN_SCREEN"
    }
}
