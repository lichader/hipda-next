package com.lichader.hipdanext.data.thread

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SavedPollVotesTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = SingletonEntryPoint.get().settings()

    @Test
    fun aVoteIsKeptForItsAccountAndThread() = runBlocking {
        settings.uid = "100001"
        SavedPollVotes(context, settings).save("3000001", listOf(0, 2))

        // Read again, as after the app restarts.
        val votes = SavedPollVotes(context, settings)
        assertEquals(listOf(0, 2), votes.choices("3000001"))
        assertEquals(emptyList<Int>(), votes.choices("3000002"))

        settings.uid = "100002"
        assertEquals("another account's votes aren't its", emptyList<Int>(), votes.choices("3000001"))
    }
}
