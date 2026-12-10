package com.lichader.hipdanext.ui.post

import android.app.Application
import android.util.TypedValue
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.R
import com.lichader.hipdanext.ui.smiley.SmileySpan
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The post's text box: the smileys' codes drawn as pictures, the images' codes as 图片 N blocks, the text as it is sent. */
@RunWith(AndroidJUnit4::class)
class PostTextBoxTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val box = PostTextBox(context)

    /** The smileys drawn, as (where, picture). */
    private fun smileys() = box.text!!.let { text ->
        text.getSpans(0, text.length, SmileySpan::class.java).map { (text.getSpanStart(it) until text.getSpanEnd(it)) to it.picture }.sortedBy { it.first.first }
    }

    /** The image blocks drawn, as (where, number). */
    private fun blocks() = box.text!!.let { text ->
        text.getSpans(0, text.length, ImageBlockSpan::class.java).map { (text.getSpanStart(it) until text.getSpanEnd(it)) to it.number }.sortedBy { it.first.first }
    }

    private fun numbered(vararg numbers: Pair<String, Int>) = ImageBlockStyle(mapOf(*numbers), 0, 0)

    private val one = "[attachimg]9000001[/attachimg]"
    private val two = "[attachimg]9000002[/attachimg]"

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
    fun thePostsImagesAreDrawnAsNumberedBlocks() {
        val text = "看图\n$one\n$two\n[attachimg]9000003[/attachimg][img]https://x/1.jpg[/img]"
        box.setText(text)
        assertEquals("without numbers, the codes are text", emptyList<Any>(), blocks())

        box.images = numbered("9000001" to 1, "9000002" to 2)
        assertEquals(listOf(3 until 33 to 1, 34 until 64 to 2), blocks())
        assertEquals("the text stays as written", text, box.text.toString())

        // The numbers come later than the text, or the text later than the numbers: the same either way.
        box.setText(text)
        assertEquals(listOf(3 until 33 to 1, 34 until 64 to 2), blocks())
        box.images = numbered("9000002" to 1, "9000003" to 2)
        assertEquals(listOf(34 until 64 to 1, 65 until 95 to 2), blocks())
    }

    @Test
    fun backspaceDeletesAWholeBlock() {
        box.images = numbered("9000001" to 1)
        box.setText("看$one!")
        box.setSelection(31)
        box.backspace()
        assertEquals("看!", box.text.toString())
        assertEquals(1, box.selectionStart)
    }

    @Test
    fun anEditThatCutsIntoABlockTakesAllOfIt() {
        box.images = numbered("9000001" to 1, "9000002" to 2)
        // As a keyboard deletes: one character before the cursor, the block's last.
        box.setText("看$one!")
        box.text!!.delete(30, 31)
        assertEquals("看!", box.text.toString())
        assertEquals(emptyList<Any>(), blocks())

        // Its first.
        box.setText("看$one!")
        box.text!!.delete(1, 2)
        assertEquals("看!", box.text.toString())

        // A selection across the end of one block and the start of the next, typed over.
        box.setText("$one,$two")
        box.text!!.replace(20, 40, "好")
        assertEquals("好", box.text.toString())

        // A whole block, or text beside one, goes as it is.
        box.setText("看$one!")
        box.text!!.delete(1, 31)
        assertEquals("看!", box.text.toString())
        box.setText("看$one!")
        box.text!!.delete(31, 32)
        assertEquals("看$one", box.text.toString())
        assertEquals(listOf(1 until 31 to 1), blocks())
    }

    @Test
    fun theCursorStopsOnlyAtABlocksEnds() {
        box.images = numbered("9000001" to 1)
        box.setText("看$one!")
        box.setSelection(0)
        // Going right into it: on through it.
        box.setSelection(2)
        assertEquals(31, box.selectionStart)
        // Going left into it: back to its start.
        box.setSelection(30)
        assertEquals(1, box.selectionStart)
        // From anywhere after it, to its start; from anywhere before it, to its end.
        box.setSelection(32)
        box.setSelection(29)
        assertEquals(1, box.selectionStart)
        box.setSelection(5)
        assertEquals(31, box.selectionStart)

        // A selection takes in the whole block.
        box.setSelection(0, 10)
        assertEquals(0 to 31, box.selectionStart to box.selectionEnd)
        box.setSelection(20, 32)
        assertEquals(1 to 32, box.selectionStart to box.selectionEnd)

        // A code put in at the cursor shows as a block, the cursor after it.
        box.setText("看")
        box.setSelection(1)
        box.input(one)
        assertEquals(listOf(1 until 31 to 1), blocks())
        assertEquals(31, box.selectionStart)
    }
}
