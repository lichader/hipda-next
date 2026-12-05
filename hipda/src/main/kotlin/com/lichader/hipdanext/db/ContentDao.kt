package com.lichader.hipdanext.db

import android.content.ContentValues
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.utils.Logger
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.function.Consumer
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ContentDao @Inject constructor(
    private val mDbHelper: ContentDBHelper,
    private val mSettings: HiSettingsHelper,
) {

    // Drafts are read and written here, one at a time, never on the main thread (TD-18).
    private val mExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mMainHandler = Handler(Looper.getMainLooper())

    /** Saves [content], taken on the caller's thread, as the draft of [sessionId] in the background. */
    fun saveContentInBackground(sessionId: String?, content: String?): Future<*> {
        return mExecutor.submit(Runnable { saveContent(sessionId, content) })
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
    internal fun saveContent(sessionId: String?, content: String?) {
        try {
            val db = mDbHelper.writableDatabase
            if (!TextUtils.isEmpty(content)) {
                val contentValues = ContentValues()
                contentValues.put("session_id", sessionId)
                contentValues.put("username", mSettings.username)
                contentValues.put("time", System.currentTimeMillis())
                contentValues.put("content", content)
                db.replace(ContentDBHelper.TABLE_NAME, null, contentValues)
            } else {
                db.delete(ContentDBHelper.TABLE_NAME, "session_id=?", arrayOf(sessionId))
            }
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    @Synchronized
    fun cleanup() {
        try {
            val db = mDbHelper.writableDatabase
            db.execSQL("delete from " + ContentDBHelper.TABLE_NAME +
                " where session_id not in " +
                "(select session_id from " + ContentDBHelper.TABLE_NAME +
                " order by time desc limit " + MAX_SIZE + ")" +
                " or session_id is null" +
                " or session_id=''")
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
        private const val MAX_SIZE = 10
    }
}
