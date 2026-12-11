package com.lichader.hipdanext.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.messages.MessageRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.forum.messages.Recipient
import com.lichader.hipdanext.utils.Utils
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** A message the user sent from this screen that the conversation doesn't show yet. */
data class OutgoingMessage(val text: String, val time: String, val status: Status = Status.Sending) {
    enum class Status {
        Sending,

        /** The forum took it; it shows until the conversation loads again. */
        Sent,

        /** The forum refused it, or it could not be sent: it can be sent again. */
        Failed,
    }
}

/**
 * A private message conversation: loading it, clearing it, and sending messages, as the old screen did: a sent
 * message shows at once, the conversation loads again a second after the forum took it, and a message the forum
 * refused stays, marked, for sending again. A message on its way goes on even if the screen goes.
 */
@HiltViewModel
class ConversationViewModel @Inject constructor(
    private val repository: MessageRepository,
    private val errors: ForumErrorFormatter,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    sealed interface Event {
        /** The conversation loaded; [empty] if it had no messages. */
        data class Loaded(val empty: Boolean) : Event

        data class LoadFailed(val message: String) : Event

        /** The session expired and logging in again failed. */
        object NotLoggedIn : Event

        /** Clearing finished, with [message] to show either way, as before. */
        data class Cleared(val message: String, val failed: Boolean) : Event

        /** Something to tell the user, such as why a message did not go. */
        data class Message(val text: String) : Event
    }

    private val _messages = MutableStateFlow<List<ListItem>>(emptyList())
    val messages: StateFlow<List<ListItem>> = _messages.asStateFlow()

    private val _outgoing = MutableStateFlow<List<OutgoingMessage>>(emptyList())

    /** The messages sent from this screen that the conversation doesn't show yet, oldest first. */
    val outgoing: StateFlow<List<OutgoingMessage>> = _outgoing.asStateFlow()

    private val _clearing = MutableStateFlow(false)

    /** 清空短消息 is on its way. */
    val clearing: StateFlow<Boolean> = _clearing.asStateFlow()

    private val _waitSeconds = MutableStateFlow(0)

    /** Seconds until the forum takes another message. */
    val waitSeconds: StateFlow<Int> = _waitSeconds.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    private var uid = ""
    private var countdown: Job? = null
    private var loading: Job? = null

    /** The message being written, kept with the screen. */
    var input: String = savedState[STATE_INPUT] ?: ""
        private set

    init {
        countDown()
    }

    fun setUser(uid: String) {
        this.uid = uid
    }

    fun setInput(text: String) {
        input = text
        savedState[STATE_INPUT] = text
    }

    fun refresh() {
        // The latest load wins: one still on its way would show the conversation as it was before.
        loading?.cancel()
        loading = viewModelScope.launch {
            try {
                val messages = repository.conversation(uid)
                if (messages.isNotEmpty()) {
                    _messages.value = messages
                    // The conversation now holds what was sent, as before; one still on its way, or one that failed, stays.
                    _outgoing.update { outgoing -> outgoing.filter { it.status != OutgoingMessage.Status.Sent } }
                }
                _events.send(Event.Loaded(messages.isEmpty()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: ForumException.NotLoggedIn) {
                _messages.value = emptyList()
                _events.send(Event.NotLoggedIn)
            } catch (e: Exception) {
                _events.send(Event.LoadFailed(errors.format(e)))
            }
        }
    }

    fun clear() {
        if (_clearing.value) return
        _clearing.value = true
        viewModelScope.launch {
            val event = try {
                repository.clear(uid)
                Event.Cleared("操作完成", failed = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Event.Cleared("操作时发生错误 : " + errors.format(e), failed = true)
            }
            _clearing.value = false
            _events.send(event)
        }
    }

    /** Whether a message is on its way, so another waits. */
    val sending: Boolean get() = _outgoing.value.any { it.status == OutgoingMessage.Status.Sending }

    /** Whether a message can go now: none is on its way, and the forum doesn't make the user wait. */
    private val canSend: Boolean get() = !sending && _waitSeconds.value == 0

    /** Sends [text] to the user, unless it is blank, one is on its way or the forum makes the user wait. */
    fun send(text: String): Boolean {
        if (text.isBlank() || !canSend) return false
        setInput("")
        start(text)
        return true
    }

    /**
     * 重新发送: a message that failed goes again, if nothing else is on its way and the forum allows; else it stays.
     * What is being written stays as it is.
     */
    fun resend(message: OutgoingMessage) {
        if (!canSend) {
            _events.trySend(Event.Message("短消息发送时间限制"))
            return
        }
        _outgoing.update { it - message }
        start(message.text)
    }

    /** [text] shows at once, on its way; it goes on even if the screen goes. */
    private fun start(text: String) {
        _outgoing.update { it + OutgoingMessage(text, Utils.formatDate(Date(), "yyyy-M-d HH:mm")) }
        viewModelScope.launch {
            onSent(withContext(NonCancellable) { repository.sendSms(Recipient.Uid(uid), text, errors) })
        }
    }

    private fun onSent(outcome: SmsOutcome) {
        if (outcome.sent) {
            markSending(OutgoingMessage.Status.Sent)
            countDown()
            // The forum shows a new message after a moment, as the old screen found.
            viewModelScope.launch {
                delay(RELOAD_DELAY_MS)
                refresh()
            }
        } else {
            markSending(OutgoingMessage.Status.Failed)
            _events.trySend(Event.Message(outcome.message))
        }
    }

    private fun markSending(status: OutgoingMessage.Status) = _outgoing.update { outgoing ->
        outgoing.map { if (it.status == OutgoingMessage.Status.Sending) it.copy(status = status) else it }
    }

    private fun countDown() {
        countdown?.cancel()
        countdown = viewModelScope.launch {
            for (left in repository.waitSecondsToSend() downTo 1) {
                _waitSeconds.value = left
                delay(1000)
            }
            _waitSeconds.value = 0
        }
    }

    private companion object {
        const val STATE_INPUT = "conversation_input"
        const val RELOAD_DELAY_MS = 1000L
    }
}
