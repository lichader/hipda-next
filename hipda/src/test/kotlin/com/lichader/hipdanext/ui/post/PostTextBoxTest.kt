package com.lichader.hipdanext.ui.post

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.text.style.ImageSpan
import android.util.TypedValue
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.R
import com.lichader.hipdanext.ui.smiley.SmileySpan
import com.lichader.hipdanext.ui.smiley.SmileySpans
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The post's text box: the smileys' codes and the uploaded images' codes drawn as pictures, the text as it is sent. */
@RunWith(AndroidJUnit4::class)
class PostTextBoxTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val box = PostTextBox(context)

    @After
    fun tearDown() {
        SmileySpans.recycleThumbnails()
    }

    /** The smileys drawn, as (where, picture). */
    private fun smileys() = box.text!!.let { text ->
        text.getSpans(0, text.length, SmileySpan::class.java).map { (text.getSpanStart(it) until text.getSpanEnd(it)) to it.picture }.sortedBy { it.first.first }
    }

    /** The thumbnails drawn, as (where, image). */
    private fun thumbnails() = box.text!!.let { text ->
        text.getSpans(0, text.length, ImageSpan::class.java).map { (text.getSpanStart(it) until text.getSpanEnd(it)) to (it.drawable as BitmapDrawable).bitmap }
    }

    @Test
    fun theSmileysCodesAreDrawnAsTheirPictures() {
        box.setText("好:sweat:{:2_41:}:swea{:3_80:}:)")
        assertEquals(
            listOf(1 until 8 to R.drawable.default_sweat, 8 until 16 to R.drawable.coolmonkey_01, 21 until 29 to R.drawable.grapeman_24, 29 until 31 to R.drawable.default_smile),
            smileys(),
        )
        assertEquals("the text stays as written", "好:sweat:{:2_41:}:swea{:3_80:}:)", box.text.toString())
        // 26sp high.
        val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 26f, context.resources.displayMetrics).toInt()
        val drawable = box.text!!.getSpans(0, box.length(), SmileySpan::class.java).first().drawable
        assertEquals(size, drawable.bounds.width())
        assertEquals(size, drawable.bounds.height())
    }

    @Test
    fun aSmileyGoesInAtTheCursorAsItsCode() {
        box.setText("你好")
        box.setSelection(1)
        box.input("{:2_41:}")
        assertEquals("你{:2_41:}好", box.text.toString())
        assertEquals(9, box.selectionStart)
        assertEquals(listOf(1 until 9 to R.drawable.coolmonkey_01), smileys())

        // In place of a selection.
        box.setSelection(0, 1)
        box.input(":)")
        assertEquals(":){:2_41:}好", box.text.toString())
        assertEquals(listOf(0 until 2 to R.drawable.default_smile, 2 until 10 to R.drawable.coolmonkey_01), smileys())
    }

    @Test
    fun backspaceDeletesAWholeSmileyAndACutCodeIsText() {
        box.setText("好:)")
        box.setSelection(3)
        box.backspace()
        assertEquals("好", box.text.toString())
        box.backspace()
        assertEquals("", box.text.toString())

        box.setText("{:2_41:}好")
        box.text!!.delete(6, 7)
        assertEquals("{:2_41}好", box.text.toString())
        assertEquals(emptyList<Any>(), smileys())
    }

    @Test
    fun anUploadedImageIsDrawnAsItsThumbnail() {
        val thumb = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        SmileySpans.addThumbnail("9000001", thumb)
        val text = "看图\n[attachimg]9000001[/attachimg]\n[attachimg]9000002[/attachimg]\n"
        box.setText(text)
        assertEquals(listOf(3 until 33 to thumb), thumbnails())
        assertEquals("the text stays as written", text, box.text.toString())

        // The editor closed: the thumbnails are freed, and the codes are text again.
        SmileySpans.recycleThumbnails()
        assertTrue(thumb.isRecycled)
        box.setText(text)
        assertEquals(emptyList<Any>(), thumbnails())
    }

    @Test
    fun anImageWithoutAThumbnailIsText() {
        SmileySpans.addThumbnail("9000003", null)
        box.setText("[attachimg]9000003[/attachimg]")
        assertEquals(emptyList<Any>(), thumbnails())
        SmileySpans.addThumbnail("9000001", Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888))
        box.setText("[attachimg][attachimg]9000001[/attachimg]")
        assertEquals(11 until 41, thumbnails().single().first)
    }
}
