package com.lichader.hipdanext.data.blacklist

import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.account.AccountChangedException
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.blacklist.BlacklistApi
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The user's blacklist: the forum's copy, plus the copy kept on the device that the thread
 * and post lists filter by. Every change made through here updates both copies.
 *
 * All functions are main-safe, and throw [ForumException] if the forum request fails, or
 * [AccountChangedException] if the account changed meanwhile; the device's copy is then left alone.
 * They must be called on the main thread, because [HiSettingsHelper] is not thread-safe.
 */
interface BlacklistRepository {

    /** Whether [username] is on the device's copy of the blacklist. */
    fun isBlacklisted(username: String): Boolean

    /** The usernames on the device's copy of the blacklist. */
    fun usernames(): Set<String>

    /** Whether a thread folds a blacklisted user's posts to one row that opens, or hides them; kept on the device. */
    var foldPosts: Boolean

    /** Fetches the forum's blacklist, stores it on the device and returns it. */
    suspend fun sync(): List<String>

    suspend fun add(username: String)

    suspend fun remove(username: String)
}

@Singleton
class DefaultBlacklistRepository @Inject constructor(
    private val api: BlacklistApi,
    private val settings: HiSettingsHelper,
    private val account: AccountRepository,
) : BlacklistRepository {

    override fun isBlacklisted(username: String): Boolean = settings.isInBlacklist(username)

    override fun usernames(): Set<String> = settings.blacklists.toSet()

    override var foldPosts: Boolean
        get() = settings.isFoldBlockedPosts
        set(fold) {
            settings.isFoldBlockedPosts = fold
        }

    override suspend fun sync(): List<String> {
        val generation = account.generation.value
        val usernames = api.fetch()
        checkSameAccount(generation)
        // A copy, because HiSettingsHelper keeps the list it is given and changes it later.
        settings.blacklists = ArrayList(usernames)
        settings.setBlacklistSyncTime()
        return usernames
    }

    override suspend fun add(username: String) {
        val generation = account.generation.value
        api.add(username)
        checkSameAccount(generation)
        settings.addToBlacklist(username)
    }

    override suspend fun remove(username: String) {
        val generation = account.generation.value
        api.remove(username)
        checkSameAccount(generation)
        settings.removeFromBlacklist(username)
    }

    /** A login or logout during the request means its result belongs to another account. */
    private fun checkSameAccount(generation: Int) {
        if (account.generation.value != generation) throw AccountChangedException()
    }
}
