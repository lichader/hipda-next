package com.lichader.hipdanext.bean

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The saved accounts are stored with Gson in the credential store as JSON, keyed `PERF_PROFILES`. The JSON below is
 * what the Java `Profile` wrote; a user's saved accounts must read back the same and be written the same way. A plain
 * preferences file stands in for the encrypted store, which Robolectric can't open.
 */
@RunWith(AndroidJUnit4::class)
class ProfileStorageTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = context.getSharedPreferences("profiles-test", Context.MODE_PRIVATE)
    private val stored get() = store.getString("PERF_PROFILES", null)

    private val profilesType = object : TypeToken<Map<String, Profile>>() {}.type

    @Test
    fun savedAccountsReadBackWithEveryField() {
        store.edit().putString("PERF_PROFILES", SAVED).commit()

        val profile = HiSettingsHelper(context, store).getProfile("someone")!!

        assertEquals("someone", profile.username)
        assertEquals("100001", profile.uid)
        assertEquals("1", profile.secQuestion)
        assertEquals(1733400000000L, lastLogin(profile))
    }

    @Test
    fun savedAccountsAreWrittenBackUnchanged() {
        store.edit().putString("PERF_PROFILES", SAVED).commit()

        // Saving the accounts again writes each one that was read.
        HiSettingsHelper(context, store).removeProfile("nobody")

        assertEquals(SAVED, stored)
    }

    @Test
    fun aNewAccountIsWrittenInTheSameFormat() {
        val before = System.currentTimeMillis()
        HiSettingsHelper(context, store).apply {
            username = "someone"
            uid = "100001"
            secQuestion = "1"
            saveCurrentProfile()
        }
        val after = System.currentTimeMillis()

        val match = Regex("""\{"SOMEONE":\{"username":"someone","uid":"100001","secQuestion":"1","lastLogin":(\d+)\}\}""")
            .matchEntire(stored!!)
        assertTrue(stored, match != null)
        assertTrue(match!!.groupValues[1].toLong() in before..after)
    }

    @Test
    fun missingFieldsReadAsNullAndStayOut() {
        // Gson makes the account without its constructor: a field the JSON lacks is null, or 0 for the time.
        val json = """{"SOMEONE":{"username":"someone"}}"""

        val profiles: Map<String, Profile> = Gson().fromJson(json, profilesType)
        val profile = profiles.getValue("SOMEONE")

        assertEquals("someone", profile.username)
        assertNull(profile.uid)
        assertNull(profile.secQuestion)
        assertEquals(0L, lastLogin(profile))
        assertEquals("""{"SOMEONE":{"username":"someone","lastLogin":0}}""", Gson().toJson(profiles, profilesType))
    }

    @Test
    fun anAccountWithoutAQuestionLeavesItOut() {
        val profile = Profile("someone", "100001", null)
        lastLoginField.setLong(profile, 1733400000000L)

        assertEquals(
            """{"SOMEONE":{"username":"someone","uid":"100001","lastLogin":1733400000000}}""",
            Gson().toJson(mapOf("SOMEONE" to profile), profilesType),
        )
    }

    private val lastLoginField = Profile::class.java.getDeclaredField("lastLogin").apply { isAccessible = true }

    private fun lastLogin(profile: Profile) = lastLoginField.getLong(profile)

    private companion object {
        const val SAVED = """{"SOMEONE":{"username":"someone","uid":"100001","secQuestion":"1","lastLogin":1733400000000}}"""
    }
}
