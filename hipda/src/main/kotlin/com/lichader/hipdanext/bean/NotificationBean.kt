package com.lichader.hipdanext.bean

/**
 * bean for notification
 */
class NotificationBean {
    // Written on background threads, read on the main thread.
    @Volatile
    var smsCount = 0
    @Volatile
    var threadCount = 0
    @Volatile
    var username: String? = null
    @Volatile
    var uid: String? = null
    @Volatile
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
