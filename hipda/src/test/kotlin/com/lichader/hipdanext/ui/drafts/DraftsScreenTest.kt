package com.lichader.hipdanext.ui.drafts

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.DraftImage
import com.lichader.hipdanext.db.OutboxEntry
import com.lichader.hipdanext.db.OutboxState
import com.lichader.hipdanext.db.PollInput
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 草稿 as it shows: its sections and counts, what each row says of its post, and what a tap asks for. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h2000dp")
class DraftsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val actions = mutableListOf<DraftsAction>()

    /** 2026-12-09 12:00, local time. */
    private val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 9, 12, 0, 0) }.timeInMillis
    private val minute = 60_000L
    private val day = 24 * 60 * minute

    private val replyToFloor = Draft(
        PostHelper.MODE_REPLY_POST, 2, "3000001", "4000052", -1, 52, "骑行老张", "引用的话", "",
        "聊天记录我是用官方工具迁的\n照片走的 iCloud\n前后大概花了一个晚上", null, emptyList(),
        time = now - 10 * minute, threadTitle = "换了 iPhone 一个月，说说感受", forumName = "Discovery",
    )
    private val replyToThread = Draft(
        PostHelper.MODE_REPLY_THREAD, 2, "3000002", null, 3, 0, null, null, "", "[quote]别人的话[/quote]\n滨江那条绿道不错\n[attachimg]9000001[/attachimg]",
        null, listOf(DraftImage("9000001", null), DraftImage("9000002", null)),
        time = now - 13 * 60 * minute - 46 * minute, threadTitle = "周末去哪儿骑车？求推荐路线", forumName = "Discovery",
    )
    private val newThread = Draft(
        PostHelper.MODE_NEW_THREAD, 6, null, null, 0, 0, null, null, "周末聚餐去哪儿？大家投个票", "大家投个票吧", null, emptyList(),
        poll = PollInput(listOf("火锅", "烤肉", "日料", "")), time = now - 6 * day, forumName = "Buy & Sell",
    )
    private val edit = Draft(
        PostHelper.MODE_EDIT_POST, 2, "3000003", "4000007", 1, 7, null, null, "", "补充：休眠唤醒后无线网卡不见了", null, emptyList(),
        time = now - 11 * day, threadTitle = "老笔记本装 Linux 的一些坑", forumName = "Geek Talks",
    )

    /** A draft saved before drafts kept their thread's title and forum. */
    private val old = Draft(PostHelper.MODE_REPLY_THREAD, 999, "3000004", null, 1, 0, null, null, "", "很早的回复", null, emptyList(), time = now - 2 * day)

    private fun unsent(id: Long, state: OutboxState, draft: Draft) =
        OutboxEntry(id, draft, PostTarget.Reply(draft.tid.orEmpty()), PostForm("f", draft.content), state, null, now)

    private fun show(state: DraftsViewModel.UiState) {
        compose.setContent { HiPdaTheme { DraftsScreen(state, SnackbarHostState(), now) { actions += it } } }
    }

    @Test
    fun thePostsNotSentComeFirstThenTheDraftsEachWithItsCount() {
        show(
            DraftsViewModel.UiState(
                unsent = listOf(unsent(1, OutboxState.FAILED, newThread), unsent(2, OutboxState.UNKNOWN, replyToFloor.copy(floor = 11))),
                drafts = listOf(replyToFloor, replyToThread, newThread, edit, old),
                loaded = true,
            ),
        )
        val unsentLabel = compose.onNodeWithText("没有发出 · 2").getBoundsInRoot()
        val draftsLabel = compose.onNodeWithText("草稿 · 5").getBoundsInRoot()
        assertTrue(unsentLabel.bottom <= draftsLabel.top)
        compose.onNodeWithText("新帖 · Buy & Sell").assertExists()
        compose.onNodeWithText("回复 #11 · Discovery").assertExists()
        compose.onNodeWithText("可能已经发出。重发前先点“检查”，以免发两遍。").assertExists()
        compose.onAllNodesWithText("检查").assertCountEquals(1)
        compose.onAllNodesWithText("重发").assertCountEquals(2)
        compose.onAllNodesWithText("编辑", substring = false).assertCountEquals(3) // Two buttons and the edit's tag.
        compose.onNodeWithText("草稿只存在这台手机上，跟着当前账号。30 天没有改动会自动删除。").assertExists()
    }

    @Test
    fun eachDraftSaysWhatItIsWhereItGoesItsStartAndWhen() {
        show(DraftsViewModel.UiState(drafts = listOf(replyToFloor, replyToThread, newThread, edit, old), loaded = true))

        compose.onNodeWithText("#52 骑行老张 · Discovery").assertExists()
        compose.onNodeWithText("换了 iPhone 一个月，说说感受").assertExists()
        compose.onNodeWithText("聊天记录我是用官方工具迁的\n照片走的 iCloud\n前后大概花了一个晚上").assertExists()
        compose.onNodeWithText("10 分钟前").assertExists()

        compose.onNodeWithText("回复楼主 · Discovery").assertExists()
        compose.onNodeWithText("滨江那条绿道不错").assertExists()
        compose.onNodeWithText("2 张图片").assertExists()
        compose.onNodeWithText("昨天 22:14").assertExists()

        compose.onNodeWithText("Buy & Sell").assertExists()
        compose.onNodeWithText("周末聚餐去哪儿？大家投个票").assertExists()
        compose.onNodeWithText("投票 3 个选项").assertExists()
        compose.onNodeWithText("12月3日").assertExists()

        compose.onNodeWithText("#7 · Geek Talks").assertExists()
        compose.onNodeWithText("老笔记本装 Linux 的一些坑").assertExists()
        compose.onNodeWithText("11月28日").assertExists()

        // An old draft names its thread, and its forum when the app knows it.
        compose.onNodeWithText("回复楼主").assertExists()
        compose.onNodeWithText("帖子 3000004").assertExists()

        assertEquals(3, compose.onAllNodesWithText("回复").fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodesWithText("新帖").fetchSemanticsNodes().size)
    }

    @Test
    fun aTapOpensADraftAndTheBinDeletesIt() {
        show(DraftsViewModel.UiState(drafts = listOf(replyToFloor, edit), loaded = true))
        compose.onNodeWithText("老笔记本装 Linux 的一些坑").performClick()
        compose.onAllNodesWithContentDescription("删除草稿")[0].performClick()
        assertEquals(listOf(DraftsAction.Open(edit), DraftsAction.Delete(replyToFloor)), actions)
    }

    @Test
    fun resendAndDeleteOfAPostNotSentAskFirst() {
        show(DraftsViewModel.UiState(unsent = listOf(unsent(7, OutboxState.UNKNOWN, replyToThread)), loaded = true))
        compose.onNodeWithText("重发").performClick()
        compose.onNodeWithText("上次可能已经发出。如果已经发出，重发会出现两条一样的帖子。建议先点“检查”。").assertExists()
        compose.onNodeWithText("取消").performClick()
        assertEquals(emptyList<DraftsAction>(), actions)

        compose.onNodeWithText("重发").performClick()
        compose.onAllNodesWithText("重发").onLast().performClick()
        compose.onNodeWithText("删除").performClick()
        compose.onAllNodesWithText("删除").onLast().performClick()
        compose.onNodeWithText("检查").performClick()
        compose.onNodeWithText("编辑").performClick()
        assertEquals(listOf(DraftsAction.Resend(7), DraftsAction.DeleteUnsent(7), DraftsAction.Check(7), DraftsAction.Edit(7)), actions)
    }

    @Test
    fun aPostBeingCheckedSaysSoAndWaits() {
        show(DraftsViewModel.UiState(unsent = listOf(unsent(7, OutboxState.UNKNOWN, replyToThread)), checking = setOf(7), loaded = true))
        compose.onNodeWithText("正在检查…").assertExists()
        compose.onNodeWithText("检查").performClick()
        assertEquals(emptyList<DraftsAction>(), actions)
    }

    @Test
    fun withNothingItSaysSo() {
        show(DraftsViewModel.UiState(loaded = true))
        compose.onNodeWithText("没有草稿").assertExists()
        compose.onNodeWithText("没有发出", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("返回").performClick()
        assertEquals(listOf<DraftsAction>(DraftsAction.Close), actions)
    }
}
