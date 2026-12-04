package com.lichader.hipdanext.utils

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.di.SingletonEntryPoint
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The screens not yet redesigned have one light theme, white with the HiPDA blue accent. */
@RunWith(AndroidJUnit4::class)
class LegacyLightThemeTest {

    private val settings = SingletonEntryPoint.get().settings()

    private fun lightContext(): Context {
        val config = Configuration(ApplicationProvider.getApplicationContext<Context>().resources.configuration)
        config.uiMode = Configuration.UI_MODE_NIGHT_NO or (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv())
        return ApplicationProvider.getApplicationContext<Context>().createConfigurationContext(config)
    }

    @Test
    fun aColourChosenBeforeIsWhiteNow() {
        settings.setLightTheme("red")

        assertEquals(R.style.ThemeLight_White, UIUtils.getThemeValue(lightContext(), settings))
        assertEquals(HiSettingsHelper.THEME_WHITE, settings.lightTheme)
    }

    @Test
    fun whiteIsTheOnlyLightTheme() {
        assertEquals(listOf(HiSettingsHelper.THEME_WHITE), HiSettingsHelper.LIGHT_THEMES.map { it.name })
    }
}
