package com.lichader.hipdanext

import android.app.Application
import android.content.Intent
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.MainFrameActivity
import com.lichader.hipdanext.ui.widget.LoginDialog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/** #4: no password is kept, so when the session ends the app asks the user to log in again. */
@RunWith(AndroidJUnit4::class)
class SessionExpiryTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val services = SingletonEntryPoint.get()

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        TestSetup.useClassicMainScreen()
        TestSetup.offline()
        services.settings().setUsername("someone")
        services.settings().setSecQuestion("")
        services.settings().forgetSavedPassword()
    }

    @After
    fun tearDown() = services.settings().setUsername("")

    @Test
    fun anEndedSessionOpensTheLoginDialogForTheAccount() {
        ActivityScenario.launch<MainFrameActivity>(Intent(context, MainFrameActivity::class.java)).use {
            ShadowLooper.idleMainLooper()

            // What the site adapter's session renewal does when the forum says the session is gone.
            services.loginHelper().login()
            ShadowLooper.idleMainLooper()

            val dialog = ShadowDialog.getLatestDialog()
            assertTrue("the login dialog", dialog is LoginDialog && dialog.isShowing)
            assertEquals("someone", dialog.findViewById<EditText>(R.id.login_username).text.toString())
            assertEquals("", dialog.findViewById<EditText>(R.id.login_password).text.toString())
        }
    }
}
