package com.lichader.hipdanext.forum.post

import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.parser.Pages
import com.lichader.hipdanext.forum.parser.between
import org.jsoup.nodes.Document

/** Reads the forum's post editor (`post.php`), following the old `PrePostAsyncTask`. */
internal object EditorParser {

    /**
     * @param quoting whether the editor replies to a post, so its notice fields are read
     * @param poll whether the page is a poll's new-thread form, so its poll fields are read
     * @throws ForumException.Server if the forum refused, saying why; also if [poll] and the form has no poll fields
     * @throws ForumException.Parse if the page has no form
     */
    fun parse(doc: Document, quoting: Boolean, poll: Boolean = false): EditorPage {
        val formhash = doc.selectFirst("input[name=formhash]")?.attr("value")
            ?: throw Pages.errorMessage(doc)?.let { ForumException.Server(it) } ?: ForumException.Parse("No post form")
        val page = Builder(formhash)
        if (poll) page.poll = pollFields(doc) ?: throw ForumException.Server(POLL_NOT_ALLOWED)
        // As before, a missing text box, script or upload token ends the reading there.
        val textBox = doc.selectFirst("textarea") ?: return page.build()
        page.text = textBox.text()
        val script = doc.selectFirst("script") ?: return page.build()
        page.uid = script.data().between("discuz_uid = ", ",")
        page.hash = doc.selectFirst("input[name=hash]")?.attr("value") ?: return page.build()

        page.subject = doc.selectFirst("input[name=subject]")?.attr("value")
        page.deletable = doc.selectFirst("input#delete") != null
        page.maxUploadSize = doc.selectFirst("div.uploadinfo")?.text()?.let(::maxUploadSize)
        if (quoting) {
            page.noticeAuthor = doc.selectFirst("input[name=noticeauthor]")?.attr("value")
            page.noticeAuthorMsg = doc.selectFirst("input[name=noticeauthormsg]")?.attr("value")
            page.noticeTrimStr = doc.selectFirst("input[name=noticetrimstr]")?.attr("value")
        }

        for (img in doc.select("div#unusedimgattachlist table.imglist img")) {
            val id = img.attr("id")
            if ("attachments/" in img.attr("src") && "_" in id) {
                val imageId = id.substringAfterLast("_")
                if (isId(imageId)) page.images += imageId
            }
        }
        for (img in doc.select("div.upfilelist img[id^=image_]")) {
            val imageId = img.attr("id").substring("image_".length)
            if (isId(imageId)) page.images += imageId
        }
        for (link in doc.select("div.upfilelist span a")) {
            val onclick = link.attr("onclick")
            if (!link.attr("href").startsWith("javascript")) continue
            if (onclick.startsWith("insertAttachimgTag")) {
                // <a href="javascript:;" onclick="insertAttachimgTag('2810014')" ...>Hi_160723_2240.jpg</a>
                val imageId = onclick.between("insertAttachimgTag('", "'")
                if (isId(imageId)) page.images += imageId
            } else if (onclick.startsWith("insertAttachTag")) {
                val attachmentId = onclick.between("insertAttachTag('", "'")
                if (isId(attachmentId)) page.attachments += attachmentId
            }
        }

        doc.select("#typeid > option").forEachIndexed { i, option ->
            page.types[option.`val`()] = option.text()
            if (i == 0 || option.attr("selected") == "selected") page.typeId = option.`val`()
        }
        return page.build()
    }

    private const val POLL_NOT_ALLOWED = "这个版块不能发起投票"

    private val visibleName = Regex("^(visib\\w*poll\\w*|poll\\w*visib\\w*)$", RegexOption.IGNORE_CASE)
    private val overtName = Regex("^(overt\\w*|poll\\w*overt\\w*)$", RegexOption.IGNORE_CASE)
    /** "最多可填写 20 个选项" */
    private val maxPollOptions = Regex("最多可填写\\s*(?:<[^>]*>)?\\s*(\\d+)\\s*(?:<[^>]*>)?\\s*个选项")

    /** The poll fields of the form, or null if it has none: the forum does not allow polls here. */
    private fun pollFields(doc: Document): PollFields? {
        val defaults = PollFields()
        val options = doc.select("input[name^=polloption]")
        val polls = doc.selectFirst("input[name=polls]")
        if (options.isEmpty() && polls == null) return null
        val names = doc.select("input[name], select[name]").map { it.attr("name") }
        val maxOptions = maxPollOptions.find(doc.body().html())?.groupValues?.get(1)?.toIntOrNull()
        return PollFields(
            optionsName = options.firstOrNull()?.attr("name") ?: defaults.optionsName,
            multipleName = names.firstOrNull { it.startsWith("multiplepoll") } ?: defaults.multipleName,
            maxChoicesName = names.firstOrNull { it.startsWith("maxchoice") } ?: defaults.maxChoicesName,
            expirationCheckedName = names.firstOrNull { it == "expirationchecked" } ?: defaults.expirationCheckedName,
            expirationName = names.firstOrNull { it == "expiration" } ?: defaults.expirationName,
            visibleName = names.firstOrNull { visibleName.matches(it) } ?: defaults.visibleName,
            overtName = names.firstOrNull { overtName.matches(it) },
            special = doc.selectFirst("input[name=special]")?.attr("value")?.takeIf(String::isNotEmpty) ?: defaults.special,
            polls = polls?.attr("value")?.takeIf(String::isNotEmpty) ?: defaults.polls,
            maxOptions = maxOptions?.takeIf { it >= 2 } ?: defaults.maxOptions,
            maxOptionLength = options.firstNotNullOfOrNull { it.attr("maxlength").toIntOrNull()?.takeIf { n -> n > 0 } } ?: defaults.maxOptionLength,
        )
    }

    /** "文件尺寸: 小于 8MB ..." gives 8 MB, in bytes, if over 1 KB. */
    private fun maxUploadSize(info: String): Int? {
        if ("文件尺寸" !in info) return null
        val size = info.uppercase().between("小于", "B").trim()
        val bytes = try {
            val number = size.substring(0, size.length - 1).toFloat()
            when (size.last()) {
                'K' -> (number * 1024).toInt()
                'M' -> (number * 1024 * 1024).toInt()
                else -> 0
            }.takeIf { number > 0 } ?: 0
        } catch (e: RuntimeException) {
            0
        }
        return bytes.takeIf { it > 1024 }
    }

    private fun isId(text: String) = text.isNotEmpty() && text.all(Char::isDigit)

    private class Builder(val formhash: String) {
        var text: String? = null
        var uid: String? = null
        var hash: String? = null
        var subject: String? = null
        var deletable = false
        var maxUploadSize: Int? = null
        var noticeAuthor: String? = null
        var noticeAuthorMsg: String? = null
        var noticeTrimStr: String? = null
        val images = LinkedHashSet<String>()
        val attachments = LinkedHashSet<String>()
        val types = LinkedHashMap<String, String>()
        var typeId: String? = null
        var poll: PollFields? = null

        fun build() = EditorPage(
            formhash, text, uid, hash, subject, deletable, maxUploadSize, noticeAuthor, noticeAuthorMsg,
            noticeTrimStr, images.toList(), attachments.toList(), types, typeId, poll,
        )
    }
}
