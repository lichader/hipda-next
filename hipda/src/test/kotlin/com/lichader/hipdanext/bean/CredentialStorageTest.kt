package com.lichader.hipdanext.bean

import android.content.Context
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * TD-02: when the encrypted credential store can't be opened, credentials stay in memory and never
 * reach the ordinary preferences. Robolectric has no Android keystore, so the store fails to open here
 * as it does on a device whose key is unusable.
 */
@RunWith(AndroidJUnit4::class)
class CredentialStorageTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val ordinary get() = PreferenceManager.getDefaultSharedPreferences(context).all.values.joinToString()

    private fun loggedIn() = HiSettingsHelper(context).apply {
        username = "someone"
        password = "secret-password"
        uid = "100001"
        secQuestion = "1"
        secAnswer = "secret-answer"
        saveCurrentProfile()
    }

    @Test
    fun withoutTheStoreCredentialsAreNotWrittenToOrdinaryPreferences() {
        val settings = loggedIn()

        assertFalse(settings.isCredentialStorageAvailable)
        assertFalse(ordinary, ordinary.contains("secret-password"))
        assertFalse(ordinary, ordinary.contains("secret-answer"))
    }

    @Test
    fun theyLastForThisRunEvenWhenSettingsAreReloaded() {
        val settings = loggedIn()
        settings.reload()

        assertEquals("someone", settings.username)
        assertEquals("secret-password", settings.password)
        assertEquals("secret-answer", settings.secAnswer)
        assertEquals("1", settings.getProfile("someone")!!.secQuestion)
    }

    @Test
    fun theNextRunStartsLoggedOut() {
        loggedIn()

        val next = HiSettingsHelper(context)
        assertEquals("", next.username)
        assertEquals("", next.password)
        assertEquals(emptyMap<String, Profile>(), next.profiles)
    }

    @Test
    fun credentialsAnOlderVersionSavedUnencryptedStayWhereTheyAre() {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString("PERF_USERNAME", "someone")
            .putString("PERF_PASSWORD", "old-password")
            .commit()

        HiSettingsHelper(context).migrateEncrytSettings()

        // Without a store to move them into, they wait for a run whose key works; nothing new is written.
        assertEquals("old-password", PreferenceManager.getDefaultSharedPreferences(context).getString("PERF_PASSWORD", null))
    }
}
