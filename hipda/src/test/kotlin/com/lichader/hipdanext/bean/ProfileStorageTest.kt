package com.lichader.hipdanext.bean

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.data.account.DefaultAccountRepository
import com.lichader.hipdanext.data.blacklist.DefaultBlockedKeywords
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumConfig
import com.lichader.hipdanext.forum.auth.AuthApi
import com.lichader.hipdanext.forum.auth.Credentials
import com.lichader.hipdanext.forum.auth.LoginResult
import com.lichader.hipdanext.okhttp.PersistentCookieStore
import java.nio.charset.Charset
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

    /** Account switching reads today's accounts, and removing one writes the others back as they were. */
    @Test
    fun removingASavedAccountWritesTheOthersBackUnchanged() {
        store.edit().putString("PERF_PROFILES", SAVED.dropLast(1) + "," + OTHER.drop(1)).commit()
        val settings = HiSettingsHelper(context, store)
        val services = SingletonEntryPoint.get()
        val account = DefaultAccountRepository(
            object : AuthApi {
                override suspend fun loginToken(): String = error("no request")
                override suspend fun submit(token: String, credentials: Credentials): LoginResult = error("no request")
            },
            settings,
            object : ForumConfig {
                override val forumServer = TestSetup.NOWHERE
                override val charset: Charset = Charsets.UTF_8
                override val userAgent = "test"
                override val sessionKey: String? = null
            },
            PersistentCookieStore(null),
            PersistentCookieStore(null),
            services.notiHelper(),
            services.favoritesCache(),
            DefaultBlockedKeywords(context, settings),
        )

        assertEquals(setOf("someone", "other"), settings.profiles.values.map { it.username }.toSet())
        account.forget("Other")

        assertEquals(SAVED, stored)
    }

    private val lastLoginField =Profile::class.java.getDeclaredField("lastLogin").apply { isAccessible = true }

    private fun lastLogin(profile: Profile) = lastLoginField.getLong(profile)

    private companion object {
        const val SAVED = """{"SOMEONE":{"username":"someone","uid":"100001","secQuestion":"1","lastLogin":1733400000000}}"""
        const val OTHER = """{"OTHER":{"username":"other","uid":"100002","lastLogin":1733500000000}}"""
    }
}
