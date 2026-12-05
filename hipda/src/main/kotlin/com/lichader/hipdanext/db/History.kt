package com.lichader.hipdanext.db

/** A thread in the history. [HistoryDao] fills every field, reading an empty column as empty text. */
class History {

    var tid: String = ""
    var fid: String = ""
    var title: String = ""
    var uid: String = ""
    var username: String = ""
    var postTime: String = ""
    var visitTime: Long = 0
}
