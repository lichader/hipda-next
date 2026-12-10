package com.lichader.hipdanext.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.unit.width
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.forum.user.ProfileSection
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.abs

/** 用户信息, drawn from a state, and what it asks for when the user taps. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class UserInfoScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val actions = mutableListOf<UserInfoAction>()

    private val sections = listOf(
        ProfileSection(
            "用户组: 高级会员",
            listOf("注册日期: 2000-1-1", "上次访问: 隐身", "帖子: 100 篇(占全部帖子的 %)", "精华: 2 篇", "页面访问量: 1000"),
        ),
        ProfileSection("积分: 55", emptyList()),
    )

    private val loaded = UserInfoViewModel.UiState(username = "user_1", online = true, sections = sections, loaded = true)

    @Composable
    private fun Screen(state: UserInfoViewModel.UiState, threads: SimpleListViewModel.UiState) {
        HiPdaTheme { UserInfoScreen("100002", state, threads) { actions += it } }
    }

    private fun show(state: UserInfoViewModel.UiState, threads: SimpleListViewModel.UiState = SimpleListViewModel.UiState()) {
        compose.setContent { Screen(state, threads) }
    }

    @Test
    fun theHeaderShowsTheNameTheUidAndWhoIsOnline() {
        show(loaded)
        compose.onNodeWithText("user_1").assertIsDisplayed()
        compose.onNodeWithText("UID: 100002").assertIsDisplayed()
        compose.onNodeWithText("目前在线").assertIsDisplayed()
    }

    @Test
    fun theStatsAreCardsAndTheOtherLinesAreRows() {
        show(loaded.copy(signature = "& TBW"))
        for (value in listOf("100", "2", "1000", "55")) compose.onNodeWithText(value).assertIsDisplayed()
        for (label in listOf("帖子", "精华", "页面访问量", "积分")) compose.onNodeWithText(label).assertIsDisplayed()
        compose.onNodeWithText("高级会员").assertIsDisplayed()
        compose.onNodeWithText("2000-1-1").assertIsDisplayed()
        compose.onNodeWithText("隐身").assertIsDisplayed()
        compose.onNodeWithText("& TBW").assertIsDisplayed()
        // The counts are cards, not rows of the list.
        compose.onNodeWithText("帖子: 100 篇(占全部帖子的 %)").assertDoesNotExist()
    }

    @Test
    fun linesThatReadTheSameAreEachShown() {
        // "a" + "bc" and "ab" + "c" once made the same key, as do two copies of one line; the list threw then.
        val repeated = listOf(ProfileSection("用户组: 高级会员", listOf("a: bc", "ab: c", "自我介绍", "自我介绍")))
        show(loaded.copy(sections = repeated))
        compose.onNodeWithText("bc").assertIsDisplayed()
        compose.onNodeWithText("c").assertIsDisplayed()
        compose.onAllNodesWithText("自我介绍").assertCountEquals(2)
    }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.single()
    }

    private val longStats = UserInfoViewModel.UiState(
        username = "user_1",
        loaded = true,
        sections = listOf(
            ProfileSection(
                "用户组: 高级会员",
                listOf("帖子: 123456 篇(占全部帖子的 %)", "精华: 1 篇", "页面访问量: 98765432"),
            ),
            ProfileSection("积分: 1234567", emptyList()),
        ),
    )

    private fun longNumbersFitWhole() {
        show(longStats)
        for (value in listOf("123456", "98765432", "1234567")) {
            val layout = compose.onNodeWithText(value).layout()
            assertFalse("$value is not cut short", layout.isLineEllipsized(0))
            assertFalse("$value fits its card", layout.hasVisualOverflow)
        }
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun inTheNarrowWideColumnLongCountsShrinkToFit() = longNumbersFitWhole()

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun onANarrowPhoneLongCountsShrinkToFit() = longNumbersFitWhole()

    @Test
    fun withoutASignatureThereIsNoSignatureBlock() {
        show(loaded)
        compose.onNodeWithText("签名").assertDoesNotExist()
    }

    @Test
    fun whileLoadingTheButtonsWait() {
        show(UserInfoViewModel.UiState(username = "user_1"))
        compose.onNodeWithText("发短消息").assertIsNotEnabled()
        compose.onNodeWithText("看他的帖子").assertIsNotEnabled()
        compose.onNodeWithText("加入黑名单").assertIsNotEnabled()
    }

    @Test
    fun aFailureIsShownInPlaceOfTheProfile() {
        show(UserInfoViewModel.UiState(username = "user_1", error = "获取信息失败 : 对不起，您还未登录"))
        compose.onNodeWithText("获取信息失败 : 对不起，您还未登录").assertIsDisplayed()
        compose.onNodeWithText("发短消息").assertIsNotEnabled()
    }

    @Test
    fun theButtonsAskForTheMessageAndTheThreads() {
        show(loaded)
        compose.onNodeWithText("发短消息").performClick()
        compose.onNodeWithText("看他的帖子").performClick()
        assertEquals(listOf(UserInfoAction.SendMessage, UserInfoAction.ShowThreads(true)), actions)
        // The threads replace the profile, and the button turns back.
        compose.onNodeWithText("高级会员").assertDoesNotExist()
        compose.onNodeWithText("显示信息").performClick()
        assertEquals(UserInfoAction.ShowThreads(false), actions.last())
        compose.onNodeWithText("高级会员").assertIsDisplayed()
    }

    @Test
    fun theThreadsOpenOnATapAndOnTheirLastPageOnALongPress() {
        val item = ListItem(tid = "7", title = "他的主题", forum = "Discovery", time = "2020-1-2 09:41")
        show(loaded, SimpleListViewModel.UiState(items = listOf(item), complete = true))
        compose.onNodeWithText("看他的帖子").performClick()
        compose.onNodeWithText("他的主题").performClick()
        compose.onNodeWithText("他的主题").performTouchInput { longClick() }
        assertEquals(
            listOf(UserInfoAction.OpenThread(item, false), UserInfoAction.OpenThread(item, true)),
            actions.filterIsInstance<UserInfoAction.OpenThread>(),
        )
    }

    @Test
    fun theBlacklistIsAButtonAndAsksForConfirmation() {
        show(loaded)
        // There is no menu in the top bar any more.
        compose.onNodeWithContentDescription("更多选项").assertDoesNotExist()
        compose.onNodeWithText("加入黑名单").performClick()
        assertTrue("nothing happens before the user confirms", actions.isEmpty())
        compose.onNodeWithText("确定要将 user_1 加入黑名单吗？").assertIsDisplayed()
        compose.onNodeWithText("确定").performClick()
        assertEquals(listOf(UserInfoAction.ChangeBlacklist(add = true)), actions)
    }

    @Test
    fun cancellingTheConfirmationChangesNothing() {
        show(loaded)
        compose.onNodeWithText("加入黑名单").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("确定要将 user_1 加入黑名单吗？").assertDoesNotExist()
        assertTrue(actions.isEmpty())
    }

    @Test
    fun aUserOnTheBlacklistCanBeTakenOff() {
        show(loaded.copy(blacklisted = true))
        compose.onNodeWithText("加入黑名单").assertDoesNotExist()
        compose.onNodeWithText("移出黑名单").performClick()
        compose.onNodeWithText("确定").performClick()
        assertEquals(listOf(UserInfoAction.ChangeBlacklist(add = false)), actions)
    }

    @Test
    fun theBackButtonCloses() {
        show(loaded)
        compose.onNodeWithContentDescription("返回").performClick()
        assertEquals(listOf(UserInfoAction.Close), actions)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun onAPhoneTheContentFillsTheWidth() {
        show(loaded)
        val send = compose.onNodeWithText("发短消息").getBoundsInRoot()
        val blacklist = compose.onNodeWithText("加入黑名单").getBoundsInRoot()
        assertEquals("the three buttons share a line", send.top, blacklist.top)
        assertTrue("they are centred, $send $blacklist", abs((send.left + blacklist.right).value / 2 - 411 / 2f) < 2f)
        assertTrue(compose.onNodeWithText("1000").getBoundsInRoot().right <= 411.dp)
    }

    @Test
    @Config(qualifiers = "w720dp-h1000dp")
    fun onAWidePhoneTheContentIsCentredAtAReadingWidth() {
        show(loaded)
        val window = compose.onRoot().getBoundsInRoot()
        val header = compose.onNodeWithText("UID: 100002").getBoundsInRoot()
        val send = compose.onNodeWithText("发短消息").getBoundsInRoot()
        val blacklist = compose.onNodeWithText("加入黑名单").getBoundsInRoot()
        val stats = compose.onNodeWithText("1000").getBoundsInRoot()
        assertTrue("the content is at most 600 dp wide, $stats", stats.right.value <= (window.width.value + 600) / 2)
        assertTrue("the buttons are centred", abs((send.left + blacklist.right).value / 2 - window.width.value / 2) < 2f)
        assertTrue("so is the header", abs((header.left + header.right).value / 2 - window.width.value / 2) < 2f)
        compose.onNodeWithText("看他的帖子").assertIsDisplayed()
        assertTrue("a phone's layout loads no threads by itself", actions.isEmpty())
    }

    private val threadItems = (1..30).map { ListItem(tid = "$it", title = "他的主题 $it", forum = "Discovery", time = "2020-1-2 09:41") }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun unfoldedTheThreadsAreBesideTheProfile() = theThreadsAreBesideTheProfile(profileWidth = 344f)

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun onATabletTheThreadsAreBesideTheProfile() = theThreadsAreBesideTheProfile(profileWidth = 400f)

    private fun theThreadsAreBesideTheProfile(profileWidth: Float) {
        show(loaded, SimpleListViewModel.UiState(items = threadItems.take(3), complete = true))
        compose.onNodeWithText("他的帖子").assertIsDisplayed()
        compose.onNodeWithText("高级会员").assertIsDisplayed()
        compose.onNodeWithText("他的主题 1").assertIsDisplayed()
        val profile = compose.onNodeWithText("高级会员").getBoundsInRoot()
        val thread = compose.onNodeWithText("他的主题 1").getBoundsInRoot()
        assertTrue("the profile is a column on the left, $profile", profile.right.value <= profileWidth)
        assertTrue("the threads are on the right, $thread", thread.left.value > profileWidth)
        // Two actions, one under the other; the threads need no button.
        compose.onNodeWithText("看他的帖子").assertDoesNotExist()
        compose.onNodeWithText("显示信息").assertDoesNotExist()
        val send = compose.onNodeWithText("发短消息").getBoundsInRoot()
        val blacklist = compose.onNodeWithText("加入黑名单").getBoundsInRoot()
        assertTrue("$send above $blacklist", send.bottom <= blacklist.top)
        assertEquals("the threads are asked for once", listOf(UserInfoAction.ThreadsPaneShown), actions)
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowTheThreadsAreAskedForOnceAndShowWhileLoading() {
        var threads by mutableStateOf(SimpleListViewModel.UiState(loading = true))
        var state by mutableStateOf(UserInfoViewModel.UiState(username = "user_1"))
        compose.setContent { Screen(state, threads) }
        compose.onNodeWithText("他的帖子").assertIsDisplayed()
        state = loaded
        threads = SimpleListViewModel.UiState(items = threadItems.take(3), complete = true)
        compose.onNodeWithText("他的主题 1").assertIsDisplayed()
        assertEquals("a new state asks for nothing", listOf(UserInfoAction.ThreadsPaneShown), actions)
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowTheThreadsOpenAndLoadTheNextPageAtTheEnd() {
        show(loaded, SimpleListViewModel.UiState(items = threadItems))
        compose.onNodeWithText("他的主题 1").performClick()
        compose.onNodeWithText("他的主题 1").performTouchInput { longClick() }
        assertEquals(
            listOf(UserInfoAction.OpenThread(threadItems[0], false), UserInfoAction.OpenThread(threadItems[0], true)),
            actions.filterIsInstance<UserInfoAction.OpenThread>(),
        )
        assertTrue("not before the user scrolls", UserInfoAction.LoadMoreThreads !in actions)
        compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("他的主题 1"))).performScrollToIndex(threadItems.lastIndex)
        compose.waitForIdle()
        assertEquals(1, actions.count { it == UserInfoAction.LoadMoreThreads })
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowAFailureShowsWhyAndRetriesOncePerTap() {
        show(loaded, SimpleListViewModel.UiState(error = "错误代码 (500)"))
        compose.onNodeWithText("加载失败").assertIsDisplayed()
        compose.onNodeWithText("错误代码 (500)").assertIsDisplayed()
        compose.onNodeWithText("还没有发过帖子").assertDoesNotExist()
        compose.onNodeWithText("重试").performClick()
        assertEquals(listOf(UserInfoAction.ThreadsPaneShown, UserInfoAction.RetryThreads), actions)
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowAUserWithoutThreadsIsNotAFailure() {
        show(loaded, SimpleListViewModel.UiState(complete = true))
        compose.onNodeWithText("还没有发过帖子").assertIsDisplayed()
        compose.onNodeWithText("加载失败").assertDoesNotExist()
        compose.onNodeWithText("重试").assertDoesNotExist()
    }

    @Test
    fun onAPhoneAFailureShowsWhyAndRetries() {
        show(loaded, SimpleListViewModel.UiState(error = "请求超时"))
        compose.onNodeWithText("看他的帖子").performClick()
        compose.onNodeWithText("加载失败").assertIsDisplayed()
        compose.onNodeWithText("请求超时").assertIsDisplayed()
        compose.onNodeWithText("重试").performClick()
        assertEquals(listOf(UserInfoAction.ShowThreads(true), UserInfoAction.RetryThreads), actions)
    }

    @Test
    fun onAPhoneAUserWithoutThreadsIsNotAFailure() {
        show(loaded, SimpleListViewModel.UiState(complete = true))
        compose.onNodeWithText("看他的帖子").performClick()
        compose.onNodeWithText("还没有发过帖子").assertIsDisplayed()
        compose.onNodeWithText("加载失败").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun aFailedNextPageShowsWhyAfterTheLoadedThreads() {
        show(loaded, SimpleListViewModel.UiState(items = threadItems.take(3), error = "请求超时"))
        compose.onNodeWithText("他的主题 1").assertIsDisplayed()
        compose.onNodeWithText("请求超时").assertIsDisplayed()
        compose.onNodeWithText("重试").performClick()
        assertEquals(1, actions.count { it == UserInfoAction.RetryThreads })
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowTheBlacklistStillAsksForConfirmation() {
        show(loaded.copy(blacklisted = true))
        compose.onNodeWithText("移出黑名单").performClick()
        compose.onNodeWithText("确定").performClick()
        assertEquals(listOf(UserInfoAction.ThreadsPaneShown, UserInfoAction.ChangeBlacklist(add = false)), actions)
    }
}
