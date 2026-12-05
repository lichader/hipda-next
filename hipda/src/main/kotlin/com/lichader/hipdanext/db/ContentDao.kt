package com.lichader.hipdanext.db;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import com.lichader.hipdanext.bean.HiSettingsHelper;
import com.lichader.hipdanext.utils.Logger;

import java.util.LinkedHashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

import javax.inject.Inject;
import javax.inject.Singleton;

@Singleton
public class ContentDao {

    private final static int MAX_SIZE = 10;

    private final ContentDBHelper mDbHelper;
    private final HiSettingsHelper mSettings;
    // Drafts are read and written here, one at a time, never on the main thread (TD-18).
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    @Inject
    public ContentDao(ContentDBHelper dbHelper, HiSettingsHelper settings) {
        mDbHelper = dbHelper;
        mSettings = settings;
    }

    /** Saves {@code content}, taken on the caller's thread, as the draft of {@code sessionId} in the background. */
    public Future<?> saveContentInBackground(String sessionId, String content) {
        return mExecutor.submit(() -> saveContent(sessionId, content));
    }

    /** Reads the saved drafts in the background, then gives them to {@code onMain} on the main thread. */
    public void getSavedContentsInBackground(String currentSessionId, Consumer<Content[]> onMain) {
        mExecutor.execute(() -> {
            Content[] contents = getSavedContents(currentSessionId);
            mMainHandler.post(() -> onMain.accept(contents));
        });
    }

    // The helper keeps one connection for the app; it is not closed after each call (TD-19).
    synchronized void saveContent(String sessionId, String content) {
        try {
            SQLiteDatabase db = mDbHelper.getWritableDatabase();
            if (!TextUtils.isEmpty(content)) {
                ContentValues contentValues = new ContentValues();
                contentValues.put("session_id", sessionId);
                contentValues.put("username", mSettings.getUsername());
                contentValues.put("time", System.currentTimeMillis());
                contentValues.put("content", content);
                db.replace(ContentDBHelper.TABLE_NAME, null, contentValues);
            } else {
                db.delete(ContentDBHelper.TABLE_NAME, "session_id=?", new String[]{sessionId});
            }
        } catch (Exception e) {
            Logger.e(e);
        }
    }

    public synchronized void cleanup() {
        try {
            SQLiteDatabase db = mDbHelper.getWritableDatabase();
            db.execSQL("delete from " + ContentDBHelper.TABLE_NAME
                    + " where session_id not in " +
                    "(select session_id from " + ContentDBHelper.TABLE_NAME +
                    " order by time desc limit " + MAX_SIZE + ")" +
                    " or session_id is null" +
                    " or session_id=''");
        } catch (Exception e) {
            Logger.e(e);
        }
    }

    synchronized Content[] getSavedContents(String currentSessionId) {
        Content[] contents = null;
        try {
            SQLiteDatabase db = mDbHelper.getReadableDatabase();

            String[] projection = {
                    "username",
                    "session_id",
                    "time",
                    "content"
            };

            try (Cursor cursor = db.query(
                    ContentDBHelper.TABLE_NAME,
                    projection,
                    "content is not null and content<>'' and session_id<>?",
                    new String[]{currentSessionId},
                    null,
                    null,
                    "time desc",
                    "" + MAX_SIZE
            )) {
                LinkedHashSet<Content> cnts = new LinkedHashSet<>();
                while (cursor.moveToNext()) {
                    String username = cursor.getString(cursor.getColumnIndexOrThrow("username"));
                    long time = cursor.getLong(cursor.getColumnIndexOrThrow("time"));
                    String sessionId = cursor.getString(cursor.getColumnIndexOrThrow("session_id"));
                    String content = cursor.getString(cursor.getColumnIndexOrThrow("content"));

                    cnts.add(new Content(sessionId, username, content, time));
                }

                contents = cnts.toArray(new Content[cnts.size()]);
            }
        } catch (Exception e) {
            Logger.e(e);
        }
        return contents;
    }

}
