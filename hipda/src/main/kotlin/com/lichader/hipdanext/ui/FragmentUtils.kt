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
                return FragmentArgs.Sms
            } else if (Constants.INTENT_SEARCH == intent.action) {
                return FragmentArgs.Search
            } else if (Constants.INTENT_FAVORITE == intent.action) {
                return FragmentArgs.Favorite
            } else if (Constants.INTENT_NEW_THREAD == intent.action) {
                return FragmentArgs.NewThread()
            } else if (Constants.INTENT_NEW_POSTS == intent.action) {
                return FragmentArgs.NewPosts
            } else {
                val data = intent.data
                if (data != null) {
                    return parseUrl(data.toString())
                }
            }
        }
        return null
    }

    private fun parseNotification(smsCount: Int, threadCount: Int, uid: String?, username: String?): FragmentArgs? = when {
        smsCount == 1 && HiUtils.isValidId(uid) && !TextUtils.isEmpty(username) -> FragmentArgs.SmsDetail(uid, username)
        smsCount > 0 -> FragmentArgs.Sms
        threadCount > 0 -> FragmentArgs.ThreadNotify
        else -> null
    }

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
                    return FragmentArgs.Forum(fid.toInt())
                }
            }
        } else if (url.contains(HiUtils.ForumUrlPattern + "viewthread.php")) {
            if (url.contains("tid")) {
                val tid = Utils.getMiddleString(url, "tid=", "&")
                if (HiUtils.isValidId(tid)) {
                    // Utils.parseInt gives 0 for a number too large for an int (TD-21).
                    val page = Utils.parseInt(Utils.nullToText(Utils.getMiddleString(url, "page=", "&")))
                    return FragmentArgs.Thread(tid, page = page.coerceAtLeast(0))
                }
            }
        } else if (url.contains(HiUtils.ForumUrlPattern + "redirect.php")) {
            val gotoStr = Utils.getMiddleString(url, "goto=", "&")
            if (!TextUtils.isEmpty(gotoStr)) {
                if ("lastpost" == gotoStr) {
                    //goto last post
                    val tid = Utils.getMiddleString(url, "tid=", "&")
                    if (HiUtils.isValidId(tid)) {
                        return FragmentArgs.Thread(tid, ThreadScreenActivity.LAST_PAGE, ThreadScreenActivity.LAST_FLOOR_OF_PAGE)
                    }
                } else if ("findpost" == gotoStr) {
                    //goto specific post by post id
                    val tid = Utils.getMiddleString(url, "ptid=", "&")
                    val postId = Utils.getMiddleString(url, "pid=", "&")

                    if (HiUtils.isValidId(tid) && HiUtils.isValidId(postId)) {
                        return FragmentArgs.Thread(tid, postId = postId)
                    }
                }
            }
        } else if (url.contains(HiUtils.ForumUrlPattern + "gotopost.php")) {
            //goto post by post id
            val postId = Utils.getMiddleString(url, "pid=", "&")

            if (HiUtils.isValidId(postId)) {
                return FragmentArgs.Thread(null, postId = postId)
            }
        } else if (url.contains(HiUtils.ForumUrlPattern + "space.php")) {
            //goto post by post id
            val uid = Utils.getMiddleString(url, "uid=", "&")

            if (HiUtils.isValidId(uid)) {
                return FragmentArgs.UserInfo(uid)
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

    fun showThreadActivity(activity: Activity, skipEnterAnim: Boolean, tid: String?, title: String?, page: Int, floor: Int, pid: String?) {
        ActivityCompat.startActivity(
            activity, ThreadScreenActivity.intent(activity, tid, title, page, floor, pid),
            getAnimBundle(activity, skipEnterAnim),
        )
    }

    fun getAnimBundle(activity: Activity, skipEnterAnim: Boolean): Bundle? {
        val options: ActivityOptionsCompat = if (skipEnterAnim) {
            ActivityOptionsCompat.makeCustomAnimation(activity, R.anim.activity_open_enter, 0)
        } else {
            ActivityOptionsCompat.makeCustomAnimation(activity, R.anim.slide_in_right, 0)
        }
        return options.toBundle()
    }

    fun showUserInfoActivity(activity: Activity, skipEnterAnim: Boolean, uid: String?, username: String?) {
        val intent = Intent(activity, UserInfoActivity::class.java)
        intent.putExtra(UserInfoActivity.ARG_UID, uid)
        intent.putExtra(UserInfoActivity.ARG_USERNAME, username)
        ActivityCompat.startActivity(activity, intent, getAnimBundle(activity, skipEnterAnim))
    }

    fun showSmsActivity(activity: Activity, skipEnterAnim: Boolean, uid: String?, author: String?) {
        val intent = Intent(activity, SmsActivity::class.java)
        intent.putExtra(SmsActivity.ARG_AUTHOR, author)
        intent.putExtra(SmsActivity.ARG_UID, uid)
        ActivityCompat.startActivity(activity, intent, getAnimBundle(activity, skipEnterAnim))
    }

    /** Opens the editor for a new thread in forum `fid`; `sessionExpired` goes on with one the forum didn't take. */
    fun showNewPostActivity(activity: Activity, fid: Int, parentSessionId: String?, sessionExpired: Boolean = false) {
        val intent = Intent(activity, PostActivity::class.java)
        intent.putExtra(PostActivity.ARG_MODE_KEY, PostHelper.MODE_NEW_THREAD)
        intent.putExtra(PostActivity.ARG_FID_KEY, fid)
        intent.putExtra(PostActivity.ARG_PARENT_ID, parentSessionId)
        if (sessionExpired) intent.putExtras(PostActivity.afterSessionExpired(Bundle()))
        ActivityCompat.startActivity(activity, intent, getAnimBundle(activity, true))
    }

    /** Opens the post editor with `args`, which [PostActivity.args] makes. */
    fun showPostActivity(activity: Activity, args: Bundle) {
        val intent = Intent(activity, PostActivity::class.java)
        intent.putExtras(args)
        ActivityCompat.startActivity(activity, intent, getAnimBundle(activity, true))
    }

    /**
     * Opens the screen `args` names, with the opening animation if [skipEnterAnim]. A page of the main screen
     * ([FragmentArgs.isMainScreenPage]) is not a screen of its own: the main screen opens it.
     */
    fun show(activity: FragmentActivity, args: FragmentArgs?, skipEnterAnim: Boolean = false) {
        when (args) {
            is FragmentArgs.Thread -> showThreadActivity(activity, skipEnterAnim, args.tid, "", args.page, args.floor, args.postId)
            is FragmentArgs.UserInfo -> showUserInfoActivity(activity, skipEnterAnim, args.uid, null)
            is FragmentArgs.SmsDetail -> showSmsActivity(activity, skipEnterAnim, args.uid, args.username)
            is FragmentArgs.Forum -> showForum(activity, args.fid)
            is FragmentArgs.NewThread -> showNewPostActivity(activity, args.fid, args.parentId)
            FragmentArgs.Sms, FragmentArgs.ThreadNotify, FragmentArgs.Search, FragmentArgs.Favorite, FragmentArgs.NewPosts, null -> {}
        }
    }

}
