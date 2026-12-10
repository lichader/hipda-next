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
    /** The radio choice that makes it a report rather than a recommendation: the group's name and its value. */
    val choice: Pair<String, String>?,
    /** The form's named submit button, which the forum may look for. */
    val submit: Pair<String, String>?,
)

private val CDATA = Regex("<!\\[CDATA\\[(.*?)]]>", RegexOption.DOT_MATCHES_ALL)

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
     * @throws ForumException.Refused if the forum refuses without saying why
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
            val action = try {
                URI(endpoints.baseUrl).resolve(form.attr("action")).toString()
            } catch (e: IllegalArgumentException) {
                throw ForumException.Parse("Invalid report form action: ${e.message}")
            }
            ReportForm(
                action = action,
                hidden = form.select("input[type=hidden][name]").map { it.attr("name") to it.attr("value") }
                    .filter { it.first != reasonField },
                reasonField = reasonField,
                maxLength = reason.attr("maxlength").toIntOrNull(),
                reasons = form.select("select option").filter { it.attr("value").isNotEmpty() }.map { it.text() }.filter { it.isNotEmpty() },
                choice = reportChoice(form),
                submit = form.selectFirst("input[type=submit][name], button[type=submit][name]")?.let { it.attr("name") to it.attr("value") },
            )
        }
    }

    override suspend fun submit(form: ReportForm, reason: String): String {
        val fields = form.hidden + listOfNotNull(form.choice) + (form.reasonField to reason) + listOfNotNull(form.submit)
        // Sent once: OkHttp must not send it again by itself, which would report the post twice.
        val html = transport.sendOnce(form.action, fields).body
        return withContext(parseDispatcher) { result(html) }
    }

    /**
     * The forum's answer to a report, as a message page or as an `inajax` reply (`<root><![CDATA[...]]></root>`),
     * whose text comes with a script that calls `submithandle_…` on success and `errorhandle_…` on a refusal.
     */
    private fun result(reply: String): String {
        val html = CDATA.find(reply)?.groupValues?.get(1) ?: reply
        val doc = Jsoup.parse(html)
        Pages.errorMessage(doc)?.let { throw ForumException.Server(it) }
        // A notice that isn't a success is a refusal too, such as "操作过于频繁".
        doc.selectFirst("div.alert_info")?.let { notice(it) }?.let { throw ForumException.Server(it) }
        doc.selectFirst("div.alert_right")?.let { return notice(it).orEmpty() }
        val scripts = doc.select("script").joinToString("\n") { it.data() }
        doc.select("script").remove()
        val text = notice(doc.body()).orEmpty()
        return when {
            "errorhandle_" in scripts -> throw if (text.isEmpty()) ForumException.Refused() else ForumException.Server(text)
            "submithandle_" in scripts -> text
            // A bare message says nothing of how it went, so it is shown as a refusal rather than a success.
            text.isNotEmpty() -> throw ForumException.Server(text)
            else -> throw ForumException.Parse("Unrecognised reply to the report")
        }
    }

    /** The radio of the choice named 举报, or else the one with value 0: the form is shared with 推荐. */
    private fun reportChoice(form: Element): Pair<String, String>? {
        val radios = form.select("input[type=radio][name]")
        val radio = radios.firstOrNull { it.parent()?.text().orEmpty().contains("举报") }
            ?: radios.firstOrNull { it.attr("value") == "0" }
        return radio?.let { it.attr("name") to it.attr("value") }
    }

    /** The text of a message box without its links, or null if it has none. */
    private fun notice(box: Element): String? {
        box.select("a").remove()
        return box.text().takeIf { it.isNotEmpty() }
    }
}
