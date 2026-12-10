package com.lichader.hipdanext.ui.smiley

import androidx.annotation.DrawableRes
import com.lichader.hipdanext.R

/**
 * One of the forum's smileys: [code] is what a post's text holds for it; [name] is the forum's picture of it, as its
 * address names it under `images/smilies/` with `_` for `/` (`default_smile` for `default/smile.gif`); [picture] is
 * the app's own copy. The monkeys and the dumb men have a dark copy of the same name in `drawable-night-nodpi`,
 * which Android takes in the dark theme.
 */
class Smiley(val code: String, val name: String, @DrawableRes val picture: Int)

/**
 * The forum's smileys: its three sets, the default faces, the monkeys and the dumb men, in the order of its editor.
 * No code starts another, so a text has at most one smiley at a place.
 */
object Smileys {

    private val defaultSet = listOf(
        Smiley(":)", "default_smile", R.drawable.default_smile),
        Smiley(":sweat:", "default_sweat", R.drawable.default_sweat),
        Smiley(":huffy:", "default_huffy", R.drawable.default_huffy),
        Smiley(":cry:", "default_cry", R.drawable.default_cry),
        Smiley(":titter:", "default_titter", R.drawable.default_titter),
        Smiley(":handshake:", "default_handshake", R.drawable.default_handshake),
        Smiley(":victory:", "default_victory", R.drawable.default_victory),
        Smiley(":curse:", "default_curse", R.drawable.default_curse),
        Smiley(":dizzy:", "default_dizzy", R.drawable.default_dizzy),
        Smiley(":shutup:", "default_shutup", R.drawable.default_shutup),
        Smiley(":funk:", "default_funk", R.drawable.default_funk),
        Smiley(":loveliness:", "default_loveliness", R.drawable.default_loveliness),
        Smiley(":(", "default_sad", R.drawable.default_sad),
        Smiley(":D", "default_biggrin", R.drawable.default_biggrin),
        Smiley(":cool:", "default_cool", R.drawable.default_cool),
        Smiley(":mad:", "default_mad", R.drawable.default_mad),
        Smiley(":o", "default_shocked", R.drawable.default_shocked),
        Smiley(":P", "default_tongue", R.drawable.default_tongue),
        Smiley(":lol:", "default_lol", R.drawable.default_lol),
        Smiley(":shy:", "default_shy", R.drawable.default_shy),
        Smiley(":sleepy:", "default_sleepy", R.drawable.default_sleepy),
    )

    private val monkeySet = listOf(
        Smiley("{:2_41:}", "coolmonkey_01", R.drawable.coolmonkey_01),
        Smiley("{:2_42:}", "coolmonkey_02", R.drawable.coolmonkey_02),
        Smiley("{:2_43:}", "coolmonkey_03", R.drawable.coolmonkey_03),
        Smiley("{:2_44:}", "coolmonkey_04", R.drawable.coolmonkey_04),
        Smiley("{:2_45:}", "coolmonkey_05", R.drawable.coolmonkey_05),
        Smiley("{:2_46:}", "coolmonkey_06", R.drawable.coolmonkey_06),
        Smiley("{:2_47:}", "coolmonkey_07", R.drawable.coolmonkey_07),
        Smiley("{:2_48:}", "coolmonkey_08", R.drawable.coolmonkey_08),
        Smiley("{:2_49:}", "coolmonkey_09", R.drawable.coolmonkey_09),
        Smiley("{:2_50:}", "coolmonkey_10", R.drawable.coolmonkey_10),
        Smiley("{:2_51:}", "coolmonkey_11", R.drawable.coolmonkey_11),
        Smiley("{:2_52:}", "coolmonkey_12", R.drawable.coolmonkey_12),
        Smiley("{:2_53:}", "coolmonkey_13", R.drawable.coolmonkey_13),
        Smiley("{:2_54:}", "coolmonkey_14", R.drawable.coolmonkey_14),
        Smiley("{:2_55:}", "coolmonkey_15", R.drawable.coolmonkey_15),
        Smiley("{:2_56:}", "coolmonkey_16", R.drawable.coolmonkey_16),
    )

    private val dumbSet = listOf(
        Smiley("{:3_57:}", "grapeman_01", R.drawable.grapeman_01),
        Smiley("{:3_58:}", "grapeman_02", R.drawable.grapeman_02),
        Smiley("{:3_59:}", "grapeman_03", R.drawable.grapeman_03),
        Smiley("{:3_60:}", "grapeman_04", R.drawable.grapeman_04),
        Smiley("{:3_61:}", "grapeman_05", R.drawable.grapeman_05),
        Smiley("{:3_62:}", "grapeman_06", R.drawable.grapeman_06),
        Smiley("{:3_63:}", "grapeman_07", R.drawable.grapeman_07),
        Smiley("{:3_64:}", "grapeman_08", R.drawable.grapeman_08),
        Smiley("{:3_65:}", "grapeman_09", R.drawable.grapeman_09),
        Smiley("{:3_66:}", "grapeman_10", R.drawable.grapeman_10),
        Smiley("{:3_67:}", "grapeman_11", R.drawable.grapeman_11),
        Smiley("{:3_68:}", "grapeman_12", R.drawable.grapeman_12),
        Smiley("{:3_69:}", "grapeman_13", R.drawable.grapeman_13),
        Smiley("{:3_70:}", "grapeman_14", R.drawable.grapeman_14),
        Smiley("{:3_71:}", "grapeman_15", R.drawable.grapeman_15),
        Smiley("{:3_72:}", "grapeman_16", R.drawable.grapeman_16),
        Smiley("{:3_73:}", "grapeman_17", R.drawable.grapeman_17),
        Smiley("{:3_74:}", "grapeman_18", R.drawable.grapeman_18),
        Smiley("{:3_75:}", "grapeman_19", R.drawable.grapeman_19),
        Smiley("{:3_76:}", "grapeman_20", R.drawable.grapeman_20),
        Smiley("{:3_77:}", "grapeman_21", R.drawable.grapeman_21),
        Smiley("{:3_78:}", "grapeman_22", R.drawable.grapeman_22),
        Smiley("{:3_79:}", "grapeman_23", R.drawable.grapeman_23),
        Smiley("{:3_80:}", "grapeman_24", R.drawable.grapeman_24),
    )

    /** The sets as the smiley panel shows them, a tab each. */
    val sets: List<List<Smiley>> = listOf(defaultSet, monkeySet, dumbSet)

    private val all = sets.flatten()
    private val byCode = all.associateBy { it.code }
    private val byName = all.associateBy { it.name }

    /** The characters codes start with: most of a text is none of them, and needs no look through all the codes. */
    private val firstChars = all.map { it.code[0] }.toSet()

    fun withCode(code: String): Smiley? = byCode[code]

    /** The smiley the forum draws with the picture [name] (see [Smiley.name]). */
    fun withName(name: String): Smiley? = byName[name]

    /** The smiley whose code [text] has at [index]. */
    fun at(text: CharSequence, index: Int): Smiley? =
        if (text.getOrNull(index) !in firstChars) null else all.firstOrNull { text.startsWith(it.code, index) }
}
