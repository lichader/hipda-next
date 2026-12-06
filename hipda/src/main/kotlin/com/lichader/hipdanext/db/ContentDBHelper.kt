package com.lichader.hipdanext.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ContentDBHelper @Inject constructor(@ApplicationContext context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onCreate(sqLiteDatabase: SQLiteDatabase) {
        sqLiteDatabase.execSQL(CONTENTS_TABLE_CREATE)
        sqLiteDatabase.execSQL(IMAGES_TABLE_CREATE)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // One step per version, so a later version adds its own step instead of repeating this one (TD-19).
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE $TABLE_NAME ADD COLUMN username TEXT")
        }
        if (oldVersion < 3) {
            // A draft keeps what it is about and all that was written for it (TD-23); the drafts before keep their text.
            DRAFT_COLUMNS.forEach { db.execSQL("ALTER TABLE $TABLE_NAME ADD COLUMN $it") }
            db.execSQL(IMAGES_TABLE_CREATE)
        }
    }

    companion object {
        private const val DATABASE_VERSION = 3
        private const val DATABASE_NAME = "content.db"
        const val TABLE_NAME = "Contents"

        /** The images uploaded for each draft, in their order, with their thumbnails. */
        const val IMAGES_TABLE_NAME = "DraftImages"

        /** What a draft keeps besides its text: what the post is about, its subject and its thread type. */
        private val DRAFT_COLUMNS = listOf(
            "subject TEXT", "mode INTEGER", "fid INTEGER", "tid TEXT", "pid TEXT", "page INTEGER", "floor INTEGER",
            "floor_author TEXT", "quote TEXT", "type_id TEXT",
        )

        private val CONTENTS_TABLE_CREATE =
            "CREATE TABLE " + TABLE_NAME + " (" +
                "session_id TEXT PRIMARY KEY, " +
                "username TEXT," +
                "time NUMERIC, " +
                "content TEXT, " +
                DRAFT_COLUMNS.joinToString() + ");"

        private const val IMAGES_TABLE_CREATE =
            "CREATE TABLE " + IMAGES_TABLE_NAME + " (" +
                "session_id TEXT NOT NULL, " +
                "position INTEGER NOT NULL, " +
                "image_id TEXT NOT NULL, " +
                "thumbnail BLOB, " +
                "PRIMARY KEY (session_id, image_id));"
    }
}
