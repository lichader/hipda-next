package com.lichader.hipdanext.ui

import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.async.SmsPostListener
import com.lichader.hipdanext.async.SmsSender
import com.lichader.hipdanext.data.messages.MessageRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.utils.Constants
import com.lichader.hipdanext.utils.Utils
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
 * A private message conversation: loading it, clearing it, and sending messages through [SmsSender], as the old
 * screen did: a sent message shows at once, the conversation loads again a second after the forum took it, and a
 * message the forum refused stays, marked, for sending again.
 */
@HiltViewModel
class ConversationViewModel @Inject constructor(
    private val repository: MessageRepository,
    private val errors: ForumErrorFormatter,
    private val sender: SmsSender,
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

    private val _waitSeconds = MutableStateFlow(0)

    /** Seconds until the forum takes another message. */
    val waitSeconds: StateFlow<Int> = _waitSeconds.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    private var uid = ""
    private var countdown: Job? = null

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
        viewModelScope.launch {
            try {
                val messages = repository.conversation(uid)
                if (messages.isNotEmpty()) {
                    _messages.value = messages
                    // The conversation now holds what was sent, as before; one still on its way stays.
                    _outgoing.update { outgoing -> outgoing.filter { it.status == OutgoingMessage.Status.Sending } }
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
        viewModelScope.launch {
            val event = try {
                repository.clear(uid)
                Event.Cleared("操作完成", failed = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Event.Cleared("操作时发生错误 : " + errors.format(e), failed = true)
            }
            _events.send(event)
        }
    }

    /** Whether a message is on its way, so another waits. */
    val sending: Boolean get() = _outgoing.value.any { it.status == OutgoingMessage.Status.Sending }

    /** Sends [text] to the user, unless it is empty, one is on its way or the forum makes the user wait. */
    fun send(text: String): Boolean {
        if (text.isEmpty() || sending || _waitSeconds.value > 0) return false
        _outgoing.update { it + OutgoingMessage(text, Utils.formatDate(Date(), "yyyy-M-d HH:mm")) }
        setInput("")
        sender.send(uid, null, text, listener, null)
        return true
    }

    /** 重新发送: a message that failed goes again, if nothing else is on its way and the forum allows. */
    fun resend(message: OutgoingMessage) {
        if (sending || sender.waitSecondsToSend > 0) {
            _events.trySend(Event.Message("短消息发送时间限制"))
            return
        }
        _outgoing.update { it - message }
        send(message.text)
    }

    private val listener = object : SmsPostListener {
        override fun onSmsPrePost() = Unit

        override fun onSmsPostDone(status: Int, message: String, dialog: AlertDialog?) {
            if (status == Constants.STATUS_SUCCESS) {
                markSending(OutgoingMessage.Status.Sent)
                countDown()
                // The forum shows a new message after a moment, as the old screen found.
                viewModelScope.launch {
                    delay(RELOAD_DELAY_MS)
                    refresh()
                }
            } else {
                markSending(OutgoingMessage.Status.Failed)
                _events.trySend(Event.Message(message))
            }
        }
    }

    private fun markSending(status: OutgoingMessage.Status) = _outgoing.update { outgoing ->
        outgoing.map { if (it.status == OutgoingMessage.Status.Sending) it.copy(status = status) else it }
    }

    private fun countDown() {
        countdown?.cancel()
        countdown = viewModelScope.launch {
            for (left in sender.waitSecondsToSend downTo 1) {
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
