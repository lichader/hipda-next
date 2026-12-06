package com.lichader.hipdanext.data.account

import com.lichader.hipdanext.async.StickyEvents
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.favorites.FavoritesCache
import com.lichader.hipdanext.forum.ForumConfig
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.auth.AuthApi
import com.lichader.hipdanext.forum.auth.Credentials
import com.lichader.hipdanext.forum.auth.LoginResult
import com.lichader.hipdanext.service.NotiHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.CookieStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The logged-in account changed while a request ran, so its result belongs to the previous account
 * and was not stored (TD-22).
 */
class AccountChangedException : Exception("The account changed while the request ran")

/** How a login ended. */
sealed interface LoginOutcome {

    object Success : LoginOutcome

    /** An automatic login was not tried, because no username or password is at hand. */
    object NoCredentials : LoginOutcome

    /** The stored login details are incomplete. */
    object Incomplete : LoginOutcome

    /** The forum refused the login ([LoginResult.Rejected]) or answered unexpectedly ([LoginResult.Unrecognized]). */
    data class Refused(val result: LoginResult) : LoginOutcome

    /** The login form could not be read, so nothing was sent. */
    data class FormUnavailable(val error: ForumException) : LoginOutcome

    /** Sending the login failed; it was sent once, and may have reached the forum. */
    data class SubmitFailed(val error: ForumException) : LoginOutcome
}

/** What the screens hear of logins, typed in ([manual]) or automatic, such as the site adapter's session renewal. */
sealed interface LoginEvent {
    val manual: Boolean

    /** A login is on its way. */
    class Started(override val manual: Boolean) : LoginEvent

    /** A login ended so. */
    class Ended(override val manual: Boolean, val outcome: LoginOutcome) : LoginEvent

    /**
     * The stored account's session ended and nothing is at hand to log in with (#4): the user has to log in again.
     * Sent once, and again only after a login or a logout.
     */
    class SessionEnded : LoginEvent {
        override val manual get() = false
    }
}

/**
 * The logged-in forum account: its session, login and logout.
 *
 * [generation] changes whenever the account may have changed: on every logout and every successful
 * manual login (an account switch is one or both). An automatic login renews the session of the
 * stored account, so it keeps the generation. Work started under an older generation belongs to a
 * previous account, and its results can be discarded (TD-22).
 */
interface AccountRepository {

    val generation: StateFlow<Int>

    /** Each login as it starts and ends, and a session that ended; the latest is kept until a screen takes it. */
    val loginEvents: StickyEvents<LoginEvent>

    /** Whether a username is stored and the forum's session cookie is present. */
    fun isLoggedIn(): Boolean

    /** Whether a username is stored: someone logged in and didn't log out, whether or not the session lasts. */
    fun hasAccount(): Boolean

    /**
     * Whether a username and password are at hand, so an automatic login can be tried. No password is saved (#4),
     * so this is only one that an older version saved, until its one last login.
     */
    fun hasStoredCredentials(): Boolean

    /**
     * Logs in with the stored credentials, and tells [loginEvents] as it starts and ends. Main-safe. Logins run one
     * at a time; an automatic login that waited while another one succeeded reuses that session instead of logging
     * in again. An automatic login without credentials sends nothing; if an account is stored, its session has ended,
     * which [LoginEvent.SessionEnded] tells once.
     */
    suspend fun login(manual: Boolean): LoginOutcome

    /** Forgets the account: credentials, session cookies and the account's cached data. */
    fun logout()
}

@Singleton
class DefaultAccountRepository @Inject constructor(
    private val api: AuthApi,
    private val settings: HiSettingsHelper,
    private val config: ForumConfig,
    private val cookieStore: CookieStore,
    private val notiHelper: NotiHelper,
    private val favoritesCache: FavoritesCache,
) : AccountRepository {

    private val _generation = MutableStateFlow(0)
    override val generation: StateFlow<Int> = _generation.asStateFlow()

    override val loginEvents = StickyEvents<LoginEvent>()

    /** Whether the user was told that the session ended; told again only after a login or logout. */
    @Volatile
    private var sessionEndTold = false

    /** One login at a time: the jobs' relogin and the site adapter's session renewal can coincide. */
    private val loginLock = Mutex()

    /** Successful logins, so that a login that waited for [loginLock] sees whether another one succeeded. */
    @Volatile
    private var logins = 0

    override fun isLoggedIn(): Boolean = hasAccount() && config.sessionKey != null

    override fun hasAccount(): Boolean = !settings.username.isNullOrEmpty()

    override fun hasStoredCredentials(): Boolean =
        !settings.username.isNullOrEmpty() && !settings.password.isNullOrEmpty()

    override suspend fun login(manual: Boolean): LoginOutcome {
        if (!manual && !hasStoredCredentials()) {
            if (hasAccount() && !sessionEndTold) {
                sessionEndTold = true
                loginEvents.send(LoginEvent.SessionEnded())
            }
            return LoginOutcome.NoCredentials
        }
        loginEvents.send(LoginEvent.Started(manual))
        val seen = logins
        val outcome = loginLock.withLock {
            // Another login finished while this one waited; for an automatic login, its session will do.
            if (!manual && logins != seen && isLoggedIn()) LoginOutcome.Success else submitLogin(manual)
        }
        if (outcome == LoginOutcome.Success) sessionEndTold = false
        loginEvents.send(LoginEvent.Ended(manual, outcome))
        return outcome
    }

    private suspend fun submitLogin(manual: Boolean): LoginOutcome {
        val token = try {
            api.loginToken()
        } catch (e: ForumException) {
            return LoginOutcome.FormUnavailable(e)
        }
        if (!settings.isLoginInfoValid) return LoginOutcome.Incomplete

        val credentials = Credentials(
            username = settings.username,
            password = settings.password,
            questionId = settings.secQuestion.orEmpty(),
            answer = settings.secAnswer.orEmpty(),
        )
        // Sent once: a request that failed on the network may have reached the forum, so the user retries.
        val result = try {
            api.submit(token, credentials)
        } catch (e: ForumException) {
            return LoginOutcome.SubmitFailed(e)
        }
        // Used once (#4): the session cookie keeps the account logged in from here.
        settings.forgetSavedPassword()
        if (result != LoginResult.Success) return LoginOutcome.Refused(result)
        logins++
        if (manual) _generation.update { it + 1 }
        return LoginOutcome.Success
    }

    override fun logout() {
        sessionEndTold = false
        settings.setUsername("")
        settings.forgetSavedPassword()
        settings.setSecQuestion("")
        settings.setUid("")
        notiHelper.clearNotification()
        cookieStore.removeAll()
        favoritesCache.clear()
        settings.setBlacklists(ArrayList())
        _generation.update { it + 1 }
    }
}
