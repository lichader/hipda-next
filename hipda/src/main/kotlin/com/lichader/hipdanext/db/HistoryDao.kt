package com.lichader.hipdanext.db

import android.content.ContentValues
import android.database.Cursor
import android.text.TextUtils
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.Utils
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HistoryDao @Inject constructor(private val mDbHelper: HistoryDBHelper) {

    // History is written here, one entry at a time, never on the main thread (TD-18).
    private val mExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    fun saveHistoryInBackground(
        tid: String?, fid: String?, title: String?,
        uid: String?, username: String?, postTime: String?,
    ): Future<*> {
        return saveHistoryInBackground(tid, fid, title, uid, username, postTime, null)
    }

    /**
     * Records a visit to thread [tid]; [replies], when known, is how many replies the user has now seen, which
     * the thread list compares with the thread's count to show new ones. A smaller count than recorded is kept.
     */
    fun saveHistoryInBackground(
        tid: String?, fid: String?, title: String?,
        uid: String?, username: String?, postTime: String?, replies: Int?,
    ): Future<*> {
        return mExecutor.submit(Runnable { saveHistory(tid, fid, title, uid, username, postTime, replies) })
    }

    @Synchronized
    private fun saveHistory(
        tid: String?, fid: String?, title: String?,
        uid: String?, username: String?, postTime: String?, replies: Int?,
    ) {

        if (!HiUtils.isValidId(tid))
            return

        // The helper keeps one connection for the app; it is not closed after each call (TD-19).
        try {
            val db = mDbHelper.writableDatabase
            val contentValues = ContentValues()
            contentValues.put("tid", tid)

            if (!TextUtils.isEmpty(title))
                contentValues.put("title", title)
            if (!TextUtils.isEmpty(fid))
                contentValues.put("fid", fid)
            if (!TextUtils.isEmpty(uid))
                contentValues.put("uid", uid)
            if (!TextUtils.isEmpty(username))
                contentValues.put("username", username)
            if (!TextUtils.isEmpty(postTime))
                contentValues.put("post_time", postTime)

            contentValues.put("visit_time", System.currentTimeMillis())

            val exists: Boolean
            var seen: Int? = null
            db.rawQuery(
                "select reply_count from " + HistoryDBHelper.TABLE_NAME +
                    " where tid=?", arrayOf(tid),
            ).use { cursor ->
                exists = cursor.moveToFirst()
                if (exists && !cursor.isNull(0))
                    seen = cursor.getInt(0)
            }
            val seenCount = seen
            if (replies != null && (seenCount == null || replies > seenCount))
                contentValues.put("reply_count", replies)
            // The count just given is the thread's latest, whether or not it grew.
            if (replies != null)
                contentValues.put("latest_replies", replies)

            if (!exists) {
                db.insert(HistoryDBHelper.TABLE_NAME, null, contentValues)
            } else {
                contentValues.remove("tid")
                db.update(HistoryDBHelper.TABLE_NAME, contentValues, "tid=?", arrayOf(tid))
            }
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    /**
     * Records where the user is in thread [tid]: the floor at the top of the screen. Only a thread in the history
     * has one, so it goes when the thread leaves the history.
     */
    fun saveReadFloorInBackground(tid: String?, floor: Int): Future<*> {
        return saveReadFloorInBackground(tid, floor, floor)
    }

    /**
     * Records where the user is in thread [tid]: the floor at the top of the screen, and the furthest floor that has
     * been on screen, which only grows.
     */
    fun saveReadFloorInBackground(tid: String?, floor: Int, seenFloor: Int): Future<*> {
        return mExecutor.submit(Runnable { saveReadFloor(tid, floor, seenFloor) })
    }

    @Synchronized
    private fun saveReadFloor(tid: String?, floor: Int, seenFloor: Int) {
        try {
            mDbHelper.writableDatabase.execSQL(
                "update " + HistoryDBHelper.TABLE_NAME +
                    " set read_floor=?, seen_floor=max(coalesce(seen_floor, 0), ?) where tid=?",
                arrayOf<Any?>(floor, seenFloor, tid),
            )
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    /** The furthest floor of thread [tid] that has been on screen, or null if that isn't known. */
    fun getSeenFloorInBackground(tid: String?): Future<Int?> {
        return mExecutor.submit(Callable { getSeenFloor(tid) })
    }

    @Synchronized
    private fun getSeenFloor(tid: String?): Int? {
        try {
            mDbHelper.readableDatabase.rawQuery(
                "select seen_floor from " + HistoryDBHelper.TABLE_NAME + " where tid=?", arrayOf(tid),
            ).use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0))
                    return cursor.getInt(0)
            }
        } catch (e: Exception) {
            Logger.e(e)
        }
        return null
    }

    /**
     * The floor the user was at when they last left thread [tid], or null. It is read after the writes already
     * asked for, so a thread closed and opened again at once gets the floor it was closed at.
     */
    fun getReadFloorInBackground(tid: String?): Future<Int?> {
        return mExecutor.submit(Callable { getReadFloor(tid) })
    }

    @Synchronized
    private fun getReadFloor(tid: String?): Int? {
        try {
            mDbHelper.readableDatabase.rawQuery(
                "select read_floor from " + HistoryDBHelper.TABLE_NAME + " where tid=?", arrayOf(tid),
            ).use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0))
                    return cursor.getInt(0)
            }
        } catch (e: Exception) {
            Logger.e(e)
        }
        return null
    }

    /**
     * Records [replies], the threads' reply counts as a list just gave them, by thread ID, as the latest known for the
     * threads in the history; the others are left out.
     */
    fun saveLatestRepliesInBackground(replies: Map<String, Int>): Future<*> {
        return mExecutor.submit(Runnable { saveLatestReplies(replies) })
    }

    @Synchronized
    private fun saveLatestReplies(replies: Map<String, Int>) {
        if (replies.isEmpty()) return
        try {
            val db = mDbHelper.writableDatabase
            db.beginTransaction()
            try {
                for ((tid, count) in replies)
                    db.execSQL(
                        "update " + HistoryDBHelper.TABLE_NAME + " set latest_replies=? where tid=?",
                        arrayOf<Any?>(count, tid),
                    )
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    /** Takes thread [tid] out of the history, with where the user was in it. */
    fun deleteInBackground(tid: String): Future<*> {
        return mExecutor.submit(Runnable { delete(tid) })
    }

    @Synchronized
    private fun delete(tid: String) {
        try {
            mDbHelper.writableDatabase.delete(HistoryDBHelper.TABLE_NAME, "tid=?", arrayOf(tid))
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    /** Empties the history, and with it where the user was in each thread. */
    fun clearInBackground(): Future<*> {
        return mExecutor.submit(Runnable { clear() })
    }

    @Synchronized
    private fun clear() {
        try {
            mDbHelper.writableDatabase.delete(HistoryDBHelper.TABLE_NAME, null, null)
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    @Synchronized
    fun cleanup() {
        try {
            val db = mDbHelper.writableDatabase
            db.execSQL("delete from " + HistoryDBHelper.TABLE_NAME +
                " where tid not in " +
                "(select tid from " + HistoryDBHelper.TABLE_NAME +
                " order by visit_time desc limit " + MAX_SIZE + ")")
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    /**
     * The threads in the history, the threads the user has opened, each with the replies the user had seen when
     * they last read it, or null where that isn't known. Not on the main thread.
     */
    val seenReplies: Map<String, Int?>
        @Synchronized get() {
            val seen = HashMap<String, Int?>()
            try {
                mDbHelper.readableDatabase.rawQuery(
                    "select tid, reply_count from " + HistoryDBHelper.TABLE_NAME, null,
                ).use { cursor ->
                    while (cursor.moveToNext())
                        seen.put(cursor.getString(0), if (cursor.isNull(1)) null else cursor.getInt(1))
                }
            } catch (e: Exception) {
                Logger.e(e)
            }
            return seen
        }

    val histories: List<History>
        @Synchronized get() {
            val histories = ArrayList<History>()
            try {
                mDbHelper.readableDatabase.rawQuery(
                    "select * from " + HistoryDBHelper.TABLE_NAME +
                        " where title is not null and title<>''" +
                        " order by visit_time desc limit " + MAX_SIZE,
                    null,
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        val tid = Utils.nullToText(cursor.getString(cursor.getColumnIndexOrThrow("tid")))
                        val fid = Utils.nullToText(cursor.getString(cursor.getColumnIndexOrThrow("fid")))
                        val title = Utils.nullToText(cursor.getString(cursor.getColumnIndexOrThrow("title")))
                        val uid = Utils.nullToText(cursor.getString(cursor.getColumnIndexOrThrow("uid")))
                        val username = Utils.nullToText(cursor.getString(cursor.getColumnIndexOrThrow("username")))
                        var post_time = Utils.nullToText(cursor.getString(cursor.getColumnIndexOrThrow("post_time")))
                        val visit_time = cursor.getLong(cursor.getColumnIndexOrThrow("visit_time"))

                        //remove time info, only keep date
                        if (post_time.contains("-") && post_time.contains(" "))
                            post_time = post_time.substring(0, post_time.indexOf(" "))

                        val history = History()
                        history.tid = tid
                        history.fid = fid
                        history.title = title
                        history.uid = uid
                        history.username = username
                        history.postTime = post_time
                        history.visitTime = visit_time
                        history.seenFloor = cursor.intOrNull("seen_floor")
                        history.seenReplies = cursor.intOrNull("reply_count")
                        history.latestReplies = cursor.intOrNull("latest_replies")

                        histories.add(history)
                    }
                }
            } catch (e: Exception) {
                Logger.e(e)
            }

            return histories
        }

    private fun Cursor.intOrNull(column: String): Int? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getInt(index)
    }

    private companion object {
        private const val MAX_SIZE = 100
    }
}
