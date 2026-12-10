package com.lichader.hipdanext.data.account

import com.lichader.hipdanext.async.StickyEvents
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.blacklist.BlockedKeywords
import com.lichader.hipdanext.data.favorites.FavoritesCache
import com.lichader.hipdanext.forum.ForumConfig
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.auth.AuthApi
import com.lichader.hipdanext.forum.auth.Credentials
import com.lichader.hipdanext.forum.auth.LoginResult
import com.lichader.hipdanext.okhttp.AccountCookieJars
import com.lichader.hipdanext.service.NotiHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.CookieStore
import java.util.concurrent.atomic.AtomicBoolean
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

    /** The account was logged out or left while the login ran, so the session it brought was dropped. */
    object Abandoned : LoginOutcome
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
 * [generation] changes whenever the account may have changed: on every logout, [leave] and [switchTo], and every
 * successful manual login. An automatic login renews the session of the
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

    /**
     * Logs in, as typed in, with [credentials], which become the stored account's only once the forum takes them;
     * nothing of them is kept otherwise. Otherwise as [login].
     */
    suspend fun login(credentials: Credentials): LoginOutcome

    /** Forgets the account: credentials, session cookies and the account's cached data. */
    fun logout()

    /**
     * Leaves the current account so that another one can log in: as [logout], but its session cookies are put away,
     * by its uid, for switching back to it. It stays in the saved accounts.
     */
    fun leave()

    /**
     * Switches to saved account [username] with the session cookies put away for it, without a request: the current
     * account is left as by [leave], and a new generation starts. False if the account isn't saved or its session
     * isn't kept, or while a login runs, whose session would take the account's place; nothing changes then, and the
     * user has to log in to it.
     */
    fun switchTo(username: String): Boolean

    /** Takes [username] off the saved accounts, and drops the session cookies put away for it. */
    fun forget(username: String)
}

@Singleton
class DefaultAccountRepository @Inject constructor(
    private val api: AuthApi,
    private val settings: HiSettingsHelper,
    private val config: ForumConfig,
    private val cookieStore: CookieStore,
    private val jars: AccountCookieJars,
    private val notiHelper: NotiHelper,
    private val favoritesCache: FavoritesCache,
    private val keywords: BlockedKeywords,
) : AccountRepository {

    private val _generation = MutableStateFlow(0)
    override val generation: StateFlow<Int> = _generation.asStateFlow()

    override val loginEvents = StickyEvents<LoginEvent>()

    /** Whether the user was told that the session ended; told again only after a login or logout. */
    private val sessionEndTold = AtomicBoolean(false)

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
            if (hasAccount() && sessionEndTold.compareAndSet(false, true)) loginEvents.send(LoginEvent.SessionEnded())
            return LoginOutcome.NoCredentials
        }
        return login(manual, null)
    }

    override suspend fun login(credentials: Credentials): LoginOutcome = login(true, credentials)

    /** A login with [typed] credentials, or with the stored ones. */
    private suspend fun login(manual: Boolean, typed: Credentials?): LoginOutcome {
        loginEvents.send(LoginEvent.Started(manual))
        val seen = logins
        val outcome = loginLock.withLock {
            // Another login finished while this one waited; for an automatic login, its session will do.
            if (!manual && logins != seen && isLoggedIn()) LoginOutcome.Success else submitLogin(manual, typed)
        }
        if (outcome == LoginOutcome.Success) sessionEndTold.set(false)
        loginEvents.send(LoginEvent.Ended(manual, outcome))
        return outcome
    }

    private suspend fun submitLogin(manual: Boolean, typed: Credentials?): LoginOutcome {
        // Logging out or leaving the account starts a new generation, which this login then no longer belongs to.
        val generation = _generation.value
        val token = try {
            api.loginToken()
        } catch (e: ForumException) {
            return LoginOutcome.FormUnavailable(e)
        }
        val credentials = typed ?: Credentials(
            username = settings.username,
            password = settings.password,
            questionId = settings.secQuestion.orEmpty(),
            answer = settings.secAnswer.orEmpty(),
        )
        if (credentials.username.isEmpty() || credentials.password.isEmpty()) return LoginOutcome.Incomplete

        // Sent once: a request that failed on the network may have reached the forum, so the user retries.
        val result = try {
            api.submit(token, credentials)
        } catch (e: ForumException) {
            return LoginOutcome.SubmitFailed(e)
        }
        // Used once (#4): the session cookie keeps the account logged in from here.
        settings.forgetSavedPassword()
        if (result != LoginResult.Success) return LoginOutcome.Refused(result)
        if (_generation.value != generation) {
            // Logged out meanwhile: the session cookies the login brought are no one's. (Switching to an account
            // waits for the login: [switchTo].)
            if (!hasAccount()) cookieStore.removeAll()
            return LoginOutcome.Abandoned
        }
        logins++
        if (typed != null) {
            // Only now that the forum took them are they the stored account's.
            settings.username = typed.username
            settings.secQuestion = typed.questionId
            settings.uid = ""
        }
        if (manual) {
            // Saved for switching back to it; its uid comes with the first page it loads (ThreadListRepository).
            if (settings.getProfile(settings.username) == null) settings.saveCurrentProfile()
            // Keywords imported before the login are this account's.
            keywords.adoptPending()
            _generation.update { it + 1 }
        }
        return LoginOutcome.Success
    }

    override fun logout() {
        val uid = currentUid()
        cookieStore.removeAll()
        if (uid.isNotEmpty()) jars.forget(uid)
        signOut()
    }

    override fun leave() = leave(newGeneration = true)

    /** [leave], starting a new generation only with [newGeneration]. */
    private fun leave(newGeneration: Boolean) {
        if (!hasAccount()) return
        val uid = currentUid()
        if (uid.isNotEmpty()) jars.putAway(uid) else cookieStore.removeAll()
        signOut(newGeneration)
    }

    override fun switchTo(username: String): Boolean {
        if (isLoggedIn() && username.equals(settings.username, ignoreCase = true)) return true
        // A login on its way would bring its session into the account switched to.
        if (loginLock.isLocked) return false
        val profile = settings.getProfile(username) ?: return false
        val uid = profile.uid.orEmpty()
        if (uid.isEmpty() || jars.putAwayCookies(uid).none { it.name == AUTH_COOKIE }) return false
        leave(newGeneration = false)
        jars.takeOut(uid)
        settings.username = profile.username.orEmpty()
        settings.uid = uid
        settings.secQuestion = profile.secQuestion.orEmpty()
        // Once, now that the new account is current: screens reload once, for it.
        _generation.update { it + 1 }
        return true
    }

    override fun forget(username: String) {
        settings.getProfile(username)?.uid?.takeIf { it.isNotEmpty() }?.let(jars::forget)
        settings.removeProfile(username)
    }

    /** The current account's uid; until a page told it after a login, the one saved with the account. */
    private fun currentUid(): String = settings.uid.ifEmpty { settings.getProfile(settings.username)?.uid.orEmpty() }

    /**
     * Forgets the current account's credentials and cached data, its session cookies having gone, and with
     * [newGeneration] starts a new generation.
     */
    private fun signOut(newGeneration: Boolean = true) {
        sessionEndTold.set(false)
        settings.username = ""
        settings.forgetSavedPassword()
        settings.secQuestion = ""
        settings.uid = ""
        notiHelper.clearNotification()
        favoritesCache.clear()
        settings.blacklists = ArrayList()
        if (newGeneration) _generation.update { it + 1 }
    }

    private companion object {
        /** The forum's session cookie, as [ForumConfig.sessionKey] reads it. */
        const val AUTH_COOKIE = "cdb_auth"
    }
}
