package com.lichader.hipdanext.db

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import androidx.core.database.sqlite.transaction
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.utils.Logger
import org.json.JSONObject
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.function.Consumer
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

@Singleton
class ContentDao @Inject constructor(
    private val mDbHelper: ContentDBHelper,
    private val mSettings: HiSettingsHelper,
) {

    // Drafts are read and written here, one at a time, never on the main thread (TD-18).
    private val mExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mDispatcher = mExecutor.asCoroutineDispatcher()
    private val mMainHandler = Handler(Looper.getMainLooper())

    /**
     * Saves [draft], taken on the caller's thread, in the background, for the current account: it takes the place of
     * the draft with its key, and an empty draft ([Draft.isEmpty]) deletes that one.
     */
    fun saveDraftInBackground(draft: Draft): Future<*> {
        // The account is the one current now, not when the save runs.
        val username = mSettings.username
        return mExecutor.submit(Runnable { saveDraft(draft, username = username) })
    }

    /** Deletes the current account's draft of [key], with its images, in the background. */
    fun deleteDraftInBackground(key: String): Future<*> {
        val username = mSettings.username
        return mExecutor.submit(Runnable { deleteDraft(key, username) })
    }

    /**
     * The current account's draft of [key], its thumbnails decoded, after the drafts saved before; null if there is
     * none newer than [MAX_AGE_MS] or it could not be read.
     */
    suspend fun draft(key: String): Draft? = withContext(mDispatcher) { readDraft(key) }

    /**
     * The current account's newest draft of a reply in thread [tid], to the thread or to one of its posts, quoting it
     * or not; null if there is none. Edits are not replies.
     */
    suspend fun latestReply(tid: String): Draft? = withContext(mDispatcher) { readLatestReply(tid) }

    /**
     * The current account's drafts of posts, the newest first, as [draft] reads them but with only their images' IDs,
     * not their thumbnails.
     */
    suspend fun drafts(): List<Draft> = withContext(mDispatcher) { readDrafts() }

    /** Saves [draft] again as it was, with its own [Draft.time], as when a deleted draft is brought back. */
    suspend fun restore(draft: Draft) {
        val username = mSettings.username
        withContext(mDispatcher) { saveDraft(draft, draft.time, username) }
    }

    /**
     * Reads the saved drafts in the background, then gives them to [onMain] on the main thread: null if they could not
     * be read.
     */
    fun getSavedContentsInBackground(currentSessionId: String?, onMain: Consumer<Array<Content>?>) {
        mExecutor.execute {
            val contents = getSavedContents(currentSessionId)
            mMainHandler.post { onMain.accept(contents) }
        }
    }

    // The helper keeps one connection for the app; it is not closed after each call (TD-19).
    @Synchronized
    internal fun saveDraft(draft: Draft, time: Long = System.currentTimeMillis(), username: String = mSettings.username) {
        if (draft.isEmpty) return deleteDraft(draft.key, username)
        try {
            mDbHelper.writableDatabase.transaction {
                val values = ContentValues().apply {
                    put("session_id", draft.key)
                    put("username", username)
                    put("time", time)
                    put("content", draft.content)
                    put("subject", draft.subject)
                    put("mode", draft.mode)
                    put("fid", draft.fid)
                    put("tid", draft.tid)
                    put("pid", draft.pid)
                    put("page", draft.page)
                    put("floor", draft.floor)
                    put("floor_author", draft.floorAuthor)
                    put("quote", draft.quote)
                    put("type_id", draft.typeId)
                    put("poll", draft.poll?.let { PollJson.input(it).toString() })
                    put("thread_title", draft.threadTitle)
                    put("forum_name", draft.forumName)
                }
                replace(ContentDBHelper.TABLE_NAME, null, values)
                delete(ContentDBHelper.IMAGES_TABLE_NAME, "username=? and session_id=?", arrayOf(username, draft.key))
                draft.images.forEachIndexed { position, image ->
                    val row = ContentValues().apply {
                        put("username", username)
                        put("session_id", draft.key)
                        put("position", position)
                        put("image_id", image.id)
                        put("thumbnail", image.data)
                    }
                    insertWithOnConflict(ContentDBHelper.IMAGES_TABLE_NAME, null, row, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    @Synchronized
    internal fun deleteDraft(key: String, username: String = mSettings.username) {
        try {
            mDbHelper.writableDatabase.transaction {
                delete(ContentDBHelper.TABLE_NAME, "username=? and session_id=?", arrayOf(username, key))
                delete(ContentDBHelper.IMAGES_TABLE_NAME, "username=? and session_id=?", arrayOf(username, key))
            }
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    @Synchronized
    internal fun readDraft(key: String): Draft? {
        try {
            val db = mDbHelper.readableDatabase
            val oldest = (System.currentTimeMillis() - MAX_AGE_MS).toString()
            val username = mSettings.username
            return db.query(
                ContentDBHelper.TABLE_NAME,
                null,
                "session_id=? and username=? and time>=?",
                arrayOf(key, username, oldest),
                null,
                null,
                null,
            ).use { cursor -> if (cursor.moveToFirst()) draftAt(cursor, readImages(db, username, key)) else null }
        } catch (e: Exception) {
            Logger.e(e)
            return null
        }
    }

    /** The drafts' list: the drafts saved since they say what post they are for, which the oldest drafts don't. */
    @Synchronized
    internal fun readDrafts(): List<Draft> {
        try {
            val db = mDbHelper.readableDatabase
            val username = mSettings.username
            val images = db.query(ContentDBHelper.IMAGES_TABLE_NAME, arrayOf("session_id", "image_id"), "username=?", arrayOf(username), null, null, "position")
                .use { cursor ->
                    buildMap<String, MutableList<DraftImage>> {
                        while (cursor.moveToNext()) getOrPut(cursor.getString(0)) { mutableListOf() } += DraftImage(cursor.getString(1), null)
                    }
                }
            return db.query(
                ContentDBHelper.TABLE_NAME,
                null,
                "mode is not null and username=? and time>=?",
                arrayOf(username, (System.currentTimeMillis() - MAX_AGE_MS).toString()),
                null,
                null,
                "time desc",
                MAX_SIZE.toString(),
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val key = cursor.getString(cursor.getColumnIndexOrThrow("session_id"))
                        add(draftAt(cursor, images[key].orEmpty()))
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e(e)
            return emptyList()
        }
    }

    /** The draft in [cursor]'s row, with [images]. */
    private fun draftAt(cursor: Cursor, images: List<DraftImage>): Draft {
        fun text(column: String): String? = cursor.getString(cursor.getColumnIndexOrThrow(column))
        fun number(column: String): Int = cursor.getInt(cursor.getColumnIndexOrThrow(column))
        return Draft(
            mode = number("mode"),
            fid = number("fid"),
            tid = text("tid"),
            pid = text("pid"),
            page = number("page"),
            floor = number("floor"),
            floorAuthor = text("floor_author"),
            quote = text("quote"),
            subject = text("subject").orEmpty(),
            content = text("content").orEmpty(),
            typeId = text("type_id"),
            images = images,
            poll = text("poll")?.let { PollJson.input(JSONObject(it)) },
            time = cursor.getLong(cursor.getColumnIndexOrThrow("time")),
            threadTitle = text("thread_title"),
            forumName = text("forum_name"),
        )
    }

    @Synchronized
    internal fun readLatestReply(tid: String): Draft? {
        val key = try {
            mDbHelper.readableDatabase.query(
                ContentDBHelper.TABLE_NAME,
                arrayOf("session_id"),
                "tid=? and mode in (?,?,?) and username=? and time>=?",
                arrayOf(
                    tid, PostHelper.MODE_REPLY_THREAD.toString(), PostHelper.MODE_REPLY_POST.toString(),
                    PostHelper.MODE_QUOTE_POST.toString(), mSettings.username, (System.currentTimeMillis() - MAX_AGE_MS).toString(),
                ),
                null,
                null,
                "time desc",
                "1",
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        } catch (e: Exception) {
            Logger.e(e)
            null
        }
        return key?.let(::readDraft)
    }

    private fun readImages(db: SQLiteDatabase, username: String, key: String): List<DraftImage> =
        db.query(
            ContentDBHelper.IMAGES_TABLE_NAME, arrayOf("image_id", "thumbnail"), "username=? and session_id=?", arrayOf(username, key), null, null, "position",
        )
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val data: ByteArray? = cursor.getBlob(1)
                        add(DraftImage(cursor.getString(0), data, data?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }))
                    }
                }
            }

    /** Keeps the newest [MAX_SIZE] drafts that belong to a post and are newer than [MAX_AGE_MS], with their images. */
    @Synchronized
    fun cleanup() {
        try {
            val db = mDbHelper.writableDatabase
            db.execSQL(
                "delete from " + ContentDBHelper.TABLE_NAME +
                    " where rowid not in " +
                    "(select rowid from " + ContentDBHelper.TABLE_NAME +
                    " order by time desc limit " + MAX_SIZE + ")" +
                    " or session_id=''" +
                    " or time<?",
                arrayOf(System.currentTimeMillis() - MAX_AGE_MS),
            )
            db.execSQL(
                "delete from " + ContentDBHelper.IMAGES_TABLE_NAME + " as i" +
                    " where not exists (select 1 from " + ContentDBHelper.TABLE_NAME + " as c" +
                    " where c.username=i.username and c.session_id=i.session_id)",
            )
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    /** The newest drafts of other posts than [currentSessionId], or null if they could not be read. */
    @Synchronized
    internal fun getSavedContents(currentSessionId: String?): Array<Content>? {
        var contents: Array<Content>? = null
        try {
            val db = mDbHelper.readableDatabase

            val projection = arrayOf(
                "username",
                "session_id",
                "time",
                "content",
            )

            db.query(
                ContentDBHelper.TABLE_NAME,
                projection,
                "content is not null and content<>'' and session_id<>?",
                arrayOf(currentSessionId),
                null,
                null,
                "time desc",
                "" + MAX_SIZE,
            ).use { cursor ->
                val cnts = LinkedHashSet<Content>()
                while (cursor.moveToNext()) {
                    val username: String? = cursor.getString(cursor.getColumnIndexOrThrow("username"))
                    val time = cursor.getLong(cursor.getColumnIndexOrThrow("time"))
                    val sessionId: String? = cursor.getString(cursor.getColumnIndexOrThrow("session_id"))
                    // Never null: the query reads only drafts with text.
                    val content: String = cursor.getString(cursor.getColumnIndexOrThrow("content"))

                    cnts.add(Content(sessionId, username, content, time))
                }

                contents = cnts.toTypedArray()
            }
        } catch (e: Exception) {
            Logger.e(e)
        }
        return contents
    }

    private companion object {
        private const val MAX_SIZE = 50

        /** A draft is dropped 30 days after it was last saved. */
        private const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
    }
}
