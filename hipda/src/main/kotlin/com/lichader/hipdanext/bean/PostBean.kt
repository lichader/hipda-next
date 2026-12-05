package com.lichader.hipdanext.bean

/**
 * Used for post arguments
 */
class PostBean {

    var tid: String? = null
    var pid: String? = null
    var fid = 0
    var floor = 0
    var page = 0
    var subject: String? = null
    var content: String? = null
    var typeid: String? = null
    var status = 0
    var message: String? = null
    var isDelete = false
    var pollAnswers: List<String>? = null
}
