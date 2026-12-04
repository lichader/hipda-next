package com.lichader.hipdanext.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * The redesign's theme: Material 3 Expressive in HiPDA blue, with Material's shapes and expressive spring motion.
 *
 * [darkTheme] follows the app's light/dark setting by itself, which the app hands to Android as the night mode;
 * [black] is the dark theme setting's black, with true-black surfaces. [wallpaperColors] takes the colours from the
 * wallpaper on Android 12 and later, and is ignored before.
 */
@Composable
fun HiPdaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    black: Boolean = false,
    wallpaperColors: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialExpressiveTheme(
        colorScheme = colorScheme(LocalContext.current, darkTheme, black, wallpaperColors),
        motionScheme = MotionScheme.expressive(),
        typography = HiPdaTypography,
        content = content,
    )
}

internal fun colorScheme(context: Context, dark: Boolean, black: Boolean, wallpaperColors: Boolean): ColorScheme {
    val wallpaper = wallpaperColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    return when {
        !dark -> if (wallpaper) dynamicLightColorScheme(context) else LightColors
        !black -> if (wallpaper) dynamicDarkColorScheme(context) else DarkColors
        else -> if (wallpaper) dynamicDarkColorScheme(context).withBlackSurfaces() else BlackColors
    }
}
