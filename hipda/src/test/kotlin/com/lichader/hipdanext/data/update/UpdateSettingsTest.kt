package com.lichader.hipdanext.data.update

import android.content.Context
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdateSettingsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settings = UpdateSettings(context)

    @Test
    fun theChannelsReadTheirFixedAddresses() {
        assertEquals("https://github.com/lichader/hipda-next/releases/latest/download/update.json", UpdateChannel.RELEASE.manifestUrl)
        assertEquals("https://github.com/lichader/hipda-next/releases/download/alpha/update.json", UpdateChannel.ALPHA.manifestUrl)
    }

    @Test
    fun alphaBuildsFollowTheAlphaChannelAndEveryOtherBuildReleases() {
        assertEquals(UpdateChannel.ALPHA, UpdateChannel.forBuild("alpha"))
        assertEquals(UpdateChannel.RELEASE, UpdateChannel.forBuild("release"))
        assertEquals(UpdateChannel.RELEASE, UpdateChannel.forBuild("dev"))
    }

    @Test
    fun untilTheUserChoosesTheChannelIsTheBuilds() {
        // Unit tests run a dev build.
        assertEquals(UpdateChannel.RELEASE, settings.channel)
        assertTrue(settings.autoCheck)
        assertEquals(0, settings.notifiedVersionCode)
        assertEquals(0L, settings.lastCheckMillis)
    }

    @Test
    fun theChoiceIsStoredWhereTheSettingsScreenWritesIt() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)

        settings.channel = UpdateChannel.ALPHA
        assertEquals("alpha", prefs.getString(UpdateSettings.KEY_CHANNEL, null))

        prefs.edit().putString(UpdateSettings.KEY_CHANNEL, "release").putBoolean(UpdateSettings.KEY_AUTO_CHECK, false).commit()
        assertEquals(UpdateChannel.RELEASE, settings.channel)
        assertEquals(false, settings.autoCheck)
    }
}
