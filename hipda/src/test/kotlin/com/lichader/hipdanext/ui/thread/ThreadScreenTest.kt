package com.lichader.hipdanext.ui.thread

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.forum.thread.RunStyle
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.vanniktech.emoji.EmojiHandler
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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

    private fun show(posts: List<Post>, page: Int = 1, lastPage: Int = 3) {
        val state = ThreadScreenViewModel.UiState(tid = "100", title = "周末去哪里骑车？", fid = 2, page = page, lastPage = lastPage, posts = posts)
        compose.setContent {
            HiPdaTheme {
                ThreadScreen(state, ThreadScreenExtras(forumName = "Discovery", starterUid = "1"), SnackbarHostState(), {}) { actions += it }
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
    fun aQuoteOpensTheQuotedPost() {
        show(listOf(post("11", 2, "2", "lichader", Part.Quote("最舍不得的是<br><br><br>以前买的 App", "lichader 发表于 2020-1-2 09:40", "100", "10"))))
        compose.onNodeWithText("最舍不得的是\n\n以前买的 App").performClick()
        assertEquals(listOf(ThreadAction.Tap(PostTap.Post("10", "100"))), actions)
    }

    @Test
    fun pagingAndReplying() {
        show(listOf(post("10", 1, "1", "骑行老张", Part.Text("一", RunStyle()))))
        compose.onNodeWithContentDescription("上一页").assertIsNotEnabled()
        compose.onNodeWithContentDescription("下一页").performClick()
        compose.onNodeWithContentDescription("最后一页").performClick()
        compose.onNodeWithContentDescription("回复").performClick()
        compose.onNodeWithContentDescription("只看楼主").performClick()
        assertEquals(
            listOf(ThreadAction.GoTo(2), ThreadAction.GoTo(3), ThreadAction.Reply, ThreadAction.AuthorOnly),
            actions,
        )
    }

    @Test
    fun anAttachmentDownloadsAndASmileyIsTheAppsEmoji() {
        EmojiHandler.init(true)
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

        assertEquals(com.vanniktech.emoji.R.drawable.default_smile, smileyRes("https://www.4d4y.com/forum/images/smilies/default/smile.gif"))
        assertEquals(0, smileyRes("https://example.invalid/smile.gif"))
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
