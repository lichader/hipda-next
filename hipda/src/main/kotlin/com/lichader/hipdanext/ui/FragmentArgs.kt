package com.lichader.hipdanext.ui

/** Where a link, a notification or a shortcut goes: [FragmentUtils.parse] reads it, [FragmentUtils.show] opens it. */
sealed interface FragmentArgs {

    /** Forum [fid]'s thread list, on the main screen. */
    data class Forum(val fid: Int) : FragmentArgs

    /** Thread [tid] at [page] and [floor] (0 for the defaults), or the post [postId], in thread [tid] if it is known. */
    data class Thread(val tid: String?, val page: Int = 0, val floor: Int = 0, val postId: String? = null) : FragmentArgs

    /** User [uid]'s profile. */
    data class UserInfo(val uid: String) : FragmentArgs

    /** The conversation with user [uid], [username]. */
    data class SmsDetail(val uid: String?, val username: String?) : FragmentArgs

    /** The editor for a new thread in forum [fid], from the screen of session [parentId]. */
    data class NewThread(val fid: Int = 0, val parentId: String? = null) : FragmentArgs

    /** 消息's list of messages. */
    data object Sms : FragmentArgs

    /** 消息's list of notices. */
    data object ThreadNotify : FragmentArgs

    data object Search : FragmentArgs

    data object Favorite : FragmentArgs

    data object NewPosts : FragmentArgs

    /** Whether this is a page of the main screen: 消息 on either list, 收藏, 今日新帖 or the search. */
    val isMainScreenPage: Boolean
        get() = this == Sms || this == ThreadNotify || this == Favorite || this == NewPosts || this == Search
}
