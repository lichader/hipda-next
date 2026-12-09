package com.lichader.hipdanext

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.bean.ContentImg
import com.lichader.hipdanext.cache.ImageContainer
import com.lichader.hipdanext.cache.ImageInfo
import com.lichader.hipdanext.ui.ImageViewerActivity
import com.lichader.hipdanext.ui.PostActivity
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.SmsActivity
import com.lichader.hipdanext.ui.UserInfoActivity
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.ui.drafts.DraftsActivity
import com.lichader.hipdanext.ui.setting.BlacklistActivity
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import com.lichader.hipdanext.utils.Constants
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * Opens every screen of the app and checks that it gets to the resumed state, and survives
 * being recreated by a configuration change, without crashing. Network calls fail offline;
 * the screens must cope with that.
 */
@RunWith(AndroidJUnit4::class)
class ActivityLaunchTest {

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        TestSetup.offline()
    }

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private fun <A : Activity> assertLaunches(intent: Intent) {
        ActivityScenario.launch<A>(intent).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { a -> assertNotNull(a.window.decorView) }

            // A configuration change, such as a rotation or a dark mode switch, recreates the activity.
            scenario.recreate()
            ShadowLooper.idleMainLooper()
            scenario.onActivity { a -> assertNotNull(a.window.decorView) }
        }
    }

    @Test
    fun mainScreenPreview() {
        assertLaunches<MainScreenActivity>(Intent(context(), MainScreenActivity::class.java))
    }

    /** An unfolded foldable's width: the list and the thread side by side. */
    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun mainScreenPreviewUnfolded() {
        assertLaunches<MainScreenActivity>(Intent(context(), MainScreenActivity::class.java))
    }

    /** A tablet's width: a wider list beside the thread. */
    @Test
    @Config(qualifiers = "w1300dp-h900dp")
    fun mainScreenPreviewTablet() {
        assertLaunches<MainScreenActivity>(Intent(context(), MainScreenActivity::class.java))
    }

    @Test
    fun threadScreenPreview() {
        assertLaunches<ThreadScreenActivity>(
            ThreadScreenActivity.intent(context(), "3000001", "主题", 2, "200001", false),
        )
    }

    /** The settings and their pages, which are in the same screen: SettingsScreenTest opens and recreates each. */
    @Test
    fun settingsMain() {
        assertLaunches<SettingActivity>(Intent(context(), SettingActivity::class.java))
    }

    @Test
    fun settingsBlacklist() {
        assertLaunches<BlacklistActivity>(Intent(context(), BlacklistActivity::class.java))
    }

    @Test
    fun drafts() {
        assertLaunches<DraftsActivity>(Intent(context(), DraftsActivity::class.java))
    }

    @Test
    fun userInfo() {
        assertLaunches<UserInfoActivity>(
            Intent(context(), UserInfoActivity::class.java)
                .putExtra(UserInfoActivity.ARG_UID, "1")
                .putExtra(UserInfoActivity.ARG_USERNAME, "user"),
        )
    }

    @Test
    fun imageViewer() {
        val images = ArrayList<ContentImg>()
        for (i in 0 until 3) {
            val url = TestSetup.NOWHERE + "/image" + i + ".jpg"
            // A picture that already failed is not asked for again, so the test starts no download.
            ImageContainer.getImageInfo(url).setStatus(ImageInfo.FAIL)
            images.add(ContentImg(url, 0, ""))
        }
        assertLaunches<ImageViewerActivity>(
            Intent(context(), ImageViewerActivity::class.java)
                .putExtra(ImageViewerActivity.KEY_IMAGE_INDEX, 1)
                .putParcelableArrayListExtra(ImageViewerActivity.KEY_IMAGES, images),
        )
    }

    @Test
    fun sms() {
        assertLaunches<SmsActivity>(
            Intent(context(), SmsActivity::class.java)
                .putExtra(SmsActivity.ARG_AUTHOR, "user")
                .putExtra(SmsActivity.ARG_UID, "1"),
        )
    }

    /** The lists are pages of the main screen: each opens as a shortcut asks for it. */
    @Test
    fun mainScreenPages() {
        val pages = arrayOf(
            Constants.INTENT_NEW_POSTS,
            Constants.INTENT_SEARCH,
            Constants.INTENT_SMS,
            Constants.INTENT_FAVORITE,
        )
        for (page in pages) {
            assertLaunches<MainScreenActivity>(Intent(context(), MainScreenActivity::class.java).setAction(page))
        }
    }

    @Test
    fun newThread() {
        assertLaunches<PostActivity>(
            Intent(context(), PostActivity::class.java)
                .putExtra(PostActivity.ARG_MODE_KEY, PostHelper.MODE_NEW_THREAD)
                .putExtra(PostActivity.ARG_FID_KEY, 2)
                .putExtra(PostActivity.ARG_PARENT_ID, "test"),
        )
    }
}
