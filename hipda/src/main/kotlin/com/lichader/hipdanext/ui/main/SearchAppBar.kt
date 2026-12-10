package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R

/**
 * A search field shaped bar, with the forums button, or [leading] instead, and [field], and the account beside it.
 * With [onClick], as on 论坛, the whole bar is a tap target that opens search in the forum.
 */
@Composable
internal fun SearchAppBar(
    state: MainScreenState,
    onMenu: () -> Unit,
    onAction: (MainAction) -> Unit,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    field: @Composable RowScope.() -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .statusBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp)
            .fillMaxWidth()
            .height(56.dp),
    ) {
        val shape = MaterialTheme.shapes.extraLarge
        val color = MaterialTheme.colorScheme.surfaceContainerLowest
        val pill = Modifier
            .weight(1f)
            .fillMaxHeight()
        val content = @Composable {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                if (leading != null) {
                    leading()
                } else {
                    IconButton(onClick = onMenu) {
                        Icon(painterResource(R.drawable.ic_menu), contentDescription = "论坛列表")
                    }
                }
                field()
            }
        }
        if (onClick != null) {
            Surface(onClick = onClick, shape = shape, color = color, modifier = pill, content = content)
        } else {
            Surface(shape = shape, color = color, modifier = pill, content = content)
        }
        AccountButton(state.account, state.savedAccounts, state.avatars, onAction)
    }
}

/**
 * A text field that filters the page as the user types, or with [onSubmit] sends a search with the keyboard's search
 * key, showing [placeholder] until they type, and a button that clears it. Tapping anywhere on it brings up the
 * keyboard; a [focused] one has it up from the start.
 */
@Composable
internal fun RowScope.SearchField(
    query: String,
    onQuery: (String) -> Unit,
    placeholder: String,
    onSubmit: (() -> Unit)? = null,
    focused: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    if (focused) LaunchedEffect(Unit) { requester.requestFocus() }
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // A filter works as the user types, so there the keyboard's search key only puts the keyboard away.
        keyboardActions = KeyboardActions(onSearch = {
            onSubmit?.invoke()
            focus.clearFocus()
        }),
        decorationBox = { field ->
            Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, maxLines = 1)
                }
                field()
            }
        },
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .focusRequester(requester)
            .padding(start = 4.dp, end = if (query.isEmpty()) 12.dp else 0.dp),
    )
    if (query.isNotEmpty()) {
        IconButton(onClick = { onQuery("") }) {
            Icon(painterResource(R.drawable.ic_action_cancel), contentDescription = "清除搜索")
        }
    }
}
