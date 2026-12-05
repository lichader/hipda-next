package com.lichader.hipdanext.data.update

import android.content.Context
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The update settings, in the default preferences that the settings screen writes (keys [KEY_CHANNEL] and
 * [KEY_AUTO_CHECK]). Read each time, so a change on the settings screen counts at once.
 */
@Singleton
class UpdateSettings @Inject constructor(@ApplicationContext context: Context) {

    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    /** The chosen channel; until the user chooses, the channel this build came from. */
    var channel: UpdateChannel
        get() = UpdateChannel.fromKey(prefs.getString(KEY_CHANNEL, null))
        set(value) = prefs.edit { putString(KEY_CHANNEL, value.key) }

    /** Whether the daily check runs. On unless the user turns it off. */
    var autoCheck: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CHECK, true)
        set(value) = prefs.edit { putBoolean(KEY_AUTO_CHECK, value) }

    /** The newest versionCode the daily check has announced, so each update is announced once. */
    var notifiedVersionCode: Int
        get() = prefs.getInt(KEY_NOTIFIED_VERSION_CODE, 0)
        set(value) = prefs.edit { putInt(KEY_NOTIFIED_VERSION_CODE, value) }

    /** When a check last got an answer, in milliseconds since the epoch; 0 if never. */
    var lastCheckMillis: Long
        get() = prefs.getLong(KEY_LAST_CHECK, 0)
        set(value) = prefs.edit { putLong(KEY_LAST_CHECK, value) }

    companion object {
        const val KEY_CHANNEL = "PERF_UPDATE_CHANNEL"
        const val KEY_AUTO_CHECK = "PERF_UPDATE_AUTO_CHECK"
        private const val KEY_NOTIFIED_VERSION_CODE = "PERF_UPDATE_NOTIFIED_VERSION_CODE"
        private const val KEY_LAST_CHECK = "PERF_UPDATE_LAST_CHECK"
    }
}
