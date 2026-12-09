package com.lichader.hipdanext.job

import com.lichader.hipdanext.bean.PostBean
import com.lichader.hipdanext.db.Draft

class PostEvent : BaseEvent() {
    @JvmField
    var mPostResult: PostBean? = null

    @JvmField
    var mMode = 0

    /** The forum answered logged out: the session had expired, and the post was not sent. */
    @JvmField
    var mSessionExpired = false

    /** The draft the post was written from, if it came from the editor. */
    @JvmField
    var mDraft: Draft? = null

    /**
     * The post may have gone out without the forum saying so: it is this post in the outbox, which 重发 checks before
     * sending it again. Null otherwise.
     */
    @JvmField
    var mMaybeSentId: Long? = null

    /** Why it may have gone out, such as 论坛返回 502. */
    @JvmField
    var mMaybeSentCause: String? = null
}
