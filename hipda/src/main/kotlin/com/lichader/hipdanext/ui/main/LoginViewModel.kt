package com.lichader.hipdanext.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.account.LoginEvent
import com.lichader.hipdanext.data.account.LoginOutcome
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.auth.Credentials
import com.lichader.hipdanext.forum.auth.LoginResult
import dagger.hilt.android.lifecycle.HiltViewModel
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
import javax.inject.Inject

/** 登录, while its sheet is open: what the user has typed, and how the login they sent is going. */
data class LoginForm(
    val username: String = "",
    val password: String = "",
    /** The security question's value, `"0"` for none. */
    val question: String = NO_QUESTION,
    val answer: String = "",
    /** The login is on its way; the sheet stays, and nothing can be changed or closed. */
    val submitting: Boolean = false,
    /** The forum's or the app's reason the last login failed. */
    val error: String? = null,
) {
    /** As the old dialog asked: a username and a password. */
    val canSubmit: Boolean get() = username.isNotEmpty() && password.isNotEmpty() && !submitting

    companion object {
        const val NO_QUESTION = "0"

        /** How many security questions the forum has, with "none" first. */
        const val QUESTIONS = 8
    }
}

/**
 * The main screen's account: the login sheet, which keeps what is typed through a configuration change and sends the
 * login through [AccountRepository], and the account's logins and logout. A login's result comes back as the
 * repository's [LoginEvent]s, which the main screen also hears, through [loginEvents], to reload its list. The
 * password and the answer stay in memory (#4); nothing more is saved than the old dialog saved.
 */
@HiltViewModel
class LoginViewModel @Inject constructor(
    private val settings: HiSettingsHelper,
    private val account: AccountRepository,
    private val errors: ForumErrorFormatter,
) : ViewModel() {

    private val _form = MutableStateFlow<LoginForm?>(null)

    /** The open sheet's form, or null while it is closed. */
    val form: StateFlow<LoginForm?> = _form.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)

    /** Notices to show once. */
    val messages: Flow<String> = _messages.receiveAsFlow()

    private val _loggedIn = Channel<Unit>(Channel.CONFLATED)

    /** Each login this sheet sent that succeeded, as the sheet closes. */
    val loggedIn: Flow<Unit> = _loggedIn.receiveAsFlow()

    /**
     * Each login, typed in or automatic, as it starts and ends, and a session that ended; the latest is kept until
     * [take]n, so a screen that starts listening later still hears it.
     */
    val loginEvents: Flow<LoginEvent> get() = account.loginEvents.events

    init {
        viewModelScope.launch {
            account.loginEvents.events.collect { event ->
                // Only the answer to the login this sheet sent; an automatic login does not touch the sheet.
                if (event !is LoginEvent.Ended || !event.manual || _form.value?.submitting != true) return@collect
                if (event.outcome == LoginOutcome.Success) {
                    _form.value = null
                    _loggedIn.trySend(Unit)
                } else {
                    _form.update { it?.copy(submitting = false, error = failureMessage(event.outcome).ifEmpty { "登录失败" }) }
                }
            }
        }
    }

    /** Takes [event], so a screen that starts listening later doesn't hear it again. */
    fun take(event: LoginEvent) = account.loginEvents.take(event)

    fun isLoggedIn(): Boolean = account.isLoggedIn()

    fun logout() = account.logout()

    /** The saved accounts, by username. */
    fun savedAccounts(): List<AccountEntry> = settings.profiles.values
        .mapNotNull { profile -> profile.username?.let { AccountEntry(it, profile.uid.orEmpty()) } }
        .sortedBy { it.username.lowercase() }

    /**
     * Switches to saved account [username] at once, without a request, if its session was kept, and returns true.
     * Otherwise nothing changes yet: the sheet opens for the account, with its username and security question.
     */
    fun switchTo(username: String): Boolean {
        if (account.switchTo(username)) return true
        val profile = settings.getProfile(username)
        open(profile?.username ?: username, profile?.secQuestion)
        return false
    }

    /** Takes [username] off the saved accounts, with its kept session. */
    fun forget(username: String) = account.forget(username)

    /** What the user is told of a login that didn't succeed, in the old words; empty if there is nothing to tell. */
    fun failureMessage(outcome: LoginOutcome): String = when (outcome) {
        LoginOutcome.Success, LoginOutcome.NoCredentials, LoginOutcome.Abandoned -> ""
        LoginOutcome.Incomplete -> "登录信息不完整"
        is LoginOutcome.Refused -> when (val result = outcome.result) {
            is LoginResult.Rejected -> result.message ?: "登录失败,请检查账户信息"
            else -> "登录失败,未知错误"
        }
        is LoginOutcome.FormUnavailable -> when (val e = outcome.error) {
            is ForumException.Parse -> "无法获取登录凭据"
            else -> errors.format(e)
        }
        is LoginOutcome.SubmitFailed -> "登录失败 : " + errors.format(outcome.error)
    }

    /** Opens the sheet for an account, with its username and security question filled in; nothing if it is open. */
    fun open(username: String?, question: String?) {
        if (_form.value != null) return
        val index = question?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toIntOrNull()
        _form.value = LoginForm(
            username = username.orEmpty(),
            question = if (index != null && index > 0 && index < LoginForm.QUESTIONS) index.toString() else LoginForm.NO_QUESTION,
        )
    }

    fun edit(username: String, password: String, question: String, answer: String) {
        _form.update { form ->
            if (form == null || form.submitting) form else form.copy(username = username, password = password, question = question, answer = answer)
        }
    }

    /** Closes the sheet and forgets what was typed, unless a login is on its way. */
    fun close() {
        if (_form.value?.submitting != true) _form.value = null
    }

    /**
     * Sends the login once, as the dialog's button did, and runs it in the background even if the screen goes. The
     * typed account becomes the current one once the forum takes it; nothing typed is kept if it doesn't. The answer
     * comes as an event.
     */
    fun submit() {
        val form = _form.value ?: return
        if (!form.canSubmit) return
        _form.value = form.copy(submitting = true, error = null)

        // The current account steps aside with its session kept, so the user can switch back to it.
        if (account.isLoggedIn() || !form.username.equals(settings.username, ignoreCase = true)) account.leave()
        if (!settings.isCredentialStorageAvailable) _messages.trySend("无法加密保存登录信息，下次启动需要重新登录")

        val credentials = Credentials(form.username, form.password, form.question, form.answer)
        viewModelScope.launch { withContext(NonCancellable) { account.login(credentials) } }
    }
}
