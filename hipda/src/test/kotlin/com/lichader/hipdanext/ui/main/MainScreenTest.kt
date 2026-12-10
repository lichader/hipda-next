package com.lichader.hipdanext.ui.main

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.history.HistoryEntry
import com.lichader.hipdanext.data.history.ReadProgress
import com.lichader.hipdanext.forum.lists.Avatar as ItemAvatar
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.ui.theme.TextScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The redesigned main screen, drawn from a state, and what it asks for when the user taps. */
@RunWith(AndroidJUnit4::class)
class MainScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val actions = mutableListOf<MainAction>()

    // A list whose end is on screen asks for the next page at once (on a tablet the first page may fit), so the taps
    // are checked apart from that.
    private val taps get() = actions.filterNot { it == MainAction.LoadMore }
    private val discovery = ForumEntry(2, "Discovery")
    private val buyAndSell = ForumEntry(6, "Buy & Sell")

    private fun thread(tid: String, title: String = "帖子 $tid", sticky: Boolean = false, isNew: Boolean = false) = ThreadSummary(
        tid = tid, title = title, titleColor = null, type = null, isNew = isNew, sticky = sticky, poll = false,
        author = "骑行老张", authorId = "100001", timeCreate = "2020-1-2 09:41", timeUpdate = null,
        replyCount = "23", viewCount = "1200", lastPost = "", withPictures = false, maxPage = 1,
    )

    private fun state(
        threads: List<ThreadSummary> = listOf(thread("1")),
        loading: Boolean = false,
        loggedOut: Boolean = false,
        unread: Int = 0,
        types: List<ThreadType> = emptyList(),
        typeId: String = "",
        reloading: Boolean = false,
    ) = MainScreenState(
        forums = listOf(discovery, buyAndSell), forum = discovery, threads = threads, loading = loading,
        types = types, typeId = typeId, reloading = reloading,
        loggedOut = loggedOut, account = AccountEntry("lichader", "123456"), unreadMessages = unread,
    )

    private val types = listOf(ThreadType("", "全部"), ThreadType("9", "聚会"), ThreadType("33", "汽车"))

    /** The screen as on a phone or, with a [listWidth], as on a wide window, with the thread's place beside the list. */
    @Composable
    private fun Main(state: MainScreenState, listWidth: Dp? = null) {
        val detail: (@Composable () -> Unit)? = if (listWidth == null) null else { { Text("选择一个帖子") } }
        HiPdaTheme { MainScreen(state, remember { SnackbarHostState() }, listWidth ?: 328.dp, detail) { actions += it } }
    }

    private fun show(state: MainScreenState, listWidth: Dp? = null) {
        compose.setContent { Main(state, listWidth) }
    }

    private fun tab(label: String) = compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    /** The navigation bar floats at the bottom of the list, [width] wide, and 发帖 sits at the list's right just above it. */
    private fun assertAtTheBottomOfTheList(width: Dp) {
        val window = compose.onRoot().getBoundsInRoot()
        val first = tab("论坛").assertIsDisplayed().getBoundsInRoot()
        val last = tab("我的").assertIsDisplayed().getBoundsInRoot()
        val button = compose.onNodeWithContentDescription("发帖").assertIsDisplayed().getBoundsInRoot()
        assertTrue("the bar has a margin on each side in the list", first.left >= 12.dp && last.right <= width - 12.dp)
        assertTrue("the bar is at the bottom, with a margin", window.bottom - first.bottom in 12.dp..40.dp)
        assertTrue("发帖 is at the list's right", button.right <= width - 12.dp && button.left > width / 2)
        assertTrue("发帖 is just above the bar", button.bottom <= first.top && first.top - button.bottom < 40.dp)
        assertTrue("the thread's place is beside the list", compose.onNodeWithText("选择一个帖子").getBoundsInRoot().left >= width)
    }

    @Test
    fun theNewThreadButtonTellsAScreenReaderWhatItDoes() {
        show(state())
        compose.onNodeWithContentDescription("发帖").performClick()
        assertEquals(listOf(MainAction.NewThread), taps)
    }

    @Test
    fun onAPhoneTheBarAndNewThreadAreAtTheBottom() {
        show(state())
        val window = compose.onRoot().getBoundsInRoot()
        val first = tab("论坛").getBoundsInRoot()
        val last = tab("我的").getBoundsInRoot()
        val button = compose.onNodeWithContentDescription("发帖").getBoundsInRoot()
        assertTrue("the bar has a margin on each side", first.left >= 12.dp && last.right <= window.right - 12.dp)
        assertTrue("the bar is at the bottom, with a margin", window.bottom - first.bottom in 12.dp..40.dp)
        assertTrue("发帖 is at the right, just above the bar", button.right <= window.right - 12.dp && button.bottom <= first.top)
        divider().assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAnUnfoldedPhoneTheBarAndNewThreadAreAtTheBottomOfTheList() {
        show(state(), listWidth = 328.dp)
        assertAtTheBottomOfTheList(328.dp)
        tab("消息").performClick()
        compose.onNodeWithContentDescription("发帖").performClick()
        assertEquals(listOf(MainAction.Open(Destination.Messages), MainAction.NewThread), taps)
        // The forums are behind the search bar's menu button, as on a phone.
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("Buy & Sell").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1300dp-h900dp")
    fun onATabletTheListIsWiderAndTheDrawerHasTheRest() {
        show(state(), listWidth = 400.dp)
        assertAtTheBottomOfTheList(400.dp)
        // No drawer stays open: the bar has the destinations, the drawer behind the menu button the forums and the rest.
        compose.onNodeWithText("浏览记录").assertDoesNotExist()
        tab("我的").performClick()
        tab("新帖").performClick()
        compose.onNodeWithContentDescription("论坛列表").performClick()
        listOf("屏蔽", "外观与字号", "打开站内地址", "设置").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        // 信息提醒 is on the 消息 page, not in the drawer.
        compose.onNodeWithText("信息提醒").assertDoesNotExist()
        compose.onNodeWithText("Buy & Sell").performClick()
        assertEquals(
            listOf(MainAction.Open(Destination.Me), MainAction.Open(Destination.NewPosts), MainAction.SelectForum(buyAndSell)),
            taps,
        )
        // 屏蔽 is in the drawer, which a tap closes.
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("屏蔽").performClick()
        assertEquals(MainAction.Blacklist, taps.last())
    }

    private fun divider() = compose.onNodeWithContentDescription("列表分隔条")

    /** Where the detail starts: after the list and the 24 dp divider. */
    private fun detailLeft() = compose.onNodeWithText("选择一个帖子").getBoundsInRoot().left.value

    private fun dividerActions() = divider().fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }

    @OptIn(ExperimentalTestApi::class)
    private fun dividerAction(label: String) = divider().performCustomAccessibilityActionWithLabel(label)

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun theDividerDragsTheListWithinItsLimits() {
        show(state(), listWidth = 328.dp)
        assertEquals(328f + 24f, detailLeft(), 0.5f)
        divider().performTouchInput { swipeRight(centerX, centerX + 100.dp.toPx()) }
        assertTrue("wider by the drag, less the touch slop", detailLeft() in 352f + 80f..352f + 100f)
        divider().performTouchInput { swipeRight(centerX, centerX + 600.dp.toPx()) }
        assertEquals("the detail keeps 360 dp", 1000f - 360f, detailLeft(), 0.5f)
        divider().performTouchInput { swipeLeft(centerX, centerX - 600.dp.toPx()) }
        assertEquals("the list keeps 280 dp", 280f + 24f, detailLeft(), 0.5f)
    }

    @Test
    @Config(qualifiers = "w1300dp-h900dp")
    fun theListCollapsesAndComesBackAsWideAsItWas() {
        show(state(), listWidth = 400.dp)
        divider().performTouchInput { swipeLeft(centerX, centerX - 60.dp.toPx()) }
        val narrowed = detailLeft()
        assertTrue(narrowed < 400f + 24f)
        compose.onNodeWithContentDescription("收起列表").performClick()
        // The list goes with its bar and 发帖; the detail takes the window, beside the divider at its edge.
        compose.onNodeWithText("在 Discovery 中搜索").assertDoesNotExist()
        tab("论坛").assertDoesNotExist()
        compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
        assertEquals(24f, detailLeft(), 0.5f)
        compose.onNodeWithContentDescription("展开列表").performClick()
        assertEquals(narrowed, detailLeft(), 0.5f)
        compose.onNodeWithContentDescription("发帖").assertIsDisplayed()
        assertEquals(emptyList<MainAction>(), taps)
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun theListKeepsItsPlaceWhileCollapsed() {
        val threads = (1..30).map { thread("$it") }
        show(state(threads), listWidth = 328.dp)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(20)
        compose.onNodeWithContentDescription("收起列表").performClick()
        compose.onNodeWithContentDescription("展开列表").performClick()
        // Two thousand dp down the list: it shows only if the list is still scrolled there.
        compose.onNode(hasText("帖子 19")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun aScreenReaderCanResizeAndCollapseTheList() {
        show(state(), listWidth = 328.dp)
        assertEquals(listOf("收起列表", "加宽列表", "缩窄列表"), dividerActions())
        dividerAction("加宽列表")
        assertEquals(328f + 40f + 24f, detailLeft(), 0.5f)
        repeat(3) { dividerAction("缩窄列表") }
        assertEquals("no narrower than 280 dp", 280f + 24f, detailLeft(), 0.5f)
        assertEquals(listOf("收起列表", "加宽列表"), dividerActions())
        dividerAction("收起列表")
        compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
        assertEquals(listOf("展开列表"), dividerActions())
        dividerAction("展开列表")
        assertEquals(280f + 24f, detailLeft(), 0.5f)
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun theWidthAndCollapseLastThroughRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Main(state(), 328.dp) }
        dividerAction("加宽列表")
        restoration.emulateSavedInstanceStateRestore()
        assertEquals(328f + 40f + 24f, detailLeft(), 0.5f)
        compose.onNodeWithContentDescription("收起列表").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
        compose.onNodeWithContentDescription("展开列表").performClick()
        assertEquals(328f + 40f + 24f, detailLeft(), 0.5f)
    }

    @Test
    @Config(qualifiers = "w1300dp-h900dp")
    fun newThreadShowsOnEveryWidthOnlyWhenLoggedIn() {
        var current by mutableStateOf(state())
        var listWidth by mutableStateOf<Dp?>(null)
        compose.setContent { Main(current, listWidth) }
        for (width in listOf(null, 328.dp, 400.dp)) {
            listWidth = width
            current = state()
            compose.onNodeWithContentDescription("发帖").assertIsDisplayed()
            current = state(threads = emptyList(), loggedOut = true).copy(account = null)
            compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
            tab("论坛").assertIsDisplayed()
        }
    }

    @Test
    fun theLastThreadScrollsClearOfTheBarAndTheButton() {
        val threads = (1..30).map { thread("$it") }
        show(state(threads))
        // The forum's name, the 最新 label, then the threads.
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(threads.size + 1)
        val last = compose.onNode(hasText("帖子 30")).assertIsDisplayed().getBoundsInRoot()
        assertTrue("the last thread ends above 发帖", last.bottom <= compose.onNodeWithContentDescription("发帖").getBoundsInRoot().top)
        assertTrue("and above the bar", last.bottom <= tab("论坛").getBoundsInRoot().top)
    }

    @Test
    fun aThreadShowsItsStarterTitleAndCounts() {
        show(state(listOf(thread("1", title = "周末去哪里骑车？", isNew = true))))
        compose.onNodeWithText("周末去哪里骑车？").assertIsDisplayed()
        compose.onNodeWithText("骑行老张").assertIsDisplayed()
        compose.onNodeWithText("23 回复 · 1200 浏览").assertIsDisplayed()
        compose.onNodeWithContentDescription("有新回复").assertIsDisplayed()
        compose.onNodeWithText("最新").assertIsDisplayed()
        compose.onNodeWithText("置顶").assertDoesNotExist()
    }

    @Test
    fun aThreadWithNewPostsLosesItsDotOnceOpened() {
        show(state(listOf(thread("1", title = "看过的", isNew = true), thread("2", title = "没看过的", isNew = true))).copy(visited = setOf("1")))
        compose.onAllNodesWithContentDescription("有新回复").assertCountEquals(1)
        compose.onNode(hasText("没看过的") and hasContentDescription("有新回复")).assertExists()
    }

    @Test
    fun aReadThreadGetsItsDotBackWithNewReplies() {
        // Both have 23 replies; the user last read the first with 20 and the second with all of them.
        show(state(listOf(thread("1", title = "有新回复的"), thread("2", title = "读完了的"))).copy(visited = setOf("1", "2"), seenReplies = mapOf("1" to 20, "2" to 23)))
        compose.onAllNodesWithContentDescription("有新回复").assertCountEquals(1)
        compose.onNode(hasText("有新回复的") and hasContentDescription("有新回复")).assertExists()
        compose.onNodeWithText("23 回复 +3 · 1200 浏览").assertIsDisplayed()
        compose.onAllNodesWithText("23 回复 · 1200 浏览").assertCountEquals(1)
    }

    @Test
    fun stickyThreadsComeFirstUnderTheirOwnLabel() {
        show(state(listOf(thread("1"), thread("2", sticky = true))))
        compose.onNodeWithText("置顶").assertIsDisplayed()
    }

    @Test
    fun tappingAThreadOpensIt() {
        val thread = thread("7", title = "旧电脑改成下载机")
        show(state(listOf(thread)))
        compose.onNodeWithText("旧电脑改成下载机").performClick()
        assertEquals(listOf(MainAction.OpenThread(thread)), taps)
    }

    @Test
    fun theTypeButtonsShowAnotherType() {
        show(state(types = types))
        compose.onNodeWithText("全部").performClick()
        compose.onNodeWithText("汽车").performClick()
        assertEquals("the type shown is not asked for again", listOf(MainAction.SelectType("33")), taps)
    }

    @Test
    fun whileAnotherTypeLoadsTheRowsGiveWayButTheButtonsStay() {
        show(state(listOf(thread("1", title = "周末去哪里骑车？")), loading = true, types = types, typeId = "9", reloading = true))
        compose.onNodeWithText("聚会").assertIsDisplayed()
        compose.onNodeWithText("周末去哪里骑车？").assertDoesNotExist()
    }

    @Test
    fun aLongPressOpensTheLastPage() {
        val thread = thread("8", title = "路由器每天半夜自动重启")
        show(state(listOf(thread)))
        compose.onNodeWithText("路由器每天半夜自动重启").performTouchInput { longClick() }
        assertEquals(listOf(MainAction.OpenThread(thread, atLastPage = true)), taps)
    }

    @Test
    fun anOpenedThreadIsMarked() {
        show(state(listOf(thread("1", title = "看过的"), thread("2", title = "没看过的"))).copy(visited = setOf("1")))
        compose.onNode(hasText("看过的") and hasAnyAncestor(hasStateDescription("已浏览")), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("没看过的") and hasAnyAncestor(hasStateDescription("已浏览")), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theOrderAndPinnedThreadsCanBeSwitched() {
        show(state(listOf(thread("1"), thread("2", sticky = true))))
        compose.onNodeWithText("按回复时间").performClick()
        compose.onNodeWithText("隐藏").performClick()
        assertEquals(listOf(MainAction.SortByPostTime(true), MainAction.ShowSticky(false)), taps)
    }

    @Test
    fun hiddenPinnedThreadsCanBeShownAgain() {
        show(state().copy(showSticky = false, sortByPostTime = true))
        compose.onNodeWithText("按发表时间").assertIsDisplayed()
        compose.onNodeWithText("显示置顶帖").performClick()
        assertEquals(listOf(MainAction.ShowSticky(true)), taps)
    }

    @Test
    fun theSearchBarSearchesThisForum() {
        show(state())
        compose.onNodeWithText("在 Discovery 中搜索").performClick()
        assertEquals(listOf(MainAction.Search), taps)
    }

    @Test
    fun theNavigationBarOpensTheOtherDestinations() {
        show(state(unread = 3))
        tab("论坛").assertIsSelected().performClick()
        tab("收藏").assertIsNotSelected().performClick()
        compose.onNodeWithText("3").assertIsDisplayed()
        // The badge's number alone doesn't say what it counts.
        compose.onNode(hasText("消息") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "3 条新消息")).assertIsDisplayed()
        assertEquals("论坛 is this screen", listOf(MainAction.Open(Destination.Favorites)), taps)
    }

    @Test
    fun theDrawerSwitchesForums() {
        show(state())
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("Buy & Sell").performClick()
        assertEquals(listOf(MainAction.SelectForum(buyAndSell)), taps)
    }

    /** The avatar is a 40 dp button of its own, right of the search bar and level with it, within [width]. */
    private fun assertAccountBesideTheSearchBar(width: Dp) {
        val search = compose.onNodeWithText("在 Discovery 中搜索").getBoundsInRoot()
        val avatar = compose.onNodeWithContentDescription("我的账号").assertIsDisplayed().getBoundsInRoot()
        assertEquals(40f, (avatar.right - avatar.left).value, 0.5f)
        assertTrue("right of the search bar", avatar.left > search.right && avatar.right <= width - 12.dp)
        assertEquals("level with it", ((search.top + search.bottom) / 2).value, ((avatar.top + avatar.bottom) / 2).value, 0.5f)
    }

    @Test
    fun theAccountIsBesideTheSearchBar() {
        show(state())
        assertAccountBesideTheSearchBar(compose.onRoot().getBoundsInRoot().right)
    }

    @Test
    @Config(qualifiers = "w1300dp-h900dp")
    fun onAWideWindowTheAccountIsBesideTheSearchBarInTheList() {
        show(state(), listWidth = 400.dp)
        assertAccountBesideTheSearchBar(400.dp)
    }

    @Test
    fun theAccountMenuOnlyHasTheAccounts() {
        show(state())
        compose.onNodeWithContentDescription("我的账号").performClick()
        inMenu("添加账号").assertIsDisplayed()
        inMenu("退出登录").assertIsDisplayed()
        inMenu("我的帖子").assertDoesNotExist()
        inMenu("我的回复").assertDoesNotExist()
    }

    @Test
    fun loggedOutItAsksTheUserToLogIn() {
        show(state(threads = emptyList(), loggedOut = true).copy(account = null))
        compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
        compose.onNodeWithText("登录").performClick()
        compose.onNodeWithContentDescription("登录").performClick()
        assertEquals(listOf(MainAction.Login, MainAction.Login), taps)
    }

    private val saved = listOf(AccountEntry("lichader", "123456"), AccountEntry("second", "654321"))

    /** [text] in the open menu, apart from the drawer, which is there while closed too. */
    private fun inMenu(text: String) = compose.onNode(hasText(text) and hasAnyAncestor(isPopup()))

    @Test
    fun theAccountMenuListsTheSavedAccountsWithTheCurrentOneMarked() {
        show(state().copy(savedAccounts = saved))
        compose.onNodeWithContentDescription("我的账号").performClick()

        inMenu("lichader").assertIsDisplayed()
        compose.onNodeWithText("second").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("当前账号").assertCountEquals(1)
        compose.onNodeWithContentDescription("移除 lichader").assertDoesNotExist()
        compose.onNodeWithContentDescription("移除 second").assertIsDisplayed()

        // The current one changes nothing.
        inMenu("lichader").performClick()
        assertEquals(emptyList<MainAction>(), taps)
    }

    @Test
    fun choosingAnotherAccountSwitchesToIt() {
        show(state().copy(savedAccounts = saved))
        compose.onNodeWithContentDescription("我的账号").performClick()
        compose.onNodeWithText("second").performClick()

        assertEquals(listOf(MainAction.SwitchAccount("second")), taps)
        inMenu("添加账号").assertDoesNotExist()
    }

    @Test
    fun addAccountOpensTheLogin() {
        show(state().copy(savedAccounts = saved))
        compose.onNodeWithContentDescription("我的账号").performClick()
        compose.onNodeWithText("添加账号").performClick()

        assertEquals(listOf(MainAction.AddAccount), taps)
    }

    @Test
    fun removingASavedAccountAsksFirst() {
        show(state().copy(savedAccounts = saved))
        compose.onNodeWithContentDescription("我的账号").performClick()
        compose.onNodeWithContentDescription("移除 second").performClick()
        compose.onNodeWithText("从保存的账号中移除 <second>？再用它需要重新登录。").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        assertEquals("cancelled", emptyList<MainAction>(), taps)

        compose.onNodeWithContentDescription("我的账号").performClick()
        compose.onNodeWithContentDescription("移除 second").performClick()
        compose.onNodeWithText("移除").performClick()

        assertEquals(listOf(MainAction.RemoveAccount("second")), taps)
    }

    @Test
    fun loggedOutWithSavedAccountsTheButtonOffersThem() {
        show(state(threads = emptyList(), loggedOut = true).copy(account = null, savedAccounts = saved))
        compose.onNodeWithContentDescription("登录").performClick()

        compose.onAllNodesWithContentDescription("当前账号").assertCountEquals(0)
        compose.onNodeWithText("我的帖子").assertDoesNotExist()
        compose.onNodeWithText("退出登录").assertDoesNotExist()
        inMenu("lichader").performClick()

        assertEquals(listOf(MainAction.SwitchAccount("lichader")), taps)
    }

    @Test
    fun theDrawerHasNoAccountHeader() {
        // The avatar beside the search bar opens the account menu; the drawer doesn't repeat it.
        show(state().copy(savedAccounts = saved))
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("Buy & Sell").assertIsDisplayed()
        compose.onNodeWithText("UID 123456").assertDoesNotExist()
        compose.onNodeWithText("lichader").assertDoesNotExist()
    }

    @Test
    fun logoutAsksFirstAndCanForgetTheAccount() {
        show(state())
        compose.onNodeWithContentDescription("我的账号").performClick()
        compose.onNodeWithText("退出登录").performClick()
        compose.onNodeWithText("退出当前登录用户 <lichader>？").assertIsDisplayed()
        compose.onNodeWithText("退出并清除登录信息").performClick()
        assertEquals(listOf(MainAction.Logout(forget = true)), taps)
    }

    @Test
    fun theNextPageLoadsOnceNearTheEnd() {
        val threads = (1..30).map { thread("$it") }
        show(state(threads))
        assertEquals("not near the end yet", emptyList<MainAction>(), actions)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(threads.size)
        compose.waitForIdle()
        assertEquals(listOf(MainAction.LoadMore), actions)
    }

    @Test
    fun avatarPicturesAreAskedForByUserIdOverTheInitial() {
        val asked = mutableSetOf<String>()
        show(state().copy(avatars = AvatarSource { uid -> asked += uid; null }))
        compose.onNodeWithText("骑").assertIsDisplayed()
        assertEquals(setOf("100001", "123456"), asked)
    }

    @Test
    fun theAppearanceSheetChangesTheThemeAndTextSize() {
        val appearance = Appearance()
        show(state().copy(appearance = appearance))
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("外观与字号").performScrollTo().performClick()
        // 深色 is both a mode under 主题 and a style under 深色主题; the mode comes first.
        compose.onAllNodesWithText("深色")[0].performScrollTo().performClick()
        compose.onNodeWithText("黑色").performScrollTo().performClick()
        // Following the system, there is no slider; 自定义 starts at the system's size.
        compose.onNodeWithContentDescription("字体大小").assertDoesNotExist()
        compose.onNodeWithText("自定义").performScrollTo().performClick()
        compose.onNodeWithText("使用壁纸颜色").performScrollTo().performClick()
        assertEquals(
            listOf(
                appearance.copy(themeMode = HiSettingsHelper.THEME_MODE_DARK),
                appearance.copy(black = true),
                appearance.copy(fontScale = 100),
                appearance.copy(wallpaperColors = true),
            ).map { MainAction.ChangeAppearance(it) },
            taps,
        )
    }

    @Test
    fun theAppearanceSheetSetsItsOwnTextSize() {
        val appearance = Appearance(fontScale = 120)
        show(state().copy(appearance = appearance))
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("外观与字号").performScrollTo().performClick()
        compose.onNodeWithText("120%").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("字体大小").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(150f) }
        // The first 跟随系统 is 字体大小's; the second is the theme's.
        compose.onAllNodesWithText("跟随系统")[0].performScrollTo().performClick()
        assertEquals(
            listOf(appearance.copy(fontScale = 150), appearance.copy(fontScale = TextScale.FOLLOW_SYSTEM)).map { MainAction.ChangeAppearance(it) },
            taps,
        )
    }

    @Test
    fun theAppearanceSheetChoosesTheFont() {
        // A font no longer on the phone leaves the system's, which 系统默认 chooses again.
        val appearance = Appearance(font = "gone.ttf")
        show(state().copy(appearance = appearance))
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("外观与字号").performScrollTo().performClick()
        // With no fonts on the phone, the row offers to get some.
        compose.onNodeWithText("更多字体…").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("系统默认").performScrollTo().performClick()
        assertEquals(listOf(MainAction.ChangeAppearance(appearance.copy(font = ""))), taps)
    }

    @Test
    @Config(sdk = [30])
    fun wallpaperColoursOnlyFromAndroid12() {
        show(state())
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("外观与字号").performScrollTo().performClick()
        compose.onNodeWithText("主题").assertIsDisplayed()
        compose.onNodeWithText("使用壁纸颜色").assertDoesNotExist()
    }

    @Test
    fun anAddressOpensOnlyWhenTheAppCanOpenIt() {
        var current by mutableStateOf(state())
        compose.setContent { HiPdaTheme { MainScreen(current, SnackbarHostState()) { actions += it } } }
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("打开站内地址").performScrollTo().performClick()
        assertEquals(listOf(MainAction.AskForUrl), taps)

        actions.clear()
        current = state().copy(urlDialog = UrlDialog("https://example.invalid/", valid = false))
        compose.onNodeWithText("打开").assertIsNotEnabled()

        current = state().copy(urlDialog = UrlDialog("https://www.4d4y.com/forum/viewthread.php?tid=1", valid = true))
        compose.onNodeWithText("打开").performClick()
        assertEquals(listOf(MainAction.OpenUrl("https://www.4d4y.com/forum/viewthread.php?tid=1")), taps)
    }

    @Test
    fun anInitialIsAWholeCharacter() {
        assertEquals("骑", initial("骑行老张"))
        assertEquals("L", initial("lichader"))
        assertEquals("😀", initial("😀abc"))
        assertEquals("", initial(""))
    }

    private val startOfToday = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, 0)
        set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis
    private val hour = 60 * 60 * 1000L
    private val readToday = HistoryEntry("11", 2, "Discovery", "今天读的", "100001", "骑行老张", "2020-1-2", startOfToday + 5 * 60 * 1000L)
    private val readYesterday = HistoryEntry("12", 6, "Buy & Sell", "昨天读的", "100002", "小王", "2020-1-3", startOfToday - 12 * hour)
    private val readEarlier = HistoryEntry("13", 0, "", "早先读的", "100003", "老李", "2020-1-4", startOfToday - 72 * hour)

    /** 全部浏览记录, opened from 我的. */
    private fun historyState(entries: List<HistoryEntry>? = listOf(readToday, readYesterday, readEarlier)) =
        state().copy(page = Destination.Me, history = entries, allHistory = true)

    private fun top(text: String) = compose.onNode(hasText(text)).getBoundsInRoot().top

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun historyShowsTheThreadsByWhenTheyWereRead() {
        show(historyState())
        tab("我的").assertIsSelected()
        tab("论坛").assertIsNotSelected()
        compose.onNodeWithText("浏览记录").assertIsDisplayed()
        compose.onNodeWithText("在浏览记录中搜索").assertIsDisplayed()
        compose.onNodeWithContentDescription("我的账号").assertIsDisplayed()
        // 发帖 is 论坛's.
        compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
        val order = listOf("今天", "今天读的", "昨天", "昨天读的", "更早", "早先读的").map(::top)
        assertEquals("each thread under its day", order.sorted(), order)
        compose.onNodeWithText("看过 00:05").assertIsDisplayed()
        compose.onNode(hasText("昨天读的") and hasText("Buy & Sell") and hasText("看过 12:00")).assertIsDisplayed()
    }

    @Test
    fun historyOpensTheThreadOrItsLastPageAndTheBarGoesBackToMeOrTheForum() {
        show(historyState())
        compose.onNodeWithText("今天读的").performClick()
        compose.onNodeWithText("今天读的").performTouchInput { longClick() }
        compose.onNodeWithText("打开最后一页").performClick()
        compose.waitForIdle()
        tab("我的").performClick()
        tab("论坛").performClick()
        assertEquals(
            listOf(
                MainAction.OpenHistory(readToday),
                MainAction.OpenHistory(readToday, atLastPage = true),
                MainAction.Open(Destination.Me),
                MainAction.Open(Destination.Forums),
            ),
            taps,
        )
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun aLongPressInHistoryDeletesTheEntryAndClearingAsksFirst() {
        show(historyState())
        compose.onNodeWithText("昨天读的").performTouchInput { longClick() }
        compose.onNodeWithText("删除这条记录").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("清空").performClick()
        compose.onNodeWithText("要清空全部浏览记录吗？帖子读到哪了也会一起清除。").assertIsDisplayed()
        compose.onNodeWithText("返回").performClick()
        compose.onNodeWithText("清空").performClick()
        compose.onAllNodesWithText("清空").filterToOne(hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        assertEquals(listOf(MainAction.DeleteHistory("12"), MainAction.ClearHistory), taps)
    }

    @Test
    fun anEmptyHistoryHasNothingToClear() {
        show(historyState(emptyList()))
        compose.onNodeWithText("清空").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun historyShowsHowFarEachThreadIsRead() {
        show(
            historyState(
                listOf(
                    readToday.copy(progress = ReadProgress(52, 156, 144)),
                    readYesterday.copy(progress = ReadProgress(3, null, null)),
                    readEarlier,
                ),
            ),
        )
        compose.onNode(hasText("今天读的") and hasText("读到 #52 / 157") and hasText("新增 12 条")).assertIsDisplayed()
        compose.onNodeWithContentDescription("有新回复").assertIsDisplayed()
        compose.onNode(hasText("昨天读的") and hasText("读到 #3")).assertIsDisplayed()
        compose.onNodeWithText("新增", substring = true).assertIsDisplayed()
        // Where how far it was read isn't known, when it was opened shows.
        compose.onNode(hasText("早先读的") and hasText("看过", substring = true)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun historySearchFiltersByTitleOrAuthorAsTheUserTypes() {
        show(historyState())
        compose.onNode(hasSetTextAction()).performTextInput("小王")
        compose.onNodeWithText("昨天读的").assertIsDisplayed()
        compose.onNodeWithText("今天读的").assertDoesNotExist()
        compose.onNodeWithText("今天").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextReplacement("早先")
        compose.onNodeWithText("早先读的").assertIsDisplayed()
        compose.onNodeWithText("昨天读的").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextReplacement("没有的")
        compose.onNodeWithText("没有找到符合的浏览记录").assertIsDisplayed()
        compose.onNodeWithContentDescription("清除搜索").performClick()
        compose.onNodeWithText("在浏览记录中搜索").assertIsDisplayed()
        compose.onNodeWithText("今天读的").assertIsDisplayed()
    }

    @Test
    fun anEmptyHistorySaysSo() {
        show(historyState(emptyList()))
        compose.onNodeWithText("还没有浏览记录").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowHistoryIsInTheListAndMarksTheOpenThread() {
        show(historyState().copy(selected = readYesterday.tid), listWidth = 328.dp)
        val heading = compose.onNodeWithText("浏览记录").getBoundsInRoot()
        assertTrue("in the list", heading.right <= 328.dp)
        assertTrue("the thread's place is beside it", detailLeft() >= 328f)
        tab("我的").assertIsSelected()
        compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
        compose.onNode(hasText("昨天读的") and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertExists()
        compose.onNode(hasText("今天读的") and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertDoesNotExist()
    }

    @Test
    fun theHistorySearchLastsThroughRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Main(historyState()) }
        compose.onNode(hasSetTextAction()).performTextInput("小王")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("今天读的").assertDoesNotExist()
        compose.onNodeWithText("昨天读的").assertIsDisplayed()
    }

    private fun scrolledBy(): Float =
        compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    /** 我的's button scrolls its page to the top; another page's button comes back to it where it was left. */
    @Test
    @Config(qualifiers = "w411dp-h480dp")
    fun theMeButtonScrollsToTheTopAndThePageComesBackWhereItWasLeft() {
        compose.setContent {
            var shown by remember { mutableStateOf(meState()) }
            HiPdaTheme {
                MainScreen(shown, remember { SnackbarHostState() }) { action ->
                    if (action is MainAction.Open) shown = shown.copy(page = action.destination)
                }
            }
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(5)
        compose.waitForIdle()
        val where = scrolledBy()
        assertTrue(where > 0f)
        tab("论坛").performClick()
        compose.waitForIdle()
        tab("我的").performClick()
        compose.waitForIdle()
        assertEquals("where it was left", where, scrolledBy(), 0f)
        tab("我的").performClick()
        compose.waitUntil(10_000) { compose.waitForIdle(); scrolledBy() == 0f }
    }

    private val savedOne = ListItem(tid = "21", title = "收藏的帖子一", time = "user_1 2024-6-30 09:51", forum = "Discovery")
    private val savedTwo = ListItem(tid = "22", title = "收藏的帖子二", time = "小王2025-11-11 17:11", forum = "Buy & Sell")

    /** 收藏与关注 showing [list]; of its threads, only 22 is in the other list too. */
    private fun savedState(
        items: List<ListItem> = listOf(savedOne, savedTwo),
        list: SavedThreads = SavedThreads.FAVORITES,
        loading: Boolean = false,
        complete: Boolean = true,
        selection: Set<String>? = null,
        menu: String? = null,
    ) = state().copy(
        page = Destination.Favorites,
        saved = SavedPage(list, items, loading, complete, selection, menu),
        savedCheck = SavedCheck { other, tid -> other == list.other && tid == "22" },
    )

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun savedShowsTheListWithItsCountAndSwitches() {
        show(savedState())
        tab("收藏").assertIsSelected()
        compose.onNodeWithText("收藏与关注").assertIsDisplayed()
        compose.onNodeWithText("在收藏中搜索").assertIsDisplayed()
        compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
        // The whole list is loaded, so its count is known; the other's isn't.
        compose.onNodeWithText("收藏 2").assertIsOn()
        compose.onNode(hasText("收藏的帖子一") and hasText("user_1") and hasText("最后回复 2024-6-30 09:51") and hasText("Discovery"))
            .assertIsDisplayed()
        compose.onNode(hasText("收藏的帖子二") and hasText("小王")).assertIsDisplayed()
        compose.onNode(hasText("关注") and isToggleable()).assertIsOff().performClick()
        assertEquals(listOf(MainAction.SwitchSaved(SavedThreads.ATTENTION)), taps)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun savedThreadsThatWereReadShowHowFarWithTheListsOwnCount() {
        show(
            savedState(listOf(savedOne.copy(replies = 156), savedTwo.copy(replies = 9))).copy(
                // The history's count is older than the list's.
                readProgress = mapOf("21" to ReadProgress(52, 150, 144)),
            ),
        )
        compose.onNode(hasText("收藏的帖子一") and hasText("读到 #52 / 157") and hasText("新增 12 条")).assertIsDisplayed()
        compose.onNodeWithContentDescription("有新回复").assertIsDisplayed()
        // A thread never opened keeps its row.
        compose.onNode(hasText("收藏的帖子二") and hasText("读到", substring = true)).assertDoesNotExist()
    }

    @Test
    fun theSavedCountWaitsForTheWholeList() {
        show(savedState(complete = false))
        compose.onNode(hasText("收藏") and isToggleable()).assertIsOn()
        compose.onNodeWithText("收藏 2").assertDoesNotExist()
    }

    @Test
    fun savedSaysWhileItLoadsAndWhenItIsEmpty() {
        var current by mutableStateOf(savedState(emptyList(), loading = true, complete = false))
        compose.setContent { Main(current) }
        compose.onNodeWithText("还没有收藏的帖子").assertDoesNotExist()
        current = savedState(emptyList(), list = SavedThreads.ATTENTION)
        compose.onNodeWithText("还没有关注的帖子").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun savedSearchFiltersTheLoadedThreads() {
        show(savedState())
        compose.onNode(hasSetTextAction()).performTextInput("buy")
        compose.onNodeWithText("收藏的帖子二").assertIsDisplayed()
        compose.onNodeWithText("收藏的帖子一").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextReplacement("没有的")
        compose.onNodeWithText("没有找到符合的帖子").assertIsDisplayed()
        assertEquals("a search asks the forum for nothing", emptyList<MainAction>(), taps)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun savedOpensAThreadAndALongPressStartsSelection() {
        show(savedState())
        compose.onNodeWithText("收藏的帖子一").performClick()
        compose.onNodeWithText("收藏的帖子二").performTouchInput { longClick() }
        assertEquals(listOf(MainAction.OpenSaved(savedOne), MainAction.ToggleSaved("22")), taps)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun inSelectionModeATapPicksTheThreadInsteadOfOpeningIt() {
        show(savedState(selection = setOf("21")))
        compose.onNodeWithText("收藏的帖子二").performClick()
        compose.onNodeWithText("收藏的帖子一").performClick()
        assertEquals(listOf(MainAction.ToggleSaved("22"), MainAction.ToggleSaved("21")), taps)
        compose.onNode(hasText("收藏的帖子一") and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertExists()
        compose.onNode(hasText("收藏的帖子二") and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun theSelectionBarCountsPicksAllAndLeaves() {
        show(savedState(selection = setOf("21", "22")))
        compose.onNodeWithText("已选 2").assertIsDisplayed()
        compose.onNodeWithText("在收藏中搜索").assertDoesNotExist()
        compose.onNodeWithContentDescription("更多操作").assertDoesNotExist()
        compose.onNodeWithText("全选").performClick()
        compose.onNodeWithContentDescription("退出选择").performClick()
        assertEquals(listOf(MainAction.SelectSaved(listOf("21", "22")), MainAction.EndSavedSelection), taps)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun selectAllPicksTheThreadsASearchShows() {
        // A search filters what is loaded; 全选 takes what the user sees.
        var current by mutableStateOf(savedState())
        compose.setContent { Main(current) }
        compose.onNode(hasSetTextAction()).performTextInput("buy")
        current = savedState(selection = setOf("22"))
        compose.onNodeWithText("全选").performClick()
        assertEquals(listOf(MainAction.SelectSaved(listOf("22"))), taps)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun removingThePickedThreadsAsksWithTheCountFirst() {
        show(savedState(selection = setOf("21", "22")))
        compose.onNodeWithText("取消收藏").performClick()
        compose.onNodeWithText("要取消已选的 2 个帖子的收藏吗？").assertIsDisplayed()
        compose.onNodeWithText("返回").performClick()
        assertEquals("nothing is asked until it is confirmed", emptyList<MainAction>(), taps)
        compose.onNodeWithText("取消收藏").performClick()
        compose.onNodeWithText("确定").performClick()
        assertEquals(listOf(MainAction.RemoveSelectedSaved), taps)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun onAttentionTheSelectionBarOffersToCancelAttention() {
        show(savedState(list = SavedThreads.ATTENTION, selection = setOf("21")))
        compose.onNodeWithText("取消关注").performClick()
        compose.onNodeWithText("要取消已选的 1 个帖子的关注吗？").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun withNothingPickedThereIsNothingToCancel() {
        show(savedState(selection = emptySet()))
        compose.onNodeWithText("已选 0").assertIsDisplayed()
        compose.onNodeWithText("取消收藏").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun withOneThreadPickedItsMoreActionsOpenFromTheBar() {
        show(savedState(selection = setOf("21")))
        compose.onNodeWithContentDescription("更多操作").performClick()
        assertEquals(listOf(MainAction.ShowSavedMenu("21")), taps)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun theThreadsSheetOffersItsLastPageAndTheLists() {
        var current by mutableStateOf(savedState(menu = "21"))
        compose.setContent { Main(current) }
        compose.onNodeWithText("打开最后一页").performClick()
        compose.onNodeWithText("取消关注").assertDoesNotExist()
        compose.onNodeWithText("加入关注").performClick()
        current = savedState(menu = "22")
        compose.onNodeWithText("取消关注").performClick()
        compose.onNodeWithText("取消收藏").performClick()
        assertEquals(
            listOf(
                MainAction.ShowSavedMenu(null),
                MainAction.OpenSaved(savedOne, atLastPage = true),
                MainAction.ShowSavedMenu(null),
                MainAction.ChangeSaved(SavedThreads.ATTENTION, "21", add = true),
                MainAction.ShowSavedMenu(null),
                MainAction.ChangeSaved(SavedThreads.ATTENTION, "22", add = false),
                MainAction.ShowSavedMenu(null),
                MainAction.RemoveSaved(SavedThreads.FAVORITES, "22"),
            ),
            taps,
        )
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun onAttentionTheSheetOffersFavorites() {
        show(savedState(list = SavedThreads.ATTENTION, menu = "21"))
        compose.onNodeWithText("加入收藏").performClick()
        assertEquals(listOf(MainAction.ShowSavedMenu(null), MainAction.ChangeSaved(SavedThreads.FAVORITES, "21", add = true)), taps)
    }

    @Test
    fun savedLoadsMoreNearTheEndButNotWhileSearching() {
        val items = (1..30).map { ListItem(tid = "$it", title = "收藏 $it", time = "user_1 2026-6-30 09:51", forum = "Discovery") }
        var current by mutableStateOf(savedState(items, complete = false))
        compose.setContent { Main(current) }
        compose.onNode(hasSetTextAction()).performTextInput("收藏 3")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
        compose.waitForIdle()
        assertEquals(emptyList<MainAction>(), actions)
        compose.onNode(hasSetTextAction()).performTextClearance()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(items.size + 1)
        compose.waitForIdle()
        assertEquals(listOf(MainAction.LoadMoreSaved), actions)
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowSavedIsInTheListAndMarksTheOpenThread() {
        show(savedState().copy(selected = "22"), listWidth = 328.dp)
        assertTrue("in the list", compose.onNodeWithText("收藏与关注").getBoundsInRoot().right <= 328.dp)
        tab("收藏").assertIsSelected()
        compose.onNode(hasText("收藏的帖子二") and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertExists()
        tab("论坛").performClick()
        assertEquals(listOf(MainAction.Open(Destination.Forums)), taps)
    }

    private val unreadMessage = ListItem(uid = "300001", title = "周末一起骑车吗", author = "骑行老张", time = "2024-11-28 10:00", isNew = true)
    private val readMessage = ListItem(uid = "300002", title = "显示器还在吗", author = "小王", time = "2024-11-20 09:00")
    private val replyNotice = ListItem(tid = "3000001", pid = "50001", title = "主题 1", time = "2024-11-28 10:00", info = "user_1 user_2 回复了您的帖子 ", isNew = true)
    private val systemNotice = ListItem(tid = "3000005", title = "系统信息", info = "您的主题 主题 5 被移动")

    private fun messagesState(list: MessageList = MessageList.Sms, items: List<ListItem>? = null, dialog: SmsDialog? = null) = state(unread = 3).copy(
        page = Destination.Messages,
        messages = MessagesPage(list, items ?: if (list == MessageList.Sms) listOf(unreadMessage, readMessage) else listOf(replyNotice, systemNotice), complete = true),
        smsDialog = dialog,
    )

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun messagesShowsTheConversationsUnreadFirstMarked() {
        show(messagesState())
        tab("消息").assertIsSelected()
        compose.onNodeWithText("在消息中搜索").assertIsDisplayed()
        // The heading, apart from the bar's 消息.
        compose.onNode(hasText("消息") and SemanticsMatcher.keyNotDefined(SemanticsProperties.Role)).assertIsDisplayed()
        // The bar's badge stays as it was.
        compose.onNode(hasText("消息") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "3 条新消息")).assertIsDisplayed()
        compose.onNode(hasText("短消息") and isToggleable()).assertIsOn()
        compose.onNode(hasText("周末一起骑车吗") and hasText("骑行老张") and hasContentDescription("未读")).assertIsDisplayed()
        compose.onNode(hasText("显示器还在吗") and hasContentDescription("未读")).assertDoesNotExist()
        // 写短消息 takes 发帖's place.
        compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
        compose.onNodeWithContentDescription("写短消息").performClick()
        compose.onNodeWithText("周末一起骑车吗").performClick()
        compose.onNode(hasText("信息提醒") and isToggleable()).assertIsOff().performClick()
        assertEquals(
            listOf(MainAction.NewMessage, MainAction.OpenMessage(unreadMessage), MainAction.SwitchMessages(MessageList.Notices)),
            taps,
        )
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun noticesSayWhatHappenedAndOpenWhereTheyLead() {
        show(messagesState(MessageList.Notices))
        compose.onNode(hasText("信息提醒") and isToggleable()).assertIsOn()
        compose.onNode(hasText("主题 1") and hasText("user_1 user_2 回复了您的帖子") and hasContentDescription("未读")).assertIsDisplayed()
        compose.onNode(hasText("系统信息") and hasText("您的主题 主题 5 被移动")).assertIsDisplayed()
        compose.onNodeWithText("主题 1").performClick()
        compose.onNodeWithText("系统信息").performTouchInput { longClick() }
        assertEquals(listOf(MainAction.OpenMessage(replyNotice), MainAction.OpenMessage(systemNotice, atLastPage = true)), taps)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun messagesSearchFiltersBySenderTitleOrText() {
        show(messagesState(MessageList.Notices))
        compose.onNode(hasSetTextAction()).performTextInput("被移动")
        compose.onNodeWithText("系统信息").assertIsDisplayed()
        compose.onNodeWithText("主题 1").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextReplacement("没有的")
        compose.onNodeWithText("没有找到符合的消息").assertIsDisplayed()
        assertEquals(emptyList<MainAction>(), taps)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun aConversationWithoutItsLastMessageIsJustItsSenderAndTime() {
        // The forum's list leaves the summary empty for some conversations.
        val blank = readMessage.copy(title = "")
        show(messagesState(items = listOf(unreadMessage, blank)))
        val withText = compose.onNode(hasText("骑行老张") and hasText("周末一起骑车吗")).getBoundsInRoot()
        val without = compose.onNode(hasText("小王")).assertIsDisplayed().getBoundsInRoot()
        // 14 dp above and below the 40 dp avatar, and no empty line under the name.
        assertEquals(68f, (without.bottom - without.top).value, 1f)
        assertTrue("a summary keeps its line", withText.bottom - withText.top > without.bottom - without.top)
    }

    @Test
    fun anEmptyListSaysSo() {
        show(messagesState(items = emptyList()))
        compose.onNodeWithText("没有短消息").assertIsDisplayed()
    }

    @Test
    fun writingAMessageNeedsARecipientAndText() {
        var current by mutableStateOf(messagesState(dialog = SmsDialog()))
        compose.setContent { Main(current) }
        compose.onNodeWithText("发送短消息").assertIsDisplayed()
        compose.onNodeWithText("发送").assertIsNotEnabled()
        compose.onNodeWithText("收件人").performTextInput("小王")
        assertEquals(listOf(MainAction.EditSms("小王", "")), taps)

        actions.clear()
        current = messagesState(dialog = SmsDialog("小王", ""))
        compose.onNodeWithText("发送").assertIsNotEnabled()
        current = messagesState(dialog = SmsDialog("小王", "还在吗"))
        compose.onNodeWithText("发送").performClick()
        current = messagesState(dialog = SmsDialog("小王", "还在吗", sending = true))
        compose.onNodeWithText("正在发送...").assertIsNotEnabled()
        compose.onNodeWithText("取消").assertIsNotEnabled()
        current = messagesState(dialog = SmsDialog("小王", "还在吗"))
        compose.onNodeWithText("取消").performClick()
        assertEquals(listOf(MainAction.SendSms, MainAction.CloseSmsDialog), taps)
    }

    @Test
    fun theMessageDialogKeepsWhatIsTyped() {
        // As the activity holds it: each edit goes into the state the dialog is drawn from.
        var current by mutableStateOf(messagesState())
        compose.setContent {
            HiPdaTheme {
                MainScreen(current, remember { SnackbarHostState() }) { action ->
                    actions += action
                    when (action) {
                        MainAction.NewMessage -> current = current.copy(smsDialog = SmsDialog())
                        is MainAction.EditSms -> current = current.copy(smsDialog = current.smsDialog?.copy(recipient = action.recipient, content = action.content))
                        else -> Unit
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("写短消息").performClick()
        compose.onNodeWithText("收件人").performTextInput("小王")
        compose.onNodeWithText("内容").performTextInput("还在吗")
        compose.onNodeWithText("发送").assertIsEnabled()
        assertEquals(SmsDialog("小王", "还在吗"), current.smsDialog)
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowMessagesAndItsButtonAreInTheList() {
        show(messagesState(), listWidth = 328.dp)
        tab("消息").assertIsSelected()
        val button = compose.onNodeWithContentDescription("写短消息").assertIsDisplayed().getBoundsInRoot()
        assertTrue("写短消息 in the list", button.right <= 328.dp)
        assertTrue("above the bar", button.bottom <= tab("论坛").getBoundsInRoot().top)
        assertTrue("the thread's place is beside it", detailLeft() >= 328f)
    }

    @Test
    fun loggedOutMessagesHasNoButtonToWrite() {
        show(messagesState().copy(loggedOut = true, account = null))
        compose.onNodeWithContentDescription("写短消息").assertDoesNotExist()
    }

    @Test
    fun aNoticesTextIsPlain() {
        val quote = ListItem(tid = "3000003", pid = "50003", title = "主题 3", author = "user_4", info = "<u>您的帖子:</u>您的帖子 1<br><u>user_4 说:</u>回复 1")
        assertEquals("您的帖子:您的帖子 1\nuser_4 说:回复 1", quote.text())
        assertEquals("", replyNotice.copy(info = null).text())
        assertEquals(listOf(readMessage), filterMessages(listOf(unreadMessage, readMessage), "小王"))
    }

    private val titleResult = ListItem(tid = "41", title = "周末骑车去哪里", author = "骑行老张", time = "2024-11-28 10:00", forum = "Discovery", avatar = ItemAvatar.OfUser("100001"))
    private val postResult = ListItem(pid = "51", title = "关于骑车的帖子", author = "小王", time = "2024-11-27 09:00", forum = "Discovery", info = "周末一起骑车吧")

    private fun searchState(results: SearchResults = SearchResults()) = state().copy(searching = true, search = results)

    private fun searchField() = compose.onNode(hasSetTextAction())

    @Test
    fun theSearchOpensReadyToTypeAndSendsOnlyWhenAsked() {
        show(searchState())
        searchField().assertIsFocused()
        compose.onNodeWithText("在 Discovery 中搜索").assertIsDisplayed()
        tab("论坛").assertIsSelected()
        compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
        compose.onNode(hasText("标题") and isToggleable()).assertIsOn()
        compose.onNodeWithText("只搜 Discovery").assertIsSelected()
        // Nothing is sent for an empty field, nor as the user types or chooses.
        searchField().performImeAction()
        searchField().performTextInput(" 骑车 ")
        compose.onNode(hasText("全文") and isToggleable()).performClick()
        compose.onNodeWithText("只搜 Discovery").performClick()
        compose.onNodeWithText("在全部论坛中搜索").assertDoesNotExist() // the field has text
        assertEquals(emptyList<MainAction>(), taps)
        searchField().performImeAction()
        compose.onNodeWithContentDescription("关闭搜索").performClick()
        assertEquals(listOf(MainAction.SubmitSearch("骑车", fullText = true, allForums = true), MainAction.CloseSearch), taps)
    }

    @Test
    fun theSearchStartsFromTheLastOneSent() {
        show(searchState(SearchResults("骑车", fullText = true, allForums = true)))
        searchField().assert(hasText("骑车"))
        compose.onNode(hasText("全文") and isToggleable()).assertIsOn()
        compose.onNodeWithText("只搜 Discovery").assertIsNotSelected()
        compose.onNodeWithContentDescription("清除搜索").performClick()
        compose.onNodeWithText("在全部论坛中搜索").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun searchResultsOpenTheirThreadOrPost() {
        show(searchState(SearchResults("骑车", list = PostsList(listOf(titleResult, postResult), complete = true))))
        compose.onNode(hasText("周末骑车去哪里") and hasText("骑行老张") and hasText("Discovery")).assertIsDisplayed()
        compose.onNode(hasText("关于骑车的帖子") and hasText("周末一起骑车吧")).assertIsDisplayed()
        compose.onNodeWithText("周末骑车去哪里").performClick()
        compose.onNodeWithText("关于骑车的帖子").performTouchInput { longClick() }
        assertEquals(listOf(MainAction.OpenPost(titleResult), MainAction.OpenPost(postResult, atLastPage = true)), taps)
    }

    @Test
    fun aSearchWithoutResultsSaysSo() {
        show(searchState(SearchResults("没有的", list = PostsList(complete = true))))
        compose.onNodeWithText("没有找到符合的帖子").assertIsDisplayed()
    }

    @Test
    fun anEmptySearchTooSoonCountsDownToASearchAgainTheUserTaps() {
        var state by mutableStateOf(searchState(SearchResults("折叠屏", list = PostsList(complete = true), wait = 8)))
        compose.setContent { Main(state, null) }
        compose.onNodeWithText("可能搜得太快了").assertIsDisplayed()
        compose.onNodeWithText("论坛没有返回结果，可能是两次搜索隔得太近。8 秒后可以再搜“折叠屏”。").assertIsDisplayed()
        compose.onNodeWithText("没有找到符合的帖子").assertDoesNotExist()
        compose.onNodeWithText("8 秒").assertIsNotEnabled()

        state = state.copy(search = state.search.copy(wait = 0))
        compose.onNodeWithText("8 秒").assertDoesNotExist()
        compose.onNodeWithText("再搜一次").assertIsEnabled().performClick()
        assertEquals(listOf(MainAction.RetrySearch), actions)
    }

    @Test
    fun searchResultsPageOnAsTheUserScrolls() {
        val items = (1..30).map { titleResult.copy(tid = "${100 + it}", title = "结果 $it") }
        show(searchState(SearchResults("结果", list = PostsList(items))))
        compose.waitForIdle()
        assertEquals("not near the end yet", emptyList<MainAction>(), actions)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(items.size)
        compose.waitForIdle()
        assertEquals(listOf(MainAction.LoadMoreSearch), actions)
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowSearchResultsAreInTheListAndMarkTheOpenThread() {
        show(searchState(SearchResults("骑车", list = PostsList(listOf(titleResult, postResult), complete = true))).copy(selected = "41"), listWidth = 328.dp)
        assertTrue(compose.onNodeWithText("周末骑车去哪里").getBoundsInRoot().right <= 328.dp)
        compose.onNode(hasText("周末骑车去哪里") and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertExists()
    }

    @Test
    fun theSearchBeingWrittenLastsThroughRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Main(searchState()) }
        searchField().performTextInput("骑车")
        compose.onNode(hasText("全文") and isToggleable()).performClick()
        restoration.emulateSavedInstanceStateRestore()
        searchField().assert(hasText("骑车"))
        compose.onNode(hasText("全文") and isToggleable()).assertIsOn()
    }

    private fun newPostsState(items: List<ListItem> = listOf(titleResult, titleResult.copy(tid = "42", title = "出一台显示器", author = "小王", forum = "Buy & Sell")), complete: Boolean = true) =
        state().copy(page = Destination.NewPosts, newPosts = PostsList(items, complete = complete))

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun newPostsIsAPageThatFiltersWhatItLoaded() {
        show(newPostsState())
        tab("新帖").assertIsSelected()
        compose.onNodeWithText("今日新帖").assertIsDisplayed()
        compose.onNodeWithText("在新帖中搜索").assertIsDisplayed()
        compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
        compose.onNodeWithText("出一台显示器").performClick()
        searchField().performTextInput("buy")
        compose.onNodeWithText("出一台显示器").assertIsDisplayed()
        compose.onNodeWithText("周末骑车去哪里").assertDoesNotExist()
        assertEquals(listOf(MainAction.OpenPost(newPostsState().newPosts.items[1])), taps)
    }

    @Test
    fun newPostsLoadsMoreNearTheEndButNotWhileFiltering() {
        val items = (1..30).map { titleResult.copy(tid = "${100 + it}", title = "新帖 $it") }
        show(newPostsState(items, complete = false))
        searchField().performTextInput("新帖 3")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
        compose.waitForIdle()
        assertEquals(emptyList<MainAction>(), actions)
        searchField().performTextClearance()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(items.size + 1)
        compose.waitForIdle()
        assertEquals(listOf(MainAction.LoadMoreNewPosts), actions)
    }

    private val myReply = titleResult.copy(tid = "50", pid = "900", title = "出一台显示器", author = null, info = "我也想要", avatar = null)

    private fun myPostsState(list: MyPosts = MyPosts.Threads, complete: Boolean = true) = state().copy(
        page = Destination.Me,
        myPosts = list,
        myThreads = PostsList(listOf(titleResult.copy(author = null, avatar = null), titleResult.copy(tid = "42", title = "出一台显示器", author = null, avatar = null)), complete = complete),
        myReplies = PostsList(listOf(myReply), complete = complete),
    )

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun myPostsIsAPageOfMeThatFiltersAndOpensRows() {
        show(myPostsState())
        // The heading, not the button.
        compose.onNode(hasText("我的帖子") and isToggleable().not() and hasClickAction().not()).assertIsDisplayed()
        compose.onNodeWithText("在我的帖子中搜索").assertIsDisplayed()
        compose.onNode(hasText("我的帖子") and isToggleable()).assertIsOn()
        tab("我的").assertIsSelected()
        listOf("论坛", "新帖", "收藏", "消息").forEach { tab(it).assertIsNotSelected() }
        compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
        compose.onNodeWithText("出一台显示器").performClick()
        compose.onNodeWithText("周末骑车去哪里").performTouchInput { longClick() }
        searchField().performTextInput("显示器")
        compose.onNodeWithText("周末骑车去哪里").assertDoesNotExist()
        val items = myPostsState().myThreads.items
        assertEquals(listOf(MainAction.OpenPost(items[1]), MainAction.OpenPost(items[0], atLastPage = true)), taps)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun myPostsSwitchesToMyRepliesAndOpensAReplyByItsPost() {
        show(myPostsState(MyPosts.Replies))
        compose.onNode(hasText("我的回复") and isToggleable()).assertIsOn()
        compose.onNodeWithText("我也想要").assertIsDisplayed()
        compose.onNodeWithText("周末骑车去哪里").assertDoesNotExist()
        compose.onNodeWithText("出一台显示器").performClick()
        compose.onNode(hasText("我的帖子") and isToggleable()).performClick()
        assertEquals(listOf(MainAction.OpenPost(myReply), MainAction.SwitchMyPosts(MyPosts.Threads)), taps)
    }

    @Test
    fun myPostsLoadsMoreNearTheEndButNotWhileFiltering() {
        val items = (1..30).map { titleResult.copy(tid = "${100 + it}", title = "帖子 $it") }
        show(myPostsState(complete = false).let { it.copy(myThreads = PostsList(items, complete = false)) })
        searchField().performTextInput("帖子 3")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
        compose.waitForIdle()
        assertEquals(emptyList<MainAction>(), actions)
        searchField().performTextClearance()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(items.size + 1)
        compose.waitForIdle()
        assertEquals(listOf(MainAction.LoadMoreMyPosts), actions)
    }

    @Test
    fun theDrawerHasTheForumsThenBlockAndTheTools() {
        show(state())
        compose.onNodeWithContentDescription("论坛列表").performClick()
        listOf("我的帖子", "我的回复", "草稿", "黑名单").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        val order = listOf("Buy & Sell", "屏蔽", "外观与字号", "打开站内地址", "设置").map { compose.onNodeWithText(it).assertIsDisplayed().getBoundsInRoot() }
        assertTrue("in order", order.zipWithNext().all { (a, b) -> a.bottom <= b.top })
        compose.onNodeWithText("屏蔽").performClick()
        assertEquals(listOf(MainAction.Blacklist), taps)
    }

    private val readTwoDaysAgo = readEarlier.copy(tid = "14", title = "前天读的", visitTime = startOfToday - 48 * hour)

    /** 我的, with four threads in 浏览记录 and 2 posts that did not go out. */
    private fun meState() = state().copy(
        page = Destination.Me,
        history = listOf(readToday, readYesterday, readTwoDaysAgo, readEarlier),
        drafts = DraftCounts(unsent = 2, drafts = 5),
    )

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun meHasMyPostsAndDraftsThenTheLastThreadsRead() {
        show(meState())
        tab("我的").assertIsSelected()
        // The heading, not the tab.
        compose.onNode(hasText("我的") and hasClickAction().not()).assertIsDisplayed()
        // No search of its own: the bar searches the forum, as 论坛's does.
        compose.onNodeWithText("在 Discovery 中搜索").assertIsDisplayed()
        compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
        val order = listOf("我的回复", "我的帖子", "草稿", "最近看过", "今天读的", "昨天读的", "前天读的").map(::top)
        assertEquals("in order", order.sorted(), order)
        compose.onNodeWithText("2 条没有发出 · 5 条草稿").assertIsDisplayed()
        compose.onNode(hasText("草稿") and hasClickAction() and hasContentDescription("2 条没有发出")).assertIsDisplayed()
        // Three of them, as 浏览记录 draws them.
        compose.onNodeWithText("早先读的").assertDoesNotExist()
        compose.onNode(hasText("昨天读的") and hasText("Buy & Sell") and hasText("看过 12:00")).assertIsDisplayed()

        compose.onNodeWithText("我的回复").performClick()
        compose.onNodeWithText("我的帖子").performClick()
        compose.onNodeWithText("草稿").performClick()
        compose.onNodeWithText("全部浏览记录").performClick()
        compose.onNodeWithText("昨天读的").performClick()
        compose.onNodeWithText("昨天读的").performTouchInput { longClick() }
        assertEquals(
            listOf(
                MainAction.MyReplies, MainAction.MyThreads, MainAction.Drafts, MainAction.AllHistory,
                MainAction.OpenHistory(readYesterday), MainAction.OpenHistory(readYesterday, atLastPage = true),
            ),
            taps,
        )
    }

    @Test
    fun theUnsentPostsBadgeMeInTheBar() {
        var counts by mutableStateOf(DraftCounts(unsent = 2, drafts = 5))
        compose.setContent { HiPdaTheme { MainScreen(state().copy(drafts = counts), SnackbarHostState()) { actions += it } } }
        tab("我的").assert(hasStateDescription("2 条没有发出")).assert(hasText("2"))
        counts = DraftCounts(unsent = 0, drafts = 5)
        tab("我的").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription)).assert(hasText("2").not())
    }

    @Test
    fun draftsSummaryLeavesOutACountOfNone() {
        assertEquals("2 条没有发出 · 5 条草稿", draftsSummary(DraftCounts(unsent = 2, drafts = 5)))
        assertEquals("3 条草稿", draftsSummary(DraftCounts(unsent = 0, drafts = 3)))
        assertEquals("1 条没有发出", draftsSummary(DraftCounts(unsent = 1, drafts = 0)))
        assertEquals(null, draftsSummary(DraftCounts()))
    }

    @Test
    fun meWithoutDraftsHasNoSummaryOrBadge() {
        show(meState().copy(drafts = DraftCounts()))
        compose.onNodeWithText("草稿").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("条没有发出", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("条草稿", substring = true).assertCountEquals(0)
    }

    @Test
    fun loggedOutMeHasOnlyTheThreadsRead() {
        show(meState().copy(account = null, savedAccounts = saved, loggedOut = true))
        listOf("我的帖子", "我的回复", "草稿").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        compose.onNodeWithText("最近看过").assertIsDisplayed()
        compose.onNodeWithText("今天读的").assertIsDisplayed()
    }

    @Test
    fun meWithNoHistorySaysSo() {
        show(meState().copy(history = emptyList()))
        compose.onNodeWithText("全部浏览记录").assertIsDisplayed()
        compose.onNodeWithText("还没有浏览记录").assertIsDisplayed()
    }

    @Test
    fun aSearchWordMatchesAPostsText() {
        assertEquals(listOf(postResult), filterPosts(listOf(titleResult, postResult), "一起"))
        assertEquals(listOf(titleResult, postResult), filterPosts(listOf(titleResult, postResult), " "))
    }

    @Test
    fun theHistorySearchStartsEmptyEachTimeThePageOpens() {
        var current by mutableStateOf(historyState())
        compose.setContent { Main(current) }
        compose.onNode(hasSetTextAction()).performTextInput("小王")
        current = state()
        compose.onNodeWithText("在 Discovery 中搜索").assertIsDisplayed()
        current = historyState()
        compose.onNodeWithText("在浏览记录中搜索").assertIsDisplayed()
        compose.onNodeWithText("今天读的").assertIsDisplayed()
    }

    private fun loginButton() = compose.onNode(hasText("登录") and hasClickAction())

    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun theLoginSheetAsksForTheAccountAndItsButtonWaitsForAUsernameAndAPassword() {
        show(state().copy(login = LoginForm()))
        compose.onNodeWithText("用户登录").assertIsDisplayed()
        field("用户名").assertIsDisplayed()
        field("密码").assertIsDisplayed()
        compose.onNodeWithText("安全提问").assertIsDisplayed()
        compose.onNodeWithText("无安全提问").assertIsDisplayed()
        field("回答").assertIsDisplayed()
        loginButton().assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun theLoginButtonStaysDisabledWithoutAPassword() {
        show(state().copy(login = LoginForm(username = "user_1")))
        loginButton().assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun theLoginButtonStaysDisabledWithoutAUsername() {
        show(state().copy(login = LoginForm(password = "secret")))
        loginButton().assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun theLoginButtonIsEnabledOnceBothAreFilledAndSendsTheLogin() {
        show(state().copy(login = LoginForm(username = "user_1", password = "secret")))
        loginButton().assertIsEnabled().performClick()
        assertEquals(listOf(MainAction.SubmitLogin), taps)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun typingAndPickingAQuestionAreReportedWithTheRestOfTheForm() {
        show(state().copy(login = LoginForm(username = "user_1", password = "secret")))
        field("回答").performTextInput("答案")
        compose.onNodeWithText("无安全提问").performClick()
        assertEquals("the field and the menu's first entry", 2, compose.onAllNodesWithText("无安全提问").fetchSemanticsNodes().size)
        compose.onNodeWithText("母亲的名字").performClick()
        assertEquals(
            listOf(
                MainAction.EditLogin("user_1", "secret", "0", "答案"),
                MainAction.EditLogin("user_1", "secret", "1", ""),
            ),
            taps,
        )
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun thePasswordIsHiddenUntilTheUserShowsIt() {
        show(state().copy(login = LoginForm(username = "user_1", password = "secret")))
        fun shown() = field("密码").fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        assertEquals("••••••", shown())
        compose.onNodeWithContentDescription("显示密码").performClick()
        assertEquals("secret", shown())
        compose.onNodeWithContentDescription("隐藏密码").performClick()
        assertEquals("••••••", shown())
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun aRefusedLoginShowsTheForumsReasonInTheSheet() {
        show(state().copy(login = LoginForm(username = "user_1", password = "wrong", error = "登录失败，您还可以尝试 4 次")))
        compose.onNodeWithText("登录失败，您还可以尝试 4 次").assertIsDisplayed()
        loginButton().assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun whileTheLoginIsOnItsWayTheSheetShowsProgressAndTakesNoInput() {
        show(state().copy(login = LoginForm(username = "user_1", password = "secret", submitting = true)))
        compose.onNodeWithText("正在登录...").assertIsDisplayed()
        compose.onNode(hasText("正在登录...") and hasClickAction()).assertIsNotEnabled()
        compose.onNodeWithText("用户名").assertIsNotEnabled()
        compose.onNodeWithText("密码").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowTheLoginSheetIsCentredAndNoWiderThan560dp() {
        show(state().copy(login = LoginForm(username = "user_1", password = "secret")))
        // The sheet is a window of its own, so there are two roots.
        val window = compose.onAllNodes(isRoot())[0].getBoundsInRoot()
        val button = loginButton().getBoundsInRoot()
        val width = button.right - button.left
        assertTrue("the sheet is limited to 560 dp, the button is $width", width <= 560.dp)
        assertTrue("and uses the width, $width", width >= 400.dp)
        assertEquals("centred", (window.right.value / 2), ((button.left + button.right).value / 2), 2f)
    }
}
