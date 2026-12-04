package com.lichader.hipdanext.bean

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * #4: the password and security answer are never saved. The ones an older version saved are kept for one last
 * login, then forgotten, saved accounts included. A plain preferences file stands in for the encrypted store,
 * which Robolectric can't open.
 */
@RunWith(AndroidJUnit4::class)
class PasswordStorageTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = context.getSharedPreferences("credentials-test", Context.MODE_PRIVATE)
    private val saved get() = store.all.entries.joinToString { "${it.key}=${it.value}" }

    @Test
    fun aTypedPasswordIsNeverSaved() {
        HiSettingsHelper(context, store).apply {
            setUsername("someone")
            setUid("100001")
            setSecQuestion("1")
            setPassword("secret-password")
            setSecAnswer("secret-answer")
            saveCurrentProfile()
        }

        assertFalse(saved, saved.contains("secret"))
        val next = HiSettingsHelper(context, store)
        assertEquals("someone", next.username)
        assertEquals("", next.password)
        assertEquals("1", next.getProfile("someone").secQuestion)
    }

    @Test
    fun aPasswordAnOlderVersionSavedIsKeptForOneLoginThenForgotten() {
        store.edit()
            .putString("PERF_USERNAME", "someone")
            .putString("PERF_PASSWORD", "old-password")
            .putString("PERF_SECANSWER", "old-answer")
            .putString(
                "PERF_PROFILES",
                """{"SOMEONE":{"username":"someone","password":"old-password","uid":"100001","secQuestion":"1","secAnswer":"old-answer","lastLogin":1}}""",
            )
            .commit()

        val settings = HiSettingsHelper(context, store)
        assertEquals("old-password", settings.password)
        assertEquals("old-answer", settings.secAnswer)

        settings.forgetSavedPassword()

        assertEquals("", settings.password)
        assertEquals("", settings.secAnswer)
        assertFalse(saved, saved.contains("old-"))
        val next = HiSettingsHelper(context, store)
        assertEquals("", next.password)
        assertEquals("100001", next.getProfile("someone").uid)
        assertEquals("1", next.getProfile("someone").secQuestion)
    }
}
