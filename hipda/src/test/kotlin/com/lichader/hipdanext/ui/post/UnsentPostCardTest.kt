package com.lichader.hipdanext.ui.post

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The card of a post that may not have gone out: its words for each kind of post, and its two buttons. */
@RunWith(AndroidJUnit4::class)
class UnsentPostCardTest {

    @get:Rule
    val compose = createComposeRule()

    private val taps = mutableListOf<Boolean>()

    private fun show(card: UnsentPost) {
        compose.setContent { HiPdaTheme { UnsentPostCard(card, onRetry = { taps += it }) } }
    }

    @Test
    fun aReplySaysWhyAndWhatRetryDoesAndEachButtonSaysWhetherToClearTheCache() {
        show(UnsentPost(1, PostHelper.MODE_QUOTE_POST, "论坛返回 502"))

        compose.onNodeWithText("回复可能没有发出").assertIsDisplayed()
        compose.onNodeWithText("论坛返回 502，回复可能已经发出，也可能没有。内容已经存到草稿，不会丢。").assertIsDisplayed()
        compose.onNodeWithText("点“重发”会先看一眼帖子最后一页：已经发出就不再发，没发出才重发。").assertIsDisplayed()
        compose.onNodeWithText("重发").performClick()
        compose.onNodeWithText("清除网络缓存后重发").performClick()
        assertEquals(listOf(false, true), taps)
    }

    @Test
    fun aNewThreadAndAnEditArePosts() {
        show(UnsentPost(1, PostHelper.MODE_NEW_THREAD, "等待论坛回答超时"))
        compose.onNodeWithText("帖子可能没有发出").assertIsDisplayed()
        compose.onNodeWithText("等待论坛回答超时，帖子可能已经发出，也可能没有。内容已经存到草稿，不会丢。").assertIsDisplayed()
        compose.onNodeWithText("点“重发”会先看一眼版块里最新的帖子：已经发出就不再发，没发出才重发。").assertIsDisplayed()
        assertEquals("刚才的帖子其实已经发出了，没有再发一次。草稿已经删除。", alreadyPostedMessage(PostHelper.MODE_EDIT_POST))
    }

    @Test
    fun whileARetryIsOnItsWayTheButtonsWaitAndALastFailureShows() {
        show(UnsentPost(1, PostHelper.MODE_REPLY_THREAD, "论坛返回 502", working = true, error = "重发失败：没有发出"))
        compose.onNodeWithText("清除网络缓存后重发").assertIsNotEnabled()
        compose.onNodeWithText("重发失败：没有发出").assertIsDisplayed()
    }
}
