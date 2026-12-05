package com.lichader.hipdanext.ui.smiley

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The recent smileys, stored where and as the emoji library stored them, so that an update keeps them. */
@RunWith(AndroidJUnit4::class)
class RecentSmileysTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()

    /** Where the emoji library's RecentEmojiManager kept the list. */
    private val stored = context.getSharedPreferences("emoji-recent-manager", Context.MODE_PRIVATE)

    private fun store(value: String) = stored.edit { putString("recent-emojis", value) }

    private fun storedValue() = stored.getString("recent-emojis", null)

    @Test
    fun theListTheEmojiLibraryStoredIsRead() {
        // As the library wrote it: code;time entries joined by ~, in the order it last had them.
        store("{:2_41:};1700000000000~:);1700000002000~{:3_57:};1700000001000")
        assertEquals(listOf(":)", "{:3_57:}", "{:2_41:}"), RecentSmileys(context).codes)
    }

    @Test
    fun aDamagedEntryIsSkipped() {
        store("~:D;notatime~:sweat:~{:2_41:};1700000000000~~:(;1;2~:);1700000002000~")
        assertEquals(listOf(":)", "{:2_41:}"), RecentSmileys(context).codes)
    }

    @Test
    fun aSmileyUsedComesFirstAndIsStoredInTheSameFormat() {
        store(":);1700000002000~{:2_41:};1700000000000")
        val recent = RecentSmileys(context)
        val before = System.currentTimeMillis()
        recent.add("{:2_41:}")
        recent.add(":D")
        assertEquals(listOf(":D", "{:2_41:}", ":)"), recent.codes)

        recent.save()
        val entries = storedValue()!!.split("~")
        assertEquals(listOf(":D", "{:2_41:}", ":)"), entries.map { it.substringBefore(';') })
        val times = entries.map { it.substringAfter(';').toLong() }
        assertTrue("now: $times", times[0] >= before && times[1] >= before)
        assertEquals(1700000002000, times[2])
        assertEquals("the next one reads it", listOf(":D", "{:2_41:}", ":)"), RecentSmileys(context).codes)
    }

    @Test
    fun atMostThirtyAreKept() {
        val recent = RecentSmileys(context)
        val codes = Smileys.sets.flatten().map { it.code }.take(31)
        codes.forEach(recent::add)
        assertEquals(codes.reversed().take(30), recent.codes)
    }

    @Test
    fun anEmptyListStoresNothing() {
        RecentSmileys(context).save()
        assertEquals(null, storedValue())
    }
}
