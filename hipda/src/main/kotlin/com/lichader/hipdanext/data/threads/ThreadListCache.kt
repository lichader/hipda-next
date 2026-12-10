package com.lichader.hipdanext.data.threads

import android.content.Context
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType
import com.lichader.hipdanext.utils.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** A first page of threads and the forum's thread types as they were saved, and when, in milliseconds since the epoch. */
data class SavedThreads(val threads: List<ThreadSummary>, val types: List<ThreadType>, val savedAt: Long)

/**
 * The first page of each forum's thread list as the user last saw it, kept on the device, so a list shows at once
 * while it loads again, and when there is no network. Only the account that saw it gets it back. Main-safe.
 */
interface ThreadListCache {

    /** Forum [forumId]'s first page of threads of type [typeId], as last saved for the current account; null if none. */
    suspend fun read(forumId: Int, typeId: String?): SavedThreads?

    suspend fun save(forumId: Int, typeId: String?, threads: List<ThreadSummary>, types: List<ThreadType>)
}

/** One small JSON file per forum and type in the app's cache folder, which the system may clear. */
@Singleton
class FileThreadListCache @Inject constructor(
    @ApplicationContext context: Context,
    private val settings: HiSettingsHelper,
) : ThreadListCache {

    private val dir = File(context.cacheDir, "thread-lists")

    /** Null and empty both mean all types, so they share a file. */
    private fun file(forumId: Int, typeId: String?) = File(dir, "$forumId-${typeId?.ifEmpty { null } ?: "default"}.json")

    override suspend fun read(forumId: Int, typeId: String?): SavedThreads? = withContext(Dispatchers.IO) {
        val file = file(forumId, typeId)
        val uid = settings.uid
        if (uid.isNullOrEmpty() || !file.isFile) return@withContext null
        try {
            val saved = JSONObject(file.readText())
            if (saved.optInt("version") != VERSION || saved.optString("uid") != uid) return@withContext null
            val threads = saved.getJSONArray("threads")
            val types = saved.optJSONArray("types") ?: JSONArray()
            SavedThreads(
                List(threads.length()) { threads.getJSONObject(it).toThread() },
                List(types.length()) { types.getJSONObject(it).let { type -> ThreadType(type.getString("id"), type.getString("name")) } },
                // Files saved before the time was kept have the time they were written.
                saved.optLong("savedAt", file.lastModified()),
            )
        } catch (e: Exception) {
            Logger.e(e)
            null
        }
    }

    override suspend fun save(forumId: Int, typeId: String?, threads: List<ThreadSummary>, types: List<ThreadType>) = withContext(Dispatchers.IO) {
        // A list is kept only for an account known by its uid, so no other account can take it for its own.
        val uid = settings.uid
        if (uid.isNullOrEmpty()) return@withContext
        try {
            dir.mkdirs()
            val saved = JSONObject()
                .put("version", VERSION)
                .put("uid", uid)
                .put("savedAt", System.currentTimeMillis())
                .put("threads", JSONArray(threads.map { it.toJson() }))
                .put("types", JSONArray(types.map { JSONObject().put("id", it.id).put("name", it.name) }))
            // Written whole, then moved into place, so a read never sees half a file.
            val temp = File(dir, file(forumId, typeId).name + ".tmp")
            temp.writeText(saved.toString())
            if (!temp.renameTo(file(forumId, typeId))) temp.delete()
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    private fun ThreadSummary.toJson() = JSONObject()
        .put("tid", tid).put("title", title).put("titleColor", titleColor).put("type", type)
        .put("isNew", isNew).put("sticky", sticky).put("poll", poll)
        .put("author", author).put("authorId", authorId).put("timeCreate", timeCreate).put("timeUpdate", timeUpdate)
        .put("replyCount", replyCount).put("viewCount", viewCount).put("lastPost", lastPost)
        .put("withPictures", withPictures).put("maxPage", maxPage)

    private fun JSONObject.toThread() = ThreadSummary(
        tid = getString("tid"),
        title = getString("title"),
        titleColor = optNullable("titleColor"),
        type = optNullable("type"),
        isNew = optBoolean("isNew"),
        sticky = optBoolean("sticky"),
        poll = optBoolean("poll"),
        author = optString("author"),
        authorId = optString("authorId"),
        timeCreate = optString("timeCreate"),
        timeUpdate = optNullable("timeUpdate"),
        replyCount = optString("replyCount"),
        viewCount = optString("viewCount"),
        lastPost = optString("lastPost"),
        withPictures = optBoolean("withPictures"),
        maxPage = optInt("maxPage", 1),
    )

    private fun JSONObject.optNullable(name: String): String? = if (isNull(name)) null else optString(name)

    private companion object {
        /** The file's layout; a file of another one is ignored. */
        const val VERSION = 1
    }
}
