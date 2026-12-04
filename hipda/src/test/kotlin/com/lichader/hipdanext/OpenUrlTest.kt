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
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** 打开站内地址 in the redesigned main screen, through the activity: the forum's address, checked, opened. */
@RunWith(AndroidJUnit4::class)
class OpenUrlTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainScreenActivity>()

    private val server get() = SingletonEntryPoint.get().settings().forumServer

    @Before
    fun setUp() = TestSetup.initWorkManager()

    @Test
    fun aThreadsAddressOpensTheThread() {
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("打开站内地址").performClick()
        compose.onNodeWithText("$server/forum/forumdisplay.php?fid=").assertExists()
        compose.onNodeWithText("打开").assertIsNotEnabled()

        compose.onNodeWithText("地址").performTextReplacement("https://example.invalid/forum/viewthread.php?tid=1")
        compose.onNodeWithText("打开").assertIsNotEnabled()

        compose.onNodeWithText("地址").performTextReplacement("$server/forum/viewthread.php?tid=3000001")
        compose.onNodeWithText("打开").assertIsEnabled().performClick()

        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(ThreadScreenActivity::class.java.name, started.component?.className)
        assertEquals("3000001", started.getStringExtra("tid"))
    }
}
