package com.lichader.hipdanext.forum.report

import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.HiPdaEndpoints
import com.lichader.hipdanext.forum.http.ForumTransport
import com.lichader.hipdanext.forum.parser.Pages
import com.lichader.hipdanext.forum.session.SessionGuard
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI

/** The report form of a post (`misc.php?action=report`), as the forum served it. */
class ReportForm(
    /** Where the form posts to, as a full URL. */
    val action: String,
    /** The hidden fields, formhash among them, in page order. */
    val hidden: List<Pair<String, String>>,
    /** The name of the text field that takes the reason. */
    val reasonField: String,
    /** The longest reason the field takes, if the page says. */
    val maxLength: Int?,
    /** The reasons the page offers to pick from, if it does. */
    val reasons: List<String>,
    /** The form's named submit button, which the forum may look for. */
    val submit: Pair<String, String>?,
)

/** Reporting a post to the moderators. Main-safe; throws [ForumException] on failure. */
interface ReportApi {

    /**
     * Opens the report form of post [pid] in thread [tid] of forum [fid]: one request.
     *
     * @throws ForumException.Server if the forum refuses, saying why
     * @throws ForumException.Parse if the page has no report form
     */
    suspend fun form(fid: Int, tid: String, pid: String): ReportForm

    /**
     * Sends [reason] with [form]: one request, never repeated. Returns the forum's confirmation.
     *
     * @throws ForumException.Server if the forum refuses, such as for a repeated or too frequent report
     * @throws ForumException.Parse if the reply is neither a confirmation nor a refusal
     */
    suspend fun submit(form: ReportForm, reason: String): String
}

class HiPdaReportApi(
    private val transport: ForumTransport,
    private val endpoints: HiPdaEndpoints,
    private val session: SessionGuard,
    private val parseDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ReportApi {

    override suspend fun form(fid: Int, tid: String, pid: String): ReportForm {
        val doc = session.page(endpoints.reportForm(fid, tid, pid))
        return withContext(parseDispatcher) {
            // Found by what it posts to, whatever its id.
            val form = doc.select("form").firstOrNull { "action=report" in it.attr("action") }
                ?: throw Pages.errorMessage(doc)?.let { ForumException.Server(it) } ?: ForumException.Parse("No report form")
            val reason = form.selectFirst("textarea[name]") ?: throw ForumException.Parse("No reason field in the report form")
            val reasonField = reason.attr("name")
            ReportForm(
                action = URI(endpoints.baseUrl).resolve(form.attr("action")).toString(),
                hidden = form.select("input[type=hidden][name]").map { it.attr("name") to it.attr("value") }
                    .filter { it.first != reasonField },
                reasonField = reasonField,
                maxLength = reason.attr("maxlength").toIntOrNull(),
                reasons = form.select("select option").filter { it.attr("value").isNotEmpty() }.map { it.text() }.filter { it.isNotEmpty() },
                submit = form.selectFirst("input[type=submit][name], button[type=submit][name]")?.let { it.attr("name") to it.attr("value") },
            )
        }
    }

    override suspend fun submit(form: ReportForm, reason: String): String {
        val fields = form.hidden + (form.reasonField to reason) + listOfNotNull(form.submit)
        val html = transport.send(form.action, fields).body
        return withContext(parseDispatcher) {
            val doc = Jsoup.parse(html)
            Pages.errorMessage(doc)?.let { throw ForumException.Server(it) }
            // A notice that isn't a success is a refusal too, such as "操作过于频繁".
            doc.selectFirst("div.alert_info")?.let { notice(it) }?.let { throw ForumException.Server(it) }
            val done = doc.selectFirst("div.alert_right") ?: throw ForumException.Parse("Unrecognised reply to the report")
            notice(done).orEmpty()
        }
    }

    /** The text of a message box without its links, or null if it has none. */
    private fun notice(box: Element): String? {
        box.select("a").remove()
        return box.text().takeIf { it.isNotEmpty() }
    }
}
