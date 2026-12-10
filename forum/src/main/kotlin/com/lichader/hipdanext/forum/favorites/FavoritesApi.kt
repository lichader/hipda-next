package com.lichader.hipdanext.forum.favorites

import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.HiPdaEndpoints
import com.lichader.hipdanext.forum.http.ForumTransport
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.forum.parser.Pages
import com.lichader.hipdanext.forum.session.FormhashCache
import com.lichader.hipdanext.forum.session.SessionGuard
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

/** Adding threads to and removing them from favorites and attention. Main-safe; throws [ForumException] on failure. */
interface FavoritesApi {

    /** Adds thread [tid] to [list]; returns the forum's message. */
    suspend fun add(list: SavedThreads, tid: String): String

    /** Removes thread [tid] from [list]; returns the forum's message. */
    suspend fun remove(list: SavedThreads, tid: String): String

    /**
     * Removes the threads [tids] from [list] through the list page's form, as the list screen does: one request
     * for all of them, one `delete[]` field each. Does nothing for no threads.
     *
     * @throws ForumException.Parse if the form token can't be found
     * @throws ForumException.Server if the forum refuses, saying why
     */
    suspend fun delete(list: SavedThreads, tids: Collection<String>)
}

class HiPdaFavoritesApi(
    private val transport: ForumTransport,
    private val endpoints: HiPdaEndpoints,
    private val formhash: FormhashCache,
    private val session: SessionGuard,
    private val parseDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : FavoritesApi {

    override suspend fun add(list: SavedThreads, tid: String): String =
        message(transport.get(endpoints.addSavedThread(list.item, tid)))

    override suspend fun remove(list: SavedThreads, tid: String): String =
        message(transport.get(endpoints.removeSavedThread(list.item, tid)))

    override suspend fun delete(list: SavedThreads, tids: Collection<String>) {
        if (tids.isEmpty()) return
        val token = formhash.get() ?: fetchFormhash(list)
        val submit = if (list == SavedThreads.FAVORITES) "favsubmit" else "attentionsubmit"
        // The reply is the list page again, or the forum's message if it refused.
        val form = listOf(submit to "true") + tids.map { "delete[]" to it } + ("formhash" to token)
        val reply = transport.send(endpoints.savedThreads(list.item, 1), form).body
        withContext(parseDispatcher) { Pages.errorMessage(Jsoup.parse(reply)) }?.let { throw ForumException.Server(it) }
    }

    private suspend fun message(reply: String): String = withContext(parseDispatcher) { Pages.ajaxMessage(reply) }

    private suspend fun fetchFormhash(list: SavedThreads): String {
        val key = formhash.sessionKey()
        val doc = session.page(endpoints.savedThreads(list.item, 1))
        val token = withContext(parseDispatcher) { Pages.formhash(doc) }
        formhash.put(key, token)
        return token?.takeIf { it.isNotEmpty() } ?: throw ForumException.Parse("No formhash on the ${list.item} page")
    }
}
