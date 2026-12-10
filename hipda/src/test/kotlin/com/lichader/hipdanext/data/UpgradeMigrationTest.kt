package com.lichader.hipdanext.data

import android.content.Context
import android.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.utils.HiUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Pins the behavior moved unchanged from `UpdateHelper.updateApp()`, and what was added since. */
@RunWith(AndroidJUnit4::class)
class UpgradeMigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = SingletonEntryPoint.get().settings()
    private val migration = UpgradeMigration(context, settings)

    @Test
    fun upgradeFromBefore5003MovesToTheNewDomain() {
        settings.installedVersion = "5.0.02"
        settings.forumServer = "https://www.hi-pda.com"
        settings.imageHost = "https://img.hi-pda.com"

        assertTrue(migration.migrate("5.0.05"))

        assertEquals(HiUtils.ForumServer, settings.forumServer)
        assertEquals(HiUtils.ImageHost, settings.imageHost)
        assertEquals("5.0.05", settings.installedVersion)
    }

    @Test
    fun upgradeFrom5003KeepsTheServerSettings() {
        settings.installedVersion = "5.0.03"
        settings.forumServer = "https://forum.invalid"

        assertTrue(migration.migrate("5.0.05"))

        assertEquals("https://forum.invalid", settings.forumServer)
    }

    @Test
    fun sameVersionIsNotAnUpgrade() {
        settings.installedVersion = "5.0.05"
        assertFalse(migration.migrate("5.0.05"))
    }

    @Test
    fun firstInstallIsNotAnUpgradeButIsRecorded() {
        settings.installedVersion = ""

        assertFalse(migration.migrate("5.0.05"))

        assertEquals("5.0.05", settings.installedVersion)
    }

    @Test
    fun anUpgradeFromALaterNumberingKeepsTheServerSettings() {
        settings.installedVersion = "5.1.0"
        settings.forumServer = "https://forum.invalid"

        assertTrue(migration.migrate("5.1.1"))

        assertEquals("https://forum.invalid", settings.forumServer)
    }

    @Test
    fun anotherCommitOfTheSameVersionIsNotAnUpgrade() {
        settings.installedVersion = "0.1+aaaaaaa"

        assertFalse(migration.migrate("0.1+bbbbbbb"))
        assertEquals("0.1+bbbbbbb", settings.installedVersion)
        assertTrue(migration.migrate("0.2+ccccccc"))
    }

    @Test
    fun releasesWithWholeNumbersShowTheNotes() {
        settings.installedVersion = "0.1+aaaaaaa"

        assertTrue(migration.migrate("1+bbbbbbb"))
        assertTrue(migration.migrate("2+ccccccc"))
        assertFalse(migration.migrate("2+ddddddd"))
    }

    @Test
    fun alphaAndDevBuildsDoNotShowTheNotes() {
        // Their update dialog shows what changed; release-notes.txt has no section for them yet.
        settings.installedVersion = "1+aaaaaaa"

        assertFalse(migration.migrate("2-alpha.240+bbbbbbb"))
        assertEquals("2-alpha.240+bbbbbbb", settings.installedVersion)
        assertFalse(migration.migrate("2-alpha.241+ccccccc"))
        assertFalse(migration.migrate("2+ddddddd"))
        assertFalse(migration.migrate("3-dev.260+eeeeeee"))
    }

    @Test
    fun theNewNumberingNeverRedoesTheDomainMove() {
        settings.installedVersion = "0.1+aaaaaaa"
        settings.forumServer = "https://example.invalid"

        migration.migrate("0.2+bbbbbbb")

        assertEquals("https://example.invalid", settings.forumServer)
    }

    @Test
    fun anOldInstallMovingToTheNewNumbering() {
        settings.installedVersion = "5.0.05"
        settings.forumServer = "https://example.invalid"
        assertFalse(migration.migrate("0.1+aaaaaaa"))
        assertEquals("https://example.invalid", settings.forumServer)

        settings.installedVersion = "5.0.01"
        migration.migrate("0.1+aaaaaaa")
        assertEquals(HiUtils.ForumServer, settings.forumServer)
    }

    @Test
    fun anUpgradeDeletesTheOldSearchScreensSavedQueries() {
        context.getSharedPreferences("saved_historty", Context.MODE_PRIVATE).edit().putString("queries", "旧的搜索").commit()
        val file = File(context.dataDir, "shared_prefs/saved_historty.xml")
        assertTrue(file.exists())
        settings.installedVersion = "2+aaaaaaa"

        migration.migrate("3+bbbbbbb")

        assertFalse(file.exists())
        assertFalse(context.getSharedPreferences("saved_historty", Context.MODE_PRIVATE).contains("queries"))
    }

    @Test
    fun anUpgradeDeletesTheRemovedAvatarAndOrientationSettings() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().putString("PERF_AVATAR_LOAD_TYPE", "1").putString("PERF_SCREEN_ORIENTATION", "0").putString("PERF_FONT", "keep").commit()
        settings.installedVersion = "2+aaaaaaa"

        migration.migrate("3+bbbbbbb")

        assertFalse(prefs.contains("PERF_AVATAR_LOAD_TYPE"))
        assertFalse(prefs.contains("PERF_SCREEN_ORIENTATION"))
        assertEquals("keep", prefs.getString("PERF_FONT", null))
    }

    @Test
    fun anUpgradeDeletesTheRemovedEncodingSetting() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().putBoolean("PERF_ENCODEUTF8", true).commit()
        settings.installedVersion = "2+aaaaaaa"

        migration.migrate("3+bbbbbbb")

        assertFalse(prefs.contains("PERF_ENCODEUTF8"))
    }

    @Test
    fun versionsCompareNumberByNumber() {

        assertTrue(UpgradeMigration.isNewer("5.1.0", "5.0.05"))
        assertTrue(UpgradeMigration.isNewer("5.0.10", "5.0.05"))
        assertTrue(UpgradeMigration.isNewer("6", "5.9.99"))
        assertFalse(UpgradeMigration.isNewer("5.0.03", "5.1.0"))
        assertFalse(UpgradeMigration.isNewer("5.1", "5.1.0"))
        assertFalse(UpgradeMigration.isNewer("5.1.0-beta", "5.0.05"))
    }

    @Test
    fun versionsCompareInTheHashDotHashDotHashHashFormat() {
        assertTrue(UpgradeMigration.isNewer("5.0.05", "5.0.03"))
        assertFalse(UpgradeMigration.isNewer("5.0.03", "5.0.05"))
        assertFalse(UpgradeMigration.isNewer("5.0.05", "5.0.05"))
        assertFalse(UpgradeMigration.isNewer("5.0.05", null))
        assertFalse(UpgradeMigration.isNewer("5.0.05", "beta"))
    }

    @Test
    fun buyAndSellsOldTypeBecomesItsRememberedTypeOnce() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().putString("PERF_BS_TYPE_ID", "3").commit()

        migration.migrate("5.0.05")

        assertEquals("3", settings.getThreadTypeId(HiUtils.FID_BS))
        assertEquals("", settings.getThreadTypeId(2))
        assertFalse(prefs.contains("PERF_BS_TYPE_ID"))

        // A type chosen since is not replaced by an old value that came back.
        prefs.edit().putString("PERF_BS_TYPE_ID", "8").commit()
        settings.setThreadTypeId(HiUtils.FID_BS, "5")
        migration.migrate("5.0.05")
        assertEquals("5", settings.getThreadTypeId(HiUtils.FID_BS))
    }

    @Test
    fun anEmptyOldTypeLeavesNothingRemembered() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().putString("PERF_BS_TYPE_ID", "").commit()

        migration.migrate("5.0.05")

        assertEquals("", settings.getThreadTypeId(HiUtils.FID_BS))
        assertFalse(prefs.contains("PERF_BS_TYPE_ID"))
    }
}
