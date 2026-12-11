package com.lichader.hipdanext.bean

/** A search's terms: [forum] "0" is all forums. */
data class SearchBean(
    val query: String = "",
    val author: String = "",
    val uid: String = "",
    val forum: String = "0",
    val searchId: String = "",
    val isFulltext: Boolean = false,
)
