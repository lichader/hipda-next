package com.lichader.hipdanext.data.drafts

import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The current account's drafts, for the drafts' page and the drawer's count. They are on the device: nothing here asks
 * the forum anything. Main-safe.
 */
interface DraftsRepository {

    /** The drafts, the newest first, with their images' IDs only, as [refresh] last read them. */
    val drafts: StateFlow<List<Draft>>

    /** Reads the drafts again. */
    suspend fun refresh()

    /** Deletes the draft of [key], with its images, and returns it as it was, for [restore]; null if there was none. */
    suspend fun delete(key: String): Draft?

    /** Brings back [draft], which [delete] returned, as it was. */
    suspend fun restore(draft: Draft)
}

@Singleton
class DefaultDraftsRepository @Inject constructor(private val dao: ContentDao) : DraftsRepository {

    private val _drafts = MutableStateFlow<List<Draft>>(emptyList())
    override val drafts: StateFlow<List<Draft>> = _drafts.asStateFlow()

    override suspend fun refresh() {
        _drafts.value = dao.drafts()
    }

    override suspend fun delete(key: String): Draft? {
        val draft = dao.draft(key)
        dao.deleteDraftInBackground(key)
        refresh()
        return draft
    }

    override suspend fun restore(draft: Draft) {
        dao.restore(draft)
        refresh()
    }
}
