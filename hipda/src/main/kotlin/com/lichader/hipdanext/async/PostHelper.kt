package com.lichader.hipdanext.async

import android.os.SystemClock
import androidx.annotation.VisibleForTesting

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

    private const val POST_DELAY_IN_SECS: Long = 30

    /** Monotonic, so changing the phone's clock neither ends nor stretches the wait. */
    @VisibleForTesting
    internal var clock: () -> Long = SystemClock::elapsedRealtime

    /** When the last post went, by [clock]; null before the first. */
    private var lastPostAt: Long? = null

    /** Starts the wait before the next post. */
    fun markPosted() {
        lastPostAt = clock()
    }

    /** Forgets the last post, so the next one needs no wait. */
    @VisibleForTesting
    internal fun forgetLastPost() {
        lastPostAt = null
    }

    fun getWaitTimeToPost(): Int {
        val last = lastPostAt ?: return 0
        val delta = (clock() - last) / 1000
        if (POST_DELAY_IN_SECS > delta) {
            return (POST_DELAY_IN_SECS - delta).toInt()
        }
        return 0
    }
}
