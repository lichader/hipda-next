package com.lichader.hipdanext.ui.post

import android.content.res.Configuration
import android.util.TypedValue
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.doAfterTextChanged
import com.lichader.hipdanext.R
import com.lichader.hipdanext.ui.EditorState
import com.lichader.hipdanext.ui.PostViewModel
import kotlinx.coroutines.flow.Flow

/**
 * What the full editor, the quick-reply bar and a private message conversation write in: a [PostTextBox] ([box]),
 * and the forum's smileys, which take the keyboard's place as in chat apps ([panel]). Made by [rememberSmileyInput];
 * the box shows in [SmileyTextBox], the smileys or the keyboard's room in [SmileysOrKeyboard], and [SmileyToggle]
 * goes from one to the other.
 */
@Stable
internal class SmileyInput(
    val box: PostTextBox,
    panel: MutableState<Boolean>,
    private val portraitKeyboard: MutableIntState,
    private val landscapeKeyboard: MutableIntState,
) {
    /** Whether the smileys show, in the keyboard's place. */
    var panel by panel

    /** Whether the box has nothing in it but white space. */
    var blank by mutableStateOf(box.text.isNullOrBlank())
        internal set

    /** How high the keyboard was last seen in the [landscape] or portrait orientation, in pixels; 0 if not yet. */
    internal fun keyboardHeight(landscape: Boolean): Int = (if (landscape) landscapeKeyboard else portraitKeyboard).intValue

    /**
     * Takes the keyboard's height in the [landscape] or portrait orientation from its [bottoms], the window's bottom
     * insets as it opens and closes: the tallest it gets each time it opens, so not a height on its way up or down, and
     * a smaller keyboard counts the next time it opens.
     */
    internal suspend fun measureKeyboard(landscape: Boolean, bottoms: Flow<Int>) {
        val height = if (landscape) landscapeKeyboard else portraitKeyboard
        var tallest = 0
        bottoms.collect { bottom ->
            tallest = if (bottom == 0) 0 else maxOf(tallest, bottom)
            if (tallest > 0) height.intValue = tallest
        }
    }

    /** The smileys in the keyboard's place, or the keyboard back in theirs. */
    fun toggle() {
        if (panel) {
            panel = false
            box.showKeyboard()
        } else {
            box.requestFocus()
            box.hideKeyboard()
            panel = true
        }
    }
}

/**
 * A text box that starts with [text], in the post text size [textSize], and its smileys. [onText] hears of each change
 * of the text, [onCursor] where the cursor goes and [onFocusLost] when the box loses the focus; the latest of each is
 * called. [configure] sets the box up for the screen it is on. Tapping the text brings the keyboard back in the
 * smileys' place. Whether the smileys show, and the keyboard's height, are kept over a configuration change.
 */
@Composable
internal fun rememberSmileyInput(
    text: String,
    textSize: Int,
    onText: (String) -> Unit,
    onCursor: ((Int) -> Unit)? = null,
    onFocusLost: (() -> Unit)? = null,
    configure: PostTextBox.() -> Unit = {},
): SmileyInput {
    val context = LocalContext.current
    val textChanged by rememberUpdatedState(onText)
    val cursorMoved by rememberUpdatedState(onCursor)
    val focusLost by rememberUpdatedState(onFocusLost)
    val panel = rememberSaveable { mutableStateOf(false) }
    val portraitKeyboard = rememberSaveable { mutableIntStateOf(0) }
    val landscapeKeyboard = rememberSaveable { mutableIntStateOf(0) }
    return remember {
        val box = PostTextBox(context).apply {
            background = null
            inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize.toFloat())
            configure()
            setText(text)
            // What was written goes on at its end, as after a rotation, instead of before it.
            setSelection(length())
        }
        SmileyInput(box, panel, portraitKeyboard, landscapeKeyboard).also { input ->
            box.doAfterTextChanged {
                textChanged(it.toString())
                input.blank = it.isNullOrBlank()
            }
            box.onSelection = { cursorMoved?.invoke(it) }
            box.setOnClickListener { input.panel = false }
            box.setOnFocusChangeListener { _, focused -> if (!focused) focusLost?.invoke() }
        }
    }
}

/**
 * The [SmileyInput] of [viewModel]'s post, whose [state] it shows: the box writes the post's text and cursor, follows
 * the text where the editor changes it (or when the post itself changes), and draws the post's images as 图片 N
 * blocks. A private message never has them.
 */
@Composable
internal fun rememberPostInput(
    viewModel: PostViewModel,
    state: EditorState,
    textSize: Int,
    onFocusLost: (() -> Unit)? = null,
    configure: PostTextBox.() -> Unit = {},
): SmileyInput {
    val input = rememberSmileyInput(viewModel.content, textSize, viewModel::setContent, viewModel::setCursor, onFocusLost, configure)
    val box = input.box
    val colors = MaterialTheme.colorScheme
    val imageBlocks = ImageBlockStyle(state.imageNumbers, colors.secondaryContainer.toArgb(), colors.onSecondaryContainer.toArgb())
    SideEffect { box.images = imageBlocks }
    LaunchedEffect(viewModel, state.textVersion) {
        if (box.text.toString() != viewModel.content) box.setText(viewModel.content)
        val cursor = viewModel.cursor
        box.setSelection(if (cursor in 0..box.length()) cursor else box.length())
    }
    return input
}

/** [input]'s text box, in the theme's text colours, showing [hint] while it is empty. */
@Composable
internal fun SmileyTextBox(input: SmileyInput, hint: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val textColor = colors.onSurface.toArgb()
    val hintColor = colors.onSurfaceVariant.toArgb()
    AndroidView(
        factory = { input.box },
        modifier = modifier,
        update = { box ->
            box.setTextColor(textColor)
            box.setHintTextColor(hintColor)
            if (box.hint?.toString() != hint) box.hint = hint
        },
    )
}

/** Smileys, or the keyboard while they show. */
@Composable
internal fun SmileyToggle(input: SmileyInput) {
    IconButton(onClick = input::toggle) {
        Icon(
            painterResource(if (input.panel) R.drawable.ic_keyboard else R.drawable.ic_mood),
            contentDescription = if (input.panel) "键盘" else "表情",
        )
    }
}

/**
 * Under the text: the smileys, tagged [tag], as high as the keyboard was in this orientation, or the room the keyboard
 * takes. With [fill], the smileys take the rest of the column instead. Back closes the smileys first.
 */
@Composable
internal fun ColumnScope.SmileysOrKeyboard(input: SmileyInput, tag: String, fill: Boolean = false) {
    val density = LocalDensity.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val window = LocalWindowInfo.current.containerSize
    val ime = WindowInsets.ime
    // Read outside composition, so the screen isn't composed again each frame the keyboard moves.
    LaunchedEffect(input, landscape, density) { input.measureKeyboard(landscape, snapshotFlow { ime.getBottom(density) }) }
    BackHandler(enabled = input.panel) { input.panel = false }

    if (input.panel) {
        val keyboard = input.keyboardHeight(landscape)
        // Before the keyboard has opened in this orientation, the usual keyboard's height, but no more than half the
        // window.
        val height = with(density) {
            when {
                keyboard > 0 -> keyboard.toDp()
                window.height > 0 -> minOf(280.dp, (window.height / 2).toDp())
                else -> 280.dp
            }
        }
        EmojiPanel(
            onSmiley = input.box::input,
            onBackspace = input.box::backspace,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fill) Modifier.weight(1f) else Modifier.height(height))
                .testTag(tag),
        )
    } else {
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime.union(WindowInsets.navigationBars)))
    }
}
