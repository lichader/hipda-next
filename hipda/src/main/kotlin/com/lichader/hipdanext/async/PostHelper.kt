package com.lichader.hipdanext.async

/** The post modes, and the wait between posts. Posts are sent by [PostSender]. */
object PostHelper {

    const val MODE_REPLY_THREAD = 0
    const val MODE_REPLY_POST = 1
    const val MODE_QUOTE_POST = 2
    const val MODE_NEW_THREAD = 3
    const val MODE_QUICK_REPLY = 4
    const val MODE_EDIT_POST = 5
    const val MODE_QUICK_DELETE = 6
    const val MODE_VOTE_POLL = 7

    private var LAST_POST_TIME: Long = 0
    private const val POST_DELAY_IN_SECS: Long = 30

    /** Starts the wait before the next post. */
    @JvmStatic
    fun markPosted() {
        LAST_POST_TIME = System.currentTimeMillis()
    }

    @JvmStatic
    fun getWaitTimeToPost(): Int {
        val delta = (System.currentTimeMillis() - LAST_POST_TIME) / 1000
        if (POST_DELAY_IN_SECS > delta) {
            return (POST_DELAY_IN_SECS - delta).toInt()
        }
        return 0
    }
}
