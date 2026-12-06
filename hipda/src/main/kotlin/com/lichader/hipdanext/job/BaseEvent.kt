package com.lichader.hipdanext.job

open class BaseEvent {
    @JvmField
    var mStatus = 0

    @JvmField
    var mMessage: String? = null

    @JvmField
    var mDetail: String? = null

    @JvmField
    var mSessionId: String? = null
}
