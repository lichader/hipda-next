package com.lichader.hipdanext.ui

import android.content.Intent
import android.net.Uri
import androidx.fragment.app.FragmentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.R
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import com.lichader.hipdanext.utils.Constants
import com.lichader.hipdanext.utils.HiUtils
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** Forum links and the app's own intents become the screen to open, and that screen opens with its arguments. */
@RunWith(AndroidJUnit4::class)
class FragmentUtilsTest {

    private val forum = "https://www.4d4y.com/forum/"

    private val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
    private val activity: FragmentActivity get() = controller.get()

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
    }

    /** What [FragmentUtils.parseUrl] makes of [url], as the fields that matter. */
    private fun link(url: String): List<Any?>? = FragmentUtils.parseUrl(url)?.let {
        listOf(it.type, it.fid, it.tid, it.page, it.floor, it.postId, it.uid)
    }

    @Test
    fun aForumLinkOpensAForumTheAppKnows() {
        assertEquals(listOf(FragmentArgs.TYPE_FORUM, 2, null, 0, 0, null, null), link(forum + "forumdisplay.php?fid=2"))
        assertEquals(listOf(FragmentArgs.TYPE_FORUM, 6, null, 0, 0, null, null), link(forum + "forumdisplay.php?fid=6&page=3"))
        assertNull(link(forum + "forumdisplay.php?fid=999"))
        assertNull(link(forum + "forumdisplay.php?fid=0"))
        assertNull(link(forum + "forumdisplay.php?fid=abc"))
        assertNull(link(forum + "forumdisplay.php?page=2"))
    }

    @Test
    fun aThreadLinkOpensTheThreadAtItsPage() {
        assertEquals(listOf(FragmentArgs.TYPE_THREAD, 0, "3000001", 0, 0, null, null), link(forum + "viewthread.php?tid=3000001"))
        assertEquals(listOf(FragmentArgs.TYPE_THREAD, 0, "3000001", 4, 0, null, null), link(forum + "viewthread.php?tid=3000001&extra=&page=4"))
        assertEquals(listOf(FragmentArgs.TYPE_THREAD, 0, "3000001", 0, 0, null, null), link(forum + "viewthread.php?tid=3000001&page=0"))
        assertEquals(listOf(FragmentArgs.TYPE_THREAD, 0, "3000001", 0, 0, null, null), link(forum + "viewthread.php?tid=3000001&page=x"))
        assertNull(link(forum + "viewthread.php?tid=0"))
        assertNull(link(forum + "viewthread.php?tid=x"))
        assertNull(link(forum + "viewthread.php?page=2"))
    }

    @Test
    fun aRedirectOpensTheLastPostOrAPost() {
        assertEquals(
            listOf(FragmentArgs.TYPE_THREAD, 0, "3000001", ThreadScreenActivity.LAST_PAGE, ThreadScreenActivity.LAST_FLOOR_OF_PAGE, null, null),
            link(forum + "redirect.php?tid=3000001&goto=lastpost"),
        )
        assertEquals(
            listOf(FragmentArgs.TYPE_THREAD, 0, "3000001", 0, 0, "5000001", null),
            link(forum + "redirect.php?goto=findpost&ptid=3000001&pid=5000001"),
        )
        assertNull(link(forum + "redirect.php?tid=0&goto=lastpost"))
        assertNull(link(forum + "redirect.php?goto=findpost&ptid=3000001"))
        assertNull(link(forum + "redirect.php?goto=findpost&pid=5000001"))
        assertNull(link(forum + "redirect.php?goto=nextnewset&tid=3000001"))
        assertNull(link(forum + "redirect.php?tid=3000001"))
        assertNull(link(forum + "redirect.php?tid=3000001&goto="))
    }

    @Test
    fun aPostLinkOpensThePost() {
        assertEquals(listOf(FragmentArgs.TYPE_THREAD, 0, null, 0, 0, "5000001", null), link(forum + "gotopost.php?pid=5000001"))
        assertNull(link(forum + "gotopost.php?pid=0"))
        assertNull(link(forum + "gotopost.php"))
    }

    @Test
    fun aSpaceLinkOpensTheUser() {
        assertEquals(listOf(FragmentArgs.TYPE_USER_INFO, 0, null, 0, 0, null, "200001"), link(forum + "space.php?uid=200001"))
        assertEquals(listOf(FragmentArgs.TYPE_USER_INFO, 0, null, 0, 0, null, "200001"), link(forum + "space.php?action=viewpro&uid=200001"))
        assertNull(link(forum + "space.php?uid=x"))
        assertNull(link(forum + "space.php?username=someone"))
    }

    @Test
    fun aLinkIsTheForumsWhenItHasTheDomainAfterADot() {
        assertEquals(FragmentArgs.TYPE_THREAD, link("http://img02.4d4y.com/forum/viewthread.php?tid=1")?.get(0))
        // Only ".4d4y.com/forum/" counts, so the bare domain is not taken for the forum.
        assertNull(link("https://4d4y.com/forum/viewthread.php?tid=1"))
        assertNull(link("https://example.invalid/forum/viewthread.php?tid=1"))
        assertNull(link("https://www.4d4y.com/viewthread.php?tid=1"))
        assertNull(link(forum + "index.php"))
        assertNull(link(""))
    }

    @Test
    fun aForumIdWithSpacesFailsAsBefore() {
        // isValidId reads " 2" as 2, but the forum id itself is read without trimming.
        assertThrows(NumberFormatException::class.java) { FragmentUtils.parseUrl(forum + "forumdisplay.php?fid= 2") }
    }

    private fun intent(action: String?) = Intent(action)

    @Test
    fun theAppsOwnIntentsOpenTheirPages() {
        for ((action, type) in listOf(
            Constants.INTENT_SMS to FragmentArgs.TYPE_SMS,
            Constants.INTENT_SEARCH to FragmentArgs.TYPE_SEARCH,
            Constants.INTENT_FAVORITE to FragmentArgs.TYPE_FAVORITE,
            Constants.INTENT_NEW_THREAD to FragmentArgs.TYPE_NEW_THREAD,
            Constants.INTENT_NEW_POSTS to FragmentArgs.TYPE_NEW_POSTS,
        )) {
            assertEquals(action, type, FragmentUtils.parse(intent(action))!!.type)
        }
        assertNull(FragmentUtils.parse(null))
        assertNull(FragmentUtils.parse(intent(null)))
        assertNull(FragmentUtils.parse(intent(Intent.ACTION_VIEW)))
    }

    @Test
    fun aLinkIntentOpensWhatTheLinkNames() {
        val args = FragmentUtils.parse(Intent(Intent.ACTION_VIEW, Uri.parse(forum + "viewthread.php?tid=3000001&page=2")))!!
        assertEquals(listOf(FragmentArgs.TYPE_THREAD, "3000001", 2), listOf(args.type, args.tid, args.page))
        // The app's own action wins over a link.
        assertEquals(FragmentArgs.TYPE_SMS, FragmentUtils.parse(Intent(Constants.INTENT_SMS, Uri.parse(forum + "viewthread.php?tid=1")))!!.type)
    }

    private fun notification(sms: Int?, threads: Int?, uid: String?, username: String?) = Intent(Constants.INTENT_NOTIFICATION).apply {
        sms?.let { putExtra(Constants.EXTRA_SMS_COUNT, it) }
        threads?.let { putExtra(Constants.EXTRA_THREAD_COUNT, it) }
        uid?.let { putExtra(Constants.EXTRA_UID, it) }
        username?.let { putExtra(Constants.EXTRA_USERNAME, it) }
    }

    @Test
    fun aNotificationOpensTheConversationTheMessagesOrTheNotices() {
        val one = FragmentUtils.parse(notification(1, 0, "200001", "someone"))!!
        assertEquals(listOf(FragmentArgs.TYPE_SMS_DETAIL, "200001", "someone"), listOf(one.type, one.uid, one.username))

        assertEquals(FragmentArgs.TYPE_SMS, FragmentUtils.parse(notification(1, 0, "200001", ""))!!.type)
        assertEquals(FragmentArgs.TYPE_SMS, FragmentUtils.parse(notification(1, 0, "x", "someone"))!!.type)
        assertEquals(FragmentArgs.TYPE_SMS, FragmentUtils.parse(notification(2, 3, "200001", "someone"))!!.type)
        assertEquals(FragmentArgs.TYPE_THREAD_NOTIFY, FragmentUtils.parse(notification(0, 3, null, null))!!.type)
        assertEquals(FragmentArgs.TYPE_THREAD_NOTIFY, FragmentUtils.parse(notification(null, 1, null, null))!!.type)
        assertNull(FragmentUtils.parse(notification(0, 0, null, null)))
        assertNull(FragmentUtils.parse(notification(null, null, null, null)))
    }

    @Test
    fun aThreadOpensWithItsPageFloorAndPost() {
        FragmentUtils.showThreadActivity(activity, false, "3000001", "标题", 3, 0, "5000001")

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(ThreadScreenActivity::class.java.name, started.component?.className)
        assertEquals("3000001", started.getStringExtra("tid"))
        assertEquals("标题", started.getStringExtra("title"))
        assertEquals(3, started.getIntExtra("page", 0))
        assertEquals("5000001", started.getStringExtra("pid"))
        assertFalse(started.getBooleanExtra("last_post", true))
    }

    @Test
    fun aUserOpensWithTheirUidAndName() {
        FragmentUtils.showUserInfoActivity(activity, true, "200001", "someone")

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(UserInfoActivity::class.java.name, started.component?.className)
        assertEquals("200001", started.getStringExtra(UserInfoActivity.ARG_UID))
        assertEquals("someone", started.getStringExtra(UserInfoActivity.ARG_USERNAME))
    }

    @Test
    fun aConversationOpensWithItsUidAndAuthor() {
        FragmentUtils.showSmsActivity(activity, false, "200001", "someone")

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(SmsActivity::class.java.name, started.component?.className)
        assertEquals("200001", started.getStringExtra(SmsActivity.ARG_UID))
        assertEquals("someone", started.getStringExtra(SmsActivity.ARG_AUTHOR))
    }

    @Test
    fun aNewThreadOpensTheEditorForTheForum() {
        FragmentUtils.showNewPostActivity(activity, 6, "session")

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(PostActivity::class.java.name, started.component?.className)
        assertEquals(PostHelper.MODE_NEW_THREAD, started.getIntExtra(PostActivity.ARG_MODE_KEY, -1))
        assertEquals(6, started.getIntExtra(PostActivity.ARG_FID_KEY, -1))
        assertEquals("session", started.getStringExtra(PostActivity.ARG_PARENT_ID))
    }

    @Test
    fun aReplyOpensTheEditorWithItsArguments() {
        FragmentUtils.showPostActivity(
            activity, PostHelper.MODE_QUOTE_POST, "session", 2, "3000001", 4, "5000001", 7, "someone", "text", "quote",
        )

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(PostActivity::class.java.name, started.component?.className)
        val expected = PostActivity.args(PostHelper.MODE_QUOTE_POST, "session", 2, "3000001", 4, "5000001", 7, "someone", "text", "quote")
        assertEquals(expected.keySet(), started.extras!!.keySet())
        for (key in expected.keySet()) {
            @Suppress("DEPRECATION")
            assertEquals(key, expected.get(key), started.extras!!.get(key))
        }
    }

    @Test
    fun aScreenSlidesInUnlessItSkipsThatForTheOpeningAnimation() {
        // ActivityOptions' own key for the enter animation.
        val enter = "android:activity.animEnterRes"
        assertEquals(R.anim.activity_open_enter, FragmentUtils.getAnimBundle(activity, true)!!.getInt(enter))
        assertEquals(R.anim.slide_in_right, FragmentUtils.getAnimBundle(activity, false)!!.getInt(enter))
    }

    @Test
    fun showOpensTheScreenTheArgumentsName() {
        FragmentUtils.show(activity, FragmentUtils.parseUrl(forum + "viewthread.php?tid=3000001"))
        assertEquals(ThreadScreenActivity::class.java.name, shadowOf(activity).nextStartedActivity.component?.className)

        FragmentUtils.show(activity, FragmentUtils.parseUrl(forum + "space.php?uid=200001"))
        assertEquals(UserInfoActivity::class.java.name, shadowOf(activity).nextStartedActivity.component?.className)

        FragmentUtils.show(activity, FragmentUtils.parse(notification(1, 0, "200001", "someone")))
        assertEquals(SmsActivity::class.java.name, shadowOf(activity).nextStartedActivity.component?.className)

        FragmentUtils.show(activity, FragmentArgs().apply { type = FragmentArgs.TYPE_NEW_THREAD; fid = 2; parentId = "p" })
        val post = shadowOf(activity).nextStartedActivity
        assertEquals(PostActivity::class.java.name, post.component?.className)
        assertEquals(2, post.getIntExtra(PostActivity.ARG_FID_KEY, -1))

        FragmentUtils.show(activity, FragmentUtils.parseUrl(forum + "forumdisplay.php?fid=7"))
        val main = shadowOf(activity).nextStartedActivity
        assertEquals(MainScreenActivity::class.java.name, main.component?.className)
        assertEquals(Uri.parse(HiUtils.ForumServer + "/forum/forumdisplay.php?fid=7"), main.data)
        assertEquals(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP, main.flags)

        // A page of the main screen, or nothing, opens no screen here.
        FragmentUtils.show(activity, FragmentArgs().apply { type = FragmentArgs.TYPE_SMS })
        FragmentUtils.show(activity, null)
        assertNull(shadowOf(activity).nextStartedActivity)
    }
}
