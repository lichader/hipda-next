package com.lichader.hipdanext.utils

/**
 * some constants
 */
object Constants {
    const val STATUS_SUCCESS = 0
    const val STATUS_IN_PROGRESS = 1
    const val STATUS_FAIL = 7
    const val STATUS_FAIL_ABORT = 8
    const val STATUS_FAIL_RELOGIN = 9

    const val INTENT_NOTIFICATION = "notification"
    const val INTENT_VIEW = "android.intent.action.VIEW"
    const val INTENT_SMS = "sms"
    const val INTENT_SEARCH = "search"
    const val INTENT_NEW_THREAD = "new_thread"
    const val INTENT_FAVORITE = "favorite"
    const val INTENT_NEW_POSTS = "new_posts"

    const val EXTRA_SMS_COUNT = "sms_count"
    const val EXTRA_THREAD_COUNT = "thread_count"
    const val EXTRA_USERNAME = "username"
    const val EXTRA_UID = "uid"

    const val LOAD_TYPE_ALWAYS = "0"
    const val LOAD_TYPE_ONLY_WIFI = "2"

    const val MIN_CLICK_INTERVAL = 600

    const val FILE_SHARE_PREFIX = "Hi_Share_"
}
