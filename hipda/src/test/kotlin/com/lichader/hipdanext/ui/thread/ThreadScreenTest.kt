package com.lichader.hipdanext.ui.thread

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.R
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.forum.thread.Poll
import com.lichader.hipdanext.forum.thread.PollOption
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.forum.thread.RunStyle
import com.lichader.hipdanext.ui.main.Appearance
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.ui.thread.ThreadScreenViewModel.LoadedPage
import com.lichader.hipdanext.ui.thread.ThreadScreenViewModel.PageLoad
import com.lichader.hipdanext.utils.HiUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The redesigned thread screen, drawn from a state, and what it asks for when the reader taps. */
@RunWith(AndroidJUnit4::class)
class ThreadScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val actions = mutableListOf<ThreadAction>()

    private fun post(pid: String, floor: Int, uid: String, author: String, vararg parts: Part) = Post(
        pid = pid, floor = floor, time = "发表于 2020-1-2 09:41", uid = uid, author = author, warned = false,
        status = null, signature = null, poll = null, parts = parts.toList(),
    )

    private fun show(
        posts: List<Post>,
        page: Int = 1,
        lastPage: Int = 3,
        warnings: ThreadScreenViewModel.WarningsText? = null,
        draft: Draft? = null,
        pollVote: List<Int> = emptyList(),
    ) {
        val state = ThreadScreenViewModel.UiState(
            tid = "100", title = "周末去哪里骑车？", fid = 2, page = page, lastPage = lastPage, pages = listOf(LoadedPage(page, posts)), warnings = warnings,
            draft = draft, pollVote = pollVote,
        )
        compose.setContent {
            HiPdaTheme {
                ThreadScreen(state, ThreadScreenExtras(forumName = "Discovery", starterUid = "1", ownUid = "2"), SnackbarHostState(), {}) {
                    actions += it
                }
            }
        }
    }

    @Test
    fun aPostShowsItsAuthorFloorAndText() {
        show(listOf(post("10", 1, "1", "骑行老张", Part.Text("  第一行", RunStyle()), Part.LineBreak, Part.Text("   第二行", RunStyle()))))
        compose.onNodeWithText("周末去哪里骑车？").assertIsDisplayed()
        compose.onNodeWithText("Discovery").assertIsDisplayed()
        compose.onNodeWithText("骑行老张").assertIsDisplayed()
        compose.onNodeWithText("楼主").assertIsDisplayed()
        compose.onNodeWithText("#1").assertIsDisplayed()
        compose.onNodeWithText("2020-1-2 09:41").assertIsDisplayed()
        compose.onNodeWithText("第一行\n第二行").assertIsDisplayed()
    }

    @Test
    fun theThreadOpensAtTheFloorTheReaderLeftAndTellsWhereTheyAre() {
        val posts = (51..100).map { post("$it", it, "2", "user_$it", Part.Text("第 $it 楼", RunStyle())) }
        val state = ThreadScreenViewModel.UiState(
            tid = "100", title = "长帖", page = 2, lastPage = 3, pages = listOf(LoadedPage(2, posts)), scrollTo = ThreadScreenViewModel.ScrollTarget.Floor(80),
        )
        val read = mutableListOf<Int>()
        compose.setContent {
            HiPdaTheme {
                ThreadScreen(state, ThreadScreenExtras(), SnackbarHostState(), {}, onReading = { top, _ -> read += top }) { actions += it }
            }
        }

        compose.onNodeWithText("第 80 楼").assertIsDisplayed()
        compose.runOnIdle { assertEquals(80, read.last()) }
    }

    @Test
    fun aLongQuoteIsFoldedUntilTheReaderUnfoldsIt() {
        val long = (1..10).joinToString("<br>") { "引用的第 $it 行" }
        show(
            listOf(
                post("11", 2, "2", "lichader", Part.Quote(long, "lichader 发表于 2020-1-2 09:40", "100", "10")),
                post("12", 3, "3", "mosquito", Part.Quote("短引用", "mosquito 发表于 2020-1-2 09:41", "100", "11")),
            ),
        )
        compose.onAllNodesWithContentDescription("展开引用").assertCountEquals(1)
        // By its action: in the test's small window the paging toolbar covers it.
        compose.onNodeWithContentDescription("展开引用").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithContentDescription("收起引用").assertExists()
        assertEquals("unfolding doesn't open the quoted post", emptyList<ThreadAction>(), actions)
    }

    @Test
    fun anUnfoldedQuoteCanStillBeFoldedAfterARotation() {
        val long = (1..10).joinToString("<br>") { "引用的第 $it 行" }
        val posts = listOf(post("11", 2, "2", "lichader", Part.Quote(long, "lichader 发表于 2020-1-2 09:40", "100", "10")))
        val state = ThreadScreenViewModel.UiState(tid = "100", title = "周末去哪里骑车？", page = 1, lastPage = 1, pages = listOf(LoadedPage(1, posts)))
        val restoration = StateRestorationTester(compose)
        restoration.setContent { HiPdaTheme { ThreadScreen(state, ThreadScreenExtras(), SnackbarHostState(), {}) { actions += it } } }
        compose.onNodeWithContentDescription("展开引用").performSemanticsAction(SemanticsActions.OnClick)

        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithContentDescription("收起引用").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithContentDescription("展开引用").assertExists()
    }

    @Test
    fun aQuoteShowsTheQuotedPost() {
        show(listOf(post("11", 2, "2", "lichader", Part.Quote("最舍不得的是<br><br><br>以前买的 App", "lichader 发表于 2020-1-2 09:40", "100", "10"))))
        compose.onNodeWithText("最舍不得的是\n\n以前买的 App").performClick()
        assertEquals(listOf(ThreadAction.PeekQuote("10", "100", from = "11")), actions)
    }

    /** Thread 100's floors 51 to 100 on page 2, with floor 80 at the top, and [peek] over them. */
    private fun showPeek(
        peek: () -> ThreadScreenViewModel.Peek?,
        read: MutableList<Int> = mutableListOf(),
        blocked: Set<String> = emptySet(),
    ) {
        val posts = (51..100).map { post("$it", it, "2", "user_$it", Part.Text("第 $it 楼", RunStyle())) }
        compose.setContent {
            HiPdaTheme {
                val state = ThreadScreenViewModel.UiState(
                    tid = "100", title = "长帖", page = 2, lastPage = 3, pages = listOf(LoadedPage(2, posts)), peek = peek(),
                    scrollTo = ThreadScreenViewModel.ScrollTarget.Floor(80), blocked = blocked,
                )
                ThreadScreen(state, ThreadScreenExtras(), SnackbarHostState(), {}, onReading = { top, _ -> read += top }) { actions += it }
            }
        }
    }

    @Test
    fun theQuotedPostShowsOverTheThreadAndGoesFurtherUp() {
        val quoted = post(
            "31", 31, "3", "绿皮怪兽",
            Part.Quote("有没有人试过两边系统互相迁移？", "骑行老张 发表于 2020-1-1 20:00", "100", "18"),
            Part.Text("我是照片和聊天记录分开迁的。", RunStyle()),
        )
        showPeek({ ThreadScreenViewModel.Peek("31", "100", "53", "31", post = quoted, page = 1) })
        compose.onNodeWithText("绿皮怪兽").assertIsDisplayed()
        compose.onNodeWithText("2020-1-2 09:41 · 第 1 页").assertIsDisplayed()
        compose.onNodeWithText("#31").assertIsDisplayed()
        compose.onNodeWithText("我是照片和聊天记录分开迁的。").assertIsDisplayed()

        compose.onNodeWithText("有没有人试过两边系统互相迁移？").performClick()
        assertEquals("its own quote goes further up", listOf(ThreadAction.PeekQuote("18", "100", from = null)), actions)
        actions.clear()

        compose.onNodeWithText("跳到这一楼").performClick()
        compose.waitForIdle()
        assertEquals(listOf(ThreadAction.JumpToPeek), actions)
    }

    @Test
    fun aBlacklistedUsersQuotedPostFoldsUntilTapped() {
        val quoted = post("31", 31, "3", "绿皮怪兽", Part.Text("原楼", RunStyle()))
        showPeek({ ThreadScreenViewModel.Peek("31", "100", "53", "31", post = quoted, page = 1) }, blocked = setOf("绿皮怪兽"))
        compose.onNodeWithText("原楼").assertDoesNotExist()
        compose.onNodeWithText("内容已折叠，点一下查看").performClick()
        compose.onNodeWithText("原楼").assertIsDisplayed()
    }

    @Test
    fun theQuotedPostsReplyIsToIt() {
        val quoted = post("31", 31, "3", "绿皮怪兽", Part.Text("原楼", RunStyle()))
        showPeek({ ThreadScreenViewModel.Peek("31", "100", "53", "31", post = quoted, page = 1) })
        compose.onNodeWithText("回复 #31").performClick()
        compose.waitForIdle()
        assertEquals(listOf(ThreadAction.ClosePeek, ThreadAction.ReplyTo(quoted)), actions)
    }

    @Test
    fun aQuotedPostThatFailedCanBeAskedForAgain() {
        showPeek({ ThreadScreenViewModel.Peek("31", "100", "53", "31", error = "请求超时") })
        compose.onNodeWithText("请求超时").assertIsDisplayed()
        compose.onNodeWithText("跳到这一楼").assertIsNotEnabled()
        compose.onNodeWithText("重试").performClick()
        assertEquals(listOf(ThreadAction.RetryPeek), actions)
    }

    @Test
    fun closingTheQuotedPostLeavesTheReaderWhereTheyWere() {
        var peek by mutableStateOf<ThreadScreenViewModel.Peek?>(null)
        val read = mutableListOf<Int>()
        showPeek({ peek }, read)
        compose.onNodeWithText("第 80 楼").assertIsDisplayed()

        peek = ThreadScreenViewModel.Peek("31", "100", "80", "31", post = post("31", 31, "3", "绿皮怪兽", Part.Text("原楼", RunStyle())), page = 1)
        compose.onNodeWithText("原楼").assertIsDisplayed()
        peek = null
        compose.onNodeWithText("原楼").assertDoesNotExist()
        compose.onNodeWithText("第 80 楼").assertIsDisplayed()
        compose.runOnIdle { assertEquals(80, read.last()) }
    }

    @Test
    fun whereTheReaderIsTheLatestReplyAndReplying() {
        show(listOf(post("10", 1, "1", "骑行老张", Part.Text("一", RunStyle()))))
        compose.onNodeWithContentDescription("第 1 页，第 1 楼，跳转").assertTextEquals("第 1 页 · #1")
        compose.onNodeWithContentDescription("跳到最新回复").performClick()
        compose.onNodeWithContentDescription("回复").performClick()
        compose.onNodeWithContentDescription("只看楼主").performClick()
        assertEquals(listOf(ThreadAction.Latest, ThreadAction.Reply, ThreadAction.AuthorOnly), actions)
        compose.onNodeWithContentDescription("下一页").assertDoesNotExist()
    }

    private fun draft(mode: Int, pid: String? = null, floor: Int = 0) =
        Draft(mode, 2, "100", pid, 1, floor, null, null, "", "没写完", null, emptyList())

    private val twoPosts = listOf(
        post("10", 1, "1", "骑行老张", Part.Text("一", RunStyle())),
        post("11", 2, "2", "lichader", Part.Text("二", RunStyle())),
    )

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun anUnsentReplyToAFloorTurnsTheReplyButtonIntoContinuingItAndTagsThatFloor() {
        show(twoPosts, draft = draft(PostHelper.MODE_REPLY_POST, pid = "11", floor = 2))
        compose.onNodeWithContentDescription("回复").assertDoesNotExist()
        val button = compose.onNodeWithContentDescription("继续写草稿：回复 #2").assertIsDisplayed()
        compose.onNodeWithText("继续写草稿", useUnmergedTree = true).assertIsDisplayed()
        assertTrue("inside the screen", button.getUnclippedBoundsInRoot().right <= 360.dp)
        // One tag, on floor 2's row, just before its floor.
        compose.onAllNodesWithText("草稿").assertCountEquals(1)
        val tag = compose.onNodeWithText("草稿").assertIsDisplayed().getUnclippedBoundsInRoot()
        val floor = compose.onNodeWithText("#2").getUnclippedBoundsInRoot()
        assertTrue("$tag on the row of $floor", tag.top < floor.bottom && floor.top < tag.bottom)
        assertTrue("$tag before $floor", tag.right <= floor.left)
        button.performClick()
        assertEquals(listOf(ThreadAction.ContinueDraft), actions)
    }

    @Test
    fun anUnsentQuoteSaysSo() {
        show(twoPosts, draft = draft(PostHelper.MODE_QUOTE_POST, pid = "10", floor = 1))
        compose.onNodeWithContentDescription("继续写草稿：引用 #1").assertExists()
    }

    @Test
    fun anUnsentReplyToTheThreadTagsNoFloor() {
        show(twoPosts, draft = draft(PostHelper.MODE_REPLY_THREAD))
        compose.onNodeWithContentDescription("继续写草稿：回复楼主").assertExists()
        compose.onNodeWithText("草稿").assertDoesNotExist()
    }

    @Test
    fun anUnsentReplyToAFloorNotLoadedTagsNoFloor() {
        show(twoPosts, draft = draft(PostHelper.MODE_REPLY_POST, pid = "99", floor = 52))
        compose.onNodeWithContentDescription("继续写草稿：回复 #52").assertExists()
        compose.onNodeWithText("草稿").assertDoesNotExist()
    }

    /** The four controls are all inside the screen, apart, and the reply button has its size */
    private fun assertFloatingRowFits(widthDp: Int) {
        show(listOf(post("10", 123, "1", "骑行老张", Part.Text("一", RunStyle()))), page = 12, lastPage = 13)
        val page = compose.onNodeWithContentDescription("第 12 页，第 123 楼，跳转").assertIsDisplayed().getUnclippedBoundsInRoot()
        val earliest = compose.onNodeWithContentDescription("跳到第一楼").assertIsDisplayed().getUnclippedBoundsInRoot()
        val latest = compose.onNodeWithContentDescription("跳到最新回复").assertIsDisplayed().getUnclippedBoundsInRoot()
        val reply = compose.onNodeWithContentDescription("回复").assertIsDisplayed().getUnclippedBoundsInRoot()
        val row = listOf(page, earliest, latest, reply)
        for ((a, b) in row.zipWithNext()) assertTrue("$a overlaps $b", a.right <= b.left)
        assertTrue("page button at the left: ${page.left}", page.left == 16.dp)
        assertTrue("fits $widthDp dp: ${reply.right}", reply.right <= widthDp.dp)
        assertEquals("reply button width", 56.dp, reply.width)
        assertEquals("reply button height", 56.dp, reply.height)
        // The labels don't wrap: the buttons stay one line high.
        assertTrue("最早 on one line: ${earliest.height}", earliest.height <= 48.dp)
        assertTrue("page on one line: ${page.height}", page.height <= 48.dp)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun theFloatingRowFitsOnANarrowPhone() = assertFloatingRowFits(360)

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun theFloatingRowFitsOnAWiderPhone() = assertFloatingRowFits(411)

    @Test
    @Config(qualifiers = "w360dp-h640dp", fontScale = 1.5f)
    fun theFloatingRowFitsOnANarrowPhoneAtLargeText() = assertFloatingRowFits(360)

    @Test
    @Config(qualifiers = "w360dp-h640dp", fontScale = 2.0f)
    fun theFloatingRowFitsOnANarrowPhoneAtDoubleText() = assertFloatingRowFits(360)

    @Test
    @Config(qualifiers = "w411dp-h891dp", fontScale = 2.0f)
    fun theFloatingRowFitsOnAWiderPhoneAtDoubleText() = assertFloatingRowFits(411)

    /** The floating row in [width] dp, with a page button 120 dp wide, a group of 141 dp, or 89 dp as icons, and a reply button. */
    private fun showRow(width: Int) {
        compose.setContent {
            Box(Modifier.width(width.dp)) {
                FloatingRow(
                    expanded = true,
                    page = { Box(Modifier.size(120.dp, 48.dp).testTag("page")) },
                    group = { iconOnly -> Box(Modifier.size(if (iconOnly) 89.dp else 141.dp, 48.dp).testTag(if (iconOnly) "icons" else "labels")) },
                    reply = { Box(Modifier.size(56.dp).testTag("reply")) },
                )
            }
        }
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    @Test
    @Config(qualifiers = "w480dp-h800dp")
    fun theFloatingRowKeepsTheLabelsWhenTheyFit() {
        showRow(400)
        assertEquals(0.dp, bounds("page").left)
        assertEquals(400.dp, bounds("reply").right)
        assertEquals(141.dp, bounds("labels").width)
        assertEquals("beside the reply button", bounds("reply").left - 8.dp, bounds("labels").right)
        compose.onNodeWithTag("icons").assertDoesNotExist()
    }

    @Test
    fun theFloatingRowShowsIconsOnlyWhenTheLabelsDontFit() {
        showRow(300)
        compose.onNodeWithTag("labels").assertDoesNotExist()
        assertEquals(89.dp, bounds("icons").width)
        assertEquals(120.dp, bounds("page").width)
        assertEquals(56.dp, bounds("reply").width)
        assertTrue(bounds("page").right <= bounds("icons").left)
        assertTrue(bounds("icons").right <= bounds("reply").left)
    }

    @Test
    fun aFoldingRowKeepsItsIconsUntilItIsGone() {
        var expanded by mutableStateOf(true)
        compose.setContent {
            Box(Modifier.width(300.dp)) {
                FloatingRow(
                    expanded = expanded,
                    page = { Box(Modifier.size(120.dp, 48.dp).testTag("page")) },
                    group = { iconOnly -> Box(Modifier.size(if (iconOnly) 89.dp else 141.dp, 48.dp).testTag(if (iconOnly) "icons" else "labels")) },
                    reply = { Box(Modifier.size(56.dp).testTag("reply")) },
                )
            }
        }
        compose.onNodeWithTag("icons").assertExists()
        compose.mainClock.autoAdvance = false
        expanded = false
        repeat(5) {
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithTag("labels").assertDoesNotExist()
        }
    }

    @Test
    fun scrollingDownSlowlyFoldsTheToolbar() {
        show((1..30).map { post("$it", it, "2", "user_$it", Part.Text("第 $it 楼", RunStyle())) })
        compose.onNodeWithContentDescription("跳到第一楼").assertExists()
        compose.mainClock.autoAdvance = false
        val list = compose.onNode(hasScrollToIndexAction())
        list.performTouchInput { down(center) }
        // A few pixels a frame, as a slow finger or a fast screen moves it.
        repeat(10) {
            list.performTouchInput { moveBy(Offset(0f, -5f)) }
            compose.mainClock.advanceTimeByFrame()
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithContentDescription("跳到第一楼").assertDoesNotExist()
        list.performTouchInput { up() }
    }

    @Test
    fun theFloatingRowCutsThePageButtonShortWhenIconsDontFitEither() {
        showRow(250)
        assertEquals(89.dp, bounds("icons").width)
        assertEquals(56.dp, bounds("reply").width)
        assertEquals(250.dp, bounds("reply").right)
        // 250 - 56 - 89, less two gaps of 8
        assertEquals(89.dp, bounds("page").width)
        assertTrue(bounds("page").right <= bounds("icons").left)
    }

    @Test
    fun theEarliestButtonGoesToPageOne() {
        show(listOf(post("10", 1, "1", "骑行老张", Part.Text("一", RunStyle()))), page = 2)
        compose.onNodeWithContentDescription("跳到第一楼").performClick()
        compose.onNodeWithContentDescription("跳到最新回复").performClick()
        assertEquals(listOf(ThreadAction.GoTo(1), ThreadAction.Latest), actions)
    }

    /** Thread with its last page, 3, loaded: the end of the thread. */
    private fun showEnd(checked: ThreadScreenViewModel.Check?, checking: Boolean = false) {
        val posts = (5..6).map { post("$it", it, "2", "user_$it", Part.Text("第 $it 楼", RunStyle())) }
        val state = ThreadScreenViewModel.UiState(
            tid = "100", title = "到底了", page = 3, lastPage = 3, pages = listOf(LoadedPage(3, posts)), checked = checked, checking = checking,
        )
        compose.setContent {
            HiPdaTheme { ThreadScreen(state, ThreadScreenExtras(), SnackbarHostState(), {}) { actions += it } }
        }
        // The title, page 3's divider, its two posts, then the end.
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(4)
    }

    @Test
    fun atTheEndTheThreadSaysItIsTheLatestAndChecksOnlyWhenTapped() {
        val time = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 11); set(java.util.Calendar.MINUTE, 32) }.timeInMillis
        showEnd(ThreadScreenViewModel.Check(time, 0))
        compose.onNodeWithText("没有新回复 · 11:32 检查过").assertIsDisplayed()
        compose.onNodeWithText("已经是最新回复").assertDoesNotExist()
        compose.onNodeWithText("继续往上拉也可以检查").assertDoesNotExist()
        compose.runOnIdle { assertEquals("nothing is asked by itself", emptyList<ThreadAction>(), actions) }

        compose.onNodeWithText("检查").performClick()
        compose.runOnIdle { assertEquals(listOf(ThreadAction.CheckNew), actions) }
    }

    @Test
    fun atTheEndTheShortcutOnlyGoesToTheEarliest() {
        showEnd(null)
        compose.onNodeWithContentDescription("跳到第一楼").assertIsDisplayed()
        compose.onNodeWithContentDescription("跳到最新回复").assertDoesNotExist()
    }

    @Test
    fun aCheckOnItsWaySaysSoAndTakesNoSecondTap() {
        showEnd(ThreadScreenViewModel.Check(0, 0), checking = true)
        compose.onNodeWithText("正在检查…").assertIsDisplayed()
        compose.onNodeWithText("检查").assertDoesNotExist()
    }

    @Test
    fun newRepliesACheckFoundAreCounted() {
        val time = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 9); set(java.util.Calendar.MINUTE, 5) }.timeInMillis
        showEnd(ThreadScreenViewModel.Check(time, 3))
        compose.onNodeWithText("新增 3 条 · 09:05 检查过").assertIsDisplayed()
    }

    @Test
    fun aFailedCheckSaysSoWithRetry() {
        val time = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 11); set(java.util.Calendar.MINUTE, 45) }.timeInMillis
        showEnd(ThreadScreenViewModel.Check(time, 0, failed = true))
        compose.onNodeWithText("没查到，网络出错 · 11:45").assertIsDisplayed()
        compose.runOnIdle { assertEquals("no retry by itself", emptyList<ThreadAction>(), actions) }
        compose.onNodeWithText("重试").performClick()
        compose.runOnIdle { assertEquals(listOf(ThreadAction.CheckNew), actions) }
    }

    @Test
    fun pullingOnPastTheEndChecksOncePerPull() {
        showEnd(ThreadScreenViewModel.Check(0, 0))
        val list = compose.onNode(hasScrollToIndexAction())
        list.performTouchInput { swipeUp(startY = bottom - 10f, endY = top + 10f, durationMillis = 600) }
        compose.runOnIdle { assertEquals(listOf(ThreadAction.CheckNew), actions) }
        list.performTouchInput { swipeUp(startY = bottom - 10f, endY = top + 10f, durationMillis = 600) }
        compose.runOnIdle { assertEquals(listOf(ThreadAction.CheckNew, ThreadAction.CheckNew), actions) }
    }

    @Test
    fun beforeTheEndThereIsNoCheck() {
        show(listOf(post("10", 1, "1", "骑行老张", Part.Text("一", RunStyle()))), page = 1, lastPage = 3)
        compose.onNodeWithText("没有新回复").assertDoesNotExist()
        compose.onNodeWithContentDescription("跳到最新回复").assertIsDisplayed()
    }

    @Test
    fun anotherDaysCheckTellsItsDate() {
        val day = 24 * 60 * 60 * 1000L
        val now = java.util.Calendar.getInstance().apply { set(2026, 11, 10, 11, 32) }.timeInMillis
        assertEquals("11:32", checkedTime(now, now))
        assertEquals("12-9 11:32", checkedTime(now - day, now))
    }

    private fun showFailed(state: ThreadScreenViewModel.UiState) {
        compose.setContent {
            HiPdaTheme { ThreadScreen(state, ThreadScreenExtras(), SnackbarHostState(), {}) { actions += it } }
        }
    }

    @Test
    fun aForumThatCantBeOpenedSaysWhyWithRetryAndClearingTheCache() {
        showFailed(ThreadScreenViewModel.UiState(tid = "100", error = "错误代码 (502)", down = "论坛服务器返回 502，通常过一会儿就好。"))
        compose.onNodeWithText("论坛暂时打不开").assertIsDisplayed()
        compose.onNodeWithText("论坛服务器返回 502，通常过一会儿就好。").assertIsDisplayed()
        compose.runOnIdle { assertEquals("nothing asked by itself", emptyList<ThreadAction>(), actions) }
        compose.onNodeWithText("重试").performClick()
        compose.onNodeWithText("清除网络缓存后重试").performClick()
        compose.runOnIdle { assertEquals(listOf(ThreadAction.Retry, ThreadAction.ClearCacheAndRetry), actions) }
    }

    @Test
    fun anotherFailureOffersOnlyRetry() {
        showFailed(ThreadScreenViewModel.UiState(tid = "100", error = "页面加载失败"))
        compose.onNodeWithText("加载失败").assertIsDisplayed()
        compose.onNodeWithText("页面加载失败").assertIsDisplayed()
        compose.onNodeWithText("清除网络缓存后重试").assertDoesNotExist()
        compose.onNodeWithText("重试").performClick()
        compose.runOnIdle { assertEquals(listOf(ThreadAction.Retry), actions) }
    }

    @Test
    fun theJumpSheetHasEarliestAndLatest() {
        show(listOf(post("10", 1, "1", "骑行老张", Part.Text("一", RunStyle()))), page = 2)
        compose.onNodeWithContentDescription("第 2 页，第 1 楼，跳转").performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); compose.onAllNodesWithText("最早").fetchSemanticsNodes().size == 2 }
        compose.onAllNodesWithContentDescription("跳到第一楼").assertCountEquals(2)
        compose.onAllNodesWithText("最早")[1].performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); actions.isNotEmpty() }
        assertEquals(listOf(ThreadAction.GoTo(1)), actions)
    }

    @Test
    fun aJumpHappensOnceHoweverQuicklyItIsTappedAgain() {
        show(listOf(post("10", 1, "1", "骑行老张", Part.Text("一", RunStyle()))), page = 2)
        compose.onNodeWithContentDescription("第 2 页，第 1 楼，跳转").performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); compose.onAllNodesWithContentDescription("第 3 页").fetchSemanticsNodes().isNotEmpty() }
        compose.mainClock.autoAdvance = false
        val page = compose.onNodeWithContentDescription("第 3 页")
        page.performSemanticsAction(SemanticsActions.OnClick)
        // Tapped again while the sheet slides away.
        compose.mainClock.advanceTimeByFrame()
        page.performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf(ThreadAction.GoTo(3)), actions)
    }

    @Test
    fun anAttachmentDownloadsAndASmileyIsTheAppsEmoji() {
        show(
            listOf(
                post(
                    "10", 1, "1", "骑行老张",
                    Part.Text("好", RunStyle()),
                    Part.Smiley("https://www.4d4y.com/forum/images/smilies/default/smile.gif"),
                    Part.Attachment("https://www.4d4y.com/forum/attachment.php?aid=1", "说明书.pdf", "(1.2 MB)"),
                ),
            ),
        )
        compose.onNodeWithText("(1.2 MB)").assertIsDisplayed()
        compose.onNodeWithText("说明书.pdf").performClick()
        assertEquals(listOf(ThreadAction.Tap(PostTap.Attachment("https://www.4d4y.com/forum/attachment.php?aid=1", "说明书.pdf"))), actions)

        assertEquals(R.drawable.default_smile, smileyRes("https://www.4d4y.com/forum/images/smilies/default/smile.gif"))
        assertEquals(0, smileyRes("https://example.invalid/smile.gif"))
    }

    // A phone's screen, so the poll fits above the floating toolbar.
    private companion object {
        const val PHONE = "w411dp-h891dp"
    }

    private fun pollPost(poll: Poll) = post("10", 1, "1", "绿皮怪兽", Part.Text("大家用什么系统？", RunStyle())).copy(poll = poll)

    /** The 投票 button, not the card's heading. */
    private val voteButton = hasText("投票") and hasClickAction()

    private fun poll(
        options: List<PollOption>,
        multiple: Boolean = false,
        maxAnswer: Int? = null,
        timeLeft: String? = null,
        ended: Boolean = false,
        public: Boolean = false,
    ) = Poll("abc", multiple, maxAnswer, voters = 146, timeLeft = timeLeft, ended = ended, options = options, public = public)

    @Test
    @Config(qualifiers = PHONE)
    fun aSingleChoiceVoteWithTheResultsShown() {
        val options = listOf(PollOption("1", "Android", 91, 58.33f), PollOption("2", "iOS", 55, 35.26f))
        show(listOf(pollPost(poll(options, timeLeft = "3 天4 小时10 分钟"))))
        compose.onNodeWithText("单选 · 还剩 3 天 · 146 人已投").assertIsDisplayed()
        compose.onNodeWithText("91 票 · 58%").assertIsDisplayed()
        compose.onNodeWithText("投票后才能看结果").assertDoesNotExist()
        compose.onNode(voteButton).assertIsNotEnabled()
        compose.onNodeWithText("Android").performClick()
        compose.onNodeWithText("iOS").performClick()
        compose.onNode(voteButton).performClick()
        assertEquals("one choice: the last tapped", listOf(ThreadAction.Vote(listOf("2"))), actions)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aMultipleChoiceVoteBeforeTheResultsUpToItsMaximum() {
        show(listOf(pollPost(poll(listOf(PollOption("1", "甲"), PollOption("2", "乙"), PollOption("3", "丙")), multiple = true, maxAnswer = 2, public = true))))
        compose.onNodeWithText("多选 · 最多选 2 项 · 公开投票 · 146 人已投").assertIsDisplayed()
        compose.onNodeWithText("投票后才能看结果").assertIsDisplayed()
        listOf("甲", "乙", "丙").forEach { compose.onNodeWithText(it).performClick() }
        compose.onNode(voteButton).performClick()
        assertEquals(listOf(ThreadAction.Vote(listOf("1", "2"))), actions)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun anEndedPollShowsResultsAndTheChoiceMadeHere() {
        val options = listOf(PollOption(null, "Android", 91, 58.33f), PollOption(null, "iOS", 55, 35.26f))
        // Once it can't be voted in, that it is public no longer needs saying.
        show(listOf(pollPost(poll(options, ended = true, public = true))), pollVote = listOf(1))
        compose.onNodeWithText("单选 · 已结束 · 146 人已投").assertIsDisplayed()
        compose.onNodeWithText("55 票 · 35%").assertIsDisplayed()
        compose.onNodeWithText("你投了“iOS”").assertIsDisplayed()
        compose.onNodeWithContentDescription("你投的").assertIsDisplayed()
        compose.onNode(voteButton).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aVoteCastElsewhereIsNotMarked() {
        show(listOf(pollPost(poll(listOf(PollOption(null, "Android", 91, 58.33f))))))
        compose.onNodeWithText("单选 · 146 人已投").assertIsDisplayed()
        compose.onNodeWithText("91 票 · 58%").assertIsDisplayed()
        compose.onNodeWithText("你投了", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("你投的").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = PHONE)
    fun anotherUsersPostCanBeRepliedToButNotEdited() {
        val post = post("10", 1, "1", "骑行老张", Part.Text("一", RunStyle()))
        show(listOf(post))
        compose.onNodeWithText("一").performTouchInput { longClick() }
        compose.onNodeWithText("#1 · 骑行老张").assertIsDisplayed()
        compose.onNodeWithText("编辑").assertDoesNotExist()
        compose.onNodeWithText("回复").performClick()
        compose.onNodeWithText("骑行老张").performClick()
        assertEquals(listOf(ThreadAction.ReplyTo(post), ThreadAction.UserInfo("1", "骑行老张")), actions)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onlyAnotherUsersPostCanBeReported() {
        val others = post("10", 1, "1", "骑行老张", Part.Text("一", RunStyle()))
        val own = post("11", 2, "2", "lichader", Part.Text("二", RunStyle()))
        show(listOf(others, own))
        compose.onNodeWithText("二").performTouchInput { longClick() }
        compose.onNodeWithText("编辑").assertIsDisplayed()
        compose.onNodeWithText("举报").assertDoesNotExist()
        compose.runOnIdle { assertEquals(emptyList<ThreadAction>(), actions) }
    }

    @Test
    @Config(qualifiers = PHONE)
    fun reportingAnotherUsersPostAsksForIt() {
        val post = post("10", 1, "1", "骑行老张", Part.Text("一", RunStyle()))
        show(listOf(post))
        compose.onNodeWithText("一").performTouchInput { longClick() }
        compose.onNodeWithText("举报").performClick()
        // The sheet slides away first.
        compose.waitForIdle()
        assertEquals(listOf(ThreadAction.Report(post)), actions)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun anotherUsersPostsAloneAndBlockingThemBelowALine() {
        val post = post("12", 3, "3", "mosquito", Part.Text("三", RunStyle()))
        show(listOf(post))
        compose.onNodeWithText("三").performTouchInput { longClick() }
        compose.onNodeWithText("只显示这位作者在这个帖子里的回复").assertIsDisplayed()
        compose.onNodeWithText("加入黑名单，之后可以在黑名单里移出").assertIsDisplayed()
        // 屏蔽 and 举报 come last, below the others.
        assertTrue(
            compose.onNodeWithText("屏蔽 mosquito").getUnclippedBoundsInRoot().top >
                compose.onNodeWithText("复制文字").getUnclippedBoundsInRoot().top,
        )
        compose.onNodeWithText("只看 mosquito").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("三").performTouchInput { longClick() }
        compose.onNodeWithText("屏蔽 mosquito").performClick()
        compose.waitForIdle()
        assertEquals(listOf(ThreadAction.ShowOnly(post), ThreadAction.Block(post)), actions)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun theUserCannotBlockThemselves() {
        show(listOf(post("11", 2, "2", "lichader", Part.Text("二", RunStyle()))))
        compose.onNodeWithText("二").performTouchInput { longClick() }
        compose.onNodeWithText("只看 lichader").assertIsDisplayed()
        compose.onNodeWithText("屏蔽 lichader").assertDoesNotExist()
    }

    @Test
    fun theTitleSaysWhoseOnlyPostsShow() {
        // The forum numbers one author's posts from 1.
        val posts = listOf(post("12", 1, "3", "mosquito", Part.Text("三", RunStyle())))
        var state by mutableStateOf(
            ThreadScreenViewModel.UiState(
                tid = "100", title = "标题", page = 1, lastPage = 1, pages = listOf(LoadedPage(1, posts)), authorOnly = "3", authorOnlyName = "mosquito",
            ),
        )
        compose.setContent {
            HiPdaTheme { ThreadScreen(state, ThreadScreenExtras(starterUid = "1"), SnackbarHostState(), {}) { actions += it } }
        }
        compose.onNodeWithText("只看 mosquito").assertIsDisplayed()
        compose.onNodeWithText("楼主").assertDoesNotExist() // Their first post isn't the starter's.
        state = state.copy(authorOnly = "1", authorOnlyName = null)
        compose.onNodeWithText("只看楼主").assertIsDisplayed()
    }

    @Test
    fun aScreenReaderOpensAPostsActions() {
        show(listOf(post("10", 1, "1", "骑行老张", Part.Text("一", RunStyle()))))
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).performSemanticsAction(SemanticsActions.OnLongClick)
        compose.onNodeWithText("引用").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = PHONE)
    fun theUsersOwnPostIsDeletedOnlyOnceConfirmed() {
        val post = post("11", 2, "2", "lichader", Part.Text("二", RunStyle()))
        show(listOf(post))
        compose.onNodeWithText("二").performTouchInput { longClick() }
        compose.onNodeWithText("编辑").assertIsDisplayed()
        compose.onNodeWithText("快速删除").performClick()
        assertEquals(emptyList<ThreadAction>(), actions)
        compose.onNodeWithText("删除").performClick()
        assertEquals(listOf(ThreadAction.Delete(post)), actions)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aPostsActionHappensOnceHoweverQuicklyItIsTappedAgain() {
        val post = post("12", 3, "3", "mosquito", Part.Text("三", RunStyle()))
        show(listOf(post))
        compose.onNodeWithText("三").performTouchInput { longClick() }
        compose.onNodeWithText("引用").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        val quote = compose.onNode(hasText("引用") and hasClickAction())
        quote.performSemanticsAction(SemanticsActions.OnClick)
        // Tapped again while the sheet slides away.
        compose.mainClock.advanceTimeByFrame()
        quote.performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(listOf(ThreadAction.Quote(post)), actions)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aWarnedPostShowsTheWarnings() {
        show(listOf(post("12", 3, "3", "mosquito", Part.Text("三", RunStyle())).copy(warned = true)))
        compose.onNodeWithText("#3").assertTextEquals("#3").performClick()
        assertEquals(listOf(ThreadAction.Warnings("3")), actions)
    }

    @Test
    fun theWarningsDialogCloses() {
        show(listOf(post("12", 3, "3", "mosquito")), warnings = ThreadScreenViewModel.WarningsText("mosquito 的警告记录", "第一次警告\n"))
        compose.onNodeWithText("mosquito 的警告记录").assertIsDisplayed()
        compose.onNodeWithText("关闭").performClick()
        assertEquals(listOf(ThreadAction.CloseWarnings), actions)
    }

    @Test
    fun aPostsWordsAsPlainText() {
        val parts = listOf(
            Part.Text("  看图 ", RunStyle()), Part.Link("链接", "https://example.invalid", false), Part.LineBreak,
            Part.Quote("引用的话", "someone", "100", "9"), Part.AttachedImage("https://img.invalid/1.jpg", 1, ""),
            Part.LineBreak, Part.LineBreak, Part.LineBreak, Part.Text("完", RunStyle()),
        )
        assertEquals("看图 链接\n[图片]\n\n完", postText(parts))
    }

    @Test
    fun theThreadMenuSaysWhetherTheThreadIsSaved() {
        val state = ThreadScreenViewModel.UiState(tid = "100", title = "标题", page = 1, lastPage = 1, pages = listOf(LoadedPage(1, listOf(post("10", 1, "1", "a")))))
        compose.setContent {
            HiPdaTheme {
                ThreadScreen(state, ThreadScreenExtras(), SnackbarHostState(), {}, SavedState(favorite = true, attention = false)) { actions += it }
            }
        }
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("添加关注").assertIsDisplayed()
        compose.onNodeWithText("取消收藏").performClick()
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("复制帖子地址").performClick()
        assertEquals(listOf(ThreadAction.ToggleFavorite, ThreadAction.CopyAddress), actions)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun theReadingSettingsChangeFromTheThread() {
        val state = ThreadScreenViewModel.UiState(tid = "100", title = "标题", page = 1, lastPage = 1, pages = listOf(LoadedPage(1, listOf(post("10", 1, "1", "a")))))
        compose.setContent {
            HiPdaTheme {
                ThreadScreen(state, ThreadScreenExtras(appearance = Appearance(black = true)), SnackbarHostState(), {}) { actions += it }
            }
        }
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("外观与字号").performClick()
        // The sheet opens once the fonts on the phone, read off the main thread, are known.
        compose.waitUntil(5_000) { compose.onAllNodesWithText("系统默认").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("自定义").performScrollTo().performClick()
        assertEquals(listOf(ThreadAction.ChangeAppearance(Appearance(black = true, fontScale = 100))), actions)
    }

    @Test
    fun aBlacklistedUsersPostIsHidden() {
        val state = ThreadScreenViewModel.UiState(
            tid = "100", title = "标题", page = 1, lastPage = 1,
            pages = listOf(
                LoadedPage(1, listOf(post("10", 1, "1", "骑行老张", Part.Text("一", RunStyle())), post("12", 2, "3", "mosquito", Part.Text("三", RunStyle())))),
            ),
            blocked = setOf("mosquito"),
            foldBlocked = false,
        )
        compose.setContent {
            HiPdaTheme {
                ThreadScreen(state, ThreadScreenExtras(), SnackbarHostState(), {}) { actions += it }
            }
        }
        compose.onNodeWithText("一").assertIsDisplayed()
        compose.onNodeWithText("黑名单用户的帖子已隐藏").assertDoesNotExist()
        compose.onNodeWithText("#2").assertDoesNotExist()
        compose.onNodeWithText("mosquito").assertDoesNotExist()
        compose.onNodeWithText("三").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aBlacklistedUsersPostFoldsToOneRowThatOpens() {
        val blocked = post("12", 2, "3", "mosquito", Part.Text("三", RunStyle()))
        val state = ThreadScreenViewModel.UiState(
            tid = "100", title = "标题", page = 1, lastPage = 1,
            pages = listOf(LoadedPage(1, listOf(post("10", 1, "1", "骑行老张", Part.Text("一", RunStyle())), blocked))),
            blocked = setOf("mosquito"),
        )
        compose.setContent { HiPdaTheme { ThreadScreen(state, ThreadScreenExtras(), SnackbarHostState(), {}) { actions += it } } }
        compose.onNodeWithText("#2 · 已屏蔽的用户").assertIsDisplayed()
        compose.onNodeWithText("三").assertDoesNotExist()
        compose.onNodeWithText("展开").performClick()
        compose.onNodeWithText("三").assertIsDisplayed()
        compose.onNodeWithText("已屏蔽").assertIsDisplayed()
        compose.onNodeWithText("移出黑名单").performClick()
        assertEquals(listOf(ThreadAction.Unblock(blocked)), actions)
        compose.onNodeWithText("收起").performClick()
        compose.onNodeWithText("三").assertDoesNotExist()
        compose.onNodeWithText("#2 · 已屏蔽的用户").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aQuoteOfABlacklistedUsersPostFoldsUntilTapped() {
        val quoting = post(
            "14", 3, "1", "骑行老张",
            Part.Quote("被屏蔽的人说的话", "mosquito 发表于 2020-1-2 09:41", "100", "12"), Part.Text("我的回复", RunStyle()),
        )
        val state = ThreadScreenViewModel.UiState(
            tid = "100", title = "标题", page = 1, lastPage = 1,
            pages = listOf(LoadedPage(1, listOf(post("12", 2, "3", "mosquito", Part.Text("三", RunStyle())), quoting))),
            blocked = setOf("mosquito"),
        )
        compose.setContent { HiPdaTheme { ThreadScreen(state, ThreadScreenExtras(), SnackbarHostState(), {}) { actions += it } } }
        compose.onNodeWithText("我的回复").assertIsDisplayed()
        compose.onNodeWithText("被屏蔽的人说的话").assertDoesNotExist()
        // The quoted floor's own row and the quote say the same floor.
        compose.onAllNodesWithText("#2 · 已屏蔽的用户").assertCountEquals(2)
        compose.onNodeWithText("内容已折叠，点一下查看").performClick()
        compose.onNodeWithText("被屏蔽的人说的话").assertIsDisplayed()
        assertEquals("opening it opens no other post", emptyList<ThreadAction>(), actions)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun partOfAPostsWordsCanBeSelected() {
        show(listOf(post("10", 1, "1", "骑行老张", Part.Text("要复制的一句话", RunStyle()))))
        compose.onNodeWithText("要复制的一句话").performTouchInput { longClick() }
        compose.onNodeWithText("选择文字").performClick()
        compose.onAllNodesWithText("要复制的一句话").assertCountEquals(2)
        compose.onNodeWithText("关闭").performClick()
        compose.onAllNodesWithText("要复制的一句话").assertCountEquals(1)
        assertEquals(emptyList<ThreadAction>(), actions)
    }

    @Test
    fun aSmallPictureStaysSmall() {
        assertEquals("an icon", 48, pictureWidth(48, 1000))
        assertEquals("wider than half the column", 1000, pictureWidth(600, 1000))
        assertEquals("not loaded yet", 1000, pictureWidth(0, 1000))
        assertEquals("its own proportions", 750, pictureHeight(1000, IntSize(400, 300), 200))
        assertEquals("not loaded yet", 200, pictureHeight(1000, null, 200))
        assertEquals("not taller than a layout can measure", 32_000, pictureHeight(1000, IntSize(10, 100_000), 200))
    }

    @Test
    fun theLeastRecentlyUsedPictureSizesAreForgotten() {
        val url = { i: Int -> "https://img.invalid/sizes/$i.jpg" }
        PictureSizes[url(0)] = IntSize(10, 10)
        PictureSizes[url(1)] = IntSize(11, 11)
        // Read again, so it is used more recently than the one before.
        PictureSizes[url(0)]
        // As many more as are kept, but one.
        for (i in 2..2000) PictureSizes[url(i)] = IntSize(i, i)

        assertEquals("used recently", IntSize(10, 10), PictureSizes[url(0)])
        assertEquals("the others are kept", IntSize(2, 2), PictureSizes[url(2)])
        assertEquals("the least recently used", null, PictureSizes[url(1)])
    }

    /** A post of words, a picture from [url], then more words, each as [lines] lines. */
    private fun pictured(floor: Int, url: String, lines: Int = 1) = post(
        "$floor", floor, "2", "user_$floor",
        Part.Text("第 $floor 楼", RunStyle()), Part.ExternalImage(url),
        *(1..lines).flatMap { listOf(Part.Text("第 $floor 楼第 $it 行", RunStyle()), Part.LineBreak) }.toTypedArray(),
    )

    /** Posts 1 to 20, the first with a picture from [url] and [lines] lines below it. */
    private fun showPictured(url: String, lines: Int = 1) {
        val posts = listOf(pictured(1, url, lines)) + (2..20).map { post("$it", it, "2", "user_$it", Part.Text("第 $it 楼", RunStyle())) }
        showPages(ThreadScreenViewModel.UiState(tid = "100", title = "标题", page = 1, lastPage = 1, pages = listOf(LoadedPage(1, posts))))
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aPictureKeepsItsPlaceBeforeItLoads() {
        val url = "https://img.invalid/keeps-its-place.jpg"
        showPictured(url)
        val above = compose.onNodeWithText("第 1 楼").getUnclippedBoundsInRoot().bottom
        val below = { compose.onNodeWithText("第 1 楼第 1 行", substring = true).getUnclippedBoundsInRoot().top }
        val placeholder = below() - above
        assertTrue("a placeholder 200 high, $placeholder", placeholder >= 200.dp)

        // Loaded, or loaded before: a 40 × 100 picture shows 40 × 100 dp.
        compose.runOnIdle { PictureSizes[url] = IntSize(40, 100) }
        assertEquals("100 in place of 200", (placeholder - 100.dp).value, (below() - above).value, 1f)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aPictureLoadingAboveThePostAtTheTopDoesNotMoveIt() {
        val url = "https://img.invalid/above-the-top-post.jpg"
        showPictured(url)
        // The title, then posts 1 to 20: post 3 at the top, the picture's post above the screen.
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
        val top = compose.onNodeWithText("第 3 楼").getUnclippedBoundsInRoot().top

        compose.runOnIdle { PictureSizes[url] = IntSize(400, 4_000) }
        assertEquals(top, compose.onNodeWithText("第 3 楼").getUnclippedBoundsInRoot().top)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aPictureLoadingAboveTheScreenInThePostAtTheTopDoesNotMoveWhatTheReaderSees() {
        val url = "https://img.invalid/in-the-top-post.jpg"
        showPictured(url, lines = 20)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        // A slow drag up, so the picture goes above the screen and the words below it stay in view.
        compose.onNode(hasScrollToIndexAction()).performTouchInput {
            swipe(Offset(centerX, bottom - 50f), Offset(centerX, bottom - 50f - 400.dp.toPx()), durationMillis = 2_000)
        }
        // The words above the picture are above the window, and so is the picture.
        assertTrue(compose.onNodeWithText("第 1 楼").getUnclippedBoundsInRoot().bottom < 0.dp)
        val words = { compose.onNodeWithText("第 1 楼第 1 行", substring = true).getUnclippedBoundsInRoot().top }
        val before = words()

        compose.runOnIdle { PictureSizes[url] = IntSize(400, 1_200) }
        assertEquals("the words below it stay where they are", before.value, words().value, 1f)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aPictureLoadingAboveTheScreenDuringADragNeitherCrashesNorMovesWhatTheReaderSees() {
        val url = "https://img.invalid/during-a-drag.jpg"
        showPictured(url, lines = 20)
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(1)
        list.performTouchInput {
            swipe(Offset(centerX, bottom - 50f), Offset(centerX, bottom - 50f - 400.dp.toPx()), durationMillis = 2_000)
        }
        val next = { compose.onNodeWithText("第 2 楼").getUnclippedBoundsInRoot().top }
        // The reader puts a finger down and starts dragging.
        list.performTouchInput {
            down(center)
            moveBy(Offset(0f, -100f))
        }
        val before = next()

        // The picture loads, and before the next frame recomposes it the finger moves on: the list measures the
        // post, picture resized, in the middle of the drag's scroll.
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { PictureSizes[url] = IntSize(400, 1_200) }
        list.performTouchInput { moveBy(Offset(0f, -500f), delayMillis = 0) }
        // The drag's scroll runs before the next frame.
        compose.mainClock.advanceTimeBy(0, ignoreFrameDuration = true)
        compose.mainClock.advanceTimeByFrame()
        val moved = with(compose.density) { 500f.toDp() }
        assertEquals("what the reader sees moves with the finger only", (before - moved).value, next().value, 1f)
        compose.mainClock.autoAdvance = true
        list.performTouchInput { up() }
    }

    @Test
    fun thePicturesTheAppHasAreItsOwn() {
        assertEquals(R.drawable.win, smileyRes(HiUtils.BaseUrl + "attachments/day_140621/1406211752793e731a4fec8f7b.png"))
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp")
    fun halfFoldedTheReadingControlsAreBelowTheFold() {
        val state = ThreadScreenViewModel.UiState(tid = "100", title = "标题", page = 2, lastPage = 8, pages = listOf(LoadedPage(2, listOf(post("10", 21, "1", "a")))))
        compose.setContent {
            HiPdaTheme {
                ThreadScreen(state, ThreadScreenExtras(appearance = Appearance(fontScale = 120)), SnackbarHostState(), {}, tabletop = true) {
                    actions += it
                }
            }
        }
        compose.onNodeWithText("第 2 页 · #21").assertIsDisplayed()
        // The controls take the floating toolbar's place.
        compose.onNodeWithContentDescription("回复").assertDoesNotExist()
        compose.onNodeWithContentDescription("跳到最新回复").performClick()
        compose.onNodeWithContentDescription("第 2 页，第 21 楼，跳转").performClick()
        compose.onNodeWithContentDescription("第 5 页").performClick()
        compose.onNodeWithText("只看楼主").performClick()
        compose.onNodeWithContentDescription("增大字体").performClick()
        compose.onNodeWithContentDescription("减小字体").performClick()
        compose.onNodeWithText("默认").performClick()
        compose.onNodeWithText("写回复…").performScrollTo().performClick()
        assertEquals(
            listOf(
                ThreadAction.Latest,
                ThreadAction.GoTo(5),
                ThreadAction.AuthorOnly,
                ThreadAction.ChangeAppearance(Appearance(fontScale = 130)),
                ThreadAction.ChangeAppearance(Appearance(fontScale = 110)),
                ThreadAction.ChangeAppearance(Appearance(fontScale = TextScale.FOLLOW_SYSTEM)),
                ThreadAction.Reply,
            ),
            actions,
        )
    }

    /** Page [page] with posts on [floors], each saying which floor it is. */
    private fun page(page: Int, floors: IntRange) =
        LoadedPage(page, floors.map { post("$it", it, "2", "user_$it", Part.Text("第 $it 楼", RunStyle())) })

    private fun showPages(state: ThreadScreenViewModel.UiState, onReading: (Int, Int) -> Unit = { _, _ -> }) {
        compose.setContent {
            HiPdaTheme {
                ThreadScreen(state, ThreadScreenExtras(), SnackbarHostState(), {}, onReading = onReading) { actions += it }
            }
        }
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aDividerMarksWhereEachPageStarts() {
        val read = mutableListOf<Pair<Int, Int>>()
        showPages(
            ThreadScreenViewModel.UiState(tid = "100", title = "标题", page = 2, lastPage = 3, pages = listOf(page(2, 3..4), page(3, 5..6))),
            onReading = { top, bottom -> read += top to bottom },
        )

        compose.onNodeWithText("第 2 页").assertIsDisplayed()
        val divider = compose.onNodeWithText("第 3 页").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("after page 2's posts", compose.onNodeWithText("第 4 楼").getUnclippedBoundsInRoot().bottom <= divider.top)
        assertTrue("before page 3's", divider.bottom <= compose.onNodeWithText("第 5 楼").getUnclippedBoundsInRoot().top)
        compose.onNodeWithText("第 1 页").assertDoesNotExist()
        compose.runOnIdle { assertEquals("the posts at the top and the bottom of the screen", 3 to 6, read.last()) }
    }

    @Test
    @Config(qualifiers = PHONE)
    fun aPageThatFailedToLoadIsTriedAgainWhenTheReaderAsks() {
        showPages(
            ThreadScreenViewModel.UiState(
                tid = "100", title = "标题", page = 2, lastPage = 3, pages = listOf(page(2, 3..4)),
                previous = PageLoad.Failed("请求超时"), next = PageLoad.Failed("请检查网络连接"),
            ),
        )

        compose.onAllNodesWithText("加载失败").assertCountEquals(2)
        val retries = compose.onAllNodesWithText("重试").assertCountEquals(2)
        val above = retries[0].getUnclippedBoundsInRoot()
        val below = retries[1].getUnclippedBoundsInRoot()
        assertTrue("one above the posts", above.bottom <= compose.onNodeWithText("第 3 楼").getUnclippedBoundsInRoot().top)
        assertTrue("one below them", compose.onNodeWithText("第 4 楼").getUnclippedBoundsInRoot().bottom <= below.top)
        retries[1].performClick()
        retries[0].performClick()
        assertEquals(listOf(ThreadAction.RetryNext, ThreadAction.RetryPrevious), actions)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun thePostTheReaderLooksAtStaysWhereItIsWhenThePageBeforeIsAdded() {
        var state by mutableStateOf(ThreadScreenViewModel.UiState(tid = "100", title = "标题", page = 3, lastPage = 3, pages = listOf(page(3, 41..60))))
        compose.setContent {
            HiPdaTheme { ThreadScreen(state, ThreadScreenExtras(), SnackbarHostState(), {}) { actions += it } }
        }

        // At the top, with the title above the page.
        val top = compose.onNodeWithText("第 41 楼").getUnclippedBoundsInRoot().top
        state = state.copy(pages = listOf(page(2, 21..40)) + state.pages)
        compose.waitForIdle()
        assertEquals(top, compose.onNodeWithText("第 41 楼").getUnclippedBoundsInRoot().top)
        compose.onNodeWithText("第 40 楼").assertIsDisplayed()

        // Further down, with a post at the top of the screen.
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(30)
        val middle = compose.onNodeWithText("第 49 楼").getUnclippedBoundsInRoot().top
        state = state.copy(pages = listOf(page(1, 1..20)) + state.pages)
        compose.waitForIdle()
        assertEquals(middle, compose.onNodeWithText("第 49 楼").getUnclippedBoundsInRoot().top)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun scrollingUpToTheTitleLoadsThePageBefore() {
        showPages(ThreadScreenViewModel.UiState(tid = "100", title = "标题", page = 3, lastPage = 3, pages = listOf(page(3, 41..60))))
        compose.waitForIdle()
        assertEquals("not for opening at the top", emptyList<ThreadAction>(), actions)

        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
        assertFalse(ThreadAction.LoadPrevious in actions)

        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
        compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
        assertTrue(ThreadAction.LoadPrevious in actions)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun theCapsuleFollowsThePostAtTheTopOfTheScreen() {
        showPages(ThreadScreenViewModel.UiState(tid = "100", title = "标题", page = 2, lastPage = 3, pages = listOf(page(2, 21..40), page(3, 41..60))))
        compose.onNodeWithContentDescription("第 2 页，第 21 楼，跳转").assertTextEquals("第 2 页 · #21")

        // The title, the page's divider, then its posts.
        // Scrolling down folds the buttons away, a step back up brings them back.
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(11)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(10)
        compose.onNodeWithContentDescription("第 2 页，第 29 楼，跳转").assertTextEquals("第 2 页 · #29")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(24)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(23)
        compose.onNodeWithContentDescription("第 3 页，第 41 楼，跳转").assertTextEquals("第 3 页 · #41")
    }

    @Test
    @Config(qualifiers = PHONE)
    fun theJumpSheetGoesToAPageAFloorTheFirstPageOrTheLatestReply() {
        showPages(ThreadScreenViewModel.UiState(tid = "100", title = "标题", page = 2, lastPage = 8, pages = listOf(page(2, 21..40))))
        val capsule = compose.onNodeWithContentDescription("第 2 页，第 21 楼，跳转")

        capsule.performClick()
        compose.onNodeWithText("跳转").assertIsDisplayed()
        compose.onNodeWithContentDescription("第 2 页").assertIsSelected()
        compose.onNodeWithContentDescription("第 8 页").assertIsNotSelected()
        compose.onNodeWithContentDescription("第 5 页").performClick()
        compose.onNodeWithText("跳转").assertDoesNotExist()

        capsule.performClick()
        compose.onNodeWithText("跳到楼层").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("5a2")
        compose.onNodeWithText("跳到楼层").performClick()

        capsule.performClick()
        compose.onAllNodesWithText("最早").onLast().performClick()
        capsule.performClick()
        compose.onAllNodesWithText("最新").onLast().performClick()
        compose.runOnIdle {
            assertEquals(listOf(ThreadAction.GoTo(5), ThreadAction.GoToFloor(52), ThreadAction.GoTo(1), ThreadAction.Latest), actions)
        }
    }

    @Test
    @Config(qualifiers = PHONE)
    fun manyPagesAreASlider() {
        showPages(ThreadScreenViewModel.UiState(tid = "100", title = "标题", page = 2, lastPage = 30, pages = listOf(page(2, 21..40))))
        compose.onNodeWithContentDescription("第 2 页，第 21 楼，跳转").performClick()

        compose.onNodeWithText("第 2 页，共 30 页").assertIsDisplayed()
        compose.onNodeWithContentDescription("第 5 页").assertDoesNotExist()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).performSemanticsAction(SemanticsActions.SetProgress) { it(12f) }
        compose.runOnIdle { assertEquals(listOf(ThreadAction.GoTo(12)), actions) }
    }

    @Test
    fun spacesAsABrowserShowsThem() {
        assertEquals("a b", collapse("a \n\t b", atLineStart = false))
        assertEquals("a b", collapse("   a  b", atLineStart = true))
        assertEquals(" 缩进", collapse(" 缩进", atLineStart = true))
        assertEquals("一\n\n二", plain("  一 <br><br><br><br>  二  "))
        assertEquals("2020-1-2 09:41", postTime("发表于 2020-1-2 09:41"))
    }
}
