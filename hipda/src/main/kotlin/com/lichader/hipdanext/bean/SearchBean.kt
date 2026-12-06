package com.lichader.hipdanext.bean

class SearchBean {

    var query: String = ""
    var author: String = ""
    var uid: String = ""
    var forum: String = "0"
    var searchId: String = ""
    var isFulltext: Boolean = false

    fun newCopy(): SearchBean {
        val bean = SearchBean()
        bean.author = author
        bean.forum = forum
        bean.isFulltext = isFulltext
        bean.query = query
        bean.uid = uid
        bean.searchId = searchId
        return bean
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false

        val bean = other as SearchBean

        if (isFulltext != bean.isFulltext) return false
        if (query != bean.query) return false
        if (author != bean.author) return false
        if (uid != bean.uid) return false
        if (forum != bean.forum) return false
        return searchId == bean.searchId
    }

    override fun hashCode(): Int {
        var result = query.hashCode()
        result = 31 * result + author.hashCode()
        result = 31 * result + uid.hashCode()
        result = 31 * result + forum.hashCode()
        result = 31 * result + searchId.hashCode()
        result = 31 * result + if (isFulltext) 1 else 0
        return result
    }
}
