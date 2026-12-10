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
import org.junit.Assert.assertTrue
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
        serve("report-form-real.html")
        form()
        assertEquals(1, server.requestCount)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/forum/misc.php?action=report&fid=6&tid=3000001&pid=4000001", request.path)
    }

    @Test
    fun theFormGivesItsActionHiddenFieldsReasonFieldAndReasons() {
        serve("report-form-real.html")
        val form = form()
        assertEquals(
            server.url("/forum/misc.php?action=report&reportsubmit=yes&infloat=yes").toString(),
            form.action,
        )
        assertEquals(
            listOf(
                "formhash" to "00000000",
                "fid" to "2",
                "tid" to "3479379",
                "pid" to "74996638",
                "handlekey" to "report",
            ),
            form.hidden,
        )
        assertEquals("reason", form.reasonField)
        assertNull(form.maxLength)
        assertEquals(emptyList<String>(), form.reasons)
        assertEquals("the radio labelled 举报, not the checked 推荐", "type" to "0", form.choice)
        assertEquals("reportsubmit" to "提交", form.submit)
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
        assertNull(form.choice)
    }

    @Test
    fun theReportChoiceIsFoundByItsLabelOrElseByValueZero() {
        serveHtml(
            """<form action="misc.php?action=report"><textarea name="reason"></textarea>
               <label><input type="radio" name="kind" value="7" checked> 推荐</label>
               <label><input type="radio" name="kind" value="5"> 举报</label></form>""",
        )
        assertEquals("kind" to "5", form().choice)
        serveHtml(
            """<form action="misc.php?action=report"><textarea name="reason"></textarea>
               <input type="radio" name="kind" value="1" checked> <input type="radio" name="kind" value="0"></form>""",
        )
        assertEquals("kind" to "0", form().choice)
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
        serve("report-form-real.html")
        serve("report-sent-synthetic.html")
        val form = form()
        server.takeRequest()

        val message = runBlocking { api.submit(form, "广告 & 灌水") }

        assertEquals("举报成功，感谢您的反馈。", message)
        assertEquals("the form and the post, nothing else", 2, server.requestCount)
        val post = server.takeRequest()
        assertEquals("POST", post.method)
        assertEquals("/forum/misc.php?action=report&reportsubmit=yes&infloat=yes", post.path)
        val fields = post.body.readUtf8().split("&").map {
            val (name, value) = it.split("=", limit = 2)
            URLDecoder.decode(name, "GBK") to URLDecoder.decode(value, "GBK")
        }
        assertEquals(
            listOf(
                "formhash" to "00000000",
                "fid" to "2",
                "tid" to "3479379",
                "pid" to "74996638",
                "handlekey" to "report",
                "type" to "0",
                "reason" to "广告 & 灌水",
                "reportsubmit" to "提交",
            ),
            fields,
        )
    }

    private fun refusal(page: String): String? {
        serve("report-form-real.html")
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
        serve("report-form-real.html")
        val form = form()
        serveHtml("<p></p>")
        assertThrows(ForumException.Parse::class.java) { runBlocking { api.submit(form, "理由") } }
        assertEquals(2, server.requestCount)
    }

    private fun answer(reply: String): Result<String> {
        serve("report-form-real.html")
        val form = form()
        serveHtml(reply)
        return runCatching { runBlocking { api.submit(form, "理由") } }
    }

    @Test
    fun anInajaxReplyIsReadThroughItsCdataWrapper() {
        val ok = """<?xml version="1.0" encoding="gbk"?><root><![CDATA[举报成功<script type="text/javascript" reload="1">if(typeof submithandle_report=='function') {submithandle_report('viewthread.php?tid=3479379');}</script>]]></root>"""
        assertEquals("举报成功", answer(ok).getOrThrow())

        val refused = """<?xml version="1.0" encoding="gbk"?><root><![CDATA[您已经举报过该帖子<script type="text/javascript" reload="1">if(typeof errorhandle_report=='function') {errorhandle_report('您已经举报过该帖子');}</script>]]></root>"""
        assertEquals("您已经举报过该帖子", (answer(refused).exceptionOrNull() as ForumException.Server).message)

        val box = """<?xml version="1.0" encoding="gbk"?><root><![CDATA[<div class="alert_error"><p>您的操作过于频繁。</p></div>]]></root>"""
        assertEquals("您的操作过于频繁。", (answer(box).exceptionOrNull() as ForumException.Server).message)
    }

    @Test
    fun aRefusalWithoutTextIsTyped() {
        val refused = """<?xml version="1.0" encoding="gbk"?><root><![CDATA[<script type="text/javascript" reload="1">if(typeof errorhandle_report=='function') {errorhandle_report('');}</script>]]></root>"""
        assertTrue(answer(refused).exceptionOrNull() is ForumException.Refused)
    }

    @Test
    fun aReportIsNotSentAgainWhenTheServerAsksForIt() {
        serve("report-form-real.html")
        val form = form()
        // OkHttp repeats a form at once for a 503 that says to retry after 0 seconds, unless it may go only once.
        server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
        serve("report-sent-synthetic.html")

        assertThrows(ForumException.Http::class.java) { runBlocking { api.submit(form, "理由") } }

        assertEquals("the form and one report", 2, server.requestCount)
    }

    @Test
    fun aFormWithAnInvalidActionIsAParseError() {
        serveHtml("""<form action="misc.php?action=report&amp;x=a b"><textarea name="reason"></textarea></form>""")
        assertThrows(ForumException.Parse::class.java) { form() }
    }

    @Test
    fun aBareMessageIsShownAsARefusalNotAsASuccess() {
        val bare = """<?xml version="1.0" encoding="gbk"?><root><![CDATA[对不起，您还未登录，无法进行此操作。]]></root>"""
        assertEquals("对不起，您还未登录，无法进行此操作。", (answer(bare).exceptionOrNull() as ForumException.Server).message)
    }
}
