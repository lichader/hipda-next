package com.lichader.hipdanext.ui.post

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.network.NetworkCache
import com.lichader.hipdanext.data.post.Outcome
import com.lichader.hipdanext.data.post.OutboxRepository
import com.lichader.hipdanext.data.post.Retry
import com.lichader.hipdanext.ui.ForumErrorFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The card of a post that may not have gone out: post [id] in the outbox, written in [mode] (`PostHelper.MODE_*`). */
data class UnsentPost(
    val id: Long,
    val mode: Int,
    /** Why it may not have gone out, such as 论坛返回 502. */
    val cause: String,
    /** 重发 is checking or sending. */
    val working: Boolean = false,
    /** How the last 重发 went, when it didn't settle it. */
    val error: String? = null,
)

/**
 * A post that may not have gone out, as the screen that sent it shows it: a card with 重发 and 清除网络缓存后重发.
 * Nothing happens until the user taps one: then [OutboxRepository.checkThenResend] looks on one forum page first and
 * sends the post again, once, only if the forum doesn't show it.
 */
@HiltViewModel
class UnsentPostViewModel @Inject constructor(
    private val outbox: OutboxRepository,
    private val network: NetworkCache,
    private val errors: ForumErrorFormatter,
) : ViewModel() {

    sealed interface Event {
        /** The forum showed the post: nothing was sent, and its draft is gone. */
        data class AlreadyPosted(val mode: Int) : Event

        /** Sent again, and the forum took it. */
        data class Sent(val mode: Int) : Event
    }

    private val _card = MutableStateFlow<UnsentPost?>(null)

    /** The card shown, or null. */
    val card: StateFlow<UnsentPost?> = _card.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    /** Shows the card for post [id]. */
    fun show(id: Long, mode: Int, cause: String) {
        _card.value = UnsentPost(id, mode, cause)
    }

    /** 重发, or with [clearCache] 清除网络缓存后重发: at most one page read and one request sending the post. */
    fun retry(clearCache: Boolean) {
        val card = _card.value?.takeIf { !it.working } ?: return
        _card.value = card.copy(working = true, error = null)
        // The post goes on even if the screen goes.
        viewModelScope.launch {
            withContext(NonCancellable) {
                if (clearCache) network.clearKeepingLogin()
                when (val retry = outbox.checkThenResend(card.id)) {
                    // It left the outbox meanwhile, as from the drafts' page.
                    null -> _card.value = null
                    Retry.AlreadyPosted -> done(Event.AlreadyPosted(card.mode))
                    is Retry.CheckFailed -> failed("没能确认是否已经发出：" + errors.format(retry.error))
                    is Retry.Resent -> when (val outcome = retry.outcome) {
                        Outcome.Sent -> done(Event.Sent(card.mode))
                        is Outcome.Failed -> failed("重发失败：" + outcome.reason)
                        is Outcome.Unknown -> failed("还是不确定是否发出：" + outcome.reason)
                    }
                }
            }
        }
    }

    private suspend fun done(event: Event) {
        _card.value = null
        _events.send(event)
    }

    private fun failed(error: String) = _card.update { it?.copy(working = false, error = error) }
}
