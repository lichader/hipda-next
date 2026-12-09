package com.lichader.hipdanext.ui.post

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.data.post.OutboxRepository
import com.lichader.hipdanext.data.post.PostRepository
import com.lichader.hipdanext.data.site.NetworkCache
import com.lichader.hipdanext.db.ContentDBHelper
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.OutboxDao
import com.lichader.hipdanext.db.OutboxState
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.parser.PageHeader
import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.forum.thread.RunStyle
import com.lichader.hipdanext.forum.thread.ThreadApi
import com.lichader.hipdanext.forum.thread.ThreadPage
import com.lichader.hipdanext.ui.ForumErrorFormatter
import com.lichader.hipdanext.ui.post.UnsentPostViewModel.Event
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * The card of a reply that may not have gone out, with the real outbox and drafts and a fake forum that counts what it
 * is asked: nothing without a tap, and per tap one look at the thread's last page and at most one post.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class UnsentPostViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val settings = SingletonEntryPoint.get().settings()
    private val helper = ContentDBHelper(ApplicationProvider.getApplicationContext())
    private val drafts = ContentDao(helper, settings)
    private val dao = OutboxDao(helper)
    private val forum = FakeForum()
    private val network = FakeNetworkCache(forum)
    private val outbox = OutboxRepository(dao, forum, forum, com.lichader.hipdanext.testing.NoForumPages, drafts, settings, dispatcher)

    private val reply = Draft(PostHelper.MODE_REPLY_THREAD, 2, "3000001", null, 1, 0, null, null, "", "我也遇到过这种情况", null, emptyList())

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        settings.username = "user_3"
        settings.uid = "200003"
    }

    @After
    fun tearDown() {
        drafts.deleteDraftInBackground("nothing").get(5, TimeUnit.SECONDS)
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): Pair<UnsentPostViewModel, List<Event>> {
        val viewModel = UnsentPostViewModel(outbox, network, ForumErrorFormatter { true })
        val events = mutableListOf<Event>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) }
        return viewModel to events
    }

    /** The reply, sent once and unanswered: in the outbox as maybe sent, with its draft. */
    private fun maybeSent(): Long {
        drafts.saveDraftInBackground(reply).get(5, TimeUnit.SECONDS)
        val id = dao.add(settings.username, reply, PostTarget.Reply("3000001"), PostForm("a1b2c3d4", reply.content), System.currentTimeMillis())
        dao.update(id, OutboxState.UNKNOWN, "论坛出错（HTTP 502）")
        return id
    }

    private fun savedDraft(): Draft? {
        drafts.deleteDraftInBackground("nothing").get(5, TimeUnit.SECONDS)
        return drafts.readDraft(reply.key)
    }

    @Test
    fun theCardAsksTheForumNothingUntilTheUserTaps() = runTest(dispatcher) {
        val (viewModel, events) = viewModel()
        viewModel.show(maybeSent(), PostHelper.MODE_REPLY_THREAD, "论坛返回 502")
        advanceUntilIdle()

        assertEquals("论坛返回 502", viewModel.card.value?.cause)
        assertEquals(emptyList<String>(), forum.calls)
        assertEquals(emptyList<Event>(), events)
    }

    @Test
    fun aReplyThatHadGoneOutIsNotSentAgainAndItsDraftGoes() = runTest(dispatcher) {
        val (viewModel, events) = viewModel()
        viewModel.show(maybeSent(), PostHelper.MODE_REPLY_THREAD, "论坛返回 502")
        forum.mine = true

        viewModel.retry(clearCache = false)
        advanceUntilIdle()

        assertEquals("one look, nothing sent", listOf("lastPage 3000001"), forum.calls)
        assertEquals(listOf<Event>(Event.AlreadyPosted(PostHelper.MODE_REPLY_THREAD)), events)
        assertNull("the card goes", viewModel.card.value)
        assertNull("the draft goes", savedDraft())
        assertEquals("刚才的回复其实已经发出了，没有再发一次。草稿已经删除。", alreadyPostedMessage(PostHelper.MODE_REPLY_THREAD))
    }

    @Test
    fun aReplyThatHadNotGoneOutIsLookedForOnceThenSentOnce() = runTest(dispatcher) {
        val (viewModel, events) = viewModel()
        viewModel.show(maybeSent(), PostHelper.MODE_REPLY_THREAD, "论坛返回 502")

        viewModel.retry(clearCache = false)
        advanceUntilIdle()

        assertEquals(listOf("lastPage 3000001", "submit 我也遇到过这种情况"), forum.calls)
        assertEquals(listOf<Event>(Event.Sent(PostHelper.MODE_REPLY_THREAD)), events)
        assertNull(viewModel.card.value)
        assertNull(savedDraft())
    }

    @Test
    fun clearingTheNetworkCacheComesFirstThenTheSameLookAndSend() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        viewModel.show(maybeSent(), PostHelper.MODE_REPLY_THREAD, "论坛返回 502")

        viewModel.retry(clearCache = true)
        advanceUntilIdle()

        assertEquals(listOf("clear", "lastPage 3000001", "submit 我也遇到过这种情况"), forum.calls)
    }

    @Test
    fun whenThePageCannotBeReadNothingIsSentAndTheCardSaysSo() = runTest(dispatcher) {
        val (viewModel, events) = viewModel()
        viewModel.show(maybeSent(), PostHelper.MODE_REPLY_THREAD, "论坛返回 502")
        forum.pageError = ForumException.Http(502, "Bad Gateway")

        viewModel.retry(clearCache = false)
        advanceUntilIdle()

        assertEquals(listOf("lastPage 3000001"), forum.calls)
        assertEquals(emptyList<Event>(), events)
        val card = viewModel.card.value!!
        assertFalse(card.working)
        assertEquals("没能确认是否已经发出：错误代码 (502)", card.error)
        assertEquals("the draft stays", reply.content, savedDraft()?.content)
    }

    @Test
    fun aSecondTapWhileOneIsOnItsWayDoesNothing() = runTest(dispatcher) {
        val (viewModel, _) = viewModel()
        viewModel.show(maybeSent(), PostHelper.MODE_REPLY_THREAD, "论坛返回 502")

        viewModel.retry(clearCache = false)
        assertTrue(viewModel.card.value!!.working)
        viewModel.retry(clearCache = true)
        advanceUntilIdle()

        assertEquals(listOf("lastPage 3000001", "submit 我也遇到过这种情况"), forum.calls)
    }

    private class FakeNetworkCache(private val forum: FakeForum) : NetworkCache {
        override suspend fun clear() = error("the login stays")

        override suspend fun clearKeepingLogin() {
            forum.calls += "clear"
        }
    }

    /** The thread's last page, with the user's reply on it if [mine], and posting, which the forum takes. */
    private class FakeForum : ThreadApi, PostRepository {
        val calls = mutableListOf<String>()
        var mine = false
        var pageError: Exception? = null

        override suspend fun lastPage(tid: String): ThreadPage {
            calls += "lastPage $tid"
            pageError?.let { throw it }
            val other = post("1001", 1, "200001", "user_1", "主楼")
            val posts = if (mine) listOf(other, post("1002", 2, "200003", "user_3", "我也遇到过这种情况")) else listOf(other)
            return ThreadPage(tid, 2, "主题", 1, 1, posts, null, PageHeader(null, null, 0))
        }

        private fun post(pid: String, floor: Int, uid: String, author: String, text: String) =
            Post(pid, floor, "发表于 2026-12-10 10:00", uid, author, false, null, null, null, listOf(Part.Text(text, RunStyle())))

        override suspend fun submit(target: PostTarget, form: PostForm): PostResult {
            calls += "submit ${form.message}"
            return PostResult.Posted("3000001", "<html></html>")
        }

        override suspend fun page(tid: String, page: Int, authorId: String?) = error("not read")
        override suspend fun pageOfPost(pid: String, tid: String?) = error("not read")
        override suspend fun authorId(tid: String) = error("not read")
        override suspend fun read(html: String, tid: String?) = error("not read")
        override suspend fun warnings(tid: String, uid: String) = error("not read")
        override suspend fun editor(kind: EditorKind) = error("not loaded")
        override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray) = error("not loaded")
    }
}
