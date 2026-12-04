package com.lichader.hipdanext.db;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.TextUtils;

import com.lichader.hipdanext.utils.HiUtils;
import com.lichader.hipdanext.utils.Logger;
import com.lichader.hipdanext.utils.Utils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
        return mExecutor.submit(() -> saveHistory(tid, fid, title, uid, username, postTime));
    }

    private synchronized void saveHistory(
            String tid, String fid, String title,
            String uid, String username, String postTime) {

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
            try (Cursor cursor = db.rawQuery(
                    "select tid from " + HistoryDBHelper.TABLE_NAME +
                            " where tid=?", new String[]{tid})) {
                exists = cursor.getCount() > 0;
            }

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

    /** The threads in the history, as their IDs: the threads the user has opened. Not on the main thread. */
    public synchronized Set<String> getTids() {
        Set<String> tids = new HashSet<>();
        try (Cursor cursor = mDbHelper.getReadableDatabase().rawQuery(
                "select tid from " + HistoryDBHelper.TABLE_NAME, null)) {
            while (cursor.moveToNext())
                tids.add(cursor.getString(0));
        } catch (Exception e) {
            Logger.e(e);
        }
        return tids;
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
