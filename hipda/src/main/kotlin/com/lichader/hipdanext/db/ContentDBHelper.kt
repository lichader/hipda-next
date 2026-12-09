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
        sqLiteDatabase.execSQL(OUTBOX_TABLE_CREATE)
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
        if (oldVersion < 4) {
            // The posts being sent, and those whose sending failed or may not have reached the forum (TD-23).
            db.execSQL(OUTBOX_TABLE_CREATE)
        }
        if (oldVersion < 5) {
            // A new thread's draft keeps its poll (发起投票) as JSON.
            db.execSQL("ALTER TABLE $TABLE_NAME ADD COLUMN poll TEXT")
        }
        if (oldVersion < 6) {
            // A draft keeps its thread's title and its forum's name, for the drafts' list; older drafts have neither.
            db.execSQL("ALTER TABLE $TABLE_NAME ADD COLUMN thread_title TEXT")
            db.execSQL("ALTER TABLE $TABLE_NAME ADD COLUMN forum_name TEXT")
        }
    }

    companion object {
        private const val DATABASE_VERSION = 6
        private const val DATABASE_NAME = "content.db"
        const val TABLE_NAME = "Contents"

        /** The images uploaded for each draft, in their order, with their thumbnails. */
        const val IMAGES_TABLE_NAME = "DraftImages"

        /** The outbox: each post sent from the editor, until the forum takes it or the user lets it go ([OutboxDao]). */
        const val OUTBOX_TABLE_NAME = "Outbox"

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
                DRAFT_COLUMNS.joinToString() + ", " +
                "poll TEXT, " +
                "thread_title TEXT, " +
                "forum_name TEXT);"

        private const val IMAGES_TABLE_CREATE =
            "CREATE TABLE " + IMAGES_TABLE_NAME + " (" +
                "session_id TEXT NOT NULL, " +
                "position INTEGER NOT NULL, " +
                "image_id TEXT NOT NULL, " +
                "thumbnail BLOB, " +
                "PRIMARY KEY (session_id, image_id));"

        /**
         * One row a post: its draft's key ([Draft.key]), the account that sent it, when it was first sent, its
         * [OutboxState] with the reason for it, the draft it was sent from and the request that went to the forum, both
         * as JSON.
         */
        private const val OUTBOX_TABLE_CREATE =
            "CREATE TABLE " + OUTBOX_TABLE_NAME + " (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "session_id TEXT NOT NULL, " +
                "username TEXT, " +
                "time INTEGER NOT NULL, " +
                "state TEXT NOT NULL, " +
                "reason TEXT, " +
                "draft TEXT NOT NULL, " +
                "request TEXT NOT NULL);"
    }
}
