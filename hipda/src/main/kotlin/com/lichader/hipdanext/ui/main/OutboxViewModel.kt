package com.lichader.hipdanext.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.post.CheckResult
import com.lichader.hipdanext.data.post.OutboxRepository
import com.lichader.hipdanext.data.post.Outcome
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.OutboxEntry
import com.lichader.hipdanext.db.OutboxState
import com.lichader.hipdanext.ui.ForumErrorFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The main screen's outbox (TD-23): a notice when posts did not go out or may not have, and the sheet that lists them
 * with 检查, 重发, 编辑 and 删除. Nothing is sent or read from the forum unless the user taps one of those.
 */
@HiltViewModel
class OutboxViewModel @Inject constructor(
    private val outbox: OutboxRepository,
    private val errors: ForumErrorFormatter,
) : ViewModel(), OutboxActions {

    sealed interface Event {
        data class Message(val text: String) : Event

        /** 编辑: the editor opens on [draft]. */
        data class Edit(val draft: Draft) : Event
    }

    /** The current account's posts in the outbox, newest first. */
    val entries: StateFlow<List<OutboxEntry>> = outbox.entries

    private val _checking = MutableStateFlow(emptySet<Long>())

    /** The posts being checked from here. */
    val checking: StateFlow<Set<Long>> = _checking.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    /** The posts the notice told of already; one told of is not told of again while the screen lives. */
    private val announced = mutableSetOf<Long>()

    /** What the notice says, each time posts the user hasn't heard of yet did not go out or may not have. */
    val notices: Flow<String> = entries
        .map { list -> list.filter { it.state != OutboxState.SENDING } }
        .filter { list -> list.any { it.id !in announced } }
        .onEach { list -> list.forEach { announced += it.id } }
        .map(::notice)

    /** Reads the outbox again, as the main screen shows. */
    fun refresh() {
        viewModelScope.launch { outbox.refresh() }
    }

    /** 检查: one forum page. */
    override fun check(id: Long) {
        if (id in _checking.value) return
        _checking.update { it + id }
        background {
            try {
                when (val result = outbox.check(id)) {
                    CheckResult.Found -> message("论坛上找到了这条帖子，它已经发出")
                    CheckResult.NotFound -> message(OutboxRepository.NOT_FOUND)
                    is CheckResult.Failed -> message("检查失败：" + errors.format(result.error))
                    null -> Unit
                }
            } finally {
                _checking.update { it - id }
            }
        }
    }

    /** 重发, once the user confirmed it: one request. */
    override fun resend(id: Long) {
        background {
            when (val outcome = outbox.resend(id)) {
                Outcome.Sent -> message("发表成功")
                is Outcome.Failed -> message("重发失败：" + outcome.reason)
                is Outcome.Unknown -> message("不确定是否发出：" + outcome.reason)
                null -> Unit
            }
        }
    }

    override fun edit(id: Long) {
        viewModelScope.launch { outbox.edit(id)?.let { _events.send(Event.Edit(it)) } }
    }

    /** 删除, once the user confirmed it. */
    override fun delete(id: Long) {
        background { outbox.delete(id) }
    }

    private suspend fun message(text: String) = _events.send(Event.Message(text))

    /** Runs [work] at once, and to its end even if the screen goes: a request sent is seen through. */
    private fun background(work: suspend () -> Unit) {
        viewModelScope.launch { withContext(NonCancellable) { work() } }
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
