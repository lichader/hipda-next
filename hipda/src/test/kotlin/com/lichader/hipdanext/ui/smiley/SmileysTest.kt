package com.lichader.hipdanext.ui.smiley

import android.app.Application
import android.util.TypedValue
import androidx.compose.ui.text.TextLinkStyles
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.R
import com.lichader.hipdanext.ui.conversation.messageText
import com.lichader.hipdanext.ui.thread.smileyRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The forum's smileys: their codes, the pictures a post's smiley addresses get, light and dark. */
@RunWith(AndroidJUnit4::class)
class SmileysTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val all = Smileys.sets.flatten()

    /** Where a post's text has the smiley: its picture on the forum. */
    private fun address(smiley: Smiley) = "https://www.4d4y.com/forum/images/smilies/" + smiley.name.replaceFirst('_', '/') + ".gif"

    /** The file Android takes for [picture] in the theme the test runs in. */
    private fun file(picture: Int) = TypedValue().also { context.resources.getValue(picture, it, true) }.string.toString()

    @Test
    fun theForumsThreeSetsAsItsEditorWritesThem() {
        assertEquals(listOf(21, 16, 24), Smileys.sets.map { it.size })
        assertEquals(
            listOf(
                ":)", ":sweat:", ":huffy:", ":cry:", ":titter:", ":handshake:", ":victory:", ":curse:", ":dizzy:", ":shutup:", ":funk:",
                ":loveliness:", ":(", ":D", ":cool:", ":mad:", ":o", ":P", ":lol:", ":shy:", ":sleepy:",
            ),
            Smileys.sets[0].map { it.code },
        )
        assertEquals((41..56).map { "{:2_$it:}" }, Smileys.sets[1].map { it.code })
        assertEquals((57..80).map { "{:3_$it:}" }, Smileys.sets[2].map { it.code })
        assertEquals((1..16).map { "coolmonkey_%02d".format(it) }, Smileys.sets[1].map { it.name })
        assertEquals((1..24).map { "grapeman_%02d".format(it) }, Smileys.sets[2].map { it.name })
        assertEquals(R.drawable.default_sad, Smileys.withCode(":(")?.picture)
        assertNull(Smileys.withCode(":"))
    }

    @Test
    fun aTextHasAtMostOneSmileyAtAPlace() {
        for (a in all) for (b in all) assertTrue("${a.code} starts ${b.code}", a === b || !b.code.startsWith(a.code))
        val text = "看:sweat:{:2_41:}:swea{:3_80:}"
        assertEquals(":sweat:", Smileys.at(text, 1)?.code)
        assertEquals("{:2_41:}", Smileys.at(text, 8)?.code)
        assertNull(Smileys.at(text, 16))
        assertEquals("{:3_80:}", Smileys.at(text, 21)?.code)
    }

    @Test
    fun aPostsSmileyIsTheAppsPicture() {
        for (smiley in all) assertEquals(smiley.code, smiley.picture, smileyRes(address(smiley)))
        assertEquals(0, smileyRes("https://www.4d4y.com/forum/images/smilies/default/unknown.gif"))
        assertEquals(0, smileyRes("https://example.invalid/smile.gif"))
    }

    @Test
    fun aMessagesSmileyIsTheAppsPictureInTheLine() {
        val src = address(Smileys.withCode("{:2_41:}")!!)
        val words = messageText("好<img src=\"$src\" border=\"0\"><img src=\"https://example.invalid/a.jpg\">", TextLinkStyles()) {}
        assertEquals(setOf(src), words.smileys.keys)
        assertEquals("好[表情][图片]", words.text.text)
    }

    @Test
    fun theLightThemeHasTheLightPictures() {
        for (smiley in all) {
            val file = file(smiley.picture)
            assertTrue(file, file.endsWith("/${smiley.name}.png") && "night" !in file)
        }
    }

    @Test
    @Config(qualifiers = "night")
    fun theDarkThemeHasTheDarkMonkeysAndDumbMen() {
        for (smiley in Smileys.sets[0]) assertFalse("one picture for both themes: ${file(smiley.picture)}", "night" in file(smiley.picture))
        for (smiley in Smileys.sets[1] + Smileys.sets[2]) {
            val file = file(smiley.picture)
            assertTrue(file, file.endsWith("/${smiley.name}.png") && "night" in file)
        }
    }
}
