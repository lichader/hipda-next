package com.lichader.hipdanext.job

class ThreadUpdatedEvent : BaseEvent() {
    @JvmField
    var mFid = 0

    @JvmField
    var mTid: String? = null

    @JvmField
    var mTitle: String? = null

    @JvmField
    var mReplyCount = 0
}
