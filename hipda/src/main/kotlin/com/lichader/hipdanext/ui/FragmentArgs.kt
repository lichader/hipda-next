package com.lichader.hipdanext.ui

/**
 * arguments for start fragments
 */
class FragmentArgs {

    var type = 0
    var fid = 0
    var tid: String? = null
    var postId: String? = null
    var page = 0
    var floor = 0
    var uid: String? = null
    var username: String? = null
    var isSkipEnterAnim = false
    var parentId: String? = null

    /** Whether this is a page of the main screen: 消息 on either list, 收藏, 今日新帖 or the search. */
    val isMainScreenPage: Boolean
        get() = type == TYPE_SMS || type == TYPE_THREAD_NOTIFY || type == TYPE_FAVORITE ||
            type == TYPE_NEW_POSTS || type == TYPE_SEARCH

    companion object {
        const val TYPE_FORUM = 0
        const val TYPE_THREAD = 1
        const val TYPE_USER_INFO = 2
        const val TYPE_SMS = 3
        const val TYPE_THREAD_NOTIFY = 4
        const val TYPE_SMS_DETAIL = 5
        const val TYPE_SEARCH = 6
        const val TYPE_FAVORITE = 7
        const val TYPE_NEW_THREAD = 8
        const val TYPE_NEW_POSTS = 9
    }
}
