package com.lichader.hipdanext.testing

import com.lichader.hipdanext.data.drafts.DraftsRepository
import com.lichader.hipdanext.db.Draft
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The drafts, in memory: [saved] is what is on the device, which [refresh] shows. */
class FakeDrafts(vararg drafts: Draft) : DraftsRepository {
    val saved = drafts.toMutableList()
    private val _drafts = MutableStateFlow<List<Draft>>(emptyList())
    override val drafts: StateFlow<List<Draft>> = _drafts.asStateFlow()

    override suspend fun refresh() {
        _drafts.value = saved.sortedByDescending { it.time }
    }

    override suspend fun delete(key: String): Draft? {
        val draft = saved.firstOrNull { it.key == key } ?: return null
        saved -= draft
        refresh()
        return draft
    }

    override suspend fun restore(draft: Draft) {
        saved += draft
        refresh()
    }
}
