package com.lichader.hipdanext.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.messages.MessageRepository
import com.lichader.hipdanext.forum.messages.Recipient
import com.lichader.hipdanext.ui.SmsOutcome
import com.lichader.hipdanext.ui.sendSms
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 写短消息 on the main screen: it sends the message, which goes on even if the screen goes, as before, and gives back
 * how it went once.
 */
@HiltViewModel
class SmsDialogViewModel @Inject constructor(
    private val repository: MessageRepository,
    private val errors: ForumErrorFormatter,
) : ViewModel() {

    private val _results = Channel<SmsOutcome>(Channel.BUFFERED)

    /** How each message sent went. */
    val results: Flow<SmsOutcome> = _results.receiveAsFlow()

    private val _sending = MutableStateFlow(false)

    /** A message is on its way, until its result comes back; it outlasts the screen, as after a rotation. */
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    /** Sends [content] to the user named [username], unless a message is on its way. */
    fun send(username: String, content: String) {
        if (_sending.value) return
        _sending.value = true
        viewModelScope.launch {
            val outcome = withContext(NonCancellable) { repository.sendSms(Recipient.Username(username), content, errors) }
            _sending.value = false
            _results.send(outcome)
        }
    }
}
