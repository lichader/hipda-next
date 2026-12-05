package com.lichader.hipdanext.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/** An avatar's background and the colour of the letter on it. */
data class AvatarColors(val container: Color, val content: Color)

/** The colours of [uid]'s letter avatar: one of the primary, secondary and tertiary containers, from the user ID. */
@Composable
@ReadOnlyComposable
fun avatarColors(uid: String): AvatarColors {
    val colors = MaterialTheme.colorScheme
    return when (pick(uid, 3)) {
        0 -> AvatarColors(colors.primaryContainer, colors.onPrimaryContainer)
        1 -> AvatarColors(colors.secondaryContainer, colors.onSecondaryContainer)
        else -> AvatarColors(colors.tertiaryContainer, colors.onTertiaryContainer)
    }
}

// String.hashCode is fixed by the Java spec, so a user ID picks the same colours on every device.
private fun pick(uid: String, count: Int) = Math.floorMod(uid.hashCode(), count)
