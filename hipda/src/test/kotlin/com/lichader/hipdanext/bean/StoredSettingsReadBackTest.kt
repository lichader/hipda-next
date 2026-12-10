package com.lichader.hipdanext.bean

import android.content.Context
import android.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.okhttp.PersistentCookieStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What a user's device already holds reads back the same now that the credentials, saved accounts and blacklist are
 * kept apart from the other settings: the same files and keys, read and written the same way. A plain preferences
 * file stands in for the encrypted store, which Robolectric can't open.
 */
@RunWith(AndroidJUnit4::class)
class StoredSettingsReadBackTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = context.getSharedPreferences("credentials-test", Context.MODE_PRIVATE)
    private val prefs get() = PreferenceManager.getDefaultSharedPreferences(context)

    @Test
    fun storedCredentialsReadBackUnchanged() {
        store.edit()
            .putString("PERF_USERNAME", "someone")
            .putString("PERF_UID", "100001")
            .putString("PERF_SECQUESTION", "3")
            // What an older version saved, for one last automatic login.
            .putString("PERF_PASSWORD", "old-password")
            .putString("PERF_SECANSWER", "old-answer")
            .putString("PERF_PROFILES", PROFILES)
            .commit()

        val settings = HiSettingsHelper(context, store)

        assertTrue(settings.isCredentialStorageAvailable)
        assertEquals("someone", settings.username)
        assertEquals("100001", settings.uid)
        assertEquals("3", settings.secQuestion)
        assertEquals("old-password", settings.password)
        assertEquals("old-answer", settings.secAnswer)
        assertTrue(settings.isLoginInfoValid)
        assertEquals(setOf("SOMEONE", "OTHER"), settings.profiles.keys)
        assertEquals("100001", settings.getProfile("someone")!!.uid)
        assertEquals("100002", settings.getProfile("other")!!.uid)
        assertEquals("2", settings.getProfile("other")!!.secQuestion)
    }

    @Test
    fun credentialsAreWrittenUnderTheSameKeys() {
        HiSettingsHelper(context, store).apply {
            username = "someone"
            uid = "100001"
            secQuestion = "3"
            // Kept in memory only (#4).
            password = "secret-password"
            secAnswer = "secret-answer"
        }

        assertEquals(mapOf("PERF_USERNAME" to "someone", "PERF_UID" to "100001", "PERF_SECQUESTION" to "3"), store.all)
        val next = HiSettingsHelper(context, store)
        assertEquals("someone", next.username)
        assertEquals("100001", next.uid)
        assertEquals("3", next.secQuestion)
        assertEquals("", next.password)
    }

    @Test
    fun credentialsAnOlderVersionSavedUnencryptedMoveIntoTheStore() {
        prefs.edit()
            .putString("PERF_USERNAME", "someone")
            .putString("PERF_PASSWORD", "old-password")
            .putString("PERF_UID", "100001")
            .putString("PERF_SECQUESTION", "3")
            .putString("PERF_SECANSWER", "old-answer")
            .commit()

        val settings = HiSettingsHelper(context, store)
        settings.migrateEncrytSettings()

        assertEquals(mapOf("PERF_USERNAME" to "someone", "PERF_UID" to "100001", "PERF_SECQUESTION" to "3"), store.all)
        assertEquals("old-password", settings.password)
        assertFalse(prefs.contains("PERF_USERNAME"))
        assertFalse(prefs.contains("PERF_PASSWORD"))
        assertFalse(prefs.contains("PERF_SECANSWER"))
    }

    @Test
    fun forgettingThePasswordRemovesWhatAnOlderVersionSaved() {
        store.edit()
            .putString("PERF_USERNAME", "someone")
            .putString("PERF_PASSWORD", "old-password")
            .putString("PERF_SECANSWER", "old-answer")
            .putString("PERF_PROFILES", """{"SOMEONE":{"username":"someone","uid":"100001","password":"old-password"}}""")
            .commit()

        HiSettingsHelper(context, store).forgetSavedPassword()

        assertEquals(mapOf("PERF_USERNAME" to "someone", "PERF_PROFILES" to """{"SOMEONE":{"username":"someone","uid":"100001","lastLogin":0}}"""), store.all)
    }

    @Test
    fun storedBlacklistReadsBackUnchanged() {
        prefs.edit().putString("PERF_BLACKLIST", "spammer\nanother\n\nspammer").commit()

        val settings = HiSettingsHelper(context, store)

        assertEquals(listOf("spammer", "another"), settings.blacklists)
        assertTrue(settings.isInBlacklist("another"))
        assertFalse(settings.isInBlacklist("someone"))
    }

    @Test
    fun theBlacklistIsWrittenUnderTheSameKey() {
        val settings = HiSettingsHelper(context, store)
        settings.addToBlacklist("spammer")
        settings.addToBlacklist("another")
        settings.addToBlacklist("spammer")
        settings.removeFromBlacklist("nobody")

        assertEquals("spammer\nanother", prefs.getString("PERF_BLACKLIST", null))
        settings.removeFromBlacklist("spammer")
        assertEquals("another", prefs.getString("PERF_BLACKLIST", null))
        assertEquals(listOf("another"), HiSettingsHelper(context, store).blacklists)
        // Nothing of the blacklist goes to the credential store.
        assertEquals(emptyMap<String, Any>(), store.all)
    }

    @Test
    fun theEncryptedFilesKeepTheirNames() {
        assertEquals("encrypted_shared_prefs", AccountCredentials.FILE)
        assertEquals("encrypted_cookies", PersistentCookieStore.FILE)
    }

    private companion object {
        const val PROFILES = """{"SOMEONE":{"username":"someone","uid":"100001","secQuestion":"3","lastLogin":1733400000000},""" +
            """"OTHER":{"username":"other","uid":"100002","secQuestion":"2","lastLogin":1733400000000}}"""
    }
}
