package com.lichader.hipdanext

import android.app.Application
import android.content.Intent
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHostState
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.account.LoginEvent
import com.lichader.hipdanext.data.account.LoginOutcome
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.auth.LoginResult
import com.lichader.hipdanext.ui.main.LoginForm
import com.lichader.hipdanext.ui.main.LoginViewModel
import com.lichader.hipdanext.ui.main.MainScreenActivity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper

/**
 * #4: no password is kept, so when the session ends the app asks the user to log in again. No Compose rule here, as a
 * sheet's window never goes idle under one.
 */
@RunWith(AndroidJUnit4::class)
class SessionExpiryTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val services = SingletonEntryPoint.get()

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        TestSetup.offline()
        services.settings().username = "someone"
        services.settings().secQuestion = ""
        services.settings().forgetSavedPassword()
    }

    @After
    fun tearDown() {
        services.settings().username = ""
    }

    @Test
    fun anEndedSessionOpensTheLoginSheetForTheAccount() {
        ActivityScenario.launch<MainScreenActivity>(Intent(context, MainScreenActivity::class.java)).use { scenario ->
            ShadowLooper.idleMainLooper()

            // What the site adapter's session renewal does when the forum says the session is gone.
            runBlocking { services.accountRepository().login(manual = false) }
            ShadowLooper.idleMainLooper()

            scenario.onActivity {
                val form = ViewModelProvider(it)[LoginViewModel::class.java].form.value
                assertEquals("the login sheet, with the account and no password", LoginForm(username = "someone"), form)
            }
        }
    }

    /** What the main screen's snackbar showed since last asked, each dismissed in turn. */
    private fun ActivityScenario<MainScreenActivity>.shown(): List<String> {
        val shown = mutableListOf<String>()
        while (true) {
            ShadowLooper.idleMainLooper()
            var data: SnackbarData? = null
            onActivity {
                val field = MainScreenActivity::class.java.getDeclaredField("snackbar").apply { isAccessible = true }
                data = (field.get(it) as SnackbarHostState).currentSnackbarData
            }
            val current = data ?: return shown
            shown += current.visuals.message
            current.dismiss()
        }
    }

    @Test
    fun aLoginTypedIntoAnotherSheetThatFailsIsToldThereOnlyAndAnAutomaticOneHere() {
        ActivityScenario.launch<MainScreenActivity>(Intent(context, MainScreenActivity::class.java)).use { scenario ->
            scenario.shown()
            val refused = LoginOutcome.Refused(LoginResult.Rejected("密码错误"))

            // As the editor's sheet's login ends: that sheet shows why.
            services.accountRepository().loginEvents.send(LoginEvent.Ended(manual = true, refused))
            assertFalse("not a second time here", "密码错误" in scenario.shown())

            // A login of the app's own, which no sheet shows.
            services.accountRepository().loginEvents.send(LoginEvent.Ended(manual = false, refused))
            assertTrue("密码错误" in scenario.shown())
        }
    }
}
