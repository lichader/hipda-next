package com.lichader.hipdanext.bean

/**
 * bean for notification
 */
class NotificationBean {
    var smsCount = 0
    var threadCount = 0
    var username: String? = null
    var uid: String? = null
    var content: String? = null

    fun clearSmsCount() {
        this.smsCount = 0
        this.uid = ""
        this.username = ""
        this.content = ""
    }

    fun clearThreadCount() {
        this.threadCount = 0
    }

    override fun toString(): String {
        return "SMS=$smsCount, THREAD=$threadCount"
    }

    fun hasNew(): Boolean {
        return smsCount > 0 || threadCount > 0
    }
}
