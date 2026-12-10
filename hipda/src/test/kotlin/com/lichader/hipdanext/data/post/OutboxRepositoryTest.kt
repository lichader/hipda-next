package com.lichader.hipdanext.data.post

import com.lichader.hipdanext.forum.post.PollPost
import com.lichader.hipdanext.forum.post.PollFields
import com.lichader.hipdanext.ui.PollInput
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.db.ContentDBHelper
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.OutboxDao
import com.lichader.hipdanext.db.OutboxEntry
import com.lichader.hipdanext.db.OutboxState
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumConfig
import com.lichader.hipdanext.forum.HiPdaEndpoints
import com.lichader.hipdanext.forum.http.ForumTransport
import com.lichader.hipdanext.data.account.AccountChangedException
import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.EditorPage
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.RecordedRequest
import com.lichader.hipdanext.forum.post.HiPdaPostApi
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.forum.session.SessionGuard
import com.lichader.hipdanext.forum.session.SessionRenewer
import com.lichader.hipdanext.forum.thread.HiPdaThreadApi
import com.lichader.hipdanext.forum.threads.HiPdaThreadListApi
import java.io.File
import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The outbox against a forum served by MockWebServer, with real pages: what each kind of answer makes of a post, and
 * the requests 检查 and 重发 send, one each.
 */
@RunWith(AndroidJUnit4::class)
class OutboxRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = SingletonEntryPoint.get().settings()
    private val gbk = Charset.forName("GBK")
    private val server = MockWebServer().apply { start() }
    private val client = OkHttpClient.Builder().readTimeout(300, TimeUnit.MILLISECONDS).build()
    private val config = object : ForumConfig {
        override val forumServer = server.url("/").toString().removeSuffix("/")
        override val userAgent = "hipda-next test"
        override val sessionKey = "session-1"
    }
    private val endpoints = HiPdaEndpoints(config)
    private val transport = ForumTransport(client, config)
    private val session = SessionGuard(transport, SessionRenewer { false })
    private val postApi = HiPdaPostApi(endpoints, transport, session)

    /** Form tokens that [PostRepository.submit] refuses as an earlier login's, as [DefaultPostRepository] does. */
    private var staleTokens = emptySet<String>()

    /** The caller is cancelled as the forum's answer comes, before the outbox records it. */
    private var cancelAfterSubmit = false

    /** The editors loaded; only to replace a stale token. */
    private val editors = mutableListOf<EditorKind>()

    /** The forum's posting; the editor is loaded only for a token from an earlier login, and gives `b2c3d4e5`. */
    private val posts = object : PostRepository {
        override suspend fun editor(kind: EditorKind): EditorPage {
            check(staleTokens.isNotEmpty()) { "not loaded" }
            editors += kind
            return EditorPage("b2c3d4e5", null, "200003", "h", null, false, null, null, null, null, emptyList(), emptyList(), emptyMap(), null, null)
        }
        override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray) = error("not loaded")
        override suspend fun submit(target: PostTarget, form: PostForm): PostResult {
            if (form.formhash in staleTokens) throw AccountChangedException()
            return postApi.submit(target, form).also { if (cancelAfterSubmit) currentCoroutineContext().cancel() }
        }
    }
    private val helper = ContentDBHelper(context, SingletonEntryPoint.get().settings())
    private val drafts = ContentDao(helper, settings)
    private val dao = OutboxDao(helper)
    private val outbox = repository(dao)

    private fun repository(dao: OutboxDao) =
        OutboxRepository(dao, posts, HiPdaThreadApi(endpoints, session), HiPdaThreadListApi(endpoints, session), drafts, settings)

    /** A reply to thread 3000001 with the words of user_3's post on the real thread page. */
    private val reply = Draft(PostHelper.MODE_REPLY_THREAD, 2, "3000001", null, 1, 0, null, null, "", "内容 4", null, emptyList())
    private val replyForm = PostForm("a1b2c3d4", "内容 4", newAttachments = listOf("9000001"))

    @Before
    fun setUp() {
        settings.username = "user_3"
        settings.uid = "200003"
    }

    @After
    fun tearDown() {
        server.shutdown()
        client.dispatcher.executorService.shutdown()
    }

    private fun page(fixture: String): MockResponse {
        val text = File("../forum/src/test/resources/fixtures/$fixture").readText()
        return MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(text.toByteArray(gbk)))
    }

    private fun html(text: String) = MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(text.toByteArray(gbk)))

    /** The forum's usual answer to a post: on to the thread. */
    private fun taken() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/forum/viewthread.php?tid=3000001&extra=page%3D1"))
        server.enqueue(page("thread/thread-real.html"))
    }

    private fun send(draft: Draft = reply, form: PostForm = replyForm): Result<PostResult> =
        runCatching { runBlocking { outbox.send(draft, PostTarget.Reply("3000001"), form) } }

    private fun entries(): List<OutboxEntry> = runBlocking {
        outbox.refresh()
        outbox.entries.value
    }

    /** A post already in the outbox, [state], as an earlier send left it. */
    private fun inOutbox(state: OutboxState, draft: Draft = reply, target: PostTarget = PostTarget.Reply("3000001"), form: PostForm = replyForm): Long {
        val id = dao.add(settings.username, draft, target, form, System.currentTimeMillis())
        dao.update(id, state, "earlier")
        return id
    }

    private fun savedDraft(key: String): Draft? {
        drafts.deleteDraftInBackground("nothing").get(5, TimeUnit.SECONDS)
        return drafts.readDraft(key)
    }

    private fun fields(body: String): List<Pair<String, String>> = body.split("&").map {
        val (name, value) = it.split("=", limit = 2)
        URLDecoder.decode(name, "GBK") to URLDecoder.decode(value, "GBK")
    }

    @Test
    fun aPostTheForumTakesLeavesTheOutboxWithItsDraft() {
        drafts.saveDraftInBackground(reply).get(5, TimeUnit.SECONDS)
        taken()

        assertTrue(send().getOrThrow() is PostResult.Posted)

        assertEquals(emptyList<OutboxEntry>(), entries())
        assertNull(savedDraft(reply.key))
    }

    @Test
    fun aPostTheForumRefusesFailedWithTheForumsReason() {
        drafts.saveDraftInBackground(reply).get(5, TimeUnit.SECONDS)
        server.enqueue(html("""<div class="alert_info"><p>您两次发表间隔少于 30 秒，请不要灌水！</p></div>"""))

        assertEquals(PostResult.Refused("您两次发表间隔少于 30 秒，请不要灌水！"), send().getOrThrow())

        val entry = entries().single()
        assertEquals(listOf(OutboxState.FAILED, "您两次发表间隔少于 30 秒，请不要灌水！"), listOf(entry.state, entry.reason))
        assertEquals("the draft stays", "内容 4", savedDraft(reply.key)?.content)
    }

    @Test
    fun aPostTheForumAnswersLoggedOutFailedAsTheSessionExpiredAndKeepsItsDraft() {
        drafts.saveDraftInBackground(reply).get(5, TimeUnit.SECONDS)
        server.enqueue(page("post/submit-logged-out-synthetic.html"))

        assertEquals(PostResult.LoggedOut, send().getOrThrow())

        val entry = entries().single()
        assertEquals(listOf(OutboxState.FAILED, "登录已过期"), listOf(entry.state, entry.reason))
        assertEquals("the draft stays", "内容 4", savedDraft(reply.key)?.content)
        assertEquals("sent once", 1, server.requestCount)
    }

    @Test
    fun aPostThatCouldNotConnectFailedAsNotSent() {
        server.shutdown()

        assertTrue(send().isFailure)

        val entry = entries().single()
        assertEquals(listOf(OutboxState.FAILED, OutboxRepository.NOT_SENT), listOf(entry.state, entry.reason))
    }

    @Test
    fun aPostWithNoAnswerAfterItWentIsUnknown() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        assertTrue(send().isFailure)

        assertTrue("the forum had the post", ("message" to "内容 4") in fields(server.takeRequest().body.readString(gbk)))
        val entry = entries().single()
        assertEquals(listOf(OutboxState.UNKNOWN, "等待论坛回答超时"), listOf(entry.state, entry.reason))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aPostWhoseConnectionDroppedAfterItWentIsUnknownAndNotSentAgain() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        taken()

        assertTrue(send().isFailure)

        assertEquals(OutboxState.UNKNOWN, entries().single().state)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun answersTheAppDoesNotKnowAreUnknown() {
        server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
        server.enqueue(html("<html>?</html>"))
        assertTrue(send().isFailure)
        assertEquals(listOf(OutboxState.UNKNOWN, "论坛出错（HTTP 503）"), entries().single().let { listOf(it.state, it.reason) })
        assertEquals("not sent again as the server asked", 1, server.requestCount)

        assertEquals(PostResult.Refused(null), send().getOrThrow())
        assertEquals(listOf(OutboxState.UNKNOWN, "论坛的回答无法识别"), entries().single().let { listOf(it.state, it.reason) })
    }

    @Test
    fun sendingAgainFromTheSameDraftTakesThePlaceOfTheEarlierPost() {
        inOutbox(OutboxState.UNKNOWN)
        val other = inOutbox(OutboxState.FAILED, reply.copy(tid = "3000009"))
        server.enqueue(html("""<div class="alert_info"><p>拒绝</p></div>"""))

        send()

        assertEquals(listOf(OutboxState.FAILED to "拒绝", OutboxState.FAILED to "earlier"), entries().map { it.state to it.reason })
        assertEquals(other, entries().last().id)
    }

    @Test
    fun aPostLeftSendingWhenTheProcessEndedIsUnknownAndNothingIsSent() {
        // The process before: a post was on its way, a refused one and an unknown one were there.
        val before = OutboxDao(helper)
        before.add(settings.username, reply, PostTarget.Reply("3000001"), replyForm, 1000)
        before.update(before.add(settings.username, reply.copy(tid = "3000002"), PostTarget.Reply("3000002"), replyForm, 2000), OutboxState.FAILED, "拒绝")
        before.update(before.add(settings.username, reply.copy(tid = "3000003"), PostTarget.Reply("3000003"), replyForm, 3000), OutboxState.UNKNOWN, "超时")

        // This process.
        val after = repository(OutboxDao(helper))
        val entries = runBlocking {
            after.refresh()
            after.refresh()
            after.entries.value
        }

        assertEquals(
            listOf(OutboxState.UNKNOWN to "超时", OutboxState.FAILED to "拒绝", OutboxState.UNKNOWN to OutboxDao.INTERRUPTED),
            entries.map { it.state to it.reason },
        )
        assertEquals("nothing is sent or read by itself", 0, server.requestCount)
    }

    @Test
    fun checkFindsTheUsersPostOnTheThreadsLastPage() {
        drafts.saveDraftInBackground(reply).get(5, TimeUnit.SECONDS)
        val id = inOutbox(OutboxState.UNKNOWN)
        server.enqueue(page("thread/thread-real.html"))

        assertEquals(CheckResult.Found, runBlocking { outbox.check(id) })

        assertEquals(1, server.requestCount)
        assertEquals("/forum/redirect.php?goto=lastpost&from=fastpost&tid=3000001", server.takeRequest().path)
        assertEquals(emptyList<OutboxEntry>(), entries())
        assertNull(savedDraft(reply.key))
    }

    @Test
    fun checkDoesNotTakeAnotherUsersPostWithTheSameWords() {
        // user_1 wrote "内容 8" on the page; user_3 didn't.
        val id = inOutbox(OutboxState.UNKNOWN, reply.copy(content = "内容 8"))
        server.enqueue(page("thread/thread-real.html"))

        assertEquals(CheckResult.NotFound, runBlocking { outbox.check(id) })

        assertEquals(1, server.requestCount)
        val entry = entries().single()
        assertEquals(listOf(OutboxState.FAILED, OutboxRepository.NOT_FOUND), listOf(entry.state, entry.reason))
    }

    @Test
    fun checkFindsANewThreadAmongTheForumsNewestThreads() {
        val newThread = Draft(PostHelper.MODE_NEW_THREAD, 2, null, null, 0, 0, null, null, "主题 3", "内容", null, emptyList())
        val found = inOutbox(OutboxState.UNKNOWN, newThread, PostTarget.NewThread(2, null))
        val missing = inOutbox(OutboxState.UNKNOWN, newThread.copy(fid = 6, subject = "主题 4"), PostTarget.NewThread(6, null))
        server.enqueue(page("threads/forumdisplay-real.html"))
        server.enqueue(page("threads/forumdisplay-real.html"))

        assertEquals(CheckResult.Found, runBlocking { outbox.check(found) })
        assertEquals(CheckResult.NotFound, runBlocking { outbox.check(missing) })

        assertEquals(2, server.requestCount)
        assertEquals("/forum/forumdisplay.php?fid=2&page=1&orderby=dateline", server.takeRequest().path)
        assertEquals(listOf(missing), entries().map { it.id })
    }

    @Test
    fun checkIsOnlyForAnUnknownPost() {
        val id = inOutbox(OutboxState.FAILED)

        assertNull(runBlocking { outbox.check(id) })

        assertEquals(0, server.requestCount)
    }

    @Test
    fun aCheckThatCannotReadThePageLeavesThePostAsItWas() {
        val id = inOutbox(OutboxState.UNKNOWN)
        server.enqueue(MockResponse().setResponseCode(500))

        assertTrue(runBlocking { outbox.check(id) } is CheckResult.Failed)

        assertEquals(1, server.requestCount)
        assertEquals(OutboxState.UNKNOWN, entries().single().state)
    }

    /** Each request the forum got, as its method and page, such as `GET redirect.php`. */
    private fun requests(): List<String> = (1..server.requestCount).map {
        val request = server.takeRequest()
        request.method + " " + request.path!!.substringBefore('?').substringAfterLast('/')
    }

    @Test
    fun checkThenResendFindingThePostSendsNothingAndTheDraftGoes() {
        drafts.saveDraftInBackground(reply).get(5, TimeUnit.SECONDS)
        val id = inOutbox(OutboxState.UNKNOWN)
        server.enqueue(page("thread/thread-real.html"))

        assertEquals(Retry.AlreadyPosted, runBlocking { outbox.checkThenResend(id) })

        assertEquals("one look at the last page, and nothing sent", listOf("GET redirect.php"), requests())
        assertEquals(emptyList<OutboxEntry>(), entries())
        assertNull(savedDraft(reply.key))
    }

    @Test
    fun checkThenResendNotFindingThePostLooksOnceAndSendsItOnce() {
        val id = inOutbox(OutboxState.UNKNOWN, reply.copy(content = "内容 8"))
        server.enqueue(page("thread/thread-real.html"))
        taken()

        assertEquals(Retry.Resent(Outcome.Sent), runBlocking { outbox.checkThenResend(id) })

        assertEquals(
            "one look, one post, and the forum's redirect to the thread after it",
            listOf("GET redirect.php", "POST post.php", "GET viewthread.php"),
            requests(),
        )
        assertEquals(emptyList<OutboxEntry>(), entries())
    }

    @Test
    fun checkThenResendThatCannotLookSendsNothing() {
        val id = inOutbox(OutboxState.UNKNOWN)
        server.enqueue(MockResponse().setResponseCode(502))

        assertTrue(runBlocking { outbox.checkThenResend(id) } is Retry.CheckFailed)

        assertEquals(listOf("GET redirect.php"), requests())
        assertEquals(OutboxState.UNKNOWN, entries().single().state)
    }

    @Test
    fun checkThenResendOfAPostThatSurelyDidNotGoOutSendsItWithoutLooking() {
        val id = inOutbox(OutboxState.FAILED)
        taken()

        assertEquals(Retry.Resent(Outcome.Sent), runBlocking { outbox.checkThenResend(id) })

        assertEquals(listOf("POST post.php", "GET viewthread.php"), requests())
    }

    @Test
    fun theOutboxTellsWhichPostADraftWent() {
        val id = inOutbox(OutboxState.UNKNOWN)
        runBlocking { outbox.refresh() }

        assertEquals(id, outbox.idOf(reply.key))
        assertNull(outbox.idOf("reply:other"))
    }

    @Test
    fun resendSendsTheSameRequestOnce() {
        val id = inOutbox(OutboxState.FAILED)
        taken()

        assertEquals(Outcome.Sent, runBlocking { outbox.resend(id) })

        val request = server.takeRequest()
        assertEquals("/forum/post.php?action=reply&tid=3000001&replysubmit=yes", request.path)
        val fields = fields(request.body.readString(gbk))
        assertTrue(("formhash" to "a1b2c3d4") in fields)
        assertTrue(("message" to "内容 4") in fields)
        assertTrue(("attachnew[][description]" to "9000001") in fields)
        assertEquals("one post, and the forum's redirect to the thread", 2, server.requestCount)
        assertEquals(emptyList<OutboxEntry>(), entries())
    }

    @Test
    fun resendThatFailsAgainSaysWhy() {
        val id = inOutbox(OutboxState.UNKNOWN)
        server.enqueue(html("""<div class="alert_info"><p>您的请求来路不正确</p></div>"""))

        assertEquals(Outcome.Failed("您的请求来路不正确"), runBlocking { outbox.resend(id) })

        assertEquals(1, server.requestCount)
        assertEquals(listOf(OutboxState.FAILED, "您的请求来路不正确"), entries().single().let { listOf(it.state, it.reason) })
    }

    @Test
    fun aPostBeingSentIsNotSentAgain() {
        val id = inOutbox(OutboxState.FAILED)
        assertTrue(dao.claim(id))

        assertNull(runBlocking { outbox.resend(id) })

        assertEquals(0, server.requestCount)
    }

    @Test
    fun editPutsThePostBackInItsDraftUnlessTheUserWroteMoreSince() {
        val id = inOutbox(OutboxState.FAILED, reply.copy(images = listOf(com.lichader.hipdanext.db.DraftImage("9000001", null))))

        assertEquals(reply.key, runBlocking { outbox.edit(id) }?.key)
        assertEquals(listOf("内容 4", "9000001"), savedDraft(reply.key)!!.let { listOf(it.content, it.images.single().id) })

        drafts.saveDraftInBackground(reply.copy(content = "内容 4，又写了一句")).get(5, TimeUnit.SECONDS)
        runBlocking { outbox.edit(id) }
        assertEquals("内容 4，又写了一句", savedDraft(reply.key)?.content)
        assertEquals("the post stays until it is sent again or deleted", 1, entries().size)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun deleteRemovesThePostAndItsDraftUnlessTheUserChangedIt() {
        val first = inOutbox(OutboxState.FAILED)
        drafts.saveDraftInBackground(reply).get(5, TimeUnit.SECONDS)
        runBlocking { outbox.delete(first) }
        assertEquals(emptyList<OutboxEntry>(), entries())
        assertNull(savedDraft(reply.key))

        val second = inOutbox(OutboxState.UNKNOWN)
        drafts.saveDraftInBackground(reply.copy(content = "改过了")).get(5, TimeUnit.SECONDS)
        runBlocking { outbox.delete(second) }
        assertEquals(emptyList<OutboxEntry>(), entries())
        assertEquals("改过了", savedDraft(reply.key)?.content)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun theStartOfAPostIsItsWordsWithoutCodes() {
        assertEquals(
            "回复一下看看这个链接",
            OutboxRepository.snippet("[quote]别人的话[/quote]\n回复一下:sweat: {:2_41:} [b]看看[/b][attachimg]9000001[/attachimg]\n这个[url=https://x]链接[/url]"),
        )
        assertEquals("", OutboxRepository.snippet("[attachimg]9000001[/attachimg] 😀"))
    }

    @Test
    fun resendSendsAPollThreadWithItsPollOnceAndEditKeepsThePoll() {
        val input = PollInput(listOf("面", "饭", "饺子"), true, "2", true, "7", hideResults = true, overt = true)
        val newThread = Draft(PostHelper.MODE_NEW_THREAD, 2, null, null, 0, 0, null, null, "晚饭吃什么", "投个票", "9", emptyList(), input)
        val poll = PollPost(PollFields(overtName = "overt"), listOf("面", "饭", "饺子"), 2, 7, hideResults = true, overt = true)
        val id = inOutbox(
            OutboxState.FAILED, newThread, PostTarget.NewThread(2, "9"),
            PostForm("a1b2c3d4", "投个票", subject = "晚饭吃什么", poll = poll),
        )
        assertEquals(input, runBlocking { outbox.edit(id) }.let { savedDraft(newThread.key)?.poll })
        taken()

        assertEquals(Outcome.Sent, runBlocking { outbox.resend(id) })

        val request = server.takeRequest()
        assertEquals("/forum/post.php?action=newthread&fid=2&typeid=9&topicsubmit=yes", request.path)
        assertEquals(
            listOf(
                "special" to "1", "polls" to "yes", "polloption[]" to "面", "polloption[]" to "饭", "polloption[]" to "饺子",
                "multiplepoll" to "1", "maxchoices" to "2", "expirationchecked" to "1", "expiration" to "7",
                "visibilitypoll" to "1", "overt" to "1",
            ),
            fields(request.body.readString(gbk)).dropWhile { it.first != "special" },
        )
        assertEquals("one post, and the forum's redirect to the thread", 2, server.requestCount)
    }

    @Test
    fun anotherAccountsPostIsNotSentCheckedEditedOrDeleted() {
        val id = inOutbox(OutboxState.UNKNOWN)
        settings.username = "user_5"

        runBlocking {
            assertNull(outbox.resend(id))
            assertNull(outbox.checkThenResend(id))
            assertNull(outbox.check(id))
            assertNull(outbox.edit(id))
            outbox.delete(id)
        }

        assertEquals(0, server.requestCount)
        settings.username = "user_3"
        assertEquals(listOf(OutboxState.UNKNOWN), entries().map { it.state })
    }

    @Test
    fun aCheckWhileTheAccountChangesLeavesThePostAsItWas() {
        val id = inOutbox(OutboxState.UNKNOWN, reply.copy(content = "内容 8"))
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                // The user switches accounts while the page is on its way.
                settings.username = "user_5"
                return page("thread/thread-real.html")
            }
        }

        val result = runBlocking { outbox.check(id) }

        assertTrue((result as CheckResult.Failed).error is AccountChangedException)
        settings.username = "user_3"
        assertEquals(OutboxState.UNKNOWN, entries().single().state)
    }

    @Test
    fun resendWithATokenFromAnEarlierLoginLoadsTheEditorOnceForTheCurrentOne() {
        staleTokens = setOf("a1b2c3d4")
        val id = inOutbox(OutboxState.FAILED)
        taken()

        assertEquals(Outcome.Sent, runBlocking { outbox.resend(id) })

        assertEquals(listOf<EditorKind>(EditorKind.Reply("3000001")), editors)
        val fields = fields(server.takeRequest().body.readString(gbk))
        assertTrue(("formhash" to "b2c3d4e5") in fields)
        assertEquals("one post, and the forum's redirect to the thread", 2, server.requestCount)
    }

    @Test
    fun aResendCancelledAsTheForumAnswersIsStillRecorded() {
        val id = inOutbox(OutboxState.FAILED)
        server.enqueue(html("""<div class="alert_info"><p>您的请求来路不正确</p></div>"""))
        cancelAfterSubmit = true

        runBlocking { launch { outbox.resend(id) }.join() }

        // Not left sending, which no 重发 could take again until the app restarts.
        assertEquals(listOf(OutboxState.FAILED, "您的请求来路不正确"), entries().single().let { listOf(it.state, it.reason) })
    }
}
