package com.lichader.hipdanext.data.thread

import android.content.Context
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.forum.thread.ThreadPage
import com.lichader.hipdanext.utils.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** A thread page's HTML as the forum sent it, of thread [tid], kept on the device at [savedAt], in milliseconds since the epoch. */
class SavedPageHtml(val html: String, val tid: String, val savedAt: Long)

/**
 * The thread pages the user loaded last, kept on the device as the forum sent them, so a page loaded before shows when
 * there is no network. Each account has its own, and gets back only its own. Main-safe.
 */
interface SavedThreadPages {

    /** Keeps [page], one of [authorId]'s posts or, when null, everyone's, in place of what was kept of it before. */
    suspend fun save(page: ThreadPage, authorId: String?)

    /** Page [page] of thread [tid], of [authorId]'s posts or everyone's; null if not kept. */
    suspend fun page(tid: String, page: Int, authorId: String?): SavedPageHtml?

    /** The latest page kept of thread [tid]'s posts, everyone's; null if none is. */
    suspend fun lastPage(tid: String): SavedPageHtml?

    /** The page kept, of everyone's posts, that holds post [pid], in thread [tid] if known; null if none does. */
    suspend fun pageOfPost(pid: String, tid: String?): SavedPageHtml?
}

/**
 * Each account's last [MAX_PAGES] pages, compressed, up to [MAX_BYTES] in all, in a folder of the app's cache folder,
 * which the system may clear. The page read least recently goes first. An index file lists the pages, the least
 * recently read first, with the posts each holds.
 */
@Singleton
class FileSavedThreadPages @Inject constructor(
    @ApplicationContext context: Context,
    private val settings: HiSettingsHelper,
) : SavedThreadPages {

    private val root = File(context.cacheDir, "thread-pages")

    /** One reader or writer of the index at a time. */
    private val mutex = Mutex()

    /** A page kept in [file]: page [page] of thread [tid], of [author]'s posts or, when empty, everyone's. */
    private class Entry(val file: String, val tid: String, val page: Int, val author: String, val pids: Set<String>, val savedAt: Long, val bytes: Long)

    /** The current account's folder. */
    private fun dir() = File(root, settings.uid.orEmpty().ifEmpty { "none" })

    override suspend fun save(page: ThreadPage, authorId: String?) {
        val tid = page.tid ?: return
        if (page.html.isEmpty()) return
        val author = authorId.orEmpty()
        withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    val dir = dir().apply { mkdirs() }
                    val name = "$tid-${page.page}-${author.ifEmpty { "all" }}.html.gz"
                    // Written whole, then moved into place, so a read never sees half a file.
                    val temp = File(dir, "$name.tmp")
                    GZIPOutputStream(temp.outputStream()).bufferedWriter().use { it.write(page.html) }
                    val file = File(dir, name)
                    if (!temp.renameTo(file)) {
                        temp.delete()
                        return@withLock
                    }
                    val entry = Entry(name, tid, page.page, author, page.posts.mapTo(HashSet()) { it.pid }, System.currentTimeMillis(), file.length())
                    val entries = (readIndex(dir).filterNot { it.file == name } + entry).toMutableList()
                    while (entries.size > 1 && (entries.size > MAX_PAGES || entries.sumOf { it.bytes } > MAX_BYTES)) {
                        File(dir, entries.removeAt(0).file).delete()
                    }
                    writeIndex(dir, entries)
                } catch (e: Exception) {
                    Logger.e(e)
                }
            }
        }
    }

    override suspend fun page(tid: String, page: Int, authorId: String?) =
        find { entries -> entries.lastOrNull { it.tid == tid && it.page == page && it.author == authorId.orEmpty() } }

    override suspend fun lastPage(tid: String) = find { entries -> entries.filter { it.tid == tid && it.author.isEmpty() }.maxByOrNull { it.page } }

    override suspend fun pageOfPost(pid: String, tid: String?) =
        find { entries -> entries.lastOrNull { it.author.isEmpty() && (tid == null || it.tid == tid) && pid in it.pids } }

    /** The page [pick] chooses from the index, which then lists it as read most recently. */
    private suspend fun find(pick: (List<Entry>) -> Entry?): SavedPageHtml? = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val dir = dir()
                val entries = readIndex(dir)
                val entry = pick(entries) ?: return@withLock null
                val html = GZIPInputStream(File(dir, entry.file).inputStream()).bufferedReader().use { it.readText() }
                writeIndex(dir, entries - entry + entry)
                SavedPageHtml(html, entry.tid, entry.savedAt)
            } catch (e: Exception) {
                Logger.e(e)
                null
            }
        }
    }

    private fun readIndex(dir: File): List<Entry> {
        val file = File(dir, INDEX)
        if (!file.isFile) return emptyList()
        val saved = JSONObject(file.readText())
        if (saved.optInt("version") != VERSION) return emptyList()
        val pages = saved.getJSONArray("pages")
        return List(pages.length()) { i ->
            val page = pages.getJSONObject(i)
            val pids = page.getJSONArray("pids")
            Entry(
                page.getString("file"), page.getString("tid"), page.getInt("page"), page.getString("author"),
                List(pids.length()) { pids.getString(it) }.toSet(), page.getLong("savedAt"), page.getLong("bytes"),
            )
        }
    }

    private fun writeIndex(dir: File, entries: List<Entry>) {
        val pages = JSONArray(entries.map {
            JSONObject().put("file", it.file).put("tid", it.tid).put("page", it.page).put("author", it.author)
                .put("pids", JSONArray(it.pids.toList())).put("savedAt", it.savedAt).put("bytes", it.bytes)
        })
        val temp = File(dir, "$INDEX.tmp")
        temp.writeText(JSONObject().put("version", VERSION).put("pages", pages).toString())
        if (!temp.renameTo(File(dir, INDEX))) temp.delete()
    }

    companion object {
        /**
         * How many pages each account keeps: the last several threads read, a few pages each. A page of 50 posts is
         * some 100 to 200 KB of HTML, a fifth of that compressed, so 50 pages take one or two MB.
         */
        const val MAX_PAGES = 50

        /** How much the pages of an account may take in all, compressed, for threads of long posts and many pictures. */
        const val MAX_BYTES = 5L * 1024 * 1024

        private const val INDEX = "index.json"

        /** The index's layout; an index of another one is ignored. */
        private const val VERSION = 1
    }
}
