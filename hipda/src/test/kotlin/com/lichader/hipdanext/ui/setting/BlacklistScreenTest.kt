package com.lichader.hipdanext.ui.setting

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.blacklist.BlockedKeyword
import com.lichader.hipdanext.ui.setting.BlacklistViewModel.UiState
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 屏蔽, drawn from a state, and what it asks for when the user taps. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class BlacklistScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val actions = mutableListOf<BlacklistAction>()

    private fun show(state: UiState) = compose.setContent { HiPdaTheme { BlacklistScreen(state) { actions += it } } }

    @Test
    fun eachUserHasARowWithARemoveButton() {
        show(UiState(usernames = listOf("alice", "bob"), loaded = true))
        compose.onNodeWithText("屏蔽").assertIsDisplayed()
        compose.onNodeWithText("用户 · 2").assertIsDisplayed()
        compose.onNodeWithText("关键词 · 0").assertIsDisplayed()
        compose.onNodeWithText("屏蔽的用户保存在论坛账号里，在帖子长按一楼也可以屏蔽。下拉可以刷新。").assertIsDisplayed()
        compose.onNodeWithText("alice").assertIsDisplayed()
        compose.onNodeWithText("bob").assertIsDisplayed()
        compose.onAllNodesWithText("移出").assertCountEquals(2)
    }

    @Test
    fun removingAsksForTheRowsUser() {
        show(UiState(usernames = listOf("alice", "bob"), loaded = true))
        compose.onAllNodesWithText("移出")[1].performClick()
        assertEquals(listOf<BlacklistAction>(BlacklistAction.Remove("bob")), actions)
    }

    @Test
    fun aUserBeingRemovedCannotBeRemovedAgain() {
        show(UiState(usernames = listOf("alice", "bob"), removing = setOf("alice"), loaded = true))
        compose.onAllNodesWithText("移出")[0].assertIsNotEnabled()
        compose.onAllNodesWithText("移出")[1].assertIsEnabled()
    }

    @Test
    fun anEmptyListSaysSo() {
        show(UiState(loaded = true))
        compose.onNodeWithText("没有屏蔽的用户").assertIsDisplayed()
    }

    @Test
    fun beforeTheFirstLoadTheListIsNotCalledEmpty() {
        show(UiState(refreshing = true))
        compose.onAllNodesWithText("没有屏蔽的用户").assertCountEquals(0)
        compose.onNodeWithText("用户").assertIsDisplayed()
    }

    @Test
    fun pullingAsksForTheListAndTheIndicatorFollowsTheLoad() {
        var state by mutableStateOf(UiState(usernames = listOf("alice"), loaded = true))
        compose.setContent { HiPdaTheme { BlacklistScreen(state) { actions += it } } }
        val indicator = hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)

        compose.onNodeWithText("alice").performTouchInput { swipeDown(startY = top, endY = top + 1200f, durationMillis = 500) }
        compose.waitForIdle()
        assertEquals(listOf<BlacklistAction>(BlacklistAction.Refresh), actions)
        // The load ended before the screen saw it start, as when it fails at once: no indicator is left spinning.
        compose.onAllNodes(indicator).assertCountEquals(0)

        state = state.copy(refreshing = true)
        compose.onAllNodes(indicator).assertCountEquals(1)
        state = state.copy(refreshing = false)
        compose.onAllNodes(indicator).assertCountEquals(0)
    }

    @Test
    fun theSwitchBelowTheListFoldsOrHidesTheirPosts() {
        show(UiState(usernames = listOf("alice"), loaded = true, foldPosts = true))
        compose.onNodeWithText("折叠成一行，可以展开。关掉就完全隐藏").assertIsDisplayed()
        compose.onNodeWithText("显示被屏蔽用户的楼层").performClick()
        assertEquals(listOf<BlacklistAction>(BlacklistAction.FoldPosts(false)), actions)
    }

    @Test
    fun theKeywordsTabListsEachKeywordWithTodaysCount() {
        show(UiState(usernames = listOf("alice"), loaded = true, keywords = listOf(BlockedKeyword("代购", 3), BlockedKeyword("抽奖"))))
        compose.onNodeWithText("关键词 · 2").performClick()

        compose.onNodeWithText("代购").assertIsDisplayed()
        compose.onNodeWithText("今天过滤了 3 个帖子").assertIsDisplayed()
        compose.onNodeWithText("今天没有遇到").assertIsDisplayed()
        compose.onNodeWithText("alice").assertDoesNotExist()
        compose.onNodeWithText("标题里有这些词的帖子，不会出现在帖子列表、新帖和搜索结果里。关键词只存在这台手机上，跟着当前账号。").assertIsDisplayed()
        compose.onNodeWithText("显示被屏蔽用户的楼层").assertIsDisplayed()

        compose.onAllNodesWithText("移出")[1].performClick()
        assertEquals(listOf<BlacklistAction>(BlacklistAction.RemoveKeyword("抽奖")), actions)
    }

    @Test
    fun addingAKeywordSendsItTrimmedAndEmptiesTheField() {
        show(UiState(loaded = true))
        compose.onNodeWithText("关键词 · 0").performClick()
        compose.onNodeWithText("添加").assertIsNotEnabled()

        compose.onNodeWithText("添加关键词").performTextInput(" 代购 ")
        compose.onNodeWithText("添加").performClick()

        assertEquals(listOf<BlacklistAction>(BlacklistAction.AddKeyword("代购")), actions)
        compose.onNodeWithText("添加").assertIsNotEnabled()
    }

    @Test
    fun backClosesTheScreen() {
        show(UiState(loaded = true))
        compose.onNodeWithContentDescription("返回").performClick()
        assertEquals(listOf<BlacklistAction>(BlacklistAction.Close), actions)
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun aWideWindowKeepsTheListNarrow() {
        show(UiState(usernames = listOf("alice"), loaded = true))
        val row = compose.onAllNodesWithText("移出")[0].getBoundsInRoot()
        assertTrue(compose.onRoot().getBoundsInRoot().width > 900.dp)
        // 600 dp centred in 1000 dp ends at 800 dp, and the button is at the row's end.
        assertTrue("button ends at ${row.right}", row.right <= 800.dp)
    }
}
