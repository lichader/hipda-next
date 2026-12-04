package com.lichader.hipdanext

import android.content.Context
import android.graphics.drawable.AnimatedVectorDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.util.TypedValue
import androidx.appcompat.content.res.AppCompatResources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The splash shows the app icon on its background colour; from Android 12 the system plays the animated icon. */
@RunWith(AndroidJUnit4::class)
class LaunchSplashTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val blue get() = context.getColor(R.color.ic_launcher_background)

    @Test
    @Config(sdk = [24])
    fun beforeAndroid12TheWindowBackgroundIsTheSplash() {
        val splash = AppCompatResources.getDrawable(context, R.drawable.splash_screen) as LayerDrawable
        assertEquals(blue, (splash.getDrawable(0) as ColorDrawable).color)
        val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 288f, context.resources.displayMetrics).toInt()
        assertEquals("the icon, at the size Android 12's splash shows it", size, splash.getLayerWidth(1))
    }

    @Test
    @Config(sdk = [31])
    fun fromAndroid12TheSystemPlaysTheAnimatedIcon() {
        val theme = context.resources.newTheme().apply { applyStyle(R.style.AppTheme_Launcher, true) }
        val attrs = theme.obtainStyledAttributes(
            intArrayOf(android.R.attr.windowSplashScreenBackground, android.R.attr.windowSplashScreenAnimatedIcon),
        )
        try {
            assertEquals(blue, attrs.getColor(0, 0))
            assertTrue(attrs.getDrawable(1) is AnimatedVectorDrawable)
        } finally {
            attrs.recycle()
        }
    }
}
