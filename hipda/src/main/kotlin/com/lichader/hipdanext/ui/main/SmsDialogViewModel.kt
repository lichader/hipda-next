package com.lichader.hipdanext.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.messages.MessageRepository
import com.lichader.hipdanext.forum.messages.Recipient
import com.lichader.hipdanext.ui.ForumErrorFormatter
import com.lichader.hipdanext.ui.SmsOutcome
import com.lichader.hipdanext.ui.sendSms
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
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

    /** Sends [content] to the user named [username]. */
    fun send(username: String, content: String) {
        viewModelScope.launch {
            _results.send(withContext(NonCancellable) { repository.sendSms(Recipient.Username(username), content, errors) })
        }
    }
}
