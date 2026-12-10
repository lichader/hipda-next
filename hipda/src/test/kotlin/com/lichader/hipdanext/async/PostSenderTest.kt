package com.lichader.hipdanext.async

import com.lichader.hipdanext.forum.post.PollPost
import com.lichader.hipdanext.forum.post.PollFields
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.PostBean
import com.lichader.hipdanext.bean.PrePostInfoBean
import com.lichader.hipdanext.data.post.OutboxRepository
import com.lichader.hipdanext.data.post.PostRepository
import com.lichader.hipdanext.data.thread.ThreadRepository
import com.lichader.hipdanext.data.thread.ThreadUpdates
import com.lichader.hipdanext.db.ContentDBHelper
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.OutboxDao
import com.lichader.hipdanext.db.OutboxState
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.parser.PageHeader
import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.EditorPage
import com.lichader.hipdanext.forum.post.ImageUpload
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.forum.thread.ThreadPage
import com.lichader.hipdanext.forum.thread.Warnings
import com.lichader.hipdanext.job.PostEvent
import com.lichader.hipdanext.testing.NoForumPages
import com.lichader.hipdanext.job.ThreadUpdatedEvent
import com.lichader.hipdanext.ui.ForumErrorFormatter
import com.lichader.hipdanext.utils.Constants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.net.UnknownHostException
import java.time.Duration
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class PostSenderTest {

    private val settings = SingletonEntryPoint.get().settings()
    private val posts = FakePostRepository()
    private val threadUpdates = ThreadUpdates()
    private val helper = ContentDBHelper(ApplicationProvider.getApplicationContext(), SingletonEntryPoint.get().settings())
    private val drafts = ContentDao(helper, settings)
    private val outbox = OutboxRepository(OutboxDao(helper), posts, NoForumPages, NoForumPages, drafts, settings)
    private val sender = PostSender(posts, FakeThreadRepository(), settings, ForumErrorFormatter { true }, threadUpdates, outbox, CoroutineScope(SupervisorJob()))
    private val listening = CoroutineScope(Dispatchers.Unconfined)
    private val heard = mutableListOf<String>()
    private val updates = mutableListOf<ThreadUpdatedEvent>()

    @Before
    fun setUp() {
        settings.isAddTail = false
        PostHelper::class.java.getDeclaredField("LAST_POST_TIME").apply { isAccessible = true }.setLong(null, 0)
        listening.launch { sender.events.events.collect { heard += "${it.mSessionId} ${it.mMode} ${it.mStatus}" } }
        listening.launch { threadUpdates.events.collect { updates += it } }
    }

    @After
    fun tearDown() = listening.cancel()

    private fun editor() = PrePostInfoBean().apply {
        formhash = "a1b2c3d4"
        quoteText = "[quote]引用[/quote]"
        noticeAuthor = "r|200001|user_1"
        noticeAuthorMsg = "内容 1"
        noticeTrimStr = "[b]回复 [/b]"
        addNewAttach("9000001")
        addDeleteAttach("9000002")
    }

    private fun post(content: String? = "你好 😀") = PostBean().apply {
        this.content = content
        tid = "3000001"
        pid = "4000001"
        fid = 2
        floor = 5
        page = 3
        subject = "主题 😀"
        typeid = "9"
        pollAnswers = mutableListOf("3", "11")
    }

    private fun send(mode: Int, post: PostBean = post(), info: PrePostInfoBean? = editor(), draft: Draft? = null): PostEvent {
        val event = PostEvent()
        runBlocking { sender.run(event, mode, info, post, draft) }
        return event
    }

    /** The reply this test sends, saved as its draft. */
    private val reply = Draft(PostHelper.MODE_REPLY_THREAD, 2, "3000001", null, 3, 0, null, null, "", "你好 😀", null, emptyList())

    /** The draft of [key] once the drafts' thread has done what it was given. */
    private fun saved(key: String): Draft? {
        drafts.deleteDraftInBackground("nothing").get(5, TimeUnit.SECONDS)
        return drafts.readDraft(key)
    }

    private val waiting get() = PostHelper.getWaitTimeToPost() > 0

    @Test
    fun aReplyToAPost() {
        settings.isAddTail = true
        settings.tailText = "尾巴"
        settings.tailUrl = ""

        val event = send(PostHelper.MODE_QUOTE_POST)

        val (target, form) = posts.sent.single()
        assertEquals(PostTarget.Reply("3000001"), target)
        assertEquals("[quote]引用[/quote]\n\n    你好 &#128512;  [size=1]尾巴[/size]", form.message)
        assertEquals(listOf("r|200001|user_1", "内容 1", "[b]回复 [/b]"), listOf(form.noticeAuthor, form.noticeAuthorMsg, form.noticeTrimStr))
        assertEquals(listOf(listOf("9000001"), listOf("9000002")), listOf(form.newAttachments, form.deletedAttachments))
        assertEquals(listOf(Constants.STATUS_SUCCESS, "发表成功!", "3000002", null, 5), listOf(event.mStatus, event.mMessage, event.mPostResult!!.tid, event.mPostResult!!.subject, event.mPostResult!!.floor))
        assertTrue(waiting)
    }

    @Test
    fun aReplyToTheThreadSendsNoNotice() {
        send(PostHelper.MODE_REPLY_THREAD)

        val form = posts.sent.single().second
        assertEquals("你好 &#128512;", form.message)
        assertNull(form.noticeAuthor)
    }

    @Test
    fun aNewThreadAnEditAndAVote() {
        assertEquals("主题 &#128512;", send(PostHelper.MODE_NEW_THREAD).mPostResult!!.subject)
        assertEquals("主题 &#128512;", send(PostHelper.MODE_EDIT_POST).mPostResult!!.subject)
        send(PostHelper.MODE_VOTE_POLL)

        assertEquals(listOf(PostTarget.NewThread(2, "9"), PostTarget.Edit(2, "3000001", "4000001", 3), PostTarget.Vote(2, "3000001")), posts.sent.map { it.first })
        assertEquals(listOf("主题 &#128512;", "9"), posts.sent[1].second.let { listOf(it.subject, it.typeId) })
        assertEquals(listOf("3", "11"), posts.sent[2].second.pollAnswers)
    }

    @Test
    fun anEditStartsNoWaitUnlessItDeletes() {
        send(PostHelper.MODE_EDIT_POST)
        assertFalse(waiting)

        posts.answer = PostResult.ThreadDeleted
        val event = send(PostHelper.MODE_EDIT_POST, post().apply { isDelete = true })
        assertEquals(listOf(Constants.STATUS_SUCCESS, "删除成功!"), listOf(event.mStatus, event.mMessage))
        assertTrue(posts.sent.last().second.delete)
        assertTrue(waiting)
    }

    @Test
    fun failuresAsBefore() {
        posts.answer = PostResult.Refused("您两次发表间隔少于 30 秒")
        assertEquals("发表失败! \n您两次发表间隔少于 30 秒", send(PostHelper.MODE_REPLY_THREAD).mMessage)
        posts.answer = PostResult.Refused(null)
        assertEquals("删除失败! ", send(PostHelper.MODE_EDIT_POST, post().apply { isDelete = true }).mMessage)
        posts.error = ForumException.Network(UnknownHostException())
        val event = send(PostHelper.MODE_REPLY_THREAD)
        assertEquals(listOf(Constants.STATUS_FAIL, "发表失败 : 请检查网络连接."), listOf(event.mStatus, event.mMessage))
        assertFalse(waiting)
    }

    @Test
    fun withoutAnEditorNothingIsSent() {
        val event = send(PostHelper.MODE_QUOTE_POST, info = null)

        // Only a quick delete loads its editor; every other post comes with the editor's.
        assertTrue(posts.editors.isEmpty())
        assertEquals(listOf(Constants.STATUS_FAIL, "发表失败，无法获取必要信息 ！"), listOf(event.mStatus, event.mMessage))
        assertTrue(posts.sent.isEmpty())
    }

    @Test
    fun aQuickDelete() {
        posts.deletable = true
        send(PostHelper.MODE_QUICK_DELETE, info = null)
        posts.deletable = false
        val event = send(PostHelper.MODE_QUICK_DELETE, info = null)

        assertEquals(listOf(EditorKind.Edit(2, "3000001", "4000001")), posts.editors.distinct())
        assertEquals(listOf(true, false), posts.sent.map { it.second.delete })
        assertEquals(listOf("....."), listOf(event.mPostResult!!.content))
        assertEquals(listOf("9000011", "8000001"), posts.sent[1].second.deletedAttachments)
    }

    @Test
    fun aQuickDeleteWithoutItsEditor() {
        posts.editorError = ForumException.Server("没有权限")

        val event = send(PostHelper.MODE_QUICK_DELETE, info = null)

        assertEquals(listOf(Constants.STATUS_FAIL, "没有权限"), listOf(event.mStatus, event.mMessage))
        assertTrue(posts.sent.isEmpty())
        assertEquals(listOf("null 0 ${Constants.STATUS_FAIL}"), heard)
    }

    @Test
    fun theThreadListHearsOfALastPage() {
        send(PostHelper.MODE_REPLY_THREAD)

        val update = updates.single()
        assertEquals(listOf(2, "3000002", "主题", 0), listOf(update.mFid, update.mTid, update.mTitle, update.mReplyCount))
    }

    @Test
    fun theScreenHearsOfThePostInProgressThenItsResult() {
        sender.send("session-1", PostHelper.MODE_REPLY_THREAD, editor(), post(), draft = null)
        assertEquals(emptyList<String>(), heard)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("session-1 0 ${Constants.STATUS_IN_PROGRESS}"), heard)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        assertEquals("session-1 0 ${Constants.STATUS_SUCCESS}", heard.last())
        assertEquals(2, heard.size)
    }

    @Test
    fun aScreenThatStartsListeningLaterHearsTheLatestUnlessItWasTaken() {
        val event = send(PostHelper.MODE_REPLY_THREAD)
        val late = mutableListOf<PostEvent>()
        listening.launch { sender.events.events.collect { late += it } }
        assertEquals(listOf(event), late)

        sender.events.take(event)
        val later = mutableListOf<PostEvent>()
        listening.launch { sender.events.events.collect { later += it } }
        assertEquals(emptyList<PostEvent>(), later)
    }

    @Test
    fun theDraftGoesOnlyOnceTheForumTakesThePost() {
        drafts.saveDraftInBackground(reply).get(5, TimeUnit.SECONDS)
        val other = reply.copy(tid = "3000009")
        drafts.saveDraftInBackground(other).get(5, TimeUnit.SECONDS)
        posts.whileSending = { assertTrue("still there while the forum answers", saved(reply.key) != null) }

        val event = send(PostHelper.MODE_REPLY_THREAD, draft = reply)

        assertEquals(Constants.STATUS_SUCCESS, event.mStatus)
        assertEquals(1, posts.sent.size)
        assertNull(saved(reply.key))
        assertTrue("another post's draft stays", saved(other.key) != null)
    }

    @Test
    fun aDeletedPostsDraftGoesToo() {
        val edit = reply.copy(mode = PostHelper.MODE_EDIT_POST, pid = "4000001")
        drafts.saveDraftInBackground(edit).get(5, TimeUnit.SECONDS)
        posts.answer = PostResult.ThreadDeleted

        send(PostHelper.MODE_EDIT_POST, post().apply { isDelete = true }, draft = edit)

        assertNull(saved(edit.key))
    }

    @Test
    fun aPostTheForumDidNotTakeKeepsItsDraft() {
        drafts.saveDraftInBackground(reply).get(5, TimeUnit.SECONDS)

        posts.answer = PostResult.Refused("您两次发表间隔少于 30 秒")
        assertEquals(Constants.STATUS_FAIL, send(PostHelper.MODE_REPLY_THREAD, draft = reply).mStatus)
        assertEquals("refused", "你好 😀", saved(reply.key)?.content)

        posts.error = ForumException.Network(UnknownHostException())
        assertEquals(Constants.STATUS_FAIL, send(PostHelper.MODE_REPLY_THREAD, draft = reply).mStatus)
        assertEquals("unanswered", "你好 😀", saved(reply.key)?.content)

        posts.error = null
        posts.editorError = ForumException.Server("没有权限")
        assertEquals(Constants.STATUS_FAIL, send(PostHelper.MODE_REPLY_THREAD, info = null, draft = reply).mStatus)
        assertEquals("never sent", "你好 😀", saved(reply.key)?.content)
        assertEquals("one request a try, as before", 2, posts.sent.size)
    }

    @Test
    fun aPostFromTheEditorIsInTheOutboxUntilTheForumTakesIt() {
        posts.whileSending = {
            val entry = outbox.entries.value.single()
            assertEquals(listOf(OutboxState.SENDING, reply.key, "你好 &#128512;"), listOf(entry.state, entry.draft.key, entry.form.message))
        }

        send(PostHelper.MODE_REPLY_THREAD, draft = reply)

        assertEquals(emptyList<Any>(), runBlocking { outbox.refresh(); outbox.entries.value })
    }

    @Test
    fun aPostTheForumRefusedStaysInTheOutboxWithItsReason() {
        posts.answer = PostResult.Refused("您两次发表间隔少于 30 秒")

        val event = send(PostHelper.MODE_REPLY_THREAD, draft = reply)

        assertEquals("发表失败! \n您两次发表间隔少于 30 秒", event.mMessage)
        val entry = outbox.entries.value.single()
        assertEquals(listOf(OutboxState.FAILED, "您两次发表间隔少于 30 秒"), listOf(entry.state, entry.reason))
    }

    @Test
    fun aPostTheForumAnswersLoggedOutTellsTheScreenTheSessionExpiredWithItsDraftAndIsNotSentAgain() {
        posts.answer = PostResult.LoggedOut

        val event = send(PostHelper.MODE_REPLY_THREAD, draft = reply)

        assertEquals(listOf(Constants.STATUS_FAIL, true), listOf(event.mStatus, event.mSessionExpired))
        assertEquals("the editor goes on from it", reply, event.mDraft)
        assertEquals(1, posts.sent.size)
        val entry = outbox.entries.value.single()
        assertEquals(listOf(OutboxState.FAILED, "登录已过期"), listOf(entry.state, entry.reason))
    }

    @Test
    fun aPostThatMayHaveGoneOutTellsTheScreenItsOutboxEntryAndWhy() {
        posts.error = ForumException.Http(502, "Bad Gateway")

        val event = send(PostHelper.MODE_REPLY_THREAD, draft = reply)

        val entry = outbox.entries.value.single()
        assertEquals(OutboxState.UNKNOWN, entry.state)
        assertEquals(listOf(entry.id, "论坛返回 502"), listOf(event.mMaybeSentId, event.mMaybeSentCause))
        assertEquals(Constants.STATUS_FAIL, event.mStatus)
        assertEquals("sent once", 1, posts.sent.size)
    }

    @Test
    fun aTimeoutAfterThePostWentOutMayHaveGoneOutToo() {
        posts.error = ForumException.Timeout(java.net.SocketTimeoutException(), sent = true)

        val event = send(PostHelper.MODE_REPLY_THREAD, draft = reply)

        assertEquals("等待论坛回答超时", event.mMaybeSentCause)
        assertEquals(outbox.entries.value.single().id, event.mMaybeSentId)
    }

    @Test
    fun aPostThatSurelyDidNotGoOutOrHadNoDraftIsNotOneThatMayHave() {
        posts.error = ForumException.Network(UnknownHostException(), sent = false)
        assertNull(send(PostHelper.MODE_REPLY_THREAD, draft = reply).mMaybeSentId)

        posts.error = ForumException.Http(502, "Bad Gateway")
        val vote = send(PostHelper.MODE_VOTE_POLL)
        assertNull(vote.mMaybeSentId)
        assertNull(vote.mMaybeSentCause)

        posts.error = null
        posts.answer = PostResult.Refused("您两次发表间隔少于 30 秒")
        assertNull(send(PostHelper.MODE_REPLY_THREAD, draft = reply).mMaybeSentCause)
    }

    @Test
    fun otherFailuresAreNotAnExpiredSession() {
        posts.answer = PostResult.Refused("您两次发表间隔少于 30 秒")
        assertFalse(send(PostHelper.MODE_REPLY_THREAD, draft = reply).mSessionExpired)
    }

    @Test
    fun quickDeletesAndVotesDontGoInTheOutbox() {
        posts.answer = PostResult.Refused("没有权限")
        send(PostHelper.MODE_QUICK_DELETE, info = null)
        send(PostHelper.MODE_VOTE_POLL)

        assertEquals(2, posts.sent.size)
        assertEquals(emptyList<Any>(), runBlocking { outbox.refresh(); outbox.entries.value })
    }

    private class FakePostRepository : PostRepository {
        val sent = mutableListOf<Pair<PostTarget, PostForm>>()

        /** Runs as the forum is asked to take a post. */
        var whileSending: () -> Unit = {}
        val editors = mutableListOf<EditorKind>()
        var answer: PostResult = PostResult.Posted("3000002", "<html></html>")
        var error: Exception? = null
        var editorError: Exception? = null
        var deletable = true

        override suspend fun editor(kind: EditorKind): EditorPage {
            editors += kind
            editorError?.let { throw it }
            return EditorPage("a1b2c3d4", "内容 1", "100001", "h", null, deletable, null, null, null, null, listOf("9000011"), listOf("8000001"), emptyMap(), null)
        }

        override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray) = ImageUpload.Uploaded("1")

        override suspend fun submit(target: PostTarget, form: PostForm): PostResult {
            sent += target to form
            whileSending()
            error?.let { throw it }
            return answer
        }
    }

    private class FakeThreadRepository : ThreadRepository {
        private fun page(): ThreadPage {
            val post = Post("1001", 1, "发表于 2026-11-28 10:00", "200001", "user_1", false, null, null, null, emptyList())
            return ThreadPage("3000002", 2, "主题", 1, 1, listOf(post), null, PageHeader(null, null, 0))
        }
        override suspend fun page(tid: String, page: Int, authorId: String?) = page()
        override suspend fun lastPage(tid: String) = page()
        override suspend fun pageOfPost(pid: String, tid: String?) = page()
        override suspend fun authorId(tid: String) = "200001"
        override suspend fun read(html: String, tid: String?) = page()
        override suspend fun warnings(tid: String, uid: String) = Warnings("t", listOf("r"), "n")
        override suspend fun savedPage(tid: String, page: Int, authorId: String?) = null
        override suspend fun savedLastPage(tid: String) = null
        override suspend fun savedPageOfPost(pid: String, tid: String?) = null
    }

    @Test
    fun aPollThreadIsSentToThePollFormWithItsOptionsEncoded() {
        val poll = PollPost(PollFields(), listOf("面 😀", "饭"), 1, null, hideResults = true)

        val event = send(PostHelper.MODE_NEW_THREAD, post().apply { this.poll = poll })

        val (target, form) = posts.sent.single()
        assertEquals(PostTarget.NewThread(2, "9"), target)
        assertEquals(poll.copy(options = listOf("面 &#128512;", "饭")), form.poll)
        assertEquals(Constants.STATUS_SUCCESS, event.mStatus)
    }

    @Test
    fun aPollIsOnlyForANewThread() {
        send(PostHelper.MODE_REPLY_THREAD, post().apply { poll = PollPost(PollFields(), listOf("a", "b"), 1, null, false) })

        assertNull(posts.sent.single().second.poll)
    }
}
