package com.lichader.hipdanext.bean

/**
 * bean for getting pre post info
 */
class PrePostInfoBean {
    var formhash: String? = null
    var uid: String? = null
    var hash: String? = null
    var subject: String? = null
    var text: String? = ""
    var quoteText: String? = ""
    var typeId: String? = null
    var noticeAuthor: String? = null
    var noticeAuthorMsg: String? = null
    var noticeTrimStr: String? = null
    val attaches: MutableList<String> = ArrayList(0)
    val newAttaches: MutableList<String> = ArrayList(0)
    val deleteAttaches: MutableList<String> = ArrayList(0)
    val allImages: MutableList<String> = ArrayList(0)
    var typeValues: MutableMap<String, String> = LinkedHashMap()
    var isDeleteable = false

    fun addDeleteAttach(attach: String) {
        if (!deleteAttaches.contains(attach))
            deleteAttaches.add(attach)
    }

    fun addNewAttach(attach: String) {
        if (!newAttaches.contains(attach))
            newAttaches.add(attach)
    }

    fun addAttach(attach: String) {
        if (!attaches.contains(attach))
            attaches.add(attach)
    }

    fun addImage(imgId: String) {
        if (!allImages.contains(imgId))
            allImages.add(imgId)
    }
}
