package com.lichader.hipdanext.data.account

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumConfig
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.auth.AuthApi
import com.lichader.hipdanext.forum.auth.Credentials
import com.lichader.hipdanext.forum.auth.LoginResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.CookieManager
import java.net.HttpCookie
import java.net.SocketTimeoutException
import java.net.URI
import java.nio.charset.Charset

@RunWith(AndroidJUnit4::class)
class AccountRepositoryTest {

    private val services = SingletonEntryPoint.get()
    private val settings = services.settings()
    private val cookies = CookieManager().cookieStore
    private val api = FakeAuthApi()
    private val config = object : ForumConfig {
        override val forumServer = "https://forum.invalid"
        override val charset: Charset = Charsets.UTF_8
        override val userAgent = "test"
        override val sessionKey: String? get() = cookies.cookies.firstOrNull { it.name == "cdb_auth" }?.value
    }
    private lateinit var account: DefaultAccountRepository

    /** What the screens heard, with the requests sent by then. */
    private val heard = mutableListOf<String>()
    private val listening = CoroutineScope(Dispatchers.Unconfined)

    @Before
    fun setUp() {
        settings.setUsername("user_1")
        settings.setPassword("secret")
        settings.setSecQuestion("1")
        settings.setSecAnswer("answer")
        account = DefaultAccountRepository(api, settings, config, cookies, services.notiHelper(), services.favoritesCache())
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
        settings.setPassword("secret")
        account.login(manual = false)

        assertEquals(listOf("started true after 0", "ended true Success after 2", "started false after 2", "ended false Refused after 4"), heard)
    }

    @Test
    fun anAutomaticLoginWithoutAnAccountTellsNothing() = runBlocking {
        settings.setUsername("")
        settings.setPassword("")

        account.login(manual = false)

        assertEquals(emptyList<String>(), heard)
    }

    /** #4: no password is kept, so when the session of a stored account ends, the user is asked to log in, once. */
    @Test
    fun anEndedSessionIsToldOnce() = runBlocking {
        settings.setPassword("")

        account.login(manual = false)
        account.login(manual = false)

        assertEquals(listOf("session ended after 0"), heard)
    }

    @Test
    fun aLoginOrALogoutLetsTheNextEndedSessionBeToldAgain() = runBlocking {
        settings.setPassword("")
        account.login(manual = false)
        settings.setPassword("secret")
        account.login(manual = true)
        heard.clear()

        account.login(manual = false)
        assertEquals("the login used the password up", listOf("session ended after 2"), heard)
        account.login(manual = false)
        account.logout()
        settings.setUsername("user_1")
        account.login(manual = false)

        assertEquals(listOf("session ended after 2", "session ended after 2"), heard)
    }

    @Test
    fun automaticLoginWithoutStoredCredentialsSendsNothing() = runBlocking {
        settings.setPassword("")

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
        settings.setPassword("")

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
        settings.setPassword("typed")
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
        settings.setUid("100002")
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
