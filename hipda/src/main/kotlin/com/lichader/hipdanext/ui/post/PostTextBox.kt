package com.lichader.hipdanext.ui.post

import android.annotation.SuppressLint
import android.content.Context
import android.util.TypedValue
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.widget.AppCompatEditText
import com.lichader.hipdanext.ui.smiley.SmileySpans
import com.lichader.hipdanext.ui.theme.AppFont

/**
 * The post's text box, in the app's font. It draws the forum's smileys, 26sp high, and the uploaded images in the
 * text ([SmileySpans]), puts a smiley's code in ([input]) and deletes as the keyboard does ([backspace]). It tells
 * [onSelection] where the cursor goes. The smiley handling is ported from vanniktech/Emoji's `EmojiEditText`
 * (Apache 2.0).
 */
@SuppressLint("ViewConstructor")
internal class PostTextBox(context: Context) : AppCompatEditText(context) {

    var onSelection: ((Int) -> Unit)? = null

    private val smileySize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 26f, resources.displayMetrics).toInt()

    init {
        AppFont.typeface(context)?.let { typeface = it }
    }

    override fun onTextChanged(text: CharSequence?, start: Int, lengthBefore: Int, lengthAfter: Int) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter)
        // Also called while the box is being made, before this class has set its fields; its text is empty then.
        SmileySpans.update(context, getText() ?: return, smileySize)
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        // Also called while the box is being made, before this class has set its fields.
        onSelection?.invoke(selStart)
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
