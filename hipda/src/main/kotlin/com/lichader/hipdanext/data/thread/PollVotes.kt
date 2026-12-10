package com.lichader.hipdanext.data.thread

import android.content.Context
import androidx.core.content.edit
import com.lichader.hipdanext.bean.HiSettingsHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The options the logged-in account voted for in this app, by thread, kept on the device: the forum's page doesn't
 * say what an account chose, so votes cast elsewhere aren't known.
 */
interface PollVotes {

    /**
     * The options the account voted for in thread [tid]'s poll here, by their place in the poll from 0; empty if none.
     * By place, as the page has the options' IDs only while the account can vote. Main-safe.
     */
    suspend fun choices(tid: String): List<Int>

    /** Remembers that the account voted for the options at [positions] in thread [tid]'s poll. */
    suspend fun save(tid: String, positions: List<Int>)
}

@Singleton
class SavedPollVotes @Inject constructor(
    @ApplicationContext context: Context,
    private val settings: HiSettingsHelper,
) : PollVotes {

    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override suspend fun choices(tid: String): List<Int> = withContext(Dispatchers.IO) {
        prefs.getString(key(tid), null)?.split(SEPARATOR)?.mapNotNull { it.toIntOrNull() }.orEmpty()
    }

    override suspend fun save(tid: String, positions: List<Int>) = withContext(Dispatchers.IO) {
        prefs.edit { putString(key(tid), positions.joinToString(SEPARATOR)) }
    }

    private fun key(tid: String) = settings.uid + "/" + tid

    private companion object {
        const val FILE = "poll-votes"
        const val SEPARATOR = ","
    }
}
