package com.lichader.hipdanext.ui.drafts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.drafts.DraftsRepository
import com.lichader.hipdanext.data.post.CheckResult
import com.lichader.hipdanext.data.post.OutboxRepository
import com.lichader.hipdanext.data.post.Outcome
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.OutboxEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 草稿: the posts that did not go out or may not have (the outbox, TD-23), and the drafts. The list is on the device,
 * so showing it asks the forum nothing; 检查 reads one forum page and 重发 sends one request, each only when tapped.
 */
@HiltViewModel
class DraftsViewModel @Inject constructor(
    private val outbox: OutboxRepository,
    private val drafts: DraftsRepository,
    private val errors: ForumErrorFormatter,
) : ViewModel() {

    data class UiState(
        /** The posts in the outbox, newest first. */
        val unsent: List<OutboxEntry> = emptyList(),
        /** The drafts, the last changed first. */
        val drafts: List<Draft> = emptyList(),
        /** The posts being checked from here. */
        val checking: Set<Long> = emptySet(),
        /** The drafts were read once: until then the page has nothing to say. */
        val loaded: Boolean = false,
    )

    sealed interface Event {
        data class Message(val text: String) : Event

        /** [draft] goes on: in its thread, at its page, or for a new thread in the editor. */
        data class Open(val draft: Draft) : Event

        /** [draft] was deleted; 撤销 brings it back. */
        data class Deleted(val draft: Draft) : Event
    }

    private val checking = MutableStateFlow(emptySet<Long>())
    private val loaded = MutableStateFlow(false)

    val state: StateFlow<UiState> = combine(outbox.entries, drafts.drafts, checking, loaded) { unsent, drafts, checking, loaded ->
        UiState(unsent, drafts, checking, loaded)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UiState())

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    /** Reads the outbox and the drafts again, as the page shows. */
    fun refresh() {
        viewModelScope.launch {
            outbox.refresh()
            drafts.refresh()
            loaded.value = true
        }
    }

    /** Goes on with [draft]. */
    fun open(draft: Draft) {
        viewModelScope.launch { _events.send(Event.Open(draft)) }
    }

    /** Deletes draft [key]; the page offers 撤销. */
    fun delete(key: String) {
        viewModelScope.launch { drafts.delete(key)?.let { _events.send(Event.Deleted(it)) } }
    }

    /** 撤销: brings back [draft], which was deleted. */
    fun undo(draft: Draft) {
        viewModelScope.launch { drafts.restore(draft) }
    }

    /** 检查: one forum page. */
    fun check(id: Long) {
        if (id in checking.value) return
        checking.update { it + id }
        background {
            try {
                when (val result = outbox.check(id)) {
                    CheckResult.Found -> message("论坛上找到了这条帖子，它已经发出")
                    CheckResult.NotFound -> message(OutboxRepository.NOT_FOUND)
                    is CheckResult.Failed -> message("检查失败：" + errors.format(result.error))
                    null -> Unit
                }
                // A post found on the forum took its draft with it.
                drafts.refresh()
            } finally {
                checking.update { it - id }
            }
        }
    }

    /** 重发, once the user confirmed it: one request. */
    fun resend(id: Long) {
        background {
            when (val outcome = outbox.resend(id)) {
                Outcome.Sent -> message("发表成功")
                is Outcome.Failed -> message("重发失败：" + outcome.reason)
                is Outcome.Unknown -> message("不确定是否发出：" + outcome.reason)
                null -> Unit
            }
            drafts.refresh()
        }
    }

    /** 编辑: the post goes on from its draft, as a draft tapped in the list does. */
    fun edit(id: Long) {
        viewModelScope.launch {
            outbox.edit(id)?.let { _events.send(Event.Open(it)) }
            drafts.refresh()
        }
    }

    /** 删除, once the user confirmed it: the post leaves the outbox, and its draft too unless the user changed it. */
    fun deleteUnsent(id: Long) {
        background {
            outbox.delete(id)
            drafts.refresh()
        }
    }

    private suspend fun message(text: String) = _events.send(Event.Message(text))

    /** Runs [work] at once, and to its end even if the page goes: a request sent is seen through. */
    private fun background(work: suspend () -> Unit) {
        viewModelScope.launch { withContext(NonCancellable) { work() } }
    }
}
