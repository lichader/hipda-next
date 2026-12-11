package com.lichader.hipdanext.job

import com.lichader.hipdanext.bean.PostBean
import com.lichader.hipdanext.db.Draft

/**
 * A post of session [sessionId] in [mode] (`PostHelper.MODE_*`): in progress, then with its [status] and [message]
 * (`Constants.STATUS_*`), and [postResult], the post as sent.
 */
data class PostEvent(
    val mode: Int,
    val sessionId: String?,
    val status: Int,
    val message: String? = null,
    val postResult: PostBean? = null,
    /** The forum answered logged out: the session had expired, and the post was not sent. */
    val sessionExpired: Boolean = false,
    /** The draft the post was written from, if it came from the editor. */
    val draft: Draft? = null,
    /**
     * The post may have gone out without the forum saying so: it is this post in the outbox, which 重发 checks before
     * sending it again. Null otherwise.
     */
    val maybeSentId: Long? = null,
    /** Why it may have gone out, such as 论坛返回 502. */
    val maybeSentCause: String? = null,
)
