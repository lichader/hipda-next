package com.lichader.hipdanext.data.thread

import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import javax.inject.Inject
import javax.inject.Singleton

/** The replies the user left unsent in a thread, kept on the device; reading them asks the forum nothing. */
interface ThreadDrafts {

    /**
     * The newest draft of a reply in thread [tid], to the thread or to one of its posts; null if there is none.
     * Main-safe.
     */
    suspend fun latestReply(tid: String): Draft?

    /** The draft of [key] ([Draft.key]), as the drafts' page opens it in the thread; null if there is none. Main-safe. */
    suspend fun draft(key: String): Draft?
}

@Singleton
class SavedThreadDrafts @Inject constructor(private val drafts: ContentDao) : ThreadDrafts {

    override suspend fun latestReply(tid: String): Draft? = drafts.latestReply(tid)

    override suspend fun draft(key: String): Draft? = drafts.draft(key)
}
