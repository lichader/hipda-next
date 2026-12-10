package com.lichader.hipdanext.ui

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.EditorSender
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.async.UploadImgHelper
import com.lichader.hipdanext.bean.PostBean
import com.lichader.hipdanext.bean.PrePostInfoBean
import com.lichader.hipdanext.data.post.PostRepository
import com.lichader.hipdanext.db.ContentDBHelper
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.EditorPage
import com.lichader.hipdanext.forum.post.ImageUpload
import com.lichader.hipdanext.forum.post.PollFields
import com.lichader.hipdanext.forum.post.PollPost
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.ui.PostViewModel.Event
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

/** 发起投票 in the post editor, against a fake forum and sender: nothing here reaches the forum. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class PostPollTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakePostRepository()
    private val sender = FakeSender()
    private val settings = SingletonEntryPoint.get().settings()
    private val drafts = ContentDao(ContentDBHelper(ApplicationProvider.getApplicationContext(), SingletonEntryPoint.get().settings()), settings)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        // The drafts' thread hands its reads back on Dispatchers.Main: it must be done before Main is reset.
        drafts.deleteDraftInBackground("nothing").get(5, TimeUnit.SECONDS)
        Dispatchers.resetMain()
        PostHelper::class.java.getDeclaredField("LAST_POST_TIME").apply { isAccessible = true }.setLong(null, 0)
    }

    private fun viewModel(mode: Int = PostHelper.MODE_NEW_THREAD, saved: Map<String, Any?> = emptyMap()) = PostViewModel(
        SavedStateHandle(mapOf(PostActivity.ARG_MODE_KEY to mode, PostActivity.ARG_FID_KEY to 2, PostActivity.ARG_PARENT_ID to "parent") + saved),
        repository, ForumErrorFormatter { true }, UploadImgHelper.Factory { _, _, _, _, _ -> error("not used") }, sender, drafts, settings,
    )

    private fun TestScope.events(viewModel: PostViewModel): List<Event> =
        mutableListOf<Event>().also { events -> backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) } }

    /** Runs the editors, and the drafts' thread they wait on, until neither has anything left to do. */
    private fun TestScope.settle() {
        advanceUntilIdle()
        drafts.deleteDraftInBackground("nothing").get(5, TimeUnit.SECONDS)
        advanceUntilIdle()
        drafts.deleteDraftInBackground("nothing").get(5, TimeUnit.SECONDS)
    }

    private fun PostViewModel.write(poll: PollInput = PollInput(listOf("面", "饭", ""), true, "2", true, "7", hideResults = true)) {
        setSubject("晚饭吃什么")
        setContent("大家晚饭吃什么")
        setPoll(poll)
    }

    @Test
    fun switchingItOnLoadsThePollFormAndSendingPutsThePollInThePost() = runTest(dispatcher) {
        val viewModel = viewModel()
        val events = events(viewModel)
        settle()
        assertEquals(listOf(EditorKind.NewThread(2)), repository.kinds)

        viewModel.setPollEnabled(true)
        settle()

        assertEquals(PollInput(), viewModel.state.value.poll)
        assertEquals(PollFields(maxOptions = 8), viewModel.state.value.pollFields)
        assertEquals(listOf(EditorKind.NewThread(2), EditorKind.NewThread(2, poll = true)), repository.kinds)
        viewModel.write()
        viewModel.send()

        val (_, mode, info, post) = sender.sent.single()
        assertEquals(PostHelper.MODE_NEW_THREAD, mode)
        assertEquals("the form of the poll page", "poll-hash", info.formhash)
        assertEquals(PollPost(PollFields(maxOptions = 8), listOf("面", "饭"), 2, 7, hideResults = true), post.poll)
        assertEquals(Event.Sent, events.last())
    }

    @Test
    fun aPollPageWithoutTheFormIsNotLoadedAgainAndAgain() = runTest(dispatcher) {
        repository.pollForm = false
        val viewModel = viewModel()
        val events = events(viewModel)
        settle()

        viewModel.setPollEnabled(true)
        settle()
        viewModel.write()
        viewModel.send()

        assertEquals(listOf(EditorKind.NewThread(2), EditorKind.NewThread(2, poll = true)), repository.kinds)
        assertTrue(sender.sent.isEmpty())
        assertEquals("请等待投票设置收集结束再发送", (events.last() as Event.Message).text)
    }

    @Test
    fun aThreadWithoutAPollSendsNone() = runTest(dispatcher) {
        val viewModel = viewModel()
        settle()
        viewModel.setPollEnabled(true)
        settle()
        viewModel.setPollEnabled(false)
        viewModel.write(PollInput(listOf("面", "饭")))
        viewModel.setPollEnabled(false)
        viewModel.send()

        assertNull(viewModel.state.value.poll)
        assertNull(sender.sent.single().post.poll)
    }

    @Test
    fun aPollIsOnlyForANewThread() = runTest(dispatcher) {
        val viewModel = viewModel(PostHelper.MODE_REPLY_THREAD)
        settle()

        viewModel.setPollEnabled(true)
        settle()

        assertNull(viewModel.state.value.poll)
        assertEquals(listOf(EditorKind.Reply("")), repository.kinds)
    }

    @Test
    fun aForumWithoutPollsSaysSoAndTheEditorGoesOnWithoutOne() = runTest(dispatcher) {
        repository.polls = false
        val viewModel = viewModel()
        val events = events(viewModel)
        settle()

        viewModel.setPollEnabled(true)
        settle()

        assertNull(viewModel.state.value.poll)
        assertEquals("这个版块不能发起投票", events.filterIsInstance<Event.Message>().last().text)
        assertEquals("the editor already loaded is kept", listOf(EditorKind.NewThread(2), EditorKind.NewThread(2, poll = true)), repository.kinds)
        viewModel.setSubject("没有投票的主题")
        viewModel.setContent("没有投票的内容")
        viewModel.send()
        assertNull(sender.sent.single().post.poll)
    }

    @Test
    fun aDraftsPollGoesWhenTheForumHasNoPolls() = runTest(dispatcher) {
        val first = viewModel()
        settle()
        first.setPollEnabled(true)
        settle()
        first.write(PollInput(listOf("面", "饭")))
        first.saveDraft()
        drafts.deleteDraftInBackground("nothing").get(5, TimeUnit.SECONDS)
        repository.polls = false
        repository.kinds.clear()

        val second = viewModel()
        settle()

        assertNull(second.state.value.poll)
        // The draft may be back before the first editor is asked for or after it, as the drafts' thread is quick or not.
        assertEquals("the poll form is tried once the draft is back, and refused", setOf(EditorKind.NewThread(2), EditorKind.NewThread(2, poll = true)), repository.kinds.toSet())
        assertEquals(2, repository.kinds.size)
        assertFalse(second.state.value.loading)
    }

    @Test
    fun aPollThatCannotBeSentIsNotSent() = runTest(dispatcher) {
        val viewModel = viewModel()
        val events = events(viewModel)
        settle()
        viewModel.setPollEnabled(true)
        settle()
        val messages = { events.filterIsInstance<Event.Message>().map { it.text } }

        for ((poll, message) in listOf(
            PollInput(listOf("面", "")) to "投票至少需要 2 个选项",
            PollInput(listOf("面", "饭"), multiple = true, maxChoices = "3") to "最多可选必须是 2 到 2 之间的数字",
            PollInput(listOf("面", "饭"), multiple = true, maxChoices = "") to "最多可选必须是 2 到 2 之间的数字",
            PollInput(listOf("面", "饭"), limited = true, days = "1000") to "有效天数必须是 1 到 999 之间的整数",
            PollInput(listOf("面", "饭"), limited = true, days = "0") to "有效天数必须是 1 到 999 之间的整数",
            PollInput(listOf("面", "饭".repeat(81))) to "投票选项不能超过 80 个字",
        )) {
            viewModel.write(poll)
            viewModel.send()
            assertEquals(message, messages().last())
        }

        assertTrue(sender.sent.isEmpty())
        // Without the switches: single choice, no limit, whatever the fields still hold.
        viewModel.write(PollInput(listOf("面", "饭"), false, "5", false, "9"))
        viewModel.send()
        assertEquals(listOf(1, null), sender.sent.single().post.poll!!.let { listOf(it.maxChoices, it.days) })
    }

    @Test
    fun theSendWaitsForThePollForm() = runTest(dispatcher) {
        val viewModel = viewModel()
        val events = events(viewModel)
        settle()
        viewModel.setPollEnabled(true)
        viewModel.write(PollInput(listOf("面", "饭")))

        viewModel.send()

        assertEquals("请等待投票设置收集结束再发送", events.filterIsInstance<Event.Message>().last().text)
        assertTrue(sender.sent.isEmpty())
    }

    @Test
    fun theDraftKeepsThePollAndComesBackWithItsForm() = runTest(dispatcher) {
        val poll = PollInput(listOf("面", "", "饭"), true, "2", true, "7", hideResults = true)
        val first = viewModel()
        settle()
        first.setPollEnabled(true)
        settle()
        first.write(poll)
        first.saveDraft()
        drafts.deleteDraftInBackground("nothing").get(5, TimeUnit.SECONDS)
        assertEquals(poll, drafts.readDraft(first.draftKey)?.poll)

        repository.kinds.clear()
        val second = viewModel()
        val events = events(second)
        settle()

        assertEquals(poll, second.state.value.poll)
        assertEquals(PollFields(maxOptions = 8), second.state.value.pollFields)
        assertTrue(events.contains(Event.DraftRestored))
        assertEquals(EditorKind.NewThread(2, poll = true), repository.kinds.last())
        assertFalse(second.state.value.loading)

        second.clearDraft()
        assertNull(second.state.value.poll)
    }

    @Test
    fun thePollSurvivesTheProcess() = runTest(dispatcher) {
        val poll = PollInput(listOf("面", "饭"), false, "2", true, "3")
        val viewModel = viewModel(saved = mapOf("editor_poll" to com.lichader.hipdanext.db.PollJson.input(poll).toString()))
        settle()

        assertEquals(poll, viewModel.state.value.poll)
        assertEquals("the editor opens with the poll's form", EditorKind.NewThread(2, poll = true), repository.kinds.single())
    }

    private data class Sent(val parent: String, val mode: Int, val info: PrePostInfoBean, val post: PostBean, val draft: String?)

    private class FakeSender : EditorSender {
        val sent = mutableListOf<Sent>()
        override fun send(sessionId: String, mode: Int, info: PrePostInfoBean?, post: PostBean, draft: Draft?) {
            sent += Sent(sessionId, mode, requireNotNull(info), post, draft?.key)
        }
    }

    private class FakePostRepository : PostRepository {
        val kinds = mutableListOf<EditorKind>()
        var polls = true

        /** Whether the poll's page has the poll's form. */
        var pollForm = true

        override suspend fun editor(kind: EditorKind): EditorPage {
            kinds += kind
            // A test that would load the editor over and over ends here.
            check(kinds.size <= 10) { "the editor is loaded again and again" }
            val poll = kind is EditorKind.NewThread && kind.poll
            if (poll && !polls) throw ForumException.PollsNotAllowed()
            return EditorPage(
                if (poll) "poll-hash" else "f", null, "100001", "h", null, false, null, null, null, null,
                emptyList(), emptyList(), emptyMap(), null, if (poll && pollForm) PollFields(maxOptions = 8) else null,
            )
        }

        override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray) = ImageUpload.Uploaded("1")

        override suspend fun submit(target: PostTarget, form: PostForm): PostResult = throw UnsupportedOperationException("never posts")
    }
}
