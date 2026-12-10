package com.lichader.hipdanext.data.blacklist

import android.content.Context
import androidx.core.content.edit
import com.lichader.hipdanext.bean.HiSettingsHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** A blocked keyword, and how many threads it left out of the lists today. */
data class BlockedKeyword(val word: String, val filteredToday: Int = 0)

/**
 * Words that leave a thread out of the thread lists, 新帖 and search results when its title has one, ignoring case.
 * They are kept on the device only, for each account apart. Call on the main thread.
 */
interface BlockedKeywords {

    /** The current account's keywords, the latest first. */
    fun keywords(): List<BlockedKeyword>

    /** Adds [word], trimmed; false if it is blank or already there. */
    fun add(word: String): Boolean

    fun remove(word: String)

    /**
     * Gives the keywords added while no account was current, such as from a settings file imported before the login,
     * to the account now current, ahead of its own.
     */
    fun adoptPending()

    /** [items] without those whose [title] has a keyword; each one left out counts, once a day, for its keywords. */
    fun <T> filter(items: List<T>, tid: (T) -> String?, title: (T) -> String?): List<T>
}

@Singleton
class DefaultBlockedKeywords @Inject constructor(
    @ApplicationContext context: Context,
    private val settings: HiSettingsHelper,
) : BlockedKeywords {

    private val prefs = context.getSharedPreferences("BlockedKeywords", 0)

    /** The time now, for the day the counts belong to. */
    internal var now: () -> Long = System::currentTimeMillis

    override fun keywords(): List<BlockedKeyword> {
        val seen = seenToday()
        return words().map { BlockedKeyword(it, seen[it]?.size ?: 0) }
    }

    override fun add(word: String): Boolean {
        val trimmed = word.trim()
        val words = words()
        if (trimmed.isEmpty() || words.any { it.equals(trimmed, ignoreCase = true) }) return false
        saveWords(listOf(trimmed) + words)
        return true
    }

    override fun remove(word: String) {
        saveWords(words() - word)
        val seen = seenToday()
        if (seen.remove(word) != null) saveSeen(seen)
    }

    override fun adoptPending() {
        if (account().isEmpty()) return
        val pending = wordsOf("")
        if (pending.isEmpty()) return
        // Each is added at the front: the oldest first keeps their order.
        pending.asReversed().forEach { add(it) }
        prefs.edit {
            remove(WORDS)
            remove(SEEN)
        }
    }

    override fun <T> filter(items: List<T>, tid: (T) -> String?, title: (T) -> String?): List<T> {
        val words = words()
        if (words.isEmpty()) return items
        var seen: MutableMap<String, MutableSet<String>>? = null
        var changed = false
        val kept = items.filter { item ->
            val text = title(item).orEmpty()
            val matched = words.filter { text.contains(it, ignoreCase = true) }
            if (matched.isEmpty()) return@filter true
            val id = tid(item)
            if (id != null) {
                val counts = seen ?: seenToday().also { seen = it }
                for (word in matched) changed = counts.getOrPut(word) { mutableSetOf() }.add(id) or changed
            }
            false
        }
        if (changed) saveSeen(seen!!)
        return kept
    }

    private fun account() = settings.username.lowercase(Locale.ROOT)

    private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(now()))

    private fun words(): List<String> = wordsOf(account())

    private fun wordsOf(account: String): List<String> {
        val saved = JSONArray(prefs.getString(WORDS + account, "[]"))
        return List(saved.length()) { saved.getString(it) }
    }

    private fun saveWords(words: List<String>) {
        prefs.edit { putString(WORDS + account(), JSONArray(words).toString()) }
    }

    /** The threads each keyword left out today, by thread ID; empty on a new day. */
    private fun seenToday(): MutableMap<String, MutableSet<String>> {
        val saved = JSONObject(prefs.getString(SEEN + account(), "{}"))
        if (saved.optString("day") != today()) return mutableMapOf()
        val tids = saved.optJSONObject("tids") ?: return mutableMapOf()
        return tids.keys().asSequence().associateWithTo(mutableMapOf()) { word ->
            val list = tids.getJSONArray(word)
            MutableList(list.length()) { list.getString(it) }.toMutableSet()
        }
    }

    private fun saveSeen(seen: Map<String, Set<String>>) {
        val tids = JSONObject()
        seen.forEach { (word, ids) -> tids.put(word, JSONArray(ids.toList())) }
        prefs.edit { putString(SEEN + account(), JSONObject().put("day", today()).put("tids", tids).toString()) }
    }

    private companion object {
        const val WORDS = "words:"
        const val SEEN = "seen:"
    }
}
