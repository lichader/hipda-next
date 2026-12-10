package com.lichader.hipdanext.data.history

/** A history in memory: [entries] is what it reads, and it keeps the reply counts saved to it. */
class FakeHistoryRepository(var entries: List<HistoryEntry> = emptyList()) : HistoryRepository {

    /** The reply counts saved, each call's in turn. */
    val savedReplies = mutableListOf<Map<String, Int>>()

    override suspend fun entries() = entries

    override suspend fun readProgress() = entries.mapNotNull { entry -> entry.progress?.let { entry.tid to it } }.toMap()

    override fun saveReplies(replies: Map<String, Int>) {
        savedReplies += replies
    }

    override suspend fun delete(tid: String) {
        entries = entries.filterNot { it.tid == tid }
    }

    override suspend fun clear() {
        entries = emptyList()
    }
}
