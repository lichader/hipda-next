package com.lichader.hipdanext.data

import com.lichader.hipdanext.data.account.AccountChangedException
import com.lichader.hipdanext.forum.ForumException
import java.net.UnknownHostException

/**
 * Turns a failed forum operation into the text shown to the user, with the texts the app always
 * showed. The forum's own error messages are shown unchanged.
 */
class ForumErrorFormatter(private val isConnected: () -> Boolean) {

    /** The phone has no network, so a request can't reach the forum; screens with something to show don't send it. */
    val offline: Boolean get() = !isConnected()

    fun format(error: Throwable): String = when (error) {
        is ForumException.Server -> error.message
        is ForumException.Parse -> "页面解析错误"
        is ForumException.Refused -> "论坛拒绝了请求，没有说明原因"
        is ForumException.PollsNotAllowed -> "这个版块不能发起投票"
        is ForumException.NotLoggedIn -> "请重新登录"
        is ForumException.RealNameRequired -> "需要通过网页完成实名验证才可以发帖"
        is AccountChangedException -> "登录账号已变更，请重试"
        else -> if (!isConnected()) "请检查网络连接" else when (error) {
            is ForumException.Network ->
                if (error.cause is UnknownHostException) "请检查网络连接." else error.cause.javaClass.simpleName
            is ForumException.Timeout -> "请求超时"
            is ForumException.Http -> "错误代码 (${error.code})"
            else -> error.javaClass.simpleName
        }
    }

    /**
     * Why the forum can't be opened, when [error] is that it can't be reached or that its server failed (5xx), which a
     * page shows in place of its content; null for any other error.
     */
    fun forumDown(error: Throwable): String? {
        val down = error is ForumException.Network || error is ForumException.Timeout || (error is ForumException.Http && error.code >= 500)
        return when {
            !down -> null
            !isConnected() -> NO_NETWORK
            error is ForumException.Http -> "论坛服务器返回 ${error.code}，通常过一会儿就好。"
            error is ForumException.Timeout -> "论坛服务器没有及时回应，通常过一会儿就好。"
            error.cause is UnknownHostException -> "找不到论坛服务器，请检查网络连接。"
            else -> "连不上论坛服务器，请检查网络连接。"
        }
    }

    companion object {
        /** Why the forum can't be opened when the phone has no network. */
        const val NO_NETWORK = "手机没有连上网络，请检查网络连接。"
    }
}
