package com.lichader.hipdanext.data

import android.content.Context
import android.preference.PreferenceManager
import androidx.core.content.edit
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.utils.HiUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Brings stored settings up to date when the app starts after being installed or upgraded.
 * Moved unchanged from the removed `UpdateHelper.updateApp()`, then extended.
 */
@Singleton
class UpgradeMigration @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: HiSettingsHelper,
) {

    /**
     * Migrates the settings and records [currentVersion] as installed.
     *
     * @return true if this is the first start after an upgrade, so the release notes are shown
     */
    @JvmOverloads
    fun migrate(currentVersion: String = HiApplication.getAppVersion()): Boolean {
        settings.migrateEncrytSettings()

        // Buy & Sell's saved type became one of the forums' remembered types; it moves once, then is deleted.
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.getString(OLD_BS_TYPE_ID, null)?.let { old ->
            if (old.isNotEmpty() && settings.getThreadTypeId(HiUtils.FID_BS).isEmpty()) settings.setThreadTypeId(HiUtils.FID_BS, old)
            prefs.edit { remove(OLD_BS_TYPE_ID) }
        }

        val installedVersion: String? = settings.installedVersion
        if (currentVersion != installedVersion) {
            // Only for the old numbering (5.0.05 and before), which had no "+commit"; 0.1 started the new one.
            if (installedVersion != null && '+' !in installedVersion && isNewer("5.0.03", installedVersion)) {
                // 5.0.03 moved the forum to the 4d4y domain.
                settings.forumServer = HiUtils.ForumServer
                settings.imageHost = HiUtils.ImageHost
                settings.tailUrl = HiUtils.replaceOldDomain(settings.tailUrl)
            }
            // The old search screen kept its last queries in this file; nothing has read it since that screen went.
            context.deleteSharedPreferences(OLD_SEARCH_QUERIES)
            // 头像显示 and 屏幕方向 went: avatars always show and the screen follows the system's rotation. 使用UTF8编码
            // went too: each page's charset is worked out from the page.
            prefs.edit {
                remove(OLD_AVATAR_LOAD_TYPE)
                remove(OLD_SCREEN_ORIENTATION)
                remove(OLD_ENCODE_UTF8)
            }
            settings.installedVersion = currentVersion
        }
        // The commit after "+" doesn't make a version newer.
        return isNewer(currentVersion.substringBefore('+'), installedVersion?.substringBefore('+'))
    }

    companion object {
        private const val OLD_SEARCH_QUERIES = "saved_historty"
        private const val OLD_BS_TYPE_ID = "PERF_BS_TYPE_ID"
        private const val OLD_AVATAR_LOAD_TYPE = "PERF_AVATAR_LOAD_TYPE"
        private const val OLD_SCREEN_ORIENTATION = "PERF_SCREEN_ORIENTATION"
        private const val OLD_ENCODE_UTF8 = "PERF_ENCODEUTF8"


        /**
         * Whether [version] is newer than [than], comparing their dot-separated numbers in order,
         * so that `5.1.0` is newer than `5.0.05` (TD-46). A missing number counts as 0. False if
         * [than] is empty, or either version isn't numbers and dots.
         */
        @JvmStatic
        fun isNewer(version: String, than: String?): Boolean {
            if (than.isNullOrEmpty()) return false
            val a = numbers(version) ?: return false
            val b = numbers(than) ?: return false
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }

        private fun numbers(version: String): List<Int>? = version.split(".").map { it.toIntOrNull() ?: return null }
    }
}
