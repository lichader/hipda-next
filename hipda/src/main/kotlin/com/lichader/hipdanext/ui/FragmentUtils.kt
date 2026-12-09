package com.lichader.hipdanext.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.TextUtils
import androidx.core.app.ActivityCompat
import androidx.core.app.ActivityOptionsCompat
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import com.lichader.hipdanext.R
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import com.lichader.hipdanext.utils.Constants
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Utils

/**
 * utils to deal with fragments
 */
object FragmentUtils {

    @JvmStatic
    fun parse(intent: Intent?): FragmentArgs? {
        if (intent != null) {
            if (Constants.INTENT_NOTIFICATION == intent.action) {
                return parseNotification(
                    intent.getIntExtra(Constants.EXTRA_SMS_COUNT, -1),
                    intent.getIntExtra(Constants.EXTRA_THREAD_COUNT, -1),
                    intent.getStringExtra(Constants.EXTRA_UID),
                    intent.getStringExtra(Constants.EXTRA_USERNAME),
                )
            } else if (Constants.INTENT_SMS == intent.action) {
                val args = FragmentArgs()
                args.type = FragmentArgs.TYPE_SMS
                return args
            } else if (Constants.INTENT_SEARCH == intent.action) {
                val args = FragmentArgs()
                args.type = FragmentArgs.TYPE_SEARCH
                return args
            } else if (Constants.INTENT_FAVORITE == intent.action) {
                val args = FragmentArgs()
                args.type = FragmentArgs.TYPE_FAVORITE
                return args
            } else if (Constants.INTENT_NEW_THREAD == intent.action) {
                val args = FragmentArgs()
                args.type = FragmentArgs.TYPE_NEW_THREAD
                return args
            } else if (Constants.INTENT_NEW_POSTS == intent.action) {
                val args = FragmentArgs()
                args.type = FragmentArgs.TYPE_NEW_POSTS
                return args
            } else {
                val data = intent.data
                if (data != null) {
                    return parseUrl(data.toString())
                }
            }
        }
        return null
    }

    private fun parseNotification(smsCount: Int, threadCount: Int, uid: String?, username: String?): FragmentArgs? {
        var args: FragmentArgs? = null
        if (smsCount == 1 &&
            HiUtils.isValidId(uid) &&
            !TextUtils.isEmpty(username)
        ) {
            args = FragmentArgs()
            args.type = FragmentArgs.TYPE_SMS_DETAIL
            args.uid = uid
            args.username = username
        } else if (smsCount > 0) {
            args = FragmentArgs()
            args.type = FragmentArgs.TYPE_SMS
        } else if (threadCount > 0) {
            args = FragmentArgs()
            args.type = FragmentArgs.TYPE_THREAD_NOTIFY
        }
        return args
    }

    @JvmStatic
    fun parseUrl(url: String): FragmentArgs? {
        @Suppress("NAME_SHADOWING")
        var url = url
        // The forum's last-reply link ends in "#lastpost": without this, goto reads "lastpost#lastpost".
        val fragment = url.indexOf('#')
        if (fragment != -1)
            url = url.substring(0, fragment)
        if (url.contains(HiUtils.ForumUrlPattern + "forumdisplay.php")) {
            if (url.contains("fid")) {
                val fid = Utils.getMiddleString(url, "fid=", "&")
                if (HiUtils.isValidId(fid) && HiUtils.isForumValid(fid.toInt())) {
                    val args = FragmentArgs()
                    args.type = FragmentArgs.TYPE_FORUM
                    args.fid = fid.toInt()
                    return args
                }
            }
        } else if (url.contains(HiUtils.ForumUrlPattern + "viewthread.php")) {
            if (url.contains("tid")) {
                val tid = Utils.getMiddleString(url, "tid=", "&")
                if (HiUtils.isValidId(tid)) {
                    val args = FragmentArgs()
                    args.type = FragmentArgs.TYPE_THREAD
                    args.tid = tid

                    // Utils.parseInt gives 0 for a number too large for an int (TD-21).
                    val page = Utils.parseInt(Utils.nullToText(Utils.getMiddleString(url, "page=", "&")))
                    if (page > 0)
                        args.page = page

                    return args
                }
            }
        } else if (url.contains(HiUtils.ForumUrlPattern + "redirect.php")) {
            val gotoStr = Utils.getMiddleString(url, "goto=", "&")
            if (!TextUtils.isEmpty(gotoStr)) {
                if ("lastpost" == gotoStr) {
                    //goto last post
                    val tid = Utils.getMiddleString(url, "tid=", "&")
                    if (HiUtils.isValidId(tid)) {
                        val args = FragmentArgs()
                        args.type = FragmentArgs.TYPE_THREAD

                        args.tid = tid
                        args.page = ThreadScreenActivity.LAST_PAGE
                        args.floor = ThreadScreenActivity.LAST_FLOOR_OF_PAGE

                        return args
                    }
                } else if ("findpost" == gotoStr) {
                    //goto specific post by post id
                    val tid = Utils.getMiddleString(url, "ptid=", "&")
                    val postId = Utils.getMiddleString(url, "pid=", "&")

                    if (HiUtils.isValidId(tid) && HiUtils.isValidId(postId)) {
                        val args = FragmentArgs()
                        args.type = FragmentArgs.TYPE_THREAD

                        args.tid = tid
                        args.postId = postId

                        return args
                    }
                }
            }
        } else if (url.contains(HiUtils.ForumUrlPattern + "gotopost.php")) {
            //goto post by post id
            val postId = Utils.getMiddleString(url, "pid=", "&")

            if (HiUtils.isValidId(postId)) {
                val args = FragmentArgs()
                args.type = FragmentArgs.TYPE_THREAD

                args.postId = postId

                return args
            }
        } else if (url.contains(HiUtils.ForumUrlPattern + "space.php")) {
            //goto post by post id
            val uid = Utils.getMiddleString(url, "uid=", "&")

            if (HiUtils.isValidId(uid)) {
                val args = FragmentArgs()
                args.type = FragmentArgs.TYPE_USER_INFO
                args.uid = uid
                return args
            }
        }
        return null
    }

    /** The main screen comes back to the front and shows forum `fid`, as a link to the forum does. */
    private fun showForum(activity: Activity, fid: Int) {
        val intent = Intent(activity, MainScreenActivity::class.java)
            .setData((HiUtils.ForumServer + "/forum/forumdisplay.php?fid=" + fid).toUri())
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        ActivityCompat.startActivity(activity, intent, null)
    }

    @JvmStatic
    fun showThreadActivity(activity: Activity, skipEnterAnim: Boolean, tid: String?, title: String?, page: Int, floor: Int, pid: String?) {
        ActivityCompat.startActivity(
            activity, ThreadScreenActivity.intent(activity, tid, title, page, floor, pid),
            getAnimBundle(activity, skipEnterAnim),
        )
    }

    @JvmStatic
    fun getAnimBundle(activity: Activity, skipEnterAnim: Boolean): Bundle? {
        val options: ActivityOptionsCompat = if (skipEnterAnim) {
            ActivityOptionsCompat.makeCustomAnimation(activity, R.anim.activity_open_enter, 0)
        } else {
            ActivityOptionsCompat.makeCustomAnimation(activity, R.anim.slide_in_right, 0)
        }
        return options.toBundle()
    }

    @JvmStatic
    fun showUserInfoActivity(activity: Activity, skipEnterAnim: Boolean, uid: String?, username: String?) {
        val intent = Intent(activity, UserInfoActivity::class.java)
        intent.putExtra(UserInfoActivity.ARG_UID, uid)
        intent.putExtra(UserInfoActivity.ARG_USERNAME, username)
        ActivityCompat.startActivity(activity, intent, getAnimBundle(activity, skipEnterAnim))
    }

    @JvmStatic
    fun showSmsActivity(activity: Activity, skipEnterAnim: Boolean, uid: String?, author: String?) {
        val intent = Intent(activity, SmsActivity::class.java)
        intent.putExtra(SmsActivity.ARG_AUTHOR, author)
        intent.putExtra(SmsActivity.ARG_UID, uid)
        ActivityCompat.startActivity(activity, intent, getAnimBundle(activity, skipEnterAnim))
    }

    /** Opens the editor for a new thread in forum `fid`; `sessionExpired` goes on with one the forum didn't take. */
    @JvmStatic
    fun showNewPostActivity(activity: Activity, fid: Int, parentSessionId: String?, sessionExpired: Boolean = false) {
        val intent = Intent(activity, PostActivity::class.java)
        intent.putExtra(PostActivity.ARG_MODE_KEY, PostHelper.MODE_NEW_THREAD)
        intent.putExtra(PostActivity.ARG_FID_KEY, fid)
        intent.putExtra(PostActivity.ARG_PARENT_ID, parentSessionId)
        if (sessionExpired) intent.putExtras(PostActivity.afterSessionExpired(Bundle()))
        ActivityCompat.startActivity(activity, intent, getAnimBundle(activity, true))
    }

    @JvmStatic
    fun showPostActivity(
        activity: Activity, mode: Int, parentSessionId: String?,
        fid: Int, tid: String?, page: Int, postId: String?, floor: Int,
        author: String?, text: String?, quoteText: String?,
    ) {
        showPostActivity(activity, PostActivity.args(mode, parentSessionId, fid, tid, page, postId, floor, author, text, quoteText))
    }

    /** Opens the post editor with `args`, which [PostActivity.args] makes. */
    @JvmStatic
    fun showPostActivity(activity: Activity, args: Bundle) {
        val intent = Intent(activity, PostActivity::class.java)
        intent.putExtras(args)
        ActivityCompat.startActivity(activity, intent, getAnimBundle(activity, true))
    }

    /**
     * Opens the screen `args` names. A page of the main screen ([FragmentArgs.isMainScreenPage]) is not
     * a screen of its own: the main screen opens it.
     */
    @JvmStatic
    fun show(activity: FragmentActivity, args: FragmentArgs?) {
        if (args == null)
            return
        if (args.type == FragmentArgs.TYPE_THREAD) {
            showThreadActivity(activity, args.isSkipEnterAnim, args.tid, "", args.page, args.floor, args.postId)
        } else if (args.type == FragmentArgs.TYPE_USER_INFO) {
            showUserInfoActivity(activity, args.isSkipEnterAnim, args.uid, args.username)
        } else if (args.type == FragmentArgs.TYPE_SMS_DETAIL) {
            showSmsActivity(activity, args.isSkipEnterAnim, args.uid, args.username)
        } else if (args.type == FragmentArgs.TYPE_FORUM) {
            showForum(activity, args.fid)
        } else if (args.type == FragmentArgs.TYPE_NEW_THREAD) {
            showNewPostActivity(activity, args.fid, args.parentId)
        }
    }

}
