package com.lichader.hipdanext.forum.report

import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.HiPdaEndpoints
import com.lichader.hipdanext.forum.TestForumConfig
import com.lichader.hipdanext.forum.fixture
import com.lichader.hipdanext.forum.http.ForumTransport
import com.lichader.hipdanext.forum.session.SessionGuard
import com.lichader.hipdanext.forum.session.SessionRenewer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.URLDecoder
import java.nio.charset.Charset

/** The report API against the synthetic fixtures, served GBK-encoded as the forum does. */
class HiPdaReportApiTest {

    private val gbk = Charset.forName("GBK")
    private val server = MockWebServer().apply { start() }
    private val client = OkHttpClient()
    private val config = TestForumConfig(forumServer = server.url("/").toString().removeSuffix("/"))
    private val transport = ForumTransport(client, config)
    private val api = HiPdaReportApi(transport, HiPdaEndpoints(config), SessionGuard(transport, SessionRenewer { error("not used") }))

    @After
    fun tearDown() {
        server.shutdown()
        client.dispatcher.executorService.shutdown()
    }

    private fun serveHtml(html: String) {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody(Buffer().writeString(html, gbk)))
    }

    private fun serve(fixture: String) = serveHtml(fixture("report/$fixture"))

    private fun form(): ReportForm = runBlocking { api.form(6, "3000001", "4000001") }

    @Test
    fun theFormIsOneGetOfTheReportPage() {
        serve("report-form-synthetic.html")
        form()
        assertEquals(1, server.requestCount)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/forum/misc.php?action=report&fid=6&tid=3000001&pid=4000001", request.path)
    }

    @Test
    fun theFormGivesItsActionHiddenFieldsReasonFieldAndReasons() {
        serve("report-form-synthetic.html")
        val form = form()
        assertEquals(
            server.url("/forum/misc.php?action=report&reportsubmit=yes&fid=6&tid=3000001&pid=4000001").toString(),
            form.action,
        )
        assertEquals(
            listOf(
                "formhash" to "a1b2c3d4",
                "referer" to "http://forum.invalid/forum/viewthread.php?tid=3000001",
                "tid" to "3000001",
            ),
            form.hidden,
        )
        assertEquals("reason", form.reasonField)
        assertEquals(200, form.maxLength)
        assertEquals(listOf("垃圾广告", "违规内容", "恶意灌水"), form.reasons)
        assertEquals("reportsubmit" to "true", form.submit)
    }

    @Test
    fun aFormWithoutReasonsOrALimitStillParses() {
        serveHtml(
            """<form action="misc.php?action=report&amp;reportsubmit=yes"><input type="hidden" name="formhash" value="x">
               <textarea name="message"></textarea></form>""",
        )
        val form = form()
        assertEquals("message", form.reasonField)
        assertNull(form.maxLength)
        assertEquals(emptyList<String>(), form.reasons)
        assertNull(form.submit)
    }

    @Test
    fun aPageWithoutTheFormIsTheForumsRefusalOrAParseError() {
        serveHtml("""<div class="alert_error"><p>对不起，您无权进行此操作。</p></div>""")
        assertEquals("对不起，您无权进行此操作。", assertThrows(ForumException.Server::class.java) { form() }.message)

        serveHtml("<p>nothing</p>")
        assertThrows(ForumException.Parse::class.java) { form() }
    }

    @Test
    fun submitPostsOnceWithEveryHiddenFieldAndTheReasonInGbk() {
        serve("report-form-synthetic.html")
        serve("report-sent-synthetic.html")
        val form = form()
        server.takeRequest()

        val message = runBlocking { api.submit(form, "广告 & 灌水") }

        assertEquals("举报成功，感谢您的反馈。", message)
        assertEquals("the form and the post, nothing else", 2, server.requestCount)
        val post = server.takeRequest()
        assertEquals("POST", post.method)
        assertEquals("/forum/misc.php?action=report&reportsubmit=yes&fid=6&tid=3000001&pid=4000001", post.path)
        val fields = post.body.readUtf8().split("&").map {
            val (name, value) = it.split("=", limit = 2)
            URLDecoder.decode(name, "GBK") to URLDecoder.decode(value, "GBK")
        }
        assertEquals(
            listOf(
                "formhash" to "a1b2c3d4",
                "referer" to "http://forum.invalid/forum/viewthread.php?tid=3000001",
                "tid" to "3000001",
                "reason" to "广告 & 灌水",
                "reportsubmit" to "true",
            ),
            fields,
        )
    }

    private fun refusal(page: String): String? {
        serve("report-form-synthetic.html")
        val form = form()
        serve(page)
        return assertThrows(ForumException.Server::class.java) { runBlocking { api.submit(form, "理由") } }.message
    }

    @Test
    fun anErrorBoxIsTheForumsRefusal() =
        assertEquals("您已经举报过该帖子，请勿重复举报。", refusal("report-refused-synthetic.html"))

    @Test
    fun aNoticeThatIsNotASuccessIsARefusalToo() =
        assertEquals("您的操作过于频繁，请稍后再试。", refusal("report-too-frequent-synthetic.html"))

    @Test
    fun aReplyThatSaysNothingKnownIsAParseErrorAndIsNotSentAgain() {
        serve("report-form-synthetic.html")
        val form = form()
        serveHtml("<p>?</p>")
        assertThrows(ForumException.Parse::class.java) { runBlocking { api.submit(form, "理由") } }
        assertEquals(2, server.requestCount)
    }
}
