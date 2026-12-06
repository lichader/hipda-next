package com.lichader.hipdanext.job

import com.lichader.hipdanext.bean.PostBean

class PostEvent : BaseEvent() {
    @JvmField
    var mPostResult: PostBean? = null

    @JvmField
    var mMode = 0
}
