package com.lichader.hipdanext.data

import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.utils.HiUtils
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Brings stored settings up to date when the app starts after being installed or upgraded.
 * Moved unchanged from the removed `UpdateHelper.updateApp()`.
 */
@Singleton
class UpgradeMigration @Inject constructor(private val settings: HiSettingsHelper) {

    /**
     * Migrates the settings and records [currentVersion] as installed.
     *
     * @return true if this is the first start after an upgrade, so the release notes are shown
     */
    @JvmOverloads
    fun migrate(currentVersion: String = HiApplication.getAppVersion()): Boolean {
        settings.migrateEncrytSettings()

        val installedVersion: String? = settings.installedVersion
        if (currentVersion != installedVersion) {
            // Only for the old numbering (5.0.05 and before), which had no "+commit"; 0.1.0 started the new one.
            if (installedVersion != null && '+' !in installedVersion && isNewer("5.0.03", installedVersion)) {
                // 5.0.03 moved the forum to the 4d4y domain.
                settings.setForumServer(HiUtils.ForumServer)
                settings.setImageHost(HiUtils.ImageHost)
                settings.setTailUrl(HiUtils.replaceOldDomain(settings.tailUrl))
            }
            settings.setInstalledVersion(currentVersion)
        }
        // The commit after "+" doesn't make a version newer (SemVer build metadata).
        return isNewer(currentVersion.substringBefore('+'), installedVersion?.substringBefore('+'))
    }

    companion object {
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
