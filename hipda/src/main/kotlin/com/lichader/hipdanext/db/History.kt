package com.lichader.hipdanext.db

/**
 * A thread in the history. [HistoryDao] fills every field, reading an empty text column as empty text and an empty
 * count as null.
 */
class History {

    var tid: String = ""
    var fid: String = ""
    var title: String = ""
    var uid: String = ""
    var username: String = ""
    var postTime: String = ""
    var visitTime: Long = 0
    /** The furthest floor that has been on screen. */
    var seenFloor: Int? = null
    /** The replies the user had seen when they last read the thread. */
    var seenReplies: Int? = null
    /** The thread's replies when a list or the thread itself last gave them. */
    var latestReplies: Int? = null
}
