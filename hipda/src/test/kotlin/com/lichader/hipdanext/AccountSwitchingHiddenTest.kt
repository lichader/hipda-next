package com.lichader.hipdanext

import android.app.Application
import android.content.Intent
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.MainFrameActivity
import org.junit.After
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper

/**
 * Switching accounts is hidden for now: with no saved password (#4) it asks for the other account's password,
 * which hasn't been tried with a second account. The drawer shows only the current account and no add button.
 */
@RunWith(AndroidJUnit4::class)
class AccountSwitchingHiddenTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val settings = SingletonEntryPoint.get().settings()

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        TestSetup.useClassicMainScreen()
        TestSetup.offline()
        settings.setUsername("other")
        settings.setUid("100002")
        settings.saveCurrentProfile()
        settings.setUsername("someone")
        settings.setUid("100001")
        settings.saveCurrentProfile()
    }

    @After
    fun tearDown() {
        settings.removeProfile("other")
        settings.removeProfile("someone")
        settings.setUsername("")
    }

    @Test
    fun theDrawerShowsNoOtherAccountAndNoAddButton() {
        ActivityScenario.launch<MainFrameActivity>(Intent(context, MainFrameActivity::class.java)).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity { activity ->
                val otherAccount = activity.findViewById<View>(R.id.material_drawer_account_header_small_first)
                val addButton = activity.findViewById<View>(R.id.material_drawer_account_add)
                assertNotEquals("the other saved account", View.VISIBLE, otherAccount.visibility)
                assertNotEquals("the add account button", View.VISIBLE, addButton.visibility)
            }
        }
    }
}
