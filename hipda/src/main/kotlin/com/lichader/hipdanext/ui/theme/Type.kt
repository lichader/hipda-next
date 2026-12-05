package com.lichader.hipdanext.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Base = Typography()

/** The app's text, which is mostly Chinese, takes no extra letter spacing: Material's spaces out Han characters. */
private fun TextStyle.unspaced() = copy(letterSpacing = 0.sp)

/**
 * Material 3's type scale in the phone's own fonts. Quotes take body medium at 15/22 instead of 14/20, and the
 * emphasized styles for headers, names and actions are heavier than Material's: 600 to 650 instead of 500.
 * Reading text is never emphasized; posts use [PostBody].
 */
internal val HiPdaTypography = Typography(
    displayLarge = Base.displayLarge.unspaced(),
    displayMedium = Base.displayMedium.unspaced(),
    displaySmall = Base.displaySmall.unspaced(),
    headlineLarge = Base.headlineLarge.unspaced(),
    headlineMedium = Base.headlineMedium.unspaced(),
    headlineSmall = Base.headlineSmall.unspaced(),
    titleLarge = Base.titleLarge.unspaced(),
    titleMedium = Base.titleMedium.unspaced(),
    titleSmall = Base.titleSmall.unspaced(),
    bodyLarge = Base.bodyLarge.unspaced(),
    bodyMedium = Base.bodyMedium.unspaced().copy(fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = Base.bodySmall.unspaced(),
    labelLarge = Base.labelLarge.unspaced(),
    labelMedium = Base.labelMedium.unspaced(),
    labelSmall = Base.labelSmall.unspaced(),
    // The forum's name on list screens.
    displaySmallEmphasized = Base.displaySmall.copy(fontWeight = FontWeight(620), letterSpacing = (-0.25).sp),
    // The thread title.
    headlineMediumEmphasized = Base.headlineMedium.unspaced().copy(fontWeight = FontWeight(600)),
    // The hero card.
    titleLargeEmphasized = Base.titleLarge.unspaced().copy(fontWeight = FontWeight(600)),
    // Authors.
    titleSmallEmphasized = Base.titleSmall.unspaced().copy(fontWeight = FontWeight(650)),
    // Button groups, split buttons and the FAB.
    labelLargeEmphasized = Base.labelLarge.unspaced().copy(fontWeight = FontWeight(650)),
    // Unread thread titles in lists.
    bodyLargeEmphasized = Base.bodyLarge.unspaced().copy(fontWeight = FontWeight(600)),
)

/** This type scale with every style in [family], the app's font (自定义字体); the sizes and weights stay. */
internal fun Typography.inFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
    displayLargeEmphasized = displayLargeEmphasized.copy(fontFamily = family),
    displayMediumEmphasized = displayMediumEmphasized.copy(fontFamily = family),
    displaySmallEmphasized = displaySmallEmphasized.copy(fontFamily = family),
    headlineLargeEmphasized = headlineLargeEmphasized.copy(fontFamily = family),
    headlineMediumEmphasized = headlineMediumEmphasized.copy(fontFamily = family),
    headlineSmallEmphasized = headlineSmallEmphasized.copy(fontFamily = family),
    titleLargeEmphasized = titleLargeEmphasized.copy(fontFamily = family),
    titleMediumEmphasized = titleMediumEmphasized.copy(fontFamily = family),
    titleSmallEmphasized = titleSmallEmphasized.copy(fontFamily = family),
    bodyLargeEmphasized = bodyLargeEmphasized.copy(fontFamily = family),
    bodyMediumEmphasized = bodyMediumEmphasized.copy(fontFamily = family),
    bodySmallEmphasized = bodySmallEmphasized.copy(fontFamily = family),
    labelLargeEmphasized = labelLargeEmphasized.copy(fontFamily = family),
    labelMediumEmphasized = labelMediumEmphasized.copy(fontFamily = family),
    labelSmallEmphasized = labelSmallEmphasized.copy(fontFamily = family),
)

/** The type scale's font, the app's: for text styled apart from it, such as posts. */
val Typography.font: FontFamily? get() = bodyLarge.fontFamily

/** Post text, 17/26. The reader's text size and line spacing settings adjust it on the thread screen. */
val PostBody = TextStyle(fontSize = 17.sp, lineHeight = 26.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp)
