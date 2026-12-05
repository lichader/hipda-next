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
)

/** 浏览记录, the threads the user has opened, as the device keeps them. Main-safe. */
interface HistoryRepository {

    /** The threads, the last opened first. */
    suspend fun entries(): List<HistoryEntry>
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
            )
        }
    }
}
