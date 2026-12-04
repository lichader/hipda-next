package com.lichader.hipdanext.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** HiPDA blue, the seed of the app's own colour schemes. */
val SeedColor = Color(0xFF33B6EA)

// Material's tonal-spot schemes from the seed, made with Material Components 1.14's colour utilities; they are the
// values the redesign specifies.

internal val LightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFF186584),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC1E8FF),
    onPrimaryContainer = Color(0xFF004D67),
    inversePrimary = Color(0xFF8DCFF2),
    secondary = Color(0xFF4D616C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD1E6F3),
    onSecondaryContainer = Color(0xFF364954),
    tertiary = Color(0xFF5F5A7D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE5DEFF),
    onTertiaryContainer = Color(0xFF474364),
    background = Color(0xFFF6FAFE),
    onBackground = Color(0xFF171C1F),
    surface = Color(0xFFF6FAFE),
    onSurface = Color(0xFF171C1F),
    surfaceVariant = Color(0xFFDCE3E9),
    onSurfaceVariant = Color(0xFF40484C),
    surfaceTint = Color(0xFF186584),
    inverseSurface = Color(0xFF2C3134),
    inverseOnSurface = Color(0xFFEDF1F5),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    outline = Color(0xFF71787D),
    outlineVariant = Color(0xFFC0C7CD),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFF6FAFE),
    surfaceContainer = Color(0xFFEAEEF2),
    surfaceContainerHigh = Color(0xFFE5E9ED),
    surfaceContainerHighest = Color(0xFFDFE3E7),
    surfaceContainerLow = Color(0xFFF0F4F8),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD6DADE),
    primaryFixed = Color(0xFFC1E8FF),
    primaryFixedDim = Color(0xFF8DCFF2),
    onPrimaryFixed = Color(0xFF001E2B),
    onPrimaryFixedVariant = Color(0xFF004D67),
    secondaryFixed = Color(0xFFD1E6F3),
    secondaryFixedDim = Color(0xFFB5C9D7),
    onSecondaryFixed = Color(0xFF091E27),
    onSecondaryFixedVariant = Color(0xFF364954),
    tertiaryFixed = Color(0xFFE5DEFF),
    tertiaryFixedDim = Color(0xFFC8C2EA),
    onTertiaryFixed = Color(0xFF1B1736),
    onTertiaryFixedVariant = Color(0xFF474364),
)

internal val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFF8DCFF2),
    onPrimary = Color(0xFF003548),
    primaryContainer = Color(0xFF004D67),
    onPrimaryContainer = Color(0xFFC1E8FF),
    inversePrimary = Color(0xFF186584),
    secondary = Color(0xFFB5C9D7),
    onSecondary = Color(0xFF1F333D),
    secondaryContainer = Color(0xFF364954),
    onSecondaryContainer = Color(0xFFD1E6F3),
    tertiary = Color(0xFFC8C2EA),
    onTertiary = Color(0xFF302C4C),
    tertiaryContainer = Color(0xFF474364),
    onTertiaryContainer = Color(0xFFE5DEFF),
    background = Color(0xFF0F1417),
    onBackground = Color(0xFFDFE3E7),
    surface = Color(0xFF0F1417),
    onSurface = Color(0xFFDFE3E7),
    surfaceVariant = Color(0xFF40484C),
    onSurfaceVariant = Color(0xFFC0C7CD),
    surfaceTint = Color(0xFF8DCFF2),
    inverseSurface = Color(0xFFDFE3E7),
    inverseOnSurface = Color(0xFF2C3134),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF8A9297),
    outlineVariant = Color(0xFF40484C),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF353A3D),
    surfaceContainer = Color(0xFF1B2023),
    surfaceContainerHigh = Color(0xFF262B2E),
    surfaceContainerHighest = Color(0xFF313539),
    surfaceContainerLow = Color(0xFF171C1F),
    surfaceContainerLowest = Color(0xFF0A0F12),
    surfaceDim = Color(0xFF0F1417),
    primaryFixed = Color(0xFFC1E8FF),
    primaryFixedDim = Color(0xFF8DCFF2),
    onPrimaryFixed = Color(0xFF001E2B),
    onPrimaryFixedVariant = Color(0xFF004D67),
    secondaryFixed = Color(0xFFD1E6F3),
    secondaryFixedDim = Color(0xFFB5C9D7),
    onSecondaryFixed = Color(0xFF091E27),
    onSecondaryFixedVariant = Color(0xFF364954),
    tertiaryFixed = Color(0xFFE5DEFF),
    tertiaryFixedDim = Color(0xFFC8C2EA),
    onTertiaryFixed = Color(0xFF1B1736),
    onTertiaryFixedVariant = Color(0xFF474364),
)

/** Dark with true-black surfaces, for OLED screens: the darkest surfaces turn black and each container moves down a step. */
internal val BlackColors: ColorScheme = DarkColors.withBlackSurfaces(surfaceContainer = Color(0xFF121719))

/**
 * This dark scheme with true-black surfaces. The container between the lowest and the old container takes
 * [surfaceContainer]; a wallpaper scheme, which has no tone for it, takes the colour halfway between them.
 */
internal fun ColorScheme.withBlackSurfaces(
    surfaceContainer: Color = lerp(this.surfaceContainerLowest, this.surfaceContainer, 0.5f),
): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = this.surfaceContainerLowest,
    surfaceContainer = surfaceContainer,
    surfaceContainerHigh = this.surfaceContainer,
    surfaceContainerHighest = this.surfaceContainerHigh,
)
