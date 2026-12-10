package com.lichader.hipdanext.db

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.utils.Logger
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** Where a post in the outbox is. A post the forum took leaves the outbox. */
enum class OutboxState {
    /** Its request is on its way to the forum. */
    SENDING,

    /** It did not reach the forum, or the forum refused it: nothing was posted. */
    FAILED,

    /** Its request may have reached the forum, which did not say whether it took the post. */
    UNKNOWN,
}

/**
 * A post in the outbox: the [draft] it was sent from, with its images' IDs but not their thumbnails, and the request
 * that went to the forum, [target] and [form], which sending it again repeats. [time] is when it was first sent.
 */
data class OutboxEntry(
    val id: Long,
    val draft: Draft,
    val target: PostTarget,
    val form: PostForm,
    val state: OutboxState,
    val reason: String?,
    val time: Long,
)

/**
 * The outbox's table in `content.db` (TD-23). Call it off the main thread; it reads and writes one call at a time.
 *
 * The first call in a process finds the posts that were [OutboxState.SENDING] when the process before it ended:
 * nothing is sending them any more, and they may have reached the forum, so they become [OutboxState.UNKNOWN].
 */
@Singleton
class OutboxDao @Inject constructor(private val helper: ContentDBHelper) {

    private var recovered = false

    private fun database(): SQLiteDatabase {
        val db = helper.writableDatabase
        if (!recovered) {
            val values = ContentValues().apply {
                put("state", OutboxState.UNKNOWN.name)
                put("reason", INTERRUPTED)
            }
            db.update(TABLE, values, "state=?", arrayOf(OutboxState.SENDING.name))
            // Only once it was done: a failed update is tried again by the next call.
            recovered = true
        }
        return db
    }

    /**
     * Adds a post [username] is sending now, [OutboxState.SENDING], in place of the ones they sent before from the
     * same draft; returns its ID, or -1 if it could not be saved.
     */
    @Synchronized
    fun add(username: String?, draft: Draft, target: PostTarget, form: PostForm, time: Long): Long = try {
        database().run {
            var id = -1L
            transaction {
                delete(TABLE, "session_id=? and ifnull(username,'')=?", arrayOf(draft.key, username.orEmpty()))
                val values = ContentValues().apply {
                    put("session_id", draft.key)
                    put("username", username)
                    put("time", time)
                    put("state", OutboxState.SENDING.name)
                    put("draft", draftJson(draft).toString())
                    put("request", requestJson(target, form).toString())
                }
                id = insertOrThrow(TABLE, null, values)
            }
            id
        }
    } catch (e: Exception) {
        Logger.e(e)
        -1
    }

    /**
     * Marks post [id] [OutboxState.SENDING] if it is [OutboxState.FAILED] or [OutboxState.UNKNOWN], and, with
     * [username], if it is theirs: whether it did.
     */
    @Synchronized
    fun claim(id: Long, username: String? = null): Boolean = try {
        val values = ContentValues().apply {
            put("state", OutboxState.SENDING.name)
            putNull("reason")
        }
        val (selection, args) = byId(id, username)
        database().update(TABLE, values, "$selection and state<>?", args + OutboxState.SENDING.name) == 1
    } catch (e: Exception) {
        Logger.e(e)
        false
    }

    @Synchronized
    fun update(id: Long, state: OutboxState, reason: String?) {
        try {
            val values = ContentValues().apply {
                put("state", state.name)
                put("reason", reason)
            }
            database().update(TABLE, values, "id=?", arrayOf(id.toString()))
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    @Synchronized
    fun remove(id: Long) {
        try {
            database().delete(TABLE, "id=?", arrayOf(id.toString()))
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    /** Post [id]; with [username], only if it is theirs. */
    @Synchronized
    fun entry(id: Long, username: String? = null): OutboxEntry? = byId(id, username).let { (selection, args) -> read(selection, args).firstOrNull() }

    /** The row of post [id], and with [username], only if it is theirs. */
    private fun byId(id: Long, username: String?): Pair<String, Array<String>> =
        if (username == null) "id=?" to arrayOf(id.toString()) else "id=? and ifnull(username,'')=?" to arrayOf(id.toString(), username)

    /** [username]'s posts in the outbox, newest first. */
    @Synchronized
    fun entries(username: String?): List<OutboxEntry> = read("ifnull(username,'')=?", arrayOf(username.orEmpty()))

    private fun read(selection: String, args: Array<String>): List<OutboxEntry> = try {
        database().query(TABLE, null, selection, args, null, null, "time desc, id desc").use { cursor ->
            buildList { while (cursor.moveToNext()) entry(cursor)?.let(::add) }
        }
    } catch (e: Exception) {
        Logger.e(e)
        emptyList()
    }

    /** The row at [cursor], or null if it can't be read, as one from a later version of the app. */
    private fun entry(cursor: Cursor): OutboxEntry? = try {
        fun text(column: String): String? = cursor.getString(cursor.getColumnIndexOrThrow(column))
        val request = JSONObject(text("request")!!)
        OutboxEntry(
            id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
            draft = draft(JSONObject(text("draft")!!)),
            target = target(request.getJSONObject("target")),
            form = form(request.getJSONObject("form")),
            state = OutboxState.valueOf(text("state")!!),
            reason = text("reason"),
            time = cursor.getLong(cursor.getColumnIndexOrThrow("time")),
        )
    } catch (e: Exception) {
        Logger.e(e)
        null
    }

    companion object {
        private const val TABLE = ContentDBHelper.OUTBOX_TABLE_NAME

        /** Why a post left sending when the app's process ended is [OutboxState.UNKNOWN]. */
        const val INTERRUPTED = "发送时应用被关闭"

        private fun JSONObject.text(name: String): String? = if (isNull(name)) null else getString(name)

        private fun JSONObject.strings(name: String): List<String> =
            optJSONArray(name)?.let { array -> List(array.length()) { array.getString(it) } }.orEmpty()

        private fun draftJson(draft: Draft) = JSONObject().apply {
            put("mode", draft.mode)
            put("fid", draft.fid)
            put("tid", draft.tid)
            put("pid", draft.pid)
            put("page", draft.page)
            put("floor", draft.floor)
            put("floorAuthor", draft.floorAuthor)
            put("quote", draft.quote)
            put("subject", draft.subject)
            put("content", draft.content)
            put("typeId", draft.typeId)
            put("images", JSONArray(draft.images.map { it.id }))
            draft.poll?.let { put("poll", PollJson.input(it)) }
            put("threadTitle", draft.threadTitle)
            put("forumName", draft.forumName)
        }

        private fun draft(json: JSONObject) = Draft(
            mode = json.getInt("mode"),
            fid = json.getInt("fid"),
            tid = json.text("tid"),
            pid = json.text("pid"),
            page = json.getInt("page"),
            floor = json.getInt("floor"),
            floorAuthor = json.text("floorAuthor"),
            quote = json.text("quote"),
            subject = json.text("subject").orEmpty(),
            content = json.text("content").orEmpty(),
            typeId = json.text("typeId"),
            images = json.strings("images").map { DraftImage(it, null) },
            poll = json.optJSONObject("poll")?.let(PollJson::input),
            threadTitle = json.text("threadTitle"),
            forumName = json.text("forumName"),
        )

        private fun requestJson(target: PostTarget, form: PostForm) = JSONObject().apply {
            put("target", JSONObject().apply {
                when (target) {
                    is PostTarget.Reply -> {
                        put("kind", "reply")
                        put("tid", target.tid)
                    }
                    is PostTarget.NewThread -> {
                        put("kind", "new-thread")
                        put("fid", target.fid)
                        put("typeId", target.typeId)
                    }
                    is PostTarget.Edit -> {
                        put("kind", "edit")
                        put("fid", target.fid)
                        put("tid", target.tid)
                        put("pid", target.pid)
                        put("page", target.page)
                    }
                    is PostTarget.Vote -> {
                        put("kind", "vote")
                        put("fid", target.fid)
                        put("tid", target.tid)
                    }
                }
            })
            put("form", JSONObject().apply {
                put("formhash", form.formhash)
                put("message", form.message)
                put("subject", form.subject)
                put("typeId", form.typeId)
                put("delete", form.delete)
                put("newAttachments", JSONArray(form.newAttachments))
                put("deletedAttachments", JSONArray(form.deletedAttachments))
                put("pollAnswers", JSONArray(form.pollAnswers))
                put("noticeAuthor", form.noticeAuthor)
                put("noticeAuthorMsg", form.noticeAuthorMsg)
                put("noticeTrimStr", form.noticeTrimStr)
                form.poll?.let { put("poll", PollJson.post(it)) }
            })
        }

        private fun target(json: JSONObject): PostTarget = when (val kind = json.getString("kind")) {
            "reply" -> PostTarget.Reply(json.getString("tid"))
            "new-thread" -> PostTarget.NewThread(json.getInt("fid"), json.text("typeId"))
            "edit" -> PostTarget.Edit(json.getInt("fid"), json.getString("tid"), json.getString("pid"), json.getInt("page"))
            "vote" -> PostTarget.Vote(json.getInt("fid"), json.getString("tid"))
            else -> throw IllegalArgumentException("Unknown target $kind")
        }

        private fun form(json: JSONObject) = PostForm(
            formhash = json.getString("formhash"),
            message = json.getString("message"),
            subject = json.text("subject"),
            typeId = json.text("typeId"),
            delete = json.getBoolean("delete"),
            newAttachments = json.strings("newAttachments"),
            deletedAttachments = json.strings("deletedAttachments"),
            pollAnswers = json.strings("pollAnswers"),
            noticeAuthor = json.text("noticeAuthor"),
            noticeAuthorMsg = json.text("noticeAuthorMsg"),
            noticeTrimStr = json.text("noticeTrimStr"),
            poll = json.optJSONObject("poll")?.let(PollJson::post),
        )
    }
}
