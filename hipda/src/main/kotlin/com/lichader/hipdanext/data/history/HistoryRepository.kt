package com.lichader.hipdanext.data.history

import com.lichader.hipdanext.db.HistoryDao
import com.lichader.hipdanext.utils.HiUtils
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A thread in 浏览记录: [postTime] is the day it was started, [visitTime] when the user last opened it. */
data class HistoryEntry(
    val tid: String,
    /** The thread's forum, or 0 if it isn't known. */
    val fid: Int,
    /** The forum's name, or empty if it isn't known. */
    val forum: String,
    val title: String,
    val uid: String,
    val author: String,
    val postTime: String,
    val visitTime: Long,
    /** How far the user has read the thread, or null if that isn't known. */
    val progress: ReadProgress? = null,
)

/**
 * How far the user has read a thread: the furthest [floor] that has been on screen, and the thread's [replies] when a
 * list or the thread itself last gave them, or null if no count is known. [seenReplies] is how many replies the user
 * had seen when they last read it.
 */
data class ReadProgress(val floor: Int, val replies: Int?, val seenReplies: Int?) {

    /** The replies made since the user last read the thread, as far as the counts tell. */
    val newReplies: Int get() = if (replies != null && seenReplies != null) maxOf(0, replies - seenReplies) else 0

    /** This progress with [count] as the thread's replies, as a list just gave it; unchanged for null. */
    fun withReplies(count: Int?) = if (count == null) this else copy(replies = count)
}

/** 浏览记录, the threads the user has opened, as the device keeps them. Main-safe. */
interface HistoryRepository {

    /** The threads, the last opened first. */
    suspend fun entries(): List<HistoryEntry>

    /** How far the user has read each thread in the history, by thread ID, where that is known. */
    suspend fun readProgress(): Map<String, ReadProgress>

    /** Records the threads' reply counts, by thread ID, as a list just gave them, for the threads in the history. */
    fun saveReplies(replies: Map<String, Int>)

    /** Takes thread [tid] out of the history. */
    suspend fun delete(tid: String)

    /** Empties the history. */
    suspend fun clear()
}

@Singleton
class DefaultHistoryRepository @Inject constructor(private val dao: HistoryDao) : HistoryRepository {

    override suspend fun entries(): List<HistoryEntry> = withContext(Dispatchers.IO) {
        dao.histories.map { history ->
            val fid = history.fid.toIntOrNull() ?: 0
            HistoryEntry(
                tid = history.tid,
                fid = fid,
                forum = if (fid > 0) HiUtils.getForumNameByFid(fid) else "",
                title = history.title,
                uid = history.uid,
                author = history.username,
                postTime = history.postTime,
                visitTime = history.visitTime,
                progress = history.seenFloor?.takeIf { it > 0 }?.let { ReadProgress(it, history.latestReplies, history.seenReplies) },
            )
        }
    }

    override suspend fun readProgress(): Map<String, ReadProgress> =
        entries().mapNotNull { entry -> entry.progress?.let { entry.tid to it } }.toMap()

    override fun saveReplies(replies: Map<String, Int>) {
        dao.saveLatestRepliesInBackground(replies)
    }

    override suspend fun delete(tid: String) {
        withContext(Dispatchers.IO) { dao.deleteInBackground(tid).get() }
    }

    override suspend fun clear() {
        withContext(Dispatchers.IO) { dao.clearInBackground().get() }
    }
}
