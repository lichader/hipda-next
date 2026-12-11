package com.lichader.hipdanext.ui.main

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.StickyEvents
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.account.LoginEvent
import com.lichader.hipdanext.data.account.LoginOutcome
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.auth.LoginResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.SocketTimeoutException

/** The login sheet's logic, against a fake account repository: no request goes to any forum. */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val settings = SingletonEntryPoint.get().settings()
    private val account = FakeAccount()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): LoginViewModel {
        val viewModel = LoginViewModel(settings, account, ForumErrorFormatter { true })
        advanceUntilIdle()
        return viewModel
    }

    private fun LoginViewModel.type(username: String = "user_1", password: String = "secret", question: String = "0", answer: String = "") =
        edit(username, password, question, answer)

    @Test
    fun theButtonNeedsAUsernameAndAPassword() {
        assertFalse(LoginForm().canSubmit)
        assertFalse(LoginForm(username = "user_1").canSubmit)
        assertFalse(LoginForm(password = "secret").canSubmit)
        assertTrue(LoginForm(username = "user_1", password = "secret").canSubmit)
        assertFalse("not while a login is on its way", LoginForm(username = "user_1", password = "secret", submitting = true).canSubmit)
    }

    @Test
    fun theSheetOpensWithTheAccountLastUsed() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertNull(viewModel.form.value)

        viewModel.open("user_1", "3")

        assertEquals(LoginForm(username = "user_1", question = "3"), viewModel.form.value)
    }

    @Test
    fun aQuestionThatIsNotOneOfTheForumsIsNone() = runTest(dispatcher) {
        for (question in listOf(null, "", "abc", "0", "8", "-1")) {
            val viewModel = viewModel()
            viewModel.open("user_1", question)
            assertEquals("for $question", "0", viewModel.form.value?.question)
        }
    }

    @Test
    fun openingAgainKeepsWhatWasTyped() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.open("user_1", "0")
        viewModel.type(password = "secret", answer = "答案")

        viewModel.open("someone_else", "2")

        assertEquals(LoginForm(username = "user_1", password = "secret", answer = "答案"), viewModel.form.value)
    }

    @Test
    fun anEmptyFormSendsNothing() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.open("user_1", "0")

        viewModel.submit()
        advanceUntilIdle()

        assertEquals(0, account.logins)
        assertFalse(viewModel.form.value!!.submitting)
    }

    @Test
    fun aLoginIsSentOnceWithWhatWasTypedAndSuccessClosesTheSheet() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.open("", "0")
        viewModel.type("user_1", "secret", "2", "答案")

        viewModel.submit()
        assertTrue("the sheet shows progress at once", viewModel.form.value!!.submitting)
        advanceUntilIdle()

        assertEquals("one request for one tap", 1, account.logins)
        assertEquals(listOf(true), account.manual)
        assertEquals(listOf("user_1/secret/2/答案"), account.seen)
        assertNull("success closes the sheet", viewModel.form.value)
    }

    @Test
    fun onlyASuccessfulLoginTellsTheEditorItCanGoOn() = runTest(dispatcher) {
        val viewModel = viewModel()
        val loggedIn = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.loggedIn.toList(loggedIn) }
        viewModel.open("user_1", "0")
        viewModel.type()

        account.outcome = LoginOutcome.Refused(LoginResult.Rejected(null))
        viewModel.submit()
        advanceUntilIdle()
        assertEquals("not a refusal", 0, loggedIn.size)

        account.outcome = LoginOutcome.Success
        viewModel.submit()
        advanceUntilIdle()
        assertEquals(1, loggedIn.size)

        // Closing the sheet is not a login.
        viewModel.open("user_1", "0")
        viewModel.close()
        advanceUntilIdle()
        assertEquals(1, loggedIn.size)
    }

    @Test
    fun aRefusedLoginShowsTheForumsReasonAndKeepsWhatWasTyped() = runTest(dispatcher) {
        account.outcome = LoginOutcome.Refused(LoginResult.Rejected("登录失败，您还可以尝试 4 次"))
        val viewModel = viewModel()
        viewModel.open("", "0")
        viewModel.type("user_1", "wrong")

        viewModel.submit()
        advanceUntilIdle()

        val form = viewModel.form.value!!
        assertEquals("登录失败，您还可以尝试 4 次", form.error)
        assertFalse(form.submitting)
        assertEquals("user_1", form.username)
        assertEquals("wrong", form.password)
        assertEquals("not tried again by itself", 1, account.logins)
    }

    @Test
    fun aFailedRequestSaysSoAndTheNextTapSendsAnotherLogin() = runTest(dispatcher) {
        account.outcome = LoginOutcome.SubmitFailed(ForumException.Server("服务器繁忙"))
        val viewModel = viewModel()
        viewModel.open("", "0")
        viewModel.type()
        viewModel.submit()
        advanceUntilIdle()
        assertEquals("登录失败 : 服务器繁忙", viewModel.form.value!!.error)
        assertEquals(1, account.logins)

        account.outcome = LoginOutcome.Success
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(2, account.logins)
        assertNull(viewModel.form.value)
    }

    @Test
    fun theSheetCannotBeClosedOrEditedWhileTheLoginIsOnItsWay() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.open("", "0")
        viewModel.type()
        viewModel.submit()

        viewModel.close()
        viewModel.type("other", "other")

        assertEquals("user_1", viewModel.form.value?.username)
        advanceUntilIdle()
    }

    @Test
    fun closingForgetsWhatWasTyped() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.open("user_1", "0")
        viewModel.type(password = "secret")

        viewModel.close()
        assertNull(viewModel.form.value)
        viewModel.open("user_1", "0")

        assertEquals("", viewModel.form.value?.password)
    }

    @Test
    fun refusalsAndFailuresKeepTheOldTexts() = runTest(dispatcher) {
        val viewModel = viewModel()

        assertEquals(
            listOf(
                "登录失败，您还可以尝试 4 次", "登录失败,请检查账户信息", "登录失败,未知错误",
                "无法获取登录凭据", "您已经登录，请勿重复登录。", "登录失败 : 请求超时", "登录信息不完整", "",
            ),
            listOf(
                LoginOutcome.Refused(LoginResult.Rejected("登录失败，您还可以尝试 4 次")),
                LoginOutcome.Refused(LoginResult.Rejected(null)),
                LoginOutcome.Refused(LoginResult.Unrecognized),
                LoginOutcome.FormUnavailable(ForumException.Parse("no token")),
                LoginOutcome.FormUnavailable(ForumException.Server("您已经登录，请勿重复登录。")),
                LoginOutcome.SubmitFailed(ForumException.Timeout(SocketTimeoutException())),
                LoginOutcome.Incomplete,
                LoginOutcome.Success,
            ).map(viewModel::failureMessage),
        )
    }

    @Test
    fun theAccountBecomesTheCurrentOneAsTheDialogDidIt() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.open("", "0")
        viewModel.type("user_2", "pw", "1", "a")

        viewModel.submit()
        advanceUntilIdle()

        assertEquals("user_2", settings.username)
        assertEquals("1", settings.secQuestion)
        assertEquals("", settings.uid)
    }

    @Test
    fun aLoginThatFailsKeepsNothingOfWhatWasTyped() = runTest(dispatcher) {
        settings.username = "user_1"
        settings.secQuestion = "0"
        account.outcome = LoginOutcome.SubmitFailed(ForumException.Timeout(SocketTimeoutException()))
        val viewModel = viewModel()
        viewModel.open("", "0")
        viewModel.type("user_2", "pw", "1", "a")

        viewModel.submit()
        advanceUntilIdle()

        // No password left for an automatic login to try again with, and no account that didn't log in.
        assertEquals(listOf("user_1", "", "0", ""), listOf(settings.username, settings.password, settings.secQuestion, settings.secAnswer))
    }

    @Test
    fun anAccountWithItsSessionKeptSwitchesAtOnceWithoutTheSheet() = runTest(dispatcher) {
        account.kept += "user_2"
        val viewModel = viewModel()

        assertTrue(viewModel.switchTo("user_2"))
        advanceUntilIdle()

        assertNull("no sheet", viewModel.form.value)
        assertEquals(listOf("switch user_2"), account.calls)
        assertEquals("no login", 0, account.logins)
    }

    @Test
    fun anAccountWithoutItsSessionOpensTheSheetFilledInForIt() = runTest(dispatcher) {
        settings.username = "user_2"
        settings.uid = "100002"
        settings.secQuestion = "3"
        settings.saveCurrentProfile()
        settings.username = "user_1"
        settings.secQuestion = "0"
        val viewModel = viewModel()

        assertFalse(viewModel.switchTo("USER_2"))
        advanceUntilIdle()

        assertEquals("the saved spelling and question, no password", LoginForm(username = "user_2", question = "3"), viewModel.form.value)
        assertEquals("nothing changed yet", "user_1", settings.username)
        assertEquals(listOf("switch USER_2"), account.calls)
        assertEquals(0, account.logins)
    }

    @Test
    fun cancellingTheSheetKeepsTheCurrentAccount() = runTest(dispatcher) {
        account.loggedIn = true
        settings.username = "user_1"
        val viewModel = viewModel()
        viewModel.switchTo("user_2")
        viewModel.type("user_2", "secret")

        viewModel.close()
        advanceUntilIdle()

        assertEquals("user_1", settings.username)
        assertEquals(listOf("switch user_2"), account.calls)
    }

    @Test
    fun loggingInToAnotherAccountLeavesTheCurrentOneFirst() = runTest(dispatcher) {
        settings.username = "user_1"
        val viewModel = viewModel()
        viewModel.open("", "0")
        viewModel.type("user_2", "secret")

        viewModel.submit()
        advanceUntilIdle()

        assertEquals(listOf("leave", "login"), account.calls)
        assertEquals(listOf("user_2/secret/0/"), account.seen)
    }

    @Test
    fun loggingInAgainToTheSameAccountLeavesItOnlyWhileItsSessionLasts() = runTest(dispatcher) {
        settings.username = "user_1"
        val viewModel = viewModel()
        viewModel.open("user_1", "0")
        viewModel.type("User_1", "secret")
        viewModel.submit()
        advanceUntilIdle()
        assertEquals("its session ended: nothing to keep", listOf("login"), account.calls)

        account.loggedIn = true
        viewModel.open("user_1", "0")
        viewModel.type("user_1", "secret")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(listOf("login", "leave", "login"), account.calls)
    }

    @Test
    fun theSavedAccountsAreListedByName() = runTest(dispatcher) {
        for ((name, uid) in listOf("zed" to "3", "Amy" to "1", "bob" to "")) {
            settings.username = name
            settings.uid = uid
            settings.saveCurrentProfile()
        }

        assertEquals(
            listOf(AccountEntry("Amy", "1"), AccountEntry("bob", ""), AccountEntry("zed", "3")),
            viewModel().savedAccounts(),
        )
    }

    @Test
    fun removingAnAccountForgetsIt() = runTest(dispatcher) {
        viewModel().forget("user_2")

        assertEquals(listOf("forget user_2"), account.calls)
    }

    private class FakeAccount : AccountRepository {
        var outcome: LoginOutcome = LoginOutcome.Success
        var logins = 0
        val manual = mutableListOf<Boolean>()
        val seen = mutableListOf<String>()
        private val hasPassword get() = !SingletonEntryPoint.get().settings().password.isNullOrEmpty()

        override val generation: StateFlow<Int> = MutableStateFlow(0)
        override val loginEvents = StickyEvents<LoginEvent>()
        var loggedIn = false
        override fun isLoggedIn() = loggedIn
        override fun hasAccount() = true
        override fun hasStoredCredentials() = hasPassword

        /** The accounts whose session is kept, which switch at once. */
        val kept = mutableSetOf<String>()
        /** What was asked of the account besides logins, in order, a login as `login`. */
        val calls = mutableListOf<String>()

        override suspend fun login(manual: Boolean): LoginOutcome {
            logins++
            calls += "login"
            this.manual += manual
            val s = SingletonEntryPoint.get().settings()
            seen += "${s.username}/${s.password}/${s.secQuestion}/${s.secAnswer}"
            // As the real one tells.
            loginEvents.send(LoginEvent.Started(manual))
            loginEvents.send(LoginEvent.Ended(manual, outcome))
            return outcome
        }

        /** As the real one: the typed account becomes the stored one only once the login succeeded. */
        override suspend fun login(credentials: com.lichader.hipdanext.forum.auth.Credentials): LoginOutcome {
            logins++
            calls += "login"
            this.manual += true
            seen += "${credentials.username}/${credentials.password}/${credentials.questionId}/${credentials.answer}"
            if (outcome == LoginOutcome.Success) {
                val s = SingletonEntryPoint.get().settings()
                s.username = credentials.username
                s.secQuestion = credentials.questionId
                s.uid = ""
            }
            loginEvents.send(LoginEvent.Started(true))
            loginEvents.send(LoginEvent.Ended(true, outcome))
            return outcome
        }

        override fun logout() = Unit

        override fun leave() {
            calls += "leave"
        }

        override fun switchTo(username: String): Boolean {
            calls += "switch $username"
            return username in kept
        }

        override fun forget(username: String) {
            calls += "forget $username"
        }
    }
}
