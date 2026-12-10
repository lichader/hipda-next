package com.lichader.hipdanext.forum

import java.io.IOException
import java.net.SocketTimeoutException

/**
 * The ways a forum operation can fail. Site adapter functions throw only these, apart from
 * coroutine cancellation. They carry no user-facing text of their own, except [Server],
 * which holds the forum's message.
 */
sealed class ForumException(message: String?, cause: Throwable? = null) : Exception(message, cause) {

    /**
     * The request did not complete: no connection, DNS failure, TLS error, connection reset. [sent] is false only when
     * the request is known not to have gone out ([com.lichader.hipdanext.forum.http.ForumTransport.sendOnce]), so the
     * server cannot have acted on it.
     */
    class Network(override val cause: IOException, val sent: Boolean = true) : ForumException(cause.message, cause)

    /** The server did not answer in time, or could not be reached in time; [sent] as for [Network]. */
    class Timeout(override val cause: IOException, val sent: Boolean = true) : ForumException(cause.message, cause)

    /** The server answered with a non-2xx status. */
    class Http(val code: Int, statusMessage: String) : ForumException("HTTP $code $statusMessage")

    /** The forum rejected the request and said why (its `div.alert_error` text). */
    class Server(override val message: String) : ForumException(message)

    /** The forum refused the request without saying why. */
    class Refused : ForumException("Refused without a reason")

    /** The forum does not take polls in this forum: its new-thread form has no poll fields. */
    class PollsNotAllowed : ForumException("Polls are not allowed in this forum")

    /** The forum served a logged-out page, and logging in again with the stored credentials failed. */
    class NotLoggedIn : ForumException("Not logged in")

    /** The forum sent the account to verify its real name on the web before posting. */
    class RealNameRequired : ForumException("Real-name verification required")

    /** The page did not have the expected structure. */
    class Parse(override val message: String) : ForumException(message)

    companion object {
        fun from(e: IOException, sent: Boolean = true): ForumException =
            if (e is SocketTimeoutException) Timeout(e, sent) else Network(e, sent)
    }
}
