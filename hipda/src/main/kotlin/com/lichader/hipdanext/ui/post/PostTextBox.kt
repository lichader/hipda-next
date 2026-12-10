package com.lichader.hipdanext.ui.post

import android.annotation.SuppressLint
import android.content.Context
import android.text.Editable
import android.text.Spannable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.widget.AppCompatEditText
import com.lichader.hipdanext.ui.smiley.SmileySpans
import com.lichader.hipdanext.ui.theme.AppFont

/**
 * The post's text box, in the app's font. It draws the forum's smileys, 26sp high ([SmileySpans]), and the post's
 * images as 图片 N blocks ([images]), puts a smiley's code in ([input]) and deletes as the keyboard does
 * ([backspace]). It tells [onSelection] where the cursor goes. The smiley handling is ported from vanniktech/Emoji's
 * `EmojiEditText` (Apache 2.0).
 *
 * An image's block is its code underneath, and the box keeps it whole: the cursor stops only at its ends, and an
 * edit that takes away part of it takes away the rest.
 */
@SuppressLint("ViewConstructor")
internal class PostTextBox(context: Context) : AppCompatEditText(context) {

    var onSelection: ((Int) -> Unit)? = null

    /** How the post's images show in the text; without it, their codes are text. */
    var images: ImageBlockStyle? = null
        set(value) {
            if (field == value) return
            field = value
            getText()?.let(::drawImages)
        }

    private val smileySize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 26f, resources.displayMetrics).toInt()

    /** How deep the edits being made go; the cursor is put right once they are done. */
    private var editing = 0

    /** What an edit left of the blocks it cut into, as ranges of the edited text: taken away once it is done. */
    private val leftovers = ArrayList<IntRange>()

    /** Where the cursor was, so that one moved into a block goes on through it the same way. */
    private var lastCursor = -1

    init {
        AppFont.typeface(context)?.let { typeface = it }
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) {
                editing++
                if (count == 0 || text !is Spannable) return
                val end = start + count
                for (block in text.getSpans(start, end, ImageBlockSpan::class.java)) {
                    val blockStart = text.getSpanStart(block)
                    val blockEnd = text.getSpanEnd(block)
                    if (end <= blockStart || start >= blockEnd || (start <= blockStart && end >= blockEnd)) continue
                    if (blockStart < start) leftovers += blockStart until start
                    if (end < blockEnd) leftovers += (start + after).let { it until it + blockEnd - end }
                }
            }

            override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(text: Editable) {
                // Later ranges first, so that the earlier ones stay where they are.
                val cut = leftovers.sortedByDescending { it.first }
                leftovers.clear()
                cut.forEach { text.delete(it.first, it.last + 1) }
                if (--editing == 0) keepBlocksWhole()
            }
        })
    }

    override fun onTextChanged(text: CharSequence?, start: Int, lengthBefore: Int, lengthAfter: Int) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter)
        // Also called while the box is being made, before this class has set its fields; its text is empty then.
        val editable = getText() ?: return
        SmileySpans.update(context, editable, smileySize)
        drawImages(editable)
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        // Also called while the box is being made, before this class has set its fields; there are no blocks then.
        // While the text changes, the cursor is put right once it is done.
        if (editing == 0 && keepBlocksWhole()) return
        onSelection?.invoke(selStart)
        lastCursor = selEnd
    }

    /** Draws the codes of the post's images as blocks, after taking away those drawn before. */
    private fun drawImages(text: Spannable) {
        text.getSpans(0, text.length, ImageBlockSpan::class.java).forEach(text::removeSpan)
        val style = images ?: return
        for ((range, id) in imageCodes(text)) {
            val number = style.numbers[id] ?: continue
            text.setSpan(ImageBlockSpan(context, number, style.container, style.content), range.first, range.last + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    /**
     * Moves a cursor inside a block to one of its ends: on the way it was going, or else the nearer one. A selection
     * takes in the whole block. Whether it moved, which tells [onSelectionChanged] again.
     */
    private fun keepBlocksWhole(): Boolean {
        val text = getText() ?: return false
        val start = selectionStart
        val end = selectionEnd
        if (start < 0) return false
        fun block(at: Int) = text.getSpans(at, at, ImageBlockSpan::class.java)
            .map { text.getSpanStart(it) to text.getSpanEnd(it) }
            .firstOrNull { (from, to) -> at in from + 1 until to }
        if (start == end) {
            val (from, to) = block(start) ?: return false
            val moved = when {
                lastCursor in 0..from -> to
                lastCursor >= to -> from
                start - from <= to - start -> from
                else -> to
            }
            setSelection(moved)
            return true
        }
        val from = minOf(start, end)
        val to = maxOf(start, end)
        val newFrom = block(from)?.first ?: from
        val newTo = block(to)?.second ?: to
        if (newFrom == from && newTo == to) return false
        if (start <= end) setSelection(newFrom, newTo) else setSelection(newTo, newFrom)
        return true
    }

    /** Puts [code] in place of the selection, or at the end without one. */
    fun input(code: String) {
        val start = selectionStart
        val end = selectionEnd
        if (start < 0) append(code) else getText()?.replace(minOf(start, end), maxOf(start, end), code)
    }

    /** Deletes as the keyboard's delete key does. */
    fun backspace() {
        dispatchKeyEvent(
            KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL, 0, 0, 0, 0, KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE),
        )
    }

    private val keyboard get() = context.getSystemService(InputMethodManager::class.java)

    fun showKeyboard() {
        requestFocus()
        keyboard?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
    }

    fun hideKeyboard() {
        keyboard?.hideSoftInputFromWindow(windowToken, 0)
    }
}
