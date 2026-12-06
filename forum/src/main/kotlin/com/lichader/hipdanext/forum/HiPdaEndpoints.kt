package com.lichader.hipdanext.forum

import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.PostTarget
import java.net.URLEncoder

/**
 * URLs of the forum's pages. They replace the static `HiUtils.*Url` fields one feature at a
 * time, and are built from [ForumConfig] on each call, so a server change applies at once.
 */
class HiPdaEndpoints(private val config: ForumConfig) {

    val baseUrl: String
        get() = config.forumServer + "/forum/"

    fun viewBlacklist(): String = baseUrl + "pm.php?action=viewblack"

    fun addToBlacklist(): String = baseUrl + "pm.php?action=addblack"

    fun removeFromBlacklist(): String = baseUrl + "pm.php?action=delblack"

    fun userProfile(uid: String): String = baseUrl + "space.php?uid=" + uid

    fun home(): String = baseUrl + "index.php"

    fun myReplies(page: Int): String = baseUrl + "my.php?item=posts&page=" + page

    fun myThreads(page: Int): String = baseUrl + "my.php?item=threads&page=" + page

    fun messages(): String = baseUrl + "pm.php?filter=privatepm"

    fun newMessages(): String = baseUrl + "pm.php?filter=newpm"

    /** The site's settings, outside the forum's folder. */
    fun siteConfig(): String = config.forumServer + "/config.php"

    /** [uid]'s avatar, middle size, on the image server; null if [uid] is not a user ID. */
    fun avatar(uid: String): String? {
        if (uid.isEmpty() || uid.length > AVATAR_DIGITS || !uid.all { it in '0'..'9' }) return null
        val digits = uid.padStart(AVATAR_DIGITS, '0')
        return config.imageHost + "/forum/uc_server/data/avatar/" + digits.substring(0, 3) + "/" +
            digits.substring(3, 5) + "/" + digits.substring(5, 7) + "/" + digits.substring(7, 9) + "_avatar_middle.jpg"
    }

    fun notices(): String = baseUrl + "notice.php"

    /** New posts of the last day; a [searchId] from the first page fetches that search's pages. */
    fun newPosts(searchId: String?, page: Int): String {
        var url = if (searchId.isNullOrEmpty()) baseUrl + "search.php?srchfrom=86400&searchsubmit=yes" else searchById(searchId)
        if (page > 1) url += "&page=" + page
        return url
    }

    /**
     * A search; each page repeats it with `page`. The terms are encoded as GBK whatever the
     * posting encoding is, as the old search did.
     */
    fun search(text: String, author: String, forumId: String, fullText: Boolean, page: Int): String {
        var url = baseUrl + "search.php?srchtype=" + (if (fullText) "fulltext" else "title") +
            "&srchtxt=" + URLEncoder.encode(text, "GBK") +
            "&searchsubmit=true&st=on&srchuname=" + URLEncoder.encode(author, "GBK") +
            "&srchfilter=all&srchfrom=0&before=&orderby=lastpost&ascdesc=desc&srchfid%5B0%5D=" + forumId
        if (page > 1) url += "&page=" + page
        return url
    }

    /** A user's threads; a [searchId] from the first page fetches that search's pages. */
    fun userThreads(uid: String, searchId: String?, page: Int): String {
        var url = if (searchId.isNullOrEmpty()) {
            baseUrl + "search.php?srchfid=all&srchfrom=0&searchsubmit=yes&srchuid=" + uid
        } else {
            searchById(searchId)
        }
        if (page > 1) url += "&page=" + page
        return url
    }

    private fun searchById(searchId: String): String =
        baseUrl + "search.php?searchid=" + searchId + "&orderby=lastpost&ascdesc=desc&searchsubmit=yes"

    fun addSavedThread(item: String, tid: String): String =
        baseUrl + "my.php?item=" + item + "&action=add&inajax=1&ajaxtarget=favorite_msg&tid=" + tid

    fun removeSavedThread(item: String, tid: String): String =
        baseUrl + "my.php?item=" + item + "&action=remove&inajax=1&ajaxtarget=favorite_msg&tid=" + tid

    /** `my.php` lists of saved threads; [item] is `favorites` or `attention`. */
    fun savedThreads(item: String, page: Int): String {
        var url = baseUrl + "my.php?item=" + item + "&type=thread"
        if (page > 1) url += "&page=" + page
        return url
    }

    fun conversation(uid: String): String = baseUrl + "pm.php?daterange=5&uid=" + uid

    /** The message form, whose token the old send read; [uid] is empty for a message to a username. */
    fun messageForm(uid: String): String = baseUrl + "pm.php?daterange=1&uid=" + uid

    /** Sends a message to [uid], or, with null, to the username in the form's `msgto`. */
    fun sendMessage(uid: String?): String =
        baseUrl + "pm.php?action=send&pmsubmit=yes&infloat=yes&inajax=1" + (if (uid != null) "&uid=$uid" else "")

    fun clearConversation(uid: String): String = baseUrl + "pm.php?action=del&uid=" + uid + "&filter=privatepm"

    /** A thread page; with a valid [authorId], only that author's posts. */
    fun threadPage(tid: String, page: Int, authorId: String?): String {
        var url = baseUrl + "viewthread.php?tid=" + tid + "&page=" + page
        if (authorId != null && (authorId.trim().toIntOrNull() ?: 0) > 0) url += "&authorid=" + authorId
        return url
    }

    /** A thread's address, as shared and opened in a browser. */
    fun thread(tid: String): String = baseUrl + "viewthread.php?tid=" + tid

    /** The start of a forum's address, for the user to complete. */
    fun forumPrefix(): String = baseUrl + "forumdisplay.php?fid="

    fun warnings(tid: String, uid: String): String = baseUrl + "misc.php?action=viewwarning&tid=" + tid + "&uid=" + uid

    fun threadLastPage(tid: String): String = baseUrl + "redirect.php?goto=lastpost&from=fastpost&tid=" + tid

    /** The page holding post [pid]; without [tid], the forum finds the thread. */
    fun threadPageOfPost(pid: String, tid: String?): String =
        if (tid.isNullOrEmpty()) baseUrl + "gotopost.php?pid=" + pid else baseUrl + "redirect.php?goto=findpost&pid=" + pid + "&ptid=" + tid

    fun threadList(forumId: Int, page: Int, typeId: String?, orderByPostTime: Boolean): String {
        var url = baseUrl + "forumdisplay.php?fid=" + forumId + "&page=" + page
        if (typeId != null) url += "&filter=type&typeid=" + typeId
        if (orderByPostTime) url += "&orderby=dateline"
        return url
    }

    fun loginForm(): String = baseUrl + "logging.php?action=login"

    fun loginSubmit(): String = baseUrl + "logging.php?action=login&loginsubmit=yes&inajax=1"

    fun editor(kind: EditorKind): String = when (kind) {
        is EditorKind.Reply -> baseUrl + "post.php?action=reply&tid=" + kind.tid
        is EditorKind.ReplyToPost -> baseUrl + "post.php?action=reply&tid=" + kind.tid + "&reppost=" + kind.pid
        is EditorKind.Quote -> baseUrl + "post.php?action=reply&tid=" + kind.tid + "&repquote=" + kind.pid
        is EditorKind.NewThread -> baseUrl + "post.php?action=newthread&fid=" + kind.fid + (if (kind.poll) "&special=1" else "")
        is EditorKind.Edit -> baseUrl + "post.php?action=edit&fid=" + kind.fid + "&tid=" + kind.tid + "&pid=" + kind.pid + "&page=1"
    }

    fun reportForm(fid: Int, tid: String, pid: String): String =
        baseUrl + "misc.php?action=report&fid=" + fid + "&tid=" + tid + "&pid=" + pid

    fun uploadImage(): String = baseUrl + "misc.php?action=swfupload&operation=upload&simple=1&type=image"

    fun submit(target: PostTarget): String = when (target) {
        is PostTarget.Reply -> baseUrl + "post.php?action=reply&tid=" + target.tid + "&replysubmit=yes"
        is PostTarget.NewThread -> baseUrl + "post.php?action=newthread&fid=" + target.fid + "&typeid=" + target.typeId + "&topicsubmit=yes"
        is PostTarget.Edit -> baseUrl + "post.php?action=edit&extra=&editsubmit=yes&mod=&editsubmit=yes&fid=" + target.fid +
            "&tid=" + target.tid + "&pid=" + target.pid + "&page=" + target.page
        is PostTarget.Vote -> baseUrl + "misc.php?action=votepoll&fid=" + target.fid + "&tid=" + target.tid + "&pollsubmit=yes&quickforward=yes&inajax=1"
    }

    private companion object {
        /** Avatar paths split the user ID, padded to nine digits, into folders. */
        const val AVATAR_DIGITS = 9
    }
}
