package com.lichader.hipdanext.data.post

import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.account.AccountChangedException
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.OutboxDao
import com.lichader.hipdanext.db.OutboxEntry
import com.lichader.hipdanext.db.OutboxState
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.forum.thread.ThreadApi
import com.lichader.hipdanext.forum.threads.ThreadListApi
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** What became of a post the outbox sent. */
sealed interface Outcome {
    /** The forum took it. */
    data object Sent : Outcome

    /** Nothing was posted: the request did not go out, or the forum refused it, saying [reason]. */
    data class Failed(val reason: String) : Outcome

    /** The request may have reached the forum, which did not say whether it took the post. */
    data class Unknown(val reason: String) : Outcome
}

/** What 检查 found. */
sealed interface CheckResult {
    /** The post is on the forum: it left the outbox. */
    data object Found : CheckResult

    /** The forum doesn't show it: it is [OutboxState.FAILED] now. */
    data object NotFound : CheckResult

    /** The forum's page could not be read; the post stays as it was. */
    data class Failed(val error: Exception) : CheckResult
}

/** What 重发 after a post that may have gone out did ([OutboxRepository.checkThenResend]). */
sealed interface Retry {
    /** 检查 found the post on the forum: nothing was sent, and it left the outbox with its draft. */
    data object AlreadyPosted : Retry

    /** The forum didn't show it, or it surely hadn't gone out: it was sent again, once, with this [outcome]. */
    data class Resent(val outcome: Outcome) : Retry

    /** The page to look on could not be read: nothing was sent, and the post stays as it was. */
    data class CheckFailed(val error: Exception) : Retry
}

/**
 * The outbox (TD-23): each post sent from the editor is kept here, with all it takes to send it again, before its
 * request goes out. The forum taking it removes it, with its draft. A post that did not reach the forum, or that the
 * forum refused, stays [OutboxState.FAILED]; one whose request may have reached the forum without an answer stays
 * [OutboxState.UNKNOWN]. A post is never sent again by itself: only the user's 重发 sends it again, once, and 检查
 * reads one forum page. Main-safe.
 */
@Singleton
class OutboxRepository internal constructor(
    private val dao: OutboxDao,
    private val posts: PostRepository,
    private val threads: ThreadApi,
    private val threadLists: ThreadListApi,
    private val drafts: ContentDao,
    private val settings: HiSettingsHelper,
    /** Where the outbox's table is read and written. */
    private val database: CoroutineDispatcher,
) {

    @Inject
    constructor(
        dao: OutboxDao,
        posts: PostRepository,
        threads: ThreadApi,
        threadLists: ThreadListApi,
        drafts: ContentDao,
        settings: HiSettingsHelper,
    ) : this(dao, posts, threads, threadLists, drafts, settings, Dispatchers.IO)

    private val _entries = MutableStateFlow<List<OutboxEntry>>(emptyList())

    /** The current account's posts in the outbox, newest first, as [refresh] last read them. */
    val entries: StateFlow<List<OutboxEntry>> = _entries.asStateFlow()

    /** The posts being checked now, which aren't checked again meanwhile. */
    private val checking = mutableSetOf<Long>()

    /** Reads the current account's posts again. */
    suspend fun refresh() {
        _entries.value = io { dao.entries(settings.username) }
    }

    /**
     * Sends [form] to [target] once, as [PostRepository.submit] does, keeping it in the outbox first, from [draft]. It
     * takes the place of the posts sent before from the same draft. Returns the forum's answer, or throws what
     * [PostRepository.submit] threw.
     */
    suspend fun send(draft: Draft, target: PostTarget, form: PostForm): PostResult {
        val id = io { dao.add(settings.username, draft, target, form, System.currentTimeMillis()) }
        refresh()
        val attempt = attempt(id, draft.key) { posts.submit(target, form) }
        attempt.error?.let { throw it }
        return attempt.result!!
    }

    /**
     * 重发: sends the current account's post [id] again, once, with the request that went before. Its form token is
     * refused if it came from an editor loaded before a later login ([PostRepository.submit]); the post's editor is then
     * loaded again for the current one, one more request. Null if it isn't the current account's post in the outbox,
     * or is being sent.
     */
    suspend fun resend(id: Long): Outcome? {
        val username = settings.username
        val entry = io { if (dao.claim(id, username)) dao.entry(id, username) else null } ?: return null
        refresh()
        val outcome = attempt(id, entry.draft.key) { resubmit(entry.target, entry.form) }.outcome
        if (outcome == Outcome.Sent && (entry.target !is PostTarget.Edit || entry.form.delete)) PostHelper.markPosted()
        return outcome
    }

    /**
     * 重发 for post [id], which may have gone out: a post that may be on the forum is [check]ed first, one page, and
     * sent again, once, only if the forum doesn't show it; one that surely didn't go out is sent again at once. Null if
     * it isn't in the outbox, or is being sent or checked.
     */
    suspend fun checkThenResend(id: Long): Retry? {
        val entry = io { dao.entry(id, settings.username) } ?: return null
        if (entry.state == OutboxState.UNKNOWN) {
            when (val checked = check(id) ?: return null) {
                CheckResult.Found -> return Retry.AlreadyPosted
                is CheckResult.Failed -> return Retry.CheckFailed(checked.error)
                CheckResult.NotFound -> Unit
            }
        }
        return resend(id)?.let(Retry::Resent)
    }

    /** The post in the outbox sent from draft [key], as [entries] last read it; null if there is none. */
    fun idOf(key: String): Long? = entries.value.firstOrNull { it.draft.key == key }?.id

    /**
     * 检查: whether [OutboxState.UNKNOWN] post [id] is on the forum, from one page: the thread's last page for a reply,
     * the post's page for an edit, or the forum's newest threads for a new thread. A post found there by this account,
     * with the start of the post's text (or a new thread's subject), leaves the outbox; one not found is
     * [OutboxState.FAILED]. Null if the post isn't [OutboxState.UNKNOWN], or is being checked.
     */
    suspend fun check(id: Long): CheckResult? {
        val username = settings.username
        val entry = io { dao.entry(id, username) }?.takeIf { it.state == OutboxState.UNKNOWN } ?: return null
        if (!synchronized(checking) { checking.add(id) }) return null
        try {
            val found = try {
                isOnForum(entry)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return CheckResult.Failed(e)
            }
            // The page was read for another account than the post's, whose posts it can't tell.
            if (settings.username != username) return CheckResult.Failed(AccountChangedException())
            if (found) {
                record(id, entry.draft.key, Outcome.Sent)
            } else {
                io { dao.update(id, OutboxState.FAILED, NOT_FOUND) }
                refresh()
            }
            return if (found) CheckResult.Found else CheckResult.NotFound
        } finally {
            synchronized(checking) { checking.remove(id) }
        }
    }

    /**
     * 编辑: the draft of post [id], which the editor then restores. A draft the user saved for the same post meanwhile
     * is kept; else the post's goes in its place, its images without thumbnails. Null if the post isn't in the outbox.
     */
    suspend fun edit(id: Long): Draft? {
        val entry = io { dao.entry(id, settings.username) } ?: return null
        // The drafts are read and written in turn, so the editor finds this one.
        if (drafts.draft(entry.draft.key) == null) drafts.saveDraftInBackground(entry.draft)
        return entry.draft
    }

    /** 删除: post [id] leaves the outbox, and its draft too unless the user changed it since. */
    suspend fun delete(id: Long) {
        val entry = io { dao.entry(id, settings.username) } ?: return
        io { dao.remove(id) }
        refresh()
        val draft = drafts.draft(entry.draft.key)
        if (draft != null && draft.content == entry.draft.content && draft.subject == entry.draft.subject) {
            drafts.deleteDraftInBackground(entry.draft.key)
        }
    }

    /** A request's answer or failure, and what that makes of the post. */
    private class Attempt(val result: PostResult?, val error: Exception?, val outcome: Outcome)

    /** Sends post [id] once with [submit] and records its [Outcome]. */
    private suspend fun attempt(id: Long, key: String, submit: suspend () -> PostResult): Attempt {
        val attempt = try {
            val result = submit()
            Attempt(result, null, outcomeOf(result))
        } catch (e: CancellationException) {
            withContext(NonCancellable) { record(id, key, Outcome.Unknown(INTERRUPTED)) }
            throw e
        } catch (e: Exception) {
            Attempt(null, e, outcomeOf(e))
        }
        // Recorded even if the caller is cancelled meanwhile, so the post isn't left sending.
        withContext(NonCancellable) { record(id, key, attempt.outcome) }
        return attempt
    }

    /**
     * [PostRepository.submit], and if it refused [form]'s token as an earlier login's, before anything went out, again
     * with the token of the post's editor loaded now. A post with no editor, a vote, is refused.
     */
    private suspend fun resubmit(target: PostTarget, form: PostForm): PostResult = try {
        posts.submit(target, form)
    } catch (e: AccountChangedException) {
        val kind = when (target) {
            is PostTarget.Reply -> EditorKind.Reply(target.tid)
            is PostTarget.NewThread -> EditorKind.NewThread(target.fid, poll = form.poll != null)
            is PostTarget.Edit -> EditorKind.Edit(target.fid, target.tid, target.pid)
            is PostTarget.Vote -> throw e
        }
        val token = try {
            posts.editor(kind).formhash
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw NotSentException(e)
        }
        posts.submit(target, form.withFormhash(token))
    }

    /** Loading what a post needs before it is sent failed, so it was not sent. */
    private class NotSentException(cause: Exception) : Exception(cause)

    private suspend fun record(id: Long, key: String, outcome: Outcome) {
        io {
            when (outcome) {
                // Only now is the draft done with.
                Outcome.Sent -> {
                    dao.remove(id)
                    // After the editor's last save of it, which went before.
                    drafts.deleteDraftInBackground(key)
                }
                is Outcome.Failed -> dao.update(id, OutboxState.FAILED, outcome.reason)
                is Outcome.Unknown -> dao.update(id, OutboxState.UNKNOWN, outcome.reason)
            }
        }
        refresh()
    }

    private suspend fun isOnForum(entry: OutboxEntry): Boolean = when (val target = entry.target) {
        is PostTarget.NewThread -> {
            val subject = snippet(entry.draft.subject)
            threadLists.page(target.fid, 1, null, orderByPostTime = true).threads.any {
                isMine(it.author, it.authorId) && subject.isNotEmpty() && subject in letters(it.title)
            }
        }
        is PostTarget.Edit -> {
            val post = threads.pageOfPost(target.pid, target.tid).posts.firstOrNull { it.pid == target.pid }
            if (entry.form.delete) post == null else post != null && matches(post, entry)
        }
        is PostTarget.Reply -> threads.lastPage(target.tid).posts.any { isMine(it.author, it.uid) && matches(it, entry) }
        is PostTarget.Vote -> false
    }

    private fun isMine(author: String, uid: String): Boolean {
        val myUid = settings.uid
        return if (!myUid.isNullOrEmpty() && uid.isNotEmpty()) uid == myUid else author.equals(settings.username, ignoreCase = true)
    }

    /**
     * Whether [post] is [entry]'s: it has the start of the post's text, or for a post with no words to look for, such
     * as only images, it was posted since.
     */
    private fun matches(post: Post, entry: OutboxEntry): Boolean {
        val start = snippet(entry.draft.content)
        if (start.isNotEmpty()) return start in letters(text(post))
        val posted = postTime(post.time) ?: return false
        return posted >= entry.time - CLOCK_MARGIN_MS
    }

    private suspend fun <T> io(block: () -> T): T = withContext(database) { block() }

    companion object {
        const val NOT_SENT = "没有发出"
        const val NOT_FOUND = "论坛上没有找到这条帖子"
        const val INTERRUPTED = "发送被中断"
        const val LOGGED_OUT = "登录已过期"

        /** The forum's clock and the device's may differ, and the forum shows minutes only. */
        private const val CLOCK_MARGIN_MS = 2 * 60 * 1000L
        private const val SNIPPET_LENGTH = 20

        /** What [result] makes of a post. An answer the app doesn't recognise may be a post taken, so it is unknown. */
        fun outcomeOf(result: PostResult): Outcome = when (result) {
            is PostResult.Posted, PostResult.ThreadDeleted -> Outcome.Sent
            PostResult.LoggedOut -> Outcome.Failed(LOGGED_OUT)
            is PostResult.Refused -> result.message?.takeIf { it.isNotBlank() }?.let { Outcome.Failed(it) }
                ?: Outcome.Unknown("论坛的回答无法识别")
        }

        /** What a failed request makes of a post: [Outcome.Failed] only if it surely didn't reach the forum. */
        fun outcomeOf(e: Exception): Outcome = when {
            e is ForumException.Network && !e.sent -> Outcome.Failed(NOT_SENT)
            e is ForumException.Timeout && !e.sent -> Outcome.Failed(NOT_SENT)
            // Refused before it was sent: the account changed since the editor loaded.
            e is AccountChangedException -> Outcome.Failed(NOT_SENT)
            e is NotSentException -> Outcome.Failed(NOT_SENT)
            e is ForumException.Timeout -> Outcome.Unknown("等待论坛回答超时")
            e is ForumException.Network -> Outcome.Unknown("发出后连接中断")
            e is ForumException.Http -> Outcome.Unknown("论坛出错（HTTP ${e.code}）")
            else -> Outcome.Unknown("发出后出错")
        }

        private fun PostForm.withFormhash(token: String) = PostForm(
            formhash = token,
            message = message,
            subject = subject,
            typeId = typeId,
            delete = delete,
            newAttachments = newAttachments,
            deletedAttachments = deletedAttachments,
            pollAnswers = pollAnswers,
            noticeAuthor = noticeAuthor,
            noticeAuthorMsg = noticeAuthorMsg,
            noticeTrimStr = noticeTrimStr,
            poll = poll,
        )

        /** The letters and digits of [text], which are what a page shows of it whatever its tags, smileys and spaces. */
        private fun letters(text: String): String = text.filter(Char::isLetterOrDigit)

        /** The start of what the user wrote, as [letters], without its tags, quotes, images and smileys. */
        internal fun snippet(content: String): String = letters(
            content
                .replace(Regex("""\[quote].*?\[/quote]""", RegexOption.DOT_MATCHES_ALL), "")
                .replace(Regex("""\[(attachimg|attach|img)].*?\[/\1]""", RegexOption.DOT_MATCHES_ALL), "")
                .replace(Regex("""\[/?[a-zA-Z]+(=[^\]]*)?]"""), "")
                // Android's regular expressions want a closing brace escaped.
                .replace(Regex("""\{:[^}]*:\}|:[a-zA-Z_]+:"""), ""),
        ).take(SNIPPET_LENGTH)

        /** The words of [post], without the posts it quotes. */
        private fun text(post: Post): String = post.parts.joinToString("") {
            when (it) {
                is Part.Text -> it.text
                is Part.Link -> it.text
                else -> ""
            }
        }

        /** When a post was posted, from the forum's "发表于 2026-11-28 10:11", in the forum's time zone. */
        private fun postTime(time: String): Long? {
            val found = Regex("""\d{4}-\d{1,2}-\d{1,2} \d{1,2}:\d{2}""").find(time) ?: return null
            val format = SimpleDateFormat("yyyy-M-d H:mm", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("Asia/Shanghai") }
            return try {
                format.parse(found.value)?.time
            } catch (e: ParseException) {
                null
            }
        }
    }
}
