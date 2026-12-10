package com.lichader.hipdanext.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.drafts.DraftsRepository
import com.lichader.hipdanext.data.post.OutboxRepository
import com.lichader.hipdanext.db.OutboxState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The main screen's word of the outbox (TD-23) and the drafts: 草稿's counts on 我的, whose posts that did not go out
 * or may not have also badge 我的 in the bar. Nothing is read from the forum here.
 */
@HiltViewModel
class OutboxViewModel @Inject constructor(
    private val outbox: OutboxRepository,
    private val drafts: DraftsRepository,
) : ViewModel() {

    /** 草稿's counts. */
    val counts: StateFlow<DraftCounts> = combine(outbox.entries, drafts.drafts) { entries, drafts ->
        DraftCounts(unsent = entries.count { it.state != OutboxState.SENDING }, drafts = drafts.size)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, DraftCounts())

    /** Reads the outbox and the drafts again, as the main screen shows. */
    fun refresh() {
        viewModelScope.launch {
            outbox.refresh()
            drafts.refresh()
        }
    }
}
