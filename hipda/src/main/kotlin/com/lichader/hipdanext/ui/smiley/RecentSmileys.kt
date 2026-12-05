package com.lichader.hipdanext.ui.smiley

import android.content.Context
import androidx.core.content.edit

/**
 * The smileys used last, newest first, at most [MAX] of them; ported from vanniktech/Emoji's `RecentEmojiManager`
 * (Apache 2.0), which the app had a copy of. They are stored where and as it stored them, so the list survives the
 * update: in the preference file `emoji-recent-manager`, under `recent-emojis`, as `code;time` entries joined by `~`,
 * the time in milliseconds. An entry without a usable time is skipped.
 */
class RecentSmileys(context: Context) {

    private class Entry(val code: String, val time: Long)

    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private val entries: MutableList<Entry> = prefs.getString(KEY, "").orEmpty()
        .split(SEPARATOR).filter { it.isNotEmpty() }
        .mapNotNull { entry ->
            val parts = entry.split(TIME_SEPARATOR)
            val time = parts.getOrNull(1)?.toLongOrNull()
            if (parts.size == 2 && time != null) Entry(parts[0], time) else null
        }
        .toMutableList()

    /** The codes, the newest first. */
    val codes: List<String>
        get() {
            entries.sortByDescending { it.time }
            return entries.map { it.code }
        }

    /** [code] was used just now. */
    fun add(code: String) {
        entries.removeAll { it.code == code }
        entries.add(0, Entry(code, System.currentTimeMillis()))
        if (entries.size > MAX) entries.removeAt(MAX)
    }

    /** Stores the list, unless it is empty. */
    fun save() {
        if (entries.isEmpty()) return
        prefs.edit { putString(KEY, entries.joinToString(SEPARATOR) { it.code + TIME_SEPARATOR + it.time }) }
    }

    private companion object {
        const val FILE = "emoji-recent-manager"
        const val KEY = "recent-emojis"
        const val SEPARATOR = "~"
        const val TIME_SEPARATOR = ";"
        const val MAX = 30
    }
}
