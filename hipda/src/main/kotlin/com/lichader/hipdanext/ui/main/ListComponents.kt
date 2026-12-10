package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.lichader.hipdanext.R
import com.lichader.hipdanext.glide.AvatarModel
import com.lichader.hipdanext.ui.SizedImage
import com.lichader.hipdanext.ui.theme.avatarColors

/**
 * Choices as a connected button group: one at a time, the chosen one, [selected], round and filled. It scrolls
 * sideways when they don't fit, or with [fill] shares the width equally.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConnectedButtons(
    labels: List<String>,
    selected: Int,
    fill: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onSelect: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .then(if (fill) Modifier else Modifier.horizontalScroll(rememberScrollState()))
            .selectableGroup()
            .padding(top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        labels.forEachIndexed { index, label ->
            val checked = index == selected
            ToggleButton(
                checked = checked,
                onCheckedChange = { if (!checked) onSelect(index) },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    labels.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.colors(
                    containerColor = colors.surfaceContainerLowest,
                    contentColor = colors.onSurfaceVariant,
                    checkedContainerColor = colors.primary,
                    checkedContentColor = colors.onPrimary,
                ),
                modifier = Modifier
                    .then(if (fill) Modifier.weight(1f) else Modifier)
                    .semantics { role = Role.RadioButton },
            ) {
                if (checked) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                }
                Text(label, style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1)
            }
        }
    }
}

/**
 * A segmented list of [items] under [label], if it has one, each drawn by [row] in the shape it is given: rows 2 dp
 * apart, 24 dp corners at its ends and 6 dp between rows. Items without a unique [key] go by their place.
 */
internal fun <T> LazyListScope.segment(
    label: String?,
    items: List<T>,
    key: ((T) -> Any)?,
    row: @Composable (item: T, shape: Shape, modifier: Modifier) -> Unit,
    labelAction: @Composable () -> Unit = {},
) {
    if (label != null) {
        item(key = "label-$label") {
            // The label's action follows it on the left, clear of the FAB at the bottom right.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                )
                labelAction()
            }
        }
    }
    itemsIndexed(items, key = key?.let { k -> { _: Int, item: T -> k(item) } }) { index, item ->
        val top = if (index == 0) 24.dp else 6.dp
        val bottom = if (index == items.lastIndex) 24.dp else 6.dp
        row(
            item,
            RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
            Modifier.padding(bottom = if (index == items.lastIndex) 0.dp else 2.dp),
        )
    }
}
/**
 * A row in the thread list's style: an avatar, who and when, a title, then [details]. A row without an [author], such
 * as a system notice, has no avatar; one without a title, such as a conversation whose last message the forum leaves
 * out, has no line for it. A [marker], such as an icon, follows who and when. An [unread] row has a bold title and a
 * dot, which a screen reader reads as [unread]. A [visited] row is a shade darker, between the unvisited rows and the
 * page; a [selected] one, such as the thread open beside the list, is in the secondary container colour.
 */
@Composable
internal fun CardRow(
    uid: String,
    author: String?,
    time: String,
    title: String,
    shape: Shape,
    avatars: AvatarSource?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    longClickLabel: String?,
    modifier: Modifier = Modifier,
    titleColor: Color? = null,
    unread: String? = null,
    visited: Boolean = false,
    selected: Boolean = false,
    marker: (@Composable () -> Unit)? = null,
    details: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = shape,
        color = when {
            selected -> colors.secondaryContainer
            visited -> colors.surfaceContainerLow
            else -> colors.surfaceContainerLowest
        },
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = longClickLabel)
            // The shade alone doesn't reach screen readers.
            .semantics {
                if (visited) stateDescription = "已浏览"
                if (selected) this.selected = true
            },
    ) {
        // A row of who and when alone, as a conversation whose last message the forum leaves out, sits level with the
        // avatar.
        val oneLine = title.isBlank() && details == null
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = if (oneLine) Alignment.CenterVertically else Alignment.Top,
        ) {
            if (author != null) Avatar(uid, author, 40.dp, avatars)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (author != null) {
                        Text(
                            author,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = colors.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (time.isNotEmpty()) Text(time, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    marker?.invoke()
                    if (unread != null) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(colors.primary, CircleShape)
                                .semantics { contentDescription = unread },
                        )
                    }
                }
                if (title.isNotBlank()) {
                    Text(
                        title,
                        style = if (unread != null) MaterialTheme.typography.bodyLargeEmphasized else MaterialTheme.typography.bodyLarge,
                        color = titleColor ?: colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (details != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 4.dp),
                        content = details,
                    )
                }
            }
        }
    }
}

@Composable
internal fun Tag(
    text: String,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Box(
        Modifier
            .height(20.dp)
            .background(container, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp),
        Alignment.Center,
    ) {
        Text(
            text,
            color = content,
            fontSize = 11.sp,
            fontWeight = FontWeight(650),
            maxLines = 1,
        )
    }
}
/**
 * A user's avatar picture, in a circle. Their initial shows while it loads, when they have none, and when [avatars]
 * is null.
 */
@Composable
internal fun Avatar(
    uid: String,
    name: String,
    size: Dp,
    avatars: AvatarSource?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val url = avatars?.url(uid)
    Box(
        modifier
            .size(size)
            .clip(CircleShape),
    ) {
        LetterAvatar(uid, name, size, contentDescription)
        if (url != null && !LocalInspectionMode.current) {
            // Asked for at the circle's own size. Cropped to the circle, its shorter side fills it, so it is decoded
            // no smaller than that and never larger than it is. The app's avatar loader keeps its own file cache. A
            // user without an avatar fails the load instead of getting the default picture, and no error picture is
            // set: the initial underneath shows instead.
            val pixels = with(LocalDensity.current) { size.roundToPx() }
            SizedImage(
                AvatarModel(url, false),
                IntSize(pixels, pixels),
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
                request = { diskCacheStrategy(DiskCacheStrategy.NONE).downsample(DownsampleStrategy.AT_LEAST) },
            )
        }
    }
}

/** A user's initial in a circle, in colours that come from their user ID. */
@Composable
internal fun LetterAvatar(uid: String, name: String, size: Dp, contentDescription: String? = null) {
    val colors = avatarColors(uid)
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.container)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
        Alignment.Center,
    ) {
        Text(
            initial(name),
            color = colors.content,
            fontSize = (size.value * 0.4f).sp,
            fontWeight = FontWeight(600),
        )
    }
}

/** The first character of [name], whole even when it is outside the Basic Multilingual Plane. */
internal fun initial(name: String): String =
    if (name.isEmpty()) "" else name.substring(0, name.offsetByCodePoints(0, 1)).uppercase()
