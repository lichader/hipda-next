package com.lichader.hipdanext.db;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import javax.inject.Inject;
import javax.inject.Singleton;

import dagger.hilt.android.qualifiers.ApplicationContext;

@Singleton
public class HistoryDBHelper extends SQLiteOpenHelper {

    // 2: reply_count, the replies the user had seen when they last read the thread.
    // 3: read_floor, the floor at the top of the screen when the user last left the thread.
    // 4: seen_floor, the furthest floor that has been on screen in the thread.
    private static final int DATABASE_VERSION = 4;
    private static final String DATABASE_NAME = "history.db";
    public static final String TABLE_NAME = "History";

    private static final String CONTENTS_TABLE_CREATE =
            "CREATE TABLE " + TABLE_NAME + " (" +
                    "tid TEXT PRIMARY KEY, " +
                    "fid TEXT, " +
                    "title TEXT, " +
                    "uid TEXT, " +
                    "username TEXT, " +
                    "post_time TEXT, " +
                    "visit_time NUMERIC, " +
                    "reply_count INTEGER, " +
                    "read_floor INTEGER, " +
                    "seen_floor INTEGER); ";

    @Inject
    public HistoryDBHelper(@ApplicationContext Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase sqLiteDatabase) {
        sqLiteDatabase.execSQL(CONTENTS_TABLE_CREATE);
    }

    @Override
    public void onUpgrade(SQLiteDatabase sqLiteDatabase, int oldVersion, int newVersion) {
        if (oldVersion < 2)
            sqLiteDatabase.execSQL("ALTER TABLE " + TABLE_NAME + " ADD COLUMN reply_count INTEGER");
        if (oldVersion < 3)
            sqLiteDatabase.execSQL("ALTER TABLE " + TABLE_NAME + " ADD COLUMN read_floor INTEGER");
        if (oldVersion < 4) {
            sqLiteDatabase.execSQL("ALTER TABLE " + TABLE_NAME + " ADD COLUMN seen_floor INTEGER");
            // What is known of how far the reader got: the last floor, if they reached the end, or where they left.
            sqLiteDatabase.execSQL("UPDATE " + TABLE_NAME + " SET seen_floor = max(coalesce(reply_count + 1, 0), coalesce(read_floor, 0))" +
                    " WHERE reply_count IS NOT NULL OR read_floor IS NOT NULL");
        }
    }
}
