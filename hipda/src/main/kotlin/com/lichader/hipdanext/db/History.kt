package com.lichader.hipdanext.db

/**
 * A thread in the history. [HistoryDao] fills every field, reading an empty text column as empty text and an empty
 * count as null.
 */
data class History(
    val tid: String,
    val fid: String,
    val title: String,
    val uid: String,
    val username: String,
    val postTime: String,
    val visitTime: Long,
    /** The furthest floor that has been on screen. */
    val seenFloor: Int?,
    /** The replies the user had seen when they last read the thread. */
    val seenReplies: Int?,
    /** The thread's replies when a list or the thread itself last gave them. */
    val latestReplies: Int?,
)
