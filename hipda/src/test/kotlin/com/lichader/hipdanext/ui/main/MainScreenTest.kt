package com.lichader.hipdanext.ui.main

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import org.junit.Assert.assertEquals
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

    private fun show(state: MainScreenState, navigation: MainNavigation = MainNavigation.Bar) {
        compose.setContent { HiPdaTheme { MainScreen(state, SnackbarHostState(), navigation) { actions += it } } }
    }

    @Test
    fun theNewThreadButtonTellsAScreenReaderWhatItDoes() {
        show(state())
        compose.onNodeWithContentDescription("发帖").performClick()
        assertEquals(listOf(MainAction.NewThread), taps)
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAnUnfoldedPhoneTheRailHasTheDestinationsAndTheForums() {
        show(state(unread = 3), MainNavigation.Rail)
        // The rail's labelled items leave their icons, and so the badge, out of what a screen reader hears.
        compose.onNode(hasText("消息") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "3 条新消息")).assertIsDisplayed()
        compose.onNodeWithText("消息").performClick()
        compose.onNodeWithContentDescription("发帖").performClick()
        assertEquals(listOf(MainAction.Open(Destination.Messages), MainAction.NewThread), taps)
        // The search bar has no menu button; the rail's opens the forums.
        compose.onAllNodesWithContentDescription("论坛列表").assertCountEquals(1)
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("Buy & Sell").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1300dp-h900dp")
    fun onATabletTheDrawerStaysOpen() {
        show(state(unread = 3), MainNavigation.Drawer)
        compose.onNodeWithContentDescription("论坛列表").assertDoesNotExist()
        compose.onNodeWithText("Buy & Sell").performClick()
        compose.onNodeWithText("浏览记录").performClick()
        compose.onNodeWithText("今日新帖").performClick()
        compose.onNodeWithContentDescription("发帖").performClick()
        assertEquals(
            listOf(
                MainAction.SelectForum(buyAndSell),
                MainAction.Open(Destination.History),
                MainAction.Open(Destination.NewPosts),
                MainAction.NewThread,
            ),
            taps,
        )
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
        compose.onNode(hasText("论坛") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        compose.onNodeWithText("收藏").performClick()
        compose.onNodeWithText("3").assertIsDisplayed()
        assertEquals("论坛 is this screen", listOf(MainAction.Open(Destination.Favorites)), taps)
    }

    @Test
    fun theDrawerSwitchesForums() {
        show(state())
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("Buy & Sell").performClick()
        assertEquals(listOf(MainAction.SelectForum(buyAndSell)), taps)
    }

    @Test
    fun theAccountMenuOpensTheUsersOwnThreads() {
        show(state())
        compose.onNodeWithContentDescription("我的账号").performClick()
        compose.onNodeWithText("我的回复").performClick()
        assertEquals(listOf(MainAction.MyReplies), taps)
    }

    @Test
    fun loggedOutItAsksTheUserToLogIn() {
        show(state(threads = emptyList(), loggedOut = true).copy(account = null))
        compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
        compose.onNodeWithText("登录").performClick()
        compose.onNodeWithContentDescription("登录").performClick()
        assertEquals(listOf(MainAction.Login, MainAction.Login), taps)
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
    fun theAppearanceSheetChangesTheThemeAndTextSizes() {
        val appearance = Appearance(titleSizeAdjust = 8)
        show(state().copy(appearance = appearance))
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("外观与字号").performClick()
        // 深色 is both a mode under 主题 and a style under 深色主题; the mode comes first.
        compose.onAllNodesWithText("深色")[0].performScrollTo().performClick()
        compose.onNodeWithText("黑色").performScrollTo().performClick()
        compose.onNodeWithContentDescription("增大帖子字号").performScrollTo().performClick()
        compose.onNodeWithContentDescription("增大标题字号").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("使用壁纸颜色").performScrollTo().performClick()
        assertEquals(
            listOf(
                appearance.copy(themeMode = HiSettingsHelper.THEME_MODE_DARK),
                appearance.copy(black = true),
                appearance.copy(postSizeAdjust = 1),
                appearance.copy(wallpaperColors = true),
            ).map { MainAction.ChangeAppearance(it) },
            taps,
        )
    }

    @Test
    @Config(sdk = [30])
    fun wallpaperColoursOnlyFromAndroid12() {
        show(state())
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("外观与字号").performClick()
        compose.onNodeWithText("主题").assertIsDisplayed()
        compose.onNodeWithText("使用壁纸颜色").assertDoesNotExist()
    }

    @Test
    fun anAddressOpensOnlyWhenTheAppCanOpenIt() {
        var current by mutableStateOf(state())
        compose.setContent { HiPdaTheme { MainScreen(current, SnackbarHostState()) { actions += it } } }
        compose.onNodeWithContentDescription("论坛列表").performClick()
        compose.onNodeWithText("打开站内地址").performClick()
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

}
