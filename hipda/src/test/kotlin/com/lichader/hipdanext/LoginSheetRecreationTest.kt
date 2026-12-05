package com.lichader.hipdanext

import android.content.Intent
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.ui.main.LoginForm
import com.lichader.hipdanext.ui.main.LoginViewModel
import com.lichader.hipdanext.ui.main.MainScreenActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper

/**
 * The login sheet on the real main screen, which recreates like any screen: the sheet and what was typed stay through
 * a rotation or a dark mode change. The password stays in the screen's memory only; nothing is saved (#4). No Compose
 * rule here, as a sheet's window never goes idle under one.
 */
@RunWith(AndroidJUnit4::class)
class LoginSheetRecreationTest {

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        TestSetup.offline()
    }

    private fun launch() = ActivityScenario.launch<MainScreenActivity>(
        Intent(ApplicationProvider.getApplicationContext(), MainScreenActivity::class.java),
    )

    @Test
    fun theSheetAndWhatWasTypedSurviveRecreation() {
        launch().use { scenario ->
            scenario.onActivity {
                val login = ViewModelProvider(it)[LoginViewModel::class.java]
                login.open("user_1", "2")
                login.edit("user_1", "secret", "2", "答案")
            }
            ShadowLooper.idleMainLooper()

            scenario.recreate()
            ShadowLooper.idleMainLooper()

            scenario.onActivity {
                val form = ViewModelProvider(it)[LoginViewModel::class.java].form.value
                assertNotNull("the sheet is still open", form)
                assertEquals(LoginForm(username = "user_1", password = "secret", question = "2", answer = "答案"), form)
            }
        }
    }

    @Test
    fun aClosedSheetStaysClosedThroughRecreation() {
        launch().use { scenario ->
            scenario.recreate()
            ShadowLooper.idleMainLooper()
            scenario.onActivity { assertNull(ViewModelProvider(it)[LoginViewModel::class.java].form.value) }
        }
    }
}
