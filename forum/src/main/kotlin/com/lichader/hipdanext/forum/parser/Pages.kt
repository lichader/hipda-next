package com.lichader.hipdanext.forum.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

/** Parsing shared by all forum pages. */
internal object Pages {

    /**
     * Puts back the text Cloudflare hides on the way: a name or address that looks like an email shows as
     * "[email protected]", the real text encoded in the element's `data-cfemail`, and a link to it points at
     * `/cdn-cgi/l/email-protection#` and the same code. Run on each page before it is read.
     */
    fun revealEmails(doc: Document) {
        for (link in doc.select("a[href*=/cdn-cgi/l/email-protection#]")) {
            cloudflareEmail(link.attr("href").substringAfter('#'))?.let { link.attr("href", "mailto:$it") }
        }
        for (hidden in doc.select("[data-cfemail]")) {
            val email = cloudflareEmail(hidden.attr("data-cfemail")) ?: continue
            hidden.replaceWith(TextNode(email))
        }
    }

    /** Cloudflare's encoding: hex bytes, the first a key that each of the others is XORed with; null if not that. */
    internal fun cloudflareEmail(code: String): String? {
        if (code.length < 4 || code.length % 2 != 0 || !code.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val bytes = code.chunked(2).map { it.toInt(16) }
        val key = bytes.first()
        val text = bytes.drop(1).map { (it xor key).toByte() }.toByteArray().toString(Charsets.UTF_8)
        return text.takeIf { it.isNotBlank() }
    }

    /**
     * The message of an `inajax` reply: the XML root's text up to its first tag, or empty. The
     * forum puts links and scripts after the message.
     */
    fun ajaxMessage(reply: String): String =
        Jsoup.parse(reply, "", Parser.xmlParser()).select("root").lastOrNull()?.text().orEmpty().substringBefore("<")

    /**
     * The page's form token, or null if the page has none: from a form (`input[name=formhash]`), or
     * else from the logout link in the page header, which carries the same token.
     */
    fun formhash(doc: Document): String? =
        doc.selectFirst("input[name=formhash]")?.`val`()?.takeIf { it.isNotEmpty() }
            ?: doc.selectFirst("div#umenu a[href*=formhash=]")?.attr("href")?.between("formhash=", "&")
                ?.takeIf { it.isNotEmpty() }

    /**
     * Whether the page was served to a logged-out visitor: its header (`div#umenu`) offers login
     * links instead of the account's space link. A page without the header, such as an error
     * page, is not treated as logged out.
     */
    fun isLoggedOut(doc: Document): Boolean {
        val header = doc.selectFirst("div#umenu") ?: return false
        return !header.html().contains("space.php")
    }

    /**
     * The message of the forum's error box (`div.alert_error`) without its links, or null if
     * the page shows none. Pages report most rejected requests this way.
     */
    fun errorMessage(doc: Document): String? {
        val box = doc.selectFirst("div.alert_error") ?: return null
        box.select("a").remove()
        return box.text().takeIf { it.isNotEmpty() }
    }
}

/**
 * The text between the first [start] and the next [end] after it, or "" if [start] is
 * missing. An empty or missing [end] takes the rest of the string. Same behavior as the
 * app's `Utils.getMiddleString`.
 */
internal fun String.between(start: String, end: String): String {
    val from = indexOf(start)
    if (from == -1) return ""
    val startIndex = from + start.length
    val endIndex = if (end.isEmpty()) length else indexOf(end, startIndex).let { if (it == -1) length else it }
    return if (endIndex <= startIndex) "" else substring(startIndex, endIndex)
}
