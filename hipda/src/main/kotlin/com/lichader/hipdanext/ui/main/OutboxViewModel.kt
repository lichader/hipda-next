package com.lichader.hipdanext.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.drafts.DraftsRepository
import com.lichader.hipdanext.data.post.OutboxRepository
import com.lichader.hipdanext.db.OutboxEntry
import com.lichader.hipdanext.db.OutboxState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The main screen's word of the outbox (TD-23) and the drafts: a notice when posts did not go out or may not have,
 * which opens the drafts' page, and the drawer's counts. Nothing is read from the forum here.
 */
@HiltViewModel
class OutboxViewModel @Inject constructor(
    private val outbox: OutboxRepository,
    private val drafts: DraftsRepository,
) : ViewModel() {

    /** The current account's posts in the outbox, newest first. */
    val entries: StateFlow<List<OutboxEntry>> = outbox.entries

    /** The drawer's 草稿 counts. */
    val counts: StateFlow<DraftCounts> = combine(outbox.entries, drafts.drafts) { entries, drafts ->
        DraftCounts(unsent = entries.count { it.state != OutboxState.SENDING }, drafts = drafts.size)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, DraftCounts())

    /** The posts the notice told of already; one told of is not told of again while the screen lives. */
    private val announced = mutableSetOf<Long>()

    /** What the notice says, each time posts the user hasn't heard of yet did not go out or may not have. */
    val notices: Flow<String> = entries
        .map { list -> list.filter { it.state != OutboxState.SENDING } }
        .filter { list -> list.any { it.id !in announced } }
        .onEach { list -> list.forEach { announced += it.id } }
        .map(::notice)

    /** Reads the outbox and the drafts again, as the main screen shows. */
    fun refresh() {
        viewModelScope.launch {
            outbox.refresh()
            drafts.refresh()
        }
    }

    companion object {
        /** "有 1 条帖子没有发出", "有 1 条帖子不确定是否发出", or both. */
        fun notice(entries: List<OutboxEntry>): String {
            val failed = entries.count { it.state == OutboxState.FAILED }
            val unknown = entries.count { it.state == OutboxState.UNKNOWN }
            return when {
                unknown == 0 -> "有 $failed 条帖子没有发出"
                failed == 0 -> "有 $unknown 条帖子不确定是否发出"
                else -> "有 $failed 条帖子没有发出，$unknown 条不确定是否发出"
            }
        }
    }
}
