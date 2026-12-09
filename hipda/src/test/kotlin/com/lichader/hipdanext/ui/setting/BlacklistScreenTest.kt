package com.lichader.hipdanext.ui.setting

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.ui.setting.BlacklistViewModel.UiState
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 黑名单, drawn from a state, and what it asks for when the user taps. */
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
        compose.onNodeWithText("黑名单").assertIsDisplayed()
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
        compose.onNodeWithText("黑名单是空的").assertIsDisplayed()
    }

    @Test
    fun beforeTheFirstLoadTheListIsNotCalledEmpty() {
        show(UiState(refreshing = true))
        compose.onAllNodesWithText("黑名单是空的").assertCountEquals(0)
    }

    @Test
    fun theSwitchBelowTheListFoldsOrHidesTheirPosts() {
        show(UiState(usernames = listOf("alice"), loaded = true, foldPosts = true))
        compose.onNodeWithText("折叠成一行，可以展开。关掉就完全隐藏").assertIsDisplayed()
        compose.onNodeWithText("显示被屏蔽用户的楼层").performClick()
        assertEquals(listOf<BlacklistAction>(BlacklistAction.FoldPosts(false)), actions)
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
