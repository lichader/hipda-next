package com.lichader.hipdanext.ui.drafts

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.post.OutboxRepository
import com.lichader.hipdanext.data.post.PostRepository
import com.lichader.hipdanext.db.ContentDBHelper
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.OutboxDao
import com.lichader.hipdanext.db.OutboxState
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.forum.thread.ThreadApi
import com.lichader.hipdanext.testing.FakeDrafts
import com.lichader.hipdanext.testing.NoForumPages
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 草稿: the outbox and the drafts on one page, which asks the forum nothing until 检查 or 重发 is tapped, once a tap. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class DraftsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val settings = SingletonEntryPoint.get().settings()
    private val helper = ContentDBHelper(ApplicationProvider.getApplicationContext(), SingletonEntryPoint.get().settings())
    private val dao = OutboxDao(helper)

    /** What went to the forum: posts sent and pages read. */
    private val requests = mutableListOf<String>()
    private val posts = object : PostRepository {
        override suspend fun editor(kind: EditorKind) = error("not loaded")
        override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray) = error("not loaded")
        override suspend fun submit(target: PostTarget, form: PostForm): PostResult {
            requests += "submit ${form.message}"
            return PostResult.Refused("拒绝")
        }
    }
    private val threads = object : ThreadApi by NoForumPages {
        override suspend fun lastPage(tid: String): Nothing {
            requests += "last page $tid"
            throw ForumException.Network(IOException("offline"))
        }
    }

    private val outbox = OutboxRepository(dao, posts, threads, NoForumPages, ContentDao(helper, settings), settings, dispatcher)
    private val drafts = FakeDrafts(
        draft(PostHelper.MODE_REPLY_THREAD, "3000001", time = 2000, content = "回复楼主"),
        draft(PostHelper.MODE_NEW_THREAD, null, time = 3000, content = "新帖子"),
    )

    private fun draft(mode: Int, tid: String?, time: Long, content: String, pid: String? = null) =
        Draft(mode, 2, tid, pid, 1, 0, null, null, "", content, null, emptyList(), time = time)

    private fun inOutbox(tid: String, state: OutboxState): Long {
        val id = dao.add(settings.username, draft(PostHelper.MODE_REPLY_THREAD, tid, 0, "回复 $tid"), PostTarget.Reply(tid), PostForm("f", "回复 $tid"), System.currentTimeMillis())
        dao.update(id, state, "earlier")
        return id
    }

    private fun viewModel() = DraftsViewModel(outbox, drafts, ForumErrorFormatter { true })

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        settings.username = "user_3"
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun thePageShowsThePostsNotSentThenTheDraftsAndAsksTheForumNothing() = runTest(dispatcher) {
        inOutbox("3000101", OutboxState.FAILED)
        inOutbox("3000102", OutboxState.UNKNOWN)
        val viewModel = viewModel()
        assertEquals("nothing to say before the drafts are read", false, viewModel.state.value.loaded)

        viewModel.refresh()

        val state = viewModel.state.value
        assertTrue(state.loaded)
        assertEquals(listOf("3000102", "3000101"), state.unsent.map { it.draft.tid })
        assertEquals("the last changed first", listOf("新帖子", "回复楼主"), state.drafts.map { it.content })
        assertEquals(emptyList<String>(), requests)
    }

    @Test
    fun aDeletedDraftComesBackWithUndo() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.refresh()
        val events = mutableListOf<DraftsViewModel.Event>()
        val listening = launch { viewModel.events.collect { events += it } }
        val reply = viewModel.state.value.drafts[1]

        viewModel.delete(reply.key)
        assertEquals(listOf("新帖子"), viewModel.state.value.drafts.map { it.content })
        assertEquals(listOf<DraftsViewModel.Event>(DraftsViewModel.Event.Deleted(reply)), events)

        viewModel.undo(reply)
        assertEquals("back in its place, with its time", listOf("新帖子", "回复楼主"), viewModel.state.value.drafts.map { it.content })
        assertEquals(emptyList<String>(), requests)
        listening.cancel()
    }

    @Test
    fun aDraftAndAPostNotSentOpenToGoOn() = runTest(dispatcher) {
        val id = inOutbox("3000101", OutboxState.FAILED)
        val viewModel = viewModel()
        viewModel.refresh()
        val events = async { viewModel.events.take(2).toList() }

        viewModel.open(viewModel.state.value.drafts[0])
        // 编辑 first keeps the post's draft, on the drafts' own thread.
        viewModel.edit(id)

        val opened = events.await().map { (it as DraftsViewModel.Event.Open).draft }
        assertEquals(listOf("新帖子", "回复 3000101"), opened.map { it.content })
        assertEquals(emptyList<String>(), requests)
    }

    @Test
    fun checkAndResendEachAskTheForumOnceATap() = runTest(dispatcher) {
        val failed = inOutbox("3000101", OutboxState.FAILED)
        val unknown = inOutbox("3000102", OutboxState.UNKNOWN)
        val viewModel = viewModel()
        viewModel.refresh()
        val messages = mutableListOf<String>()
        val listening = launch { viewModel.events.collect { if (it is DraftsViewModel.Event.Message) messages += it.text } }

        viewModel.check(unknown)
        assertEquals(listOf("last page 3000102"), requests)
        assertTrue(messages.single(), messages.single().startsWith("检查失败："))
        assertEquals("not checked again by itself", OutboxState.UNKNOWN, viewModel.state.value.unsent.first { it.id == unknown }.state)

        viewModel.resend(failed)
        assertEquals(listOf("last page 3000102", "submit 回复 3000101"), requests)
        assertEquals("重发失败：拒绝", messages.last())
        assertEquals("not sent again by itself", OutboxState.FAILED, viewModel.state.value.unsent.first { it.id == failed }.state)

        viewModel.deleteUnsent(failed)
        viewModel.state.first { state -> state.unsent.map { it.draft.tid } == listOf("3000102") }
        assertEquals(2, requests.size)
        listening.cancel()
    }
}
