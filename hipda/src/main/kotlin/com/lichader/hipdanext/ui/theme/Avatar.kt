package com.lichader.hipdanext.ui.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape

/** The Expressive shapes avatars take: cookie 9, clover 4, sunny, pentagon, flower, squircle and arch. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val AvatarShapes = listOf(
    MaterialShapes.Cookie9Sided,
    MaterialShapes.Clover4Leaf,
    MaterialShapes.Sunny,
    MaterialShapes.Pentagon,
    MaterialShapes.Flower,
    MaterialShapes.Square,
    MaterialShapes.Arch,
)

/** An avatar's background and the colour of the letter on it. */
data class AvatarColors(val container: Color, val content: Color)

/**
 * The shape of [uid]'s avatar. It comes from the user ID, so a user keeps theirs across threads and is recognisable
 * at a glance. Their picture is clipped to it, or, without one, their initial is drawn on it in [avatarColors].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun avatarShape(uid: String): Shape = AvatarShapes[pick(uid, AvatarShapes.size)].toShape()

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

// String.hashCode is fixed by the Java spec, so a user ID picks the same shape and colours on every device.
private fun pick(uid: String, count: Int) = Math.floorMod(uid.hashCode(), count)
