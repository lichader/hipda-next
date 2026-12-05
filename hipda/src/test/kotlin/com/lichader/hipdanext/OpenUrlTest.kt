package com.lichader.hipdanext

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.ui.setting.BlacklistActivity
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import com.lichader.hipdanext.utils.HiUtils
import org.junit.Assert.assertEquals
import org.junit.rules.ExternalResource
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** 打开站内地址 in the redesigned main screen, through the activity: the forum's address, checked, opened. */
@RunWith(AndroidJUnit4::class)
class OpenUrlTest {

    // Before the screen starts, which loads the forum's lists: they fail offline.
    @get:Rule(order = 0)
    val offline = object : ExternalResource() {
        override fun before() {
            TestSetup.initWorkManager()
            TestSetup.offline()
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainScreenActivity>()

    private val server get() = SingletonEntryPoint.get().settings().forumServer

    @Test
    fun aThreadsAddressOpensTheThread() {
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("打开站内地址").performClick()
        compose.onNodeWithText("$server/forum/forumdisplay.php?fid=").assertExists()
        compose.onNodeWithText("打开").assertIsNotEnabled()

        compose.onNodeWithText("地址").performTextReplacement("https://example.invalid/forum/viewthread.php?tid=1")
        compose.onNodeWithText("打开").assertIsNotEnabled()

        // The forum's own address opens, whatever server the app is set to.
        compose.onNodeWithText("地址").performTextReplacement("${HiUtils.ForumServer}/forum/viewthread.php?tid=3000001")
        compose.onNodeWithText("打开").assertIsEnabled().performClick()

        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(ThreadScreenActivity::class.java.name, started.component?.className)
        assertEquals("3000001", started.getStringExtra("tid"))
    }

    @Test
    fun theLastReplyAddressOpensTheThreadAtItsLastPage() {
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("打开站内地址").performClick()
        compose.onNodeWithText("地址").performTextReplacement(
            "${HiUtils.ForumServer}/forum/redirect.php?tid=3000001&goto=lastpost#lastpost",
        )
        compose.onNodeWithText("打开").assertIsEnabled().performClick()

        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(ThreadScreenActivity::class.java.name, started.component?.className)
        assertEquals("3000001", started.getStringExtra("tid"))
        assertEquals(-1, started.getIntExtra("page", 0))
        assertEquals(true, started.getBooleanExtra("last_post", false))
    }

    @Test
    fun theDrawerOpensTheBlacklistAndHasNoNotices() {
        compose.onNodeWithContentDescription("论坛列表").performClick()
        // 信息提醒 is a tab of 消息, not a drawer item.
        compose.onNodeWithText("信息提醒").assertDoesNotExist()
        compose.onNodeWithText("黑名单").performClick()

        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(BlacklistActivity::class.java.name, started.component?.className)
    }
}
