package com.lichader.hipdanext.bean

import android.content.SharedPreferences
import android.text.TextUtils
import androidx.core.content.edit

/** The blacklisted usernames, a line each in the settings' [prefs]. [HiSettingsHelper] hands them out. */
internal class Blacklist(private val prefs: SharedPreferences) {

    /** Read on any thread; never changed, only replaced. */
    @Volatile
    private var mBlacklists: List<String> = emptyList()

    /** A copy of the list given to the setter, or the one read from the preferences, which never changes. */
    var blacklists: List<String>
        get() = mBlacklists
        set(blacklists) {
            mBlacklists = blacklists.toList()
            val sb = StringBuilder()
            for (username in blacklists) {
                if (!TextUtils.isEmpty(username)) {
                    if (sb.isNotEmpty())
                        sb.append("\n")
                    sb.append(username)
                }
            }
            prefs.edit { putString(HiSettingsHelper.PERF_BLACKLIST, sb.toString()) }
        }

    /** Reads the list again from the preferences. */
    fun reload(): List<String> {
        val usernames = prefs.getString(HiSettingsHelper.PERF_BLACKLIST, "")!!.split("\n")
        val blacklists = ArrayList<String>()
        for (username in usernames) {
            if (!TextUtils.isEmpty(username) && !blacklists.contains(username))
                blacklists.add(username)
        }
        mBlacklists = blacklists
        return blacklists
    }

    fun isInBlacklist(username: String?): Boolean {
        return mBlacklists.contains(username)
    }

    @Synchronized
    fun addToBlacklist(username: String?) {
        if (!username.isNullOrEmpty() && !mBlacklists.contains(username)) {
            blacklists = mBlacklists + username
        }
    }

    @Synchronized
    fun removeFromBlacklist(username: String?) {
        if (!username.isNullOrEmpty()) {
            blacklists = mBlacklists - username
        }
    }
}
