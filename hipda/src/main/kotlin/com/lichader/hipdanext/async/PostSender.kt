package com.lichader.hipdanext.async

import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.bean.PostBean
import com.lichader.hipdanext.bean.PrePostInfoBean
import com.lichader.hipdanext.data.post.OutboxRepository
import com.lichader.hipdanext.data.post.Outcome
import com.lichader.hipdanext.data.post.PostRepository
import com.lichader.hipdanext.data.thread.ThreadRepository
import com.lichader.hipdanext.data.thread.ThreadUpdates
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.di.ApplicationScope
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.forum.thread.ThreadPage
import com.lichader.hipdanext.job.PostEvent
import com.lichader.hipdanext.job.ThreadUpdatedEvent
import com.lichader.hipdanext.ui.EditorBeans
import com.lichader.hipdanext.ui.ForumErrorFormatter
import com.lichader.hipdanext.utils.Constants
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.Utils
import com.vdurmont.emoji.EmojiParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Sends what the post editor wrote; the editor closes as it sends, so [PostSender] carries the post on. */
fun interface EditorSender {
    /**
     * Sends [post] in [mode] (`PostHelper.MODE_*`) from the editor [info], or loads the editor first if it is null,
     * for the screen of [sessionId]. A post written from [draft] goes through the outbox, which deletes the draft once
     * the forum takes the post.
     */
    fun send(sessionId: String, mode: Int, info: PrePostInfoBean?, post: PostBean, draft: Draft?)
}

/**
 * Sends posts for the Java screens (rule 7), as the old `PostJob` and `PostHelper` did: replies,
 * quotes, new threads, edits, quick deletes and poll votes. A post outlives the screen that sent
 * it, so it runs in the application scope; the screens hear about it through [events].
 */
@Singleton
class PostSender @Inject constructor(
    private val posts: PostRepository,
    private val threads: ThreadRepository,
    private val settings: HiSettingsHelper,
    private val errors: ForumErrorFormatter,
    private val threadUpdates: ThreadUpdates,
    private val outbox: OutboxRepository,
    @ApplicationScope private val scope: CoroutineScope,
) : EditorSender {

    /** Each post in progress, then with its result; a screen takes those of its own session. */
    val events = StickyEvents<PostEvent>()

    /**
     * Sends [post] in [mode] (`PostHelper.MODE_*`), from the editor [info], or loads the editor
     * first if it is null. Sends a [PostEvent] for [sessionId] in progress, then the same event
     * with the result: [post] itself, with its status and message. A post written from [draft] is
     * kept in the outbox before it is sent (TD-23); the outbox deletes the draft once the forum takes it.
     */
    override fun send(sessionId: String, mode: Int, info: PrePostInfoBean?, post: PostBean, draft: Draft?) {
        val event = PostEvent().apply {
            mMode = mode
            mSessionId = sessionId
            mStatus = Constants.STATUS_IN_PROGRESS
        }
        // Not immediate: the screen hears of it after the click that sent it, as before.
        scope.launch(Dispatchers.Main) {
            events.send(event)
            run(event, mode, info, post, draft)
        }
    }


    internal suspend fun run(event: PostEvent, mode: Int, info: PrePostInfoBean?, post: PostBean, draft: Draft?) {
        val start = System.currentTimeMillis()
        var sendMode = mode
        var editor = info
        if (mode == PostHelper.MODE_QUICK_DELETE) {
            // Delete the post if the forum allows, or else empty it and remove its attachments.
            editor = try {
                EditorBeans.of(posts.editor(EditorBeans.kind(PostHelper.MODE_EDIT_POST, post.fid, post.tid, post.pid)), PostHelper.MODE_EDIT_POST)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                event.mStatus = Constants.STATUS_FAIL
                event.mMessage = errors.format(e)
                events.send(event)
                return
            }
            sendMode = PostHelper.MODE_EDIT_POST
            if (editor.isDeleteable) {
                post.isDelete = true
            } else {
                post.isDelete = false
                post.content = "....."
                editor.allImages.forEach(editor::addDeleteAttach)
                editor.attaches.forEach(editor::addDeleteAttach)
            }
        }

        val sending = Sending(sendMode, editor, post, draft)
        sending.send()
        event.mPostResult = post
        event.mStatus = post.status
        event.mMessage = post.message
        event.mSessionExpired = sending.sessionExpired
        event.mDraft = draft
        sending.maybeSent?.let { cause ->
            event.mMaybeSentId = draft?.let { outbox.idOf(it.key) }
            event.mMaybeSentCause = cause
        }

        delay(MIN_SEND_TIME_MS - (System.currentTimeMillis() - start))
        events.send(event)

        val page = sending.page
        if (page != null && page.page == page.lastPage && HiUtils.isForumValid(page.fid)) {
            threadUpdates.send(ThreadUpdatedEvent().apply {
                mFid = page.fid
                mTid = page.tid
                mTitle = page.title?.let(EmojiParser::parseToUnicode)
                mReplyCount = page.posts.last().floor - 1
            })
        }
    }

    /** One post, with what the old `PostHelper` kept while sending it, and the [draft] it was written from, if any. */
    private inner class Sending(private val mode: Int, private var info: PrePostInfoBean?, private val post: PostBean, private val draft: Draft?) {
        private var result: String? = null
        private var status = Constants.STATUS_FAIL
        private var tid: String? = post.tid
        private var title: String? = null

        /** The thread page the forum went on to after the post, if it has posts. */
        var page: ThreadPage? = null
            private set

        /** The forum answered logged out: the session had expired. */
        var sessionExpired = false
            private set

        /** Why the post may have gone out without the forum saying so, if it may have; only for a post from a draft. */
        var maybeSent: String? = null
            private set

        suspend fun send() {
            val tid = post.tid
            val pid = post.pid
            val fid = post.fid
            var subject = post.subject

            var count = 0
            while (info == null && count < 3) {
                count++
                info = try {
                    EditorBeans.of(posts.editor(EditorBeans.kind(mode, fid, tid, pid, poll = post.poll != null)), mode)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }

            var replyText = EmojiParser.parseToHtmlDecimal(replaceToTags(post.content))
            if (!subject.isNullOrEmpty()) subject = EmojiParser.parseToHtmlDecimal(subject)
            if (mode != PostHelper.MODE_EDIT_POST) {
                val tail = settings.tailStr
                if (!tail.isNullOrEmpty() && settings.isAddTail && !replyText.trim().endsWith(tail)) replyText += "  $tail"
            }

            when (mode) {
                PostHelper.MODE_REPLY_THREAD, PostHelper.MODE_QUICK_REPLY -> send(PostTarget.Reply(tid.orEmpty()), replyText)
                PostHelper.MODE_REPLY_POST, PostHelper.MODE_QUOTE_POST -> send(
                    PostTarget.Reply(tid.orEmpty()),
                    // The old code stopped here with no editor; this fails as below instead.
                    EmojiParser.parseToHtmlDecimal(info?.quoteText.orEmpty()) + "\n\n    " + replyText,
                )
                PostHelper.MODE_NEW_THREAD -> send(PostTarget.NewThread(fid, post.typeid), replyText, subject)
                PostHelper.MODE_EDIT_POST -> send(PostTarget.Edit(fid, tid.orEmpty(), pid.orEmpty(), post.page), replyText, subject, post.typeid, post.isDelete)
                PostHelper.MODE_VOTE_POLL -> send(PostTarget.Vote(fid, tid.orEmpty()), replyText)
            }

            post.subject = title
            post.tid = this.tid
            post.message = result
            post.status = status
        }

        private suspend fun send(target: PostTarget, message: String, subject: String? = null, typeId: String? = null, delete: Boolean = false) {
            val editor = info
            if (editor == null || editor.formhash.isNullOrEmpty()) {
                result = "发表失败，无法获取必要信息 ！"
                status = Constants.STATUS_FAIL
                return
            }
            val quoting = mode == PostHelper.MODE_REPLY_POST || mode == PostHelper.MODE_QUOTE_POST
            when (target) {
                is PostTarget.NewThread -> title = subject
                is PostTarget.Edit -> if (!subject.isNullOrEmpty()) title = subject
                else -> Unit
            }
            val form = PostForm(
                formhash = editor.formhash!!,
                message = message,
                subject = subject,
                typeId = typeId,
                delete = delete,
                newAttachments = editor.newAttaches.toList(),
                deletedAttachments = editor.deleteAttaches.toList(),
                // The options are encoded as the text is: the forum takes only GBK.
                poll = if (target is PostTarget.NewThread) post.poll?.let { poll -> poll.copy(options = poll.options.map(EmojiParser::parseToHtmlDecimal)) } else null,
                pollAnswers = if (target is PostTarget.Vote) post.pollAnswers.orEmpty() else emptyList(),
                noticeAuthor = if (quoting) editor.noticeAuthor else null,
                noticeAuthorMsg = if (quoting) editor.noticeAuthorMsg else null,
                noticeTrimStr = if (quoting) editor.noticeTrimStr else null,
            )

            var text = try {
                // A post from the editor goes through the outbox; a quick delete or a vote doesn't.
                when (val answer = if (draft != null) outbox.send(draft, target, form) else posts.submit(target, form)) {
                    is PostResult.Posted -> {
                        tid = answer.tid
                        status = Constants.STATUS_SUCCESS
                        page = read(answer.html, answer.tid)
                        "发表成功!"
                    }
                    PostResult.ThreadDeleted -> {
                        status = Constants.STATUS_SUCCESS
                        "删除成功!"
                    }
                    is PostResult.Refused -> {
                        status = Constants.STATUS_FAIL
                        if (draft != null) maybeSent = (OutboxRepository.outcomeOf(answer) as? Outcome.Unknown)?.reason
                        "发表失败! " + (answer.message?.let { "\n" + it } ?: "")
                    }
                    PostResult.LoggedOut -> {
                        status = Constants.STATUS_FAIL
                        sessionExpired = true
                        "发表失败! 登录已过期，请重新登录"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(e)
                status = Constants.STATUS_FAIL
                if (draft != null) maybeSent = (OutboxRepository.outcomeOf(e) as? Outcome.Unknown)?.let { if (e is ForumException.Http) "论坛返回 ${e.code}" else it.reason }
                "发表失败 : " + errors.format(e)
            }
            if (delete) text = text.replace("发表", "删除")
            result = text

            if (status == Constants.STATUS_SUCCESS && (mode != PostHelper.MODE_EDIT_POST || delete)) PostHelper.markPosted()
        }

        /** The thread page the forum went on to, if it has posts. */
        private suspend fun read(html: String, tid: String): ThreadPage? = try {
            threads.read(html, tid).takeIf { it.posts.isNotEmpty() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e(e)
            null
        }
    }

    private companion object {
        const val MIN_SEND_TIME_MS = 500L

        /** Wraps web addresses outside BBCode tags in [url] tags. */
        fun replaceToTags(replyText: String?): String {
            var text = replyText
            val sb = StringBuilder()
            try {
                while (!text.isNullOrEmpty()) {
                    val tagStart = text.indexOf("[")
                    if (tagStart == -1) {
                        sb.append(Utils.replaceUrlWithTag(text))
                        break
                    }
                    val tagEnd = text.indexOf("]", tagStart)
                    if (tagEnd == -1) {
                        sb.append(Utils.replaceUrlWithTag(text))
                        break
                    }
                    var tag = text.substring(tagStart + 1, tagEnd)
                    if ("=" in tag) tag = tag.substring(0, tag.indexOf("="))
                    val tagE = "[/$tag]"
                    var tagEIndex = text.indexOf(tagE)
                    if (tagEIndex == -1) {
                        sb.append(Utils.replaceUrlWithTag(text))
                        break
                    }
                    tagEIndex += tagE.length
                    sb.append(Utils.replaceUrlWithTag(text.substring(0, tagStart)))
                    sb.append(text.substring(tagStart, tagEIndex))
                    text = text.substring(tagEIndex)
                }
            } catch (e: Exception) {
                Logger.e(e)
                return replyText.orEmpty()
            }
            return sb.toString()
        }
    }
}
