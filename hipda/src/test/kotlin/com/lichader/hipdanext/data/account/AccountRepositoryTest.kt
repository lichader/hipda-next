package com.lichader.hipdanext.data.account

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.blacklist.DefaultBlacklistRepository
import com.lichader.hipdanext.data.blacklist.DefaultBlockedKeywords
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.blacklist.BlacklistApi
import com.lichader.hipdanext.forum.ForumConfig
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.auth.AuthApi
import com.lichader.hipdanext.forum.auth.Credentials
import com.lichader.hipdanext.forum.auth.LoginResult
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.okhttp.PersistentCookieStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.HttpCookie
import java.net.SocketTimeoutException
import java.net.URI

@RunWith(AndroidJUnit4::class)
class AccountRepositoryTest {

    private val services = SingletonEntryPoint.get()
    private val settings = services.settings()
    private val cookiePrefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("account-cookies-test", Context.MODE_PRIVATE)
    /** The app's store, in a plain file in place of the encrypted one, which Robolectric can't open. */
    private val cookies = PersistentCookieStore(cookiePrefs)
    private val api = FakeAuthApi()
    private val keywords = DefaultBlockedKeywords(ApplicationProvider.getApplicationContext(), settings)
    private val config = object : ForumConfig {
        override val forumServer = "https://forum.invalid"
        override val userAgent = "test"
        override val sessionKey: String? get() = cookies.cookies.firstOrNull { it.name == "cdb_auth" }?.value
    }
    private lateinit var account: DefaultAccountRepository

    /** What the screens heard, with the requests sent by then. */
    private val heard = mutableListOf<String>()
    private val listening = CoroutineScope(Dispatchers.Unconfined)

    @Before
    fun setUp() {
        settings.username = "user_1"
        settings.password = "secret"
        settings.secQuestion = "1"
        settings.secAnswer = "answer"
        account = DefaultAccountRepository(api, settings, config, cookies, cookies, services.notiHelper(), services.favoritesCache(), keywords)
        listening.launch {
            account.loginEvents.events.collect { event ->
                heard += when (event) {
                    is LoginEvent.Started -> "started ${event.manual}"
                    is LoginEvent.Ended -> "ended ${event.manual} ${event.outcome::class.simpleName}"
                    is LoginEvent.SessionEnded -> "session ended"
                } + " after ${api.calls.size}"
            }
        }
    }

    @After
    fun tearDown() = listening.cancel()

    @Test
    fun aLoginIsToldAsItStartsAndEnds() = runBlocking {
        account.login(manual = true)
        api.result = LoginResult.Rejected("登录失败")
        settings.password = "secret"
        account.login(manual = false)

        assertEquals(listOf("started true after 0", "ended true Success after 2", "started false after 2", "ended false Refused after 4"), heard)
    }

    /** Keywords imported from a settings file before the login are the account's that logs in. */
    @Test
    fun aTypedLoginTakesTheKeywordsAddedWithoutAnAccount() = runBlocking {
        settings.username = ""
        keywords.add("代购")
        settings.username = "user_1"

        account.login(manual = true)

        assertEquals(listOf("代购"), keywords.keywords().map { it.word })
        settings.username = ""
        assertEquals("none are left waiting", emptyList<String>(), keywords.keywords().map { it.word })
    }

    @Test
    fun anAutomaticLoginWithoutAnAccountTellsNothing() = runBlocking {
        settings.username = ""
        settings.password = ""

        account.login(manual = false)

        assertEquals(emptyList<String>(), heard)
    }

    /** #4: no password is kept, so when the session of a stored account ends, the user is asked to log in, once. */
    @Test
    fun anEndedSessionIsToldOnce() = runBlocking {
        settings.password = ""

        account.login(manual = false)
        account.login(manual = false)

        assertEquals(listOf("session ended after 0"), heard)
    }

    @Test
    fun aLoginOrALogoutLetsTheNextEndedSessionBeToldAgain() = runBlocking {
        settings.password = ""
        account.login(manual = false)
        settings.password = "secret"
        account.login(manual = true)
        heard.clear()

        account.login(manual = false)
        assertEquals("the login used the password up", listOf("session ended after 2"), heard)
        account.login(manual = false)
        account.logout()
        settings.username = "user_1"
        account.login(manual = false)

        assertEquals(listOf("session ended after 2", "session ended after 2"), heard)
    }

    @Test
    fun automaticLoginWithoutStoredCredentialsSendsNothing() = runBlocking {
        settings.password = ""

        assertEquals(LoginOutcome.NoCredentials, account.login(manual = false))
        assertEquals(emptyList<String>(), api.calls)
    }

    @Test
    fun successfulLoginUsesTheStoredCredentialsAndStartsANewGeneration() = runBlocking {
        val before = account.generation.value

        assertEquals(LoginOutcome.Success, account.login(manual = true))

        assertEquals(listOf("token", "submit t1 user_1 secret 1 answer"), api.calls)
        assertEquals(before + 1, account.generation.value)
    }

    @Test
    fun anAutomaticLoginRenewsTheSessionAndKeepsTheGeneration() = runBlocking {
        val before = account.generation.value

        assertEquals(LoginOutcome.Success, account.login(manual = false))

        assertEquals(listOf("token", "submit t1 user_1 secret 1 answer"), api.calls)
        assertEquals(before, account.generation.value)
    }

    @Test
    fun refusalIsReportedAndKeepsTheGeneration() = runBlocking {
        api.result = LoginResult.Rejected("登录失败，您还可以尝试 4 次")
        val before = account.generation.value

        assertEquals(LoginOutcome.Refused(LoginResult.Rejected("登录失败，您还可以尝试 4 次")), account.login(manual = true))
        assertEquals(before, account.generation.value)
    }

    @Test
    fun anUnreadableFormSendsNoCredentials() = runBlocking {
        val error = ForumException.Server("您已经登录，请勿重复登录。")
        api.tokenError = error

        assertEquals(LoginOutcome.FormUnavailable(error), account.login(manual = true))
        assertEquals(listOf("token"), api.calls)
    }

    @Test
    fun incompleteDetailsAreReportedAfterReadingTheForm() = runBlocking {
        settings.password = ""

        assertEquals(LoginOutcome.Incomplete, account.login(manual = true))
        assertEquals(listOf("token"), api.calls)
    }

    @Test
    fun aNetworkFailureIsSentOnceAndReported() = runBlocking {
        val error = ForumException.Timeout(SocketTimeoutException())
        api.submitErrors += error

        assertEquals(LoginOutcome.SubmitFailed(error), account.login(manual = true))
        assertEquals(1, api.calls.count { it.startsWith("submit") })
    }

    @Test
    fun theNextLoginAfterAFailureSendsOneMoreRequest() = runBlocking {
        api.submitErrors += ForumException.Network(IOException("reset"))

        assertTrue(account.login(manual = true) is LoginOutcome.SubmitFailed)
        assertEquals(LoginOutcome.Success, account.login(manual = true))
        assertEquals(2, api.calls.count { it.startsWith("submit") })
    }

    @Test
    fun automaticLoginsThatCoincideShareOne() = runBlocking {
        // The forum sets the session cookie on a successful submit.
        api.onSuccess = { cookies.add(URI.create("https://www.4d4y.com/forum/"), HttpCookie("cdb_auth", "auth")) }
        api.submitGate = kotlinx.coroutines.CompletableDeferred()

        val first = async { account.login(manual = false) }
        val second = async { account.login(manual = false) }
        while (api.calls.none { it.startsWith("submit") }) yield()
        api.submitGate!!.complete(Unit)

        assertEquals(LoginOutcome.Success, first.await())
        assertEquals(LoginOutcome.Success, second.await())
        assertEquals(1, api.calls.count { it.startsWith("submit") })
    }

    @Test
    fun aManualLoginAlwaysRuns() = runBlocking {
        api.onSuccess = { cookies.add(URI.create("https://www.4d4y.com/forum/"), HttpCookie("cdb_auth", "auth")) }
        account.login(manual = false)
        // The password is used once (#4); the login dialog sets the one typed for the manual login.
        settings.password = "typed"
        account.login(manual = true)

        assertEquals(2, api.calls.count { it.startsWith("submit") })
    }

    /** #4: the password is used for one login, then forgotten; the session cookie keeps the account logged in. */
    @Test
    fun aLoginUsesThePasswordOnce() = runBlocking {
        assertEquals(LoginOutcome.Success, account.login(manual = true))

        assertEquals("", settings.password)
        assertEquals("", settings.secAnswer)
        assertTrue(account.hasAccount())
        assertFalse(account.hasStoredCredentials())
        assertEquals(LoginOutcome.NoCredentials, account.login(manual = false))
    }

    @Test
    fun aRefusedPasswordIsForgottenToo() = runBlocking {
        api.result = LoginResult.Rejected("密码错误")

        account.login(manual = true)

        assertEquals("", settings.password)
    }

    @Test
    fun aNetworkFailureKeepsThePasswordForAnotherTry() = runBlocking {
        api.submitErrors += ForumException.Timeout(SocketTimeoutException())

        account.login(manual = true)

        assertEquals("secret", settings.password)
        assertTrue(account.hasStoredCredentials())
    }

    @Test
    fun loggedInMeansAUsernameAndTheSessionCookie() {
        assertFalse(account.isLoggedIn())
        cookies.add(URI.create("https://www.4d4y.com/forum/"), HttpCookie("cdb_auth", "auth"))
        assertTrue(account.isLoggedIn())
    }

    @Test
    fun logoutForgetsTheAccountAndStartsANewGeneration() {
        cookies.add(URI.create("https://www.4d4y.com/forum/"), HttpCookie("cdb_auth", "auth"))
        settings.uid = "100002"
        val before = account.generation.value

        account.logout()

        assertEquals("", settings.username)
        assertEquals("", settings.password)
        assertEquals("", settings.secAnswer)
        assertEquals("", settings.uid)
        assertFalse(account.hasAccount())
        assertTrue(cookies.cookies.isEmpty())
        assertFalse(account.isLoggedIn())
        assertEquals(before + 1, account.generation.value)
    }

    private val site = URI.create("https://www.4d4y.com/forum/")

    /**
     * Logs in to [username] as the login sheet does, leaving the account before it, and the forum sets [auth]; then the
     * first page tells its [uid], as ThreadListRepository takes it.
     */
    private fun logInAs(username: String, uid: String, auth: String) = runBlocking {
        if (account.isLoggedIn() || !username.equals(settings.username, ignoreCase = true)) account.leave()
        settings.username = username
        settings.password = "secret"
        settings.secQuestion = "2"
        settings.uid = ""
        api.onSuccess = { cookies.add(site, HttpCookie("cdb_auth", auth).apply { path = "/"; maxAge = 2592000 }) }
        assertEquals(LoginOutcome.Success, account.login(manual = true))
        settings.uid = uid
        settings.saveCurrentProfile()
    }

    /** Saves [username] as an account to switch to, as an older version left it: no session kept for it. */
    private fun saveAccountWithoutSession(username: String, uid: String) {
        val current = settings.username to settings.uid
        settings.username = username
        settings.uid = uid
        settings.saveCurrentProfile()
        settings.username = current.first
        settings.uid = current.second
    }

    @Test
    fun aSuccessfulLoginSavesTheAccountWithoutItsPassword() = runBlocking {
        account.login(manual = true)

        val saved = settings.getProfile("user_1")!!
        assertEquals("user_1", saved.username)
        assertEquals("1", saved.secQuestion)
        assertEquals("the first page tells it", "", saved.uid)
    }

    @Test
    fun anAccountWithItsSessionKeptIsSwitchedToWithoutARequest() {
        logInAs("user_a", "100001", "auth_a")
        logInAs("user_b", "100002", "auth_b")
        val requests = api.calls.size
        val before = account.generation.value

        assertTrue(account.switchTo("USER_A"))

        assertEquals("no request", requests, api.calls.size)
        assertTrue(account.isLoggedIn())
        assertEquals("auth_a", config.sessionKey)
        assertEquals("user_a", settings.username)
        assertEquals("100001", settings.uid)
        assertEquals("2", settings.secQuestion)
        assertTrue("a new generation", account.generation.value > before)

        assertTrue("and back", account.switchTo("user_b"))
        assertEquals("auth_b", config.sessionKey)
        assertEquals("user_b", settings.username)
        assertEquals(requests, api.calls.size)
    }

    @Test
    fun switchingToTheCurrentAccountChangesNothing() {
        logInAs("user_a", "100001", "auth_a")
        val before = account.generation.value

        assertTrue(account.switchTo("user_a"))

        assertEquals(before, account.generation.value)
        assertEquals("auth_a", config.sessionKey)
    }

    @Test
    fun withoutAKeptSessionNothingChanges() {
        logInAs("user_a", "100001", "auth_a")
        saveAccountWithoutSession("user_c", "100003")
        saveAccountWithoutSession("user_d", "")
        val requests = api.calls.size
        val before = account.generation.value

        assertFalse(account.switchTo("user_c"))
        assertFalse("its uid isn't known", account.switchTo("user_d"))
        assertFalse("not saved", account.switchTo("nobody"))

        assertEquals(requests, api.calls.size)
        assertEquals(before, account.generation.value)
        assertEquals("user_a", settings.username)
        assertEquals("auth_a", config.sessionKey)
    }

    @Test
    fun switchingLeavesNothingOfTheLastAccount() {
        logInAs("user_a", "100001", "auth_a")
        logInAs("user_b", "100002", "auth_b")
        settings.blacklists = arrayListOf("blocked_by_b")
        services.favoritesCache().add(SavedThreads.FAVORITES, "123")
        services.notiHelper().currentNotification.smsCount = 3
        settings.password = "typed"

        assertTrue(account.switchTo("user_a"))

        assertEquals(emptyList<String>(), settings.blacklists)
        assertFalse(services.favoritesCache().contains(SavedThreads.FAVORITES, "123"))
        assertEquals(0, services.notiHelper().currentNotification.smsCount)
        assertEquals("", settings.password)
        assertEquals("only its own cookies", listOf("auth_a"), cookies.cookies.map { it.value })
    }

    @Test
    fun aRequestStartedForOneAccountIsDroppedAfterASwitch() {
        logInAs("user_a", "100001", "auth_a")
        logInAs("user_b", "100002", "auth_b")
        val blacklist = DefaultBlacklistRepository(
            object : BlacklistApi {
                // The user switches while user_b's blacklist is on its way.
                override suspend fun fetch(): List<String> = listOf("blocked_by_b").also { account.switchTo("user_a") }
                override suspend fun add(username: String) = error("unused")
                override suspend fun remove(username: String) = error("unused")
            },
            settings,
            account,
        )

        assertThrows(AccountChangedException::class.java) { runBlocking { blacklist.sync() } }

        assertEquals("user_a", settings.username)
        assertEquals(emptyList<String>(), settings.blacklists)
    }

    @Test
    fun aRemovedAccountGoesWithItsKeptSession() {
        logInAs("user_a", "100001", "auth_a")
        logInAs("user_b", "100002", "auth_b")
        assertTrue(cookiePrefs.contains("account.100001"))

        account.forget("user_a")

        assertNull(settings.getProfile("user_a"))
        assertFalse(cookiePrefs.contains("account.100001"))
        assertFalse(account.switchTo("user_a"))
        assertEquals("the current one stays", "auth_b", config.sessionKey)
    }

    @Test
    fun logoutEndsOnlyTheCurrentSession() {
        logInAs("user_a", "100001", "auth_a")
        logInAs("user_b", "100002", "auth_b")

        account.logout()

        assertFalse(account.isLoggedIn())
        assertTrue(cookies.cookies.isEmpty())
        assertNotNull("still saved, to log in to again", settings.getProfile("user_b"))
        assertFalse("its session went", account.switchTo("user_b"))
        assertTrue("the other account's stays", account.switchTo("user_a"))
        assertEquals("auth_a", config.sessionKey)
    }

    @Test
    fun loggingInAgainAfterASwitchKeepsBothSessionsApart() {
        logInAs("user_a", "100001", "auth_a")
        logInAs("user_b", "100002", "auth_b")
        account.switchTo("user_a")
        // user_a's session ended on the forum; the user logs in to it again.
        logInAs("user_a", "100001", "auth_a2")

        assertEquals("auth_a2", config.sessionKey)
        assertTrue(account.switchTo("user_b"))
        assertEquals("auth_b", config.sessionKey)
        assertTrue(account.switchTo("user_a"))
        assertEquals("auth_a2", config.sessionKey)
    }

    @Test
    fun aTypedLoginStoresTheAccountOnlyOnceTheForumTookIt() = runBlocking {
        account.leave()
        api.submitErrors += ForumException.Timeout(SocketTimeoutException())

        assertTrue(account.login(Credentials("user_9", "pw", "3", "a")) is LoginOutcome.SubmitFailed)
        assertEquals(listOf("", "", ""), listOf(settings.username, settings.password, settings.secQuestion))
        assertFalse(account.hasStoredCredentials())

        api.onSuccess = { cookies.add(site, HttpCookie("cdb_auth", "auth_9").apply { path = "/"; maxAge = 2592000 }) }
        assertEquals(LoginOutcome.Success, account.login(Credentials("user_9", "pw", "3", "a")))
        assertEquals(listOf("user_9", "", "3"), listOf(settings.username, settings.password, settings.secQuestion))
        assertTrue(account.isLoggedIn())
    }

    @Test
    fun switchingAccountsStartsOneGeneration() {
        logInAs("user_a", "100001", "auth_a")
        logInAs("user_b", "100002", "auth_b")
        val seen = mutableListOf<Int>()
        val watching = listening.launch { account.generation.collect { seen += it } }
        val before = account.generation.value

        assertTrue(account.switchTo("user_a"))

        watching.cancel()
        assertEquals("screens reload once", listOf(before, before + 1), seen)
    }

    @Test
    fun noSwitchWhileALoginIsOnItsWay() = runBlocking {
        logInAs("user_a", "100001", "auth_a")
        logInAs("user_b", "100002", "auth_b")
        api.submitGate = kotlinx.coroutines.CompletableDeferred()
        settings.password = "secret"

        val login = async { account.login(manual = false) }
        while (api.calls.count { it.startsWith("submit") } < 3) yield()
        assertFalse(account.switchTo("user_a"))
        assertEquals("user_b", settings.username)
        api.submitGate!!.complete(Unit)
        login.await()

        assertTrue("once it is done", account.switchTo("user_a"))
    }

    @Test
    fun aLoginThatEndsAfterALogoutLeavesNoSession() = runBlocking {
        api.onSuccess = { cookies.add(site, HttpCookie("cdb_auth", "auth").apply { path = "/"; maxAge = 2592000 }) }
        api.submitGate = kotlinx.coroutines.CompletableDeferred()

        val login = async { account.login(manual = false) }
        while (api.calls.none { it.startsWith("submit") }) yield()
        account.logout()
        api.submitGate!!.complete(Unit)

        assertEquals(LoginOutcome.Abandoned, login.await())
        assertTrue(cookies.cookies.isEmpty())
        assertFalse(account.isLoggedIn())
    }

    private class FakeAuthApi : AuthApi {
        val calls = mutableListOf<String>()
        var tokenError: ForumException? = null
        val submitErrors = ArrayDeque<ForumException>()
        var result: LoginResult = LoginResult.Success
        var onSuccess: () -> Unit = {}
        var submitGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

        override suspend fun loginToken(): String {
            calls += "token"
            tokenError?.let { throw it }
            return "t1"
        }

        override suspend fun submit(token: String, credentials: Credentials): LoginResult {
            calls += "submit $token ${credentials.username} ${credentials.password} ${credentials.questionId} ${credentials.answer}"
            submitGate?.await()
            submitErrors.removeFirstOrNull()?.let { throw it }
            if (result == LoginResult.Success) onSuccess()
            return result
        }
    }
}
