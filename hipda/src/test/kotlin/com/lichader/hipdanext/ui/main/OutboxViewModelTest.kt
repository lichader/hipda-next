package com.lichader.hipdanext.ui.main

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.data.post.OutboxRepository
import com.lichader.hipdanext.data.post.PostRepository
import com.lichader.hipdanext.db.ContentDBHelper
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.OutboxDao
import com.lichader.hipdanext.db.OutboxState
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.testing.FakeDrafts
import com.lichader.hipdanext.testing.NoForumPages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The outbox's notice, and that the forum hears nothing from the outbox until the user acts. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class OutboxViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val settings = SingletonEntryPoint.get().settings()
    private val helper = ContentDBHelper(ApplicationProvider.getApplicationContext())
    private val dao = OutboxDao(helper)

    /** The posts sent: none, unless the user taps 重发. */
    private val submitted = mutableListOf<PostForm>()
    private val posts = object : PostRepository {
        override suspend fun editor(kind: EditorKind) = error("not loaded")
        override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray) = error("not loaded")
        override suspend fun submit(target: PostTarget, form: PostForm): PostResult {
            submitted += form
            return PostResult.Refused("拒绝")
        }
    }

    // NoForumPages fails any read of a forum page.
    private val outbox = OutboxRepository(dao, posts, NoForumPages, NoForumPages, ContentDao(helper, settings), settings, dispatcher)

    private fun reply(tid: String) = Draft(PostHelper.MODE_REPLY_THREAD, 2, tid, null, 1, 0, null, null, "", "回复 $tid", null, emptyList())

    private fun inOutbox(tid: String, state: OutboxState): Long {
        val id = dao.add(settings.username, reply(tid), PostTarget.Reply(tid), PostForm("f", "回复 $tid"), System.currentTimeMillis())
        if (state != OutboxState.SENDING) dao.update(id, state, "earlier")
        return id
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        settings.username = "user_3"
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theNoticeTellsOfEachPostOnceAndNothingIsSentByItself() = runTest(dispatcher) {
        inOutbox("3000001", OutboxState.FAILED)
        inOutbox("3000002", OutboxState.UNKNOWN)
        inOutbox("3000003", OutboxState.UNKNOWN)
        val viewModel = OutboxViewModel(outbox, FakeDrafts())
        val notices = mutableListOf<String>()
        val listening = launch { viewModel.notices.collect { notices += it } }

        viewModel.refresh()
        viewModel.refresh()
        assertEquals(listOf("有 1 条帖子没有发出，2 条不确定是否发出"), notices)

        // A post the user hasn't heard of: the notice again.
        inOutbox("3000004", OutboxState.FAILED)
        viewModel.refresh()
        // A post sent again that failed again: heard of already.
        outbox.resend(dao.entries("user_3").first { it.draft.tid == "3000002" }.id)

        assertEquals(listOf("有 1 条帖子没有发出，2 条不确定是否发出", "有 2 条帖子没有发出，2 条不确定是否发出"), notices)
        assertEquals("only the tap sent anything", 1, submitted.size)
        listening.cancel()
    }

    @Test
    fun aPostOnItsWayIsNoNotice() = runTest(dispatcher) {
        inOutbox("3000001", OutboxState.SENDING)
        val viewModel = OutboxViewModel(outbox, FakeDrafts())
        val notices = mutableListOf<String>()
        val listening = launch { viewModel.notices.collect { notices += it } }

        viewModel.refresh()

        assertEquals(emptyList<String>(), notices)
        assertEquals(1, viewModel.entries.value.size)
        listening.cancel()
    }

    @Test
    fun theDrawerCountsThePostsNotSentAndTheDrafts() = runTest(dispatcher) {
        inOutbox("3000001", OutboxState.FAILED)
        inOutbox("3000002", OutboxState.UNKNOWN)
        inOutbox("3000003", OutboxState.SENDING)
        val viewModel = OutboxViewModel(outbox, FakeDrafts(reply("3000004")))

        viewModel.refresh()

        assertEquals("a post on its way is not counted as not sent", DraftCounts(unsent = 2, drafts = 1), viewModel.counts.value)
    }

    @Test
    fun theNoticeSaysWhichKind() {
        fun entries(vararg states: OutboxState) = states.mapIndexed { i, state ->
            dao.entry(inOutbox("30000$i$state".hashCode().toString(), state))!!
        }
        assertEquals("有 2 条帖子没有发出", OutboxViewModel.notice(entries(OutboxState.FAILED, OutboxState.FAILED)))
        assertEquals("有 1 条帖子不确定是否发出", OutboxViewModel.notice(entries(OutboxState.UNKNOWN)))
    }
}
