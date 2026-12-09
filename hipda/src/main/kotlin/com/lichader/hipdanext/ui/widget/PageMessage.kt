package com.lichader.hipdanext.ui.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R

/** A button of a [PageMessage]: its label, its icon if it has one, and what it does. */
class PageAction(val label: String, val icon: Int? = null, val onClick: () -> Unit)

/**
 * Why a page has nothing to show, in place of its content: an [icon] in a circle if there is one, a [title], the
 * [text] that says why, then the [primary] button and, under it, a [secondary] one in text.
 */
@Composable
fun PageMessage(
    title: String,
    text: String,
    primary: PageAction,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    secondary: PageAction? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Box(
                Modifier
                    .padding(bottom = 8.dp)
                    .size(72.dp)
                    .background(colors.surfaceContainerHigh, CircleShape),
                Alignment.Center,
            ) { Icon(painterResource(icon), contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(32.dp)) }
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        Button(
            onClick = primary.onClick,
            contentPadding = if (primary.icon != null) PaddingValues(start = 18.dp, end = 24.dp) else ButtonDefaults.ContentPadding,
            modifier = Modifier.padding(top = 12.dp),
        ) {
            primary.icon?.let {
                Icon(
                    painterResource(it),
                    contentDescription = null,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(20.dp),
                )
            }
            Text(primary.label)
        }
        secondary?.let { TextButton(onClick = it.onClick) { Text(it.label) } }
    }
}

/** 论坛暂时打不开: why the forum can't be opened, with 重试 and 清除网络缓存后重试. */
@Composable
fun ForumDownMessage(reason: String, onRetry: () -> Unit, onClearAndRetry: () -> Unit, modifier: Modifier = Modifier) {
    PageMessage(
        "论坛暂时打不开",
        reason,
        PageAction("重试", R.drawable.ic_refresh, onRetry),
        modifier,
        icon = R.drawable.ic_cloud_off,
        secondary = PageAction("清除网络缓存后重试", onClick = onClearAndRetry),
    )
}
