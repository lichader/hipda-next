package com.lichader.hipdanext.data.report

import com.lichader.hipdanext.async.StickyEvents
import com.lichader.hipdanext.data.account.AccountChangedException
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.account.LoginEvent
import com.lichader.hipdanext.data.account.LoginOutcome
import com.lichader.hipdanext.forum.auth.Credentials
import com.lichader.hipdanext.forum.report.ReportApi
import com.lichader.hipdanext.forum.report.ReportForm
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** A report goes with the token of the account it was opened for, or not at all. */
class DefaultReportRepositoryTest {

    private val account = FakeAccount()
    private val api = FakeReportApi()
    private val repository = DefaultReportRepository(api, account)

    @Test
    fun aFormOpenedForThisAccountIsSentWithTheReasonTrimmed() = runBlocking {
        val form = repository.form(2, "3000001", "4000001")

        assertEquals("已举报", repository.submit(form, "  广告 "))
        assertEquals(listOf("广告"), api.sent)
    }

    @Test
    fun aFormOpenedForAnEarlierAccountIsNotSent() {
        val form = runBlocking { repository.form(2, "3000001", "4000001") }
        account.generation.value++

        assertThrows(AccountChangedException::class.java) { runBlocking { repository.submit(form, "广告") } }
        assertEquals(emptyList<String>(), api.sent)
    }

    @Test
    fun aFormThatCameAfterTheAccountChangedIsRefused() {
        api.whileOpening = { account.generation.value++ }

        assertThrows(AccountChangedException::class.java) { runBlocking { repository.form(2, "3000001", "4000001") } }
    }

    private class FakeReportApi : ReportApi {
        val sent = mutableListOf<String>()
        var whileOpening: () -> Unit = {}

        override suspend fun form(fid: Int, tid: String, pid: String): ReportForm {
            whileOpening()
            return ReportForm("https://forum.invalid/forum/misc.php", listOf("formhash" to "a1b2c3d4"), "reason", null, emptyList(), null, null)
        }

        override suspend fun submit(form: ReportForm, reason: String): String {
            sent += reason
            return "已举报"
        }
    }

    private class FakeAccount : AccountRepository {
        override val generation = MutableStateFlow(0)
        override val loginEvents = StickyEvents<LoginEvent>()
        override fun isLoggedIn() = true
        override fun hasAccount() = true
        override fun hasStoredCredentials() = true
        override suspend fun login(manual: Boolean) = LoginOutcome.Success
        override suspend fun login(credentials: Credentials): LoginOutcome = error("unused")
        override fun logout() {}
        override fun leave() {}
        override fun switchTo(username: String) = false
        override fun forget(username: String) {}
    }
}
