package com.lichader.hipdanext.data.thread

import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.db.HistoryDao
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where the reader left a thread: [floor], on [page] of the thread. */
data class ReadingPosition(val page: Int, val floor: Int)

/** Where the reader left each thread in 浏览记录, kept on the device, so a thread opens again where they left it. */
interface ReadingPositions {

    /** Where the reader left thread [tid], or null for its start. Main-safe. */
    suspend fun lastRead(tid: String): ReadingPosition?

    /** The furthest floor of thread [tid] that has been on screen, or null if that isn't known. Main-safe. */
    suspend fun furthestSeen(tid: String): Int?

    /** Remembers [floor] as where the reader is in thread [tid], and [seenFloor] as the furthest floor on screen. */
    fun save(tid: String, floor: Int, seenFloor: Int)

    /** The page floor [floor] is on, with the page size the forum last gave. */
    fun pageOf(floor: Int): Int
}

@Singleton
class HistoryReadingPositions @Inject constructor(
    private val history: HistoryDao,
    private val settings: HiSettingsHelper,
) : ReadingPositions {

    override suspend fun lastRead(tid: String): ReadingPosition? {
        val floor = withContext(Dispatchers.IO) { history.getReadFloorInBackground(tid).get() } ?: return null
        if (floor <= 1) return null
        return ReadingPosition(pageOf(floor), floor)
    }

    override suspend fun furthestSeen(tid: String): Int? =
        withContext(Dispatchers.IO) { history.getSeenFloorInBackground(tid).get() }

    override fun save(tid: String, floor: Int, seenFloor: Int) {
        history.saveReadFloorInBackground(tid, floor, seenFloor)
    }

    override fun pageOf(floor: Int) = (floor - 1) / settings.maxPostsInPage + 1
}
