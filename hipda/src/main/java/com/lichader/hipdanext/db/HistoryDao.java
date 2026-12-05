package com.lichader.hipdanext.db;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.TextUtils;

import com.lichader.hipdanext.utils.HiUtils;
import com.lichader.hipdanext.utils.Logger;
import com.lichader.hipdanext.utils.Utils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import javax.inject.Inject;
import javax.inject.Singleton;

@Singleton
public class HistoryDao {

    private final static int MAX_SIZE = 100;

    private final HistoryDBHelper mDbHelper;
    // History is written here, one entry at a time, never on the main thread (TD-18).
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();

    @Inject
    public HistoryDao(HistoryDBHelper dbHelper) {
        mDbHelper = dbHelper;
    }

    public Future<?> saveHistoryInBackground(
            final String tid, final String fid, final String title,
            final String uid, final String username, final String postTime) {
        return saveHistoryInBackground(tid, fid, title, uid, username, postTime, null);
    }

    /**
     * Records a visit to thread [tid]; [replies], when known, is how many replies the user has now seen, which
     * the thread list compares with the thread's count to show new ones. A smaller count than recorded is kept.
     */
    public Future<?> saveHistoryInBackground(
            final String tid, final String fid, final String title,
            final String uid, final String username, final String postTime, final Integer replies) {
        return mExecutor.submit(() -> saveHistory(tid, fid, title, uid, username, postTime, replies));
    }

    private synchronized void saveHistory(
            String tid, String fid, String title,
            String uid, String username, String postTime, Integer replies) {

        if (!HiUtils.isValidId(tid))
            return;

        // The helper keeps one connection for the app; it is not closed after each call (TD-19).
        try {
            SQLiteDatabase db = mDbHelper.getWritableDatabase();
            ContentValues contentValues = new ContentValues();
            contentValues.put("tid", tid);

            if (!TextUtils.isEmpty(title))
                contentValues.put("title", title);
            if (!TextUtils.isEmpty(fid))
                contentValues.put("fid", fid);
            if (!TextUtils.isEmpty(uid))
                contentValues.put("uid", uid);
            if (!TextUtils.isEmpty(username))
                contentValues.put("username", username);
            if (!TextUtils.isEmpty(postTime))
                contentValues.put("post_time", postTime);

            contentValues.put("visit_time", System.currentTimeMillis());

            boolean exists;
            Integer seen = null;
            try (Cursor cursor = db.rawQuery(
                    "select reply_count from " + HistoryDBHelper.TABLE_NAME +
                            " where tid=?", new String[]{tid})) {
                exists = cursor.moveToFirst();
                if (exists && !cursor.isNull(0))
                    seen = cursor.getInt(0);
            }
            if (replies != null && (seen == null || replies > seen))
                contentValues.put("reply_count", replies);

            if (!exists) {
                db.insert(HistoryDBHelper.TABLE_NAME, null, contentValues);
            } else {
                contentValues.remove("tid");
                db.update(HistoryDBHelper.TABLE_NAME, contentValues, "tid=?", new String[]{tid});
            }
        } catch (Exception e) {
            Logger.e(e);
        }
    }

    /**
     * Records where the user is in thread [tid]: the floor at the top of the screen. Only a thread in the history
     * has one, so it goes when the thread leaves the history.
     */
    public Future<?> saveReadFloorInBackground(final String tid, final int floor) {
        return saveReadFloorInBackground(tid, floor, floor);
    }

    /**
     * Records where the user is in thread [tid]: the floor at the top of the screen, and the furthest floor that has
     * been on screen, which only grows.
     */
    public Future<?> saveReadFloorInBackground(final String tid, final int floor, final int seenFloor) {
        return mExecutor.submit(() -> saveReadFloor(tid, floor, seenFloor));
    }

    private synchronized void saveReadFloor(String tid, int floor, int seenFloor) {
        try {
            mDbHelper.getWritableDatabase().execSQL(
                    "update " + HistoryDBHelper.TABLE_NAME +
                            " set read_floor=?, seen_floor=max(coalesce(seen_floor, 0), ?) where tid=?",
                    new Object[]{floor, seenFloor, tid});
        } catch (Exception e) {
            Logger.e(e);
        }
    }

    /** The furthest floor of thread [tid] that has been on screen, or null if that isn't known. */
    public Future<Integer> getSeenFloorInBackground(final String tid) {
        return mExecutor.submit(() -> getSeenFloor(tid));
    }

    private synchronized Integer getSeenFloor(String tid) {
        try (Cursor cursor = mDbHelper.getReadableDatabase().rawQuery(
                "select seen_floor from " + HistoryDBHelper.TABLE_NAME + " where tid=?", new String[]{tid})) {
            if (cursor.moveToFirst() && !cursor.isNull(0))
                return cursor.getInt(0);
        } catch (Exception e) {
            Logger.e(e);
        }
        return null;
    }

    /**
     * The floor the user was at when they last left thread [tid], or null. It is read after the writes already
     * asked for, so a thread closed and opened again at once gets the floor it was closed at.
     */
    public Future<Integer> getReadFloorInBackground(final String tid) {
        return mExecutor.submit(() -> getReadFloor(tid));
    }

    private synchronized Integer getReadFloor(String tid) {
        try (Cursor cursor = mDbHelper.getReadableDatabase().rawQuery(
                "select read_floor from " + HistoryDBHelper.TABLE_NAME + " where tid=?", new String[]{tid})) {
            if (cursor.moveToFirst() && !cursor.isNull(0))
                return cursor.getInt(0);
        } catch (Exception e) {
            Logger.e(e);
        }
        return null;
    }

    public synchronized void cleanup() {
        try {
            SQLiteDatabase db = mDbHelper.getWritableDatabase();
            db.execSQL("delete from " + HistoryDBHelper.TABLE_NAME
                    + " where tid not in " +
                    "(select tid from " + HistoryDBHelper.TABLE_NAME
                    + " order by visit_time desc limit " + MAX_SIZE + ")");
        } catch (Exception e) {
            Logger.e(e);
        }
    }

    /**
     * The threads in the history, the threads the user has opened, each with the replies the user had seen when
     * they last read it, or null where that isn't known. Not on the main thread.
     */
    public synchronized Map<String, Integer> getSeenReplies() {
        Map<String, Integer> seen = new HashMap<>();
        try (Cursor cursor = mDbHelper.getReadableDatabase().rawQuery(
                "select tid, reply_count from " + HistoryDBHelper.TABLE_NAME, null)) {
            while (cursor.moveToNext())
                seen.put(cursor.getString(0), cursor.isNull(1) ? null : cursor.getInt(1));
        } catch (Exception e) {
            Logger.e(e);
        }
        return seen;
    }

    public synchronized List<History> getHistories() {
        List<History> histories = new ArrayList<>();
        try (Cursor cursor = mDbHelper.getReadableDatabase().rawQuery(
                "select * from " + HistoryDBHelper.TABLE_NAME +
                        " where title is not null and title<>''" +
                        " order by visit_time desc limit " + MAX_SIZE,
                null)) {
            while (cursor.moveToNext()) {
                String tid = Utils.nullToText(cursor.getString(cursor.getColumnIndexOrThrow("tid")));
                String fid = Utils.nullToText(cursor.getString(cursor.getColumnIndexOrThrow("fid")));
                String title = Utils.nullToText(cursor.getString(cursor.getColumnIndexOrThrow("title")));
                String uid = Utils.nullToText(cursor.getString(cursor.getColumnIndexOrThrow("uid")));
                String username = Utils.nullToText(cursor.getString(cursor.getColumnIndexOrThrow("username")));
                String post_time = Utils.nullToText(cursor.getString(cursor.getColumnIndexOrThrow("post_time")));
                long visit_time = cursor.getLong(cursor.getColumnIndexOrThrow("visit_time"));

                //remove time info, only keep date
                if (post_time.contains("-") && post_time.contains(" "))
                    post_time = post_time.substring(0, post_time.indexOf(" "));

                History history = new History();
                history.setTid(tid);
                history.setFid(fid);
                history.setTitle(title);
                history.setUid(uid);
                history.setUsername(username);
                history.setPostTime(post_time);
                history.setVisitTime(visit_time);

                histories.add(history);
            }
        } catch (Exception e) {
            Logger.e(e);
        }

        return histories;
    }

}
