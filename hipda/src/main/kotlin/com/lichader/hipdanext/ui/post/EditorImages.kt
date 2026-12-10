package com.lichader.hipdanext.ui.post

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.ui.EditorImage
import com.lichader.hipdanext.ui.EditorState
import com.lichader.hipdanext.ui.FailedImage
import com.lichader.hipdanext.ui.main.ConnectedButtons

private val THUMBNAIL_SIZE = 88.dp
/**
 * The images uploaded while writing, which a tap puts in the text again; those whose upload failed, which a tap
 * uploads again; and how the upload is going.
 */
@Composable
internal fun Images(state: EditorState, onInsert: (String) -> Unit, onRetry: (Uri) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp),
    ) {
        state.upload?.let { (current, total) ->
            Column(Modifier.padding(end = 12.dp)) {
                Text("正在上传... ($current/$total)", style = MaterialTheme.typography.labelMedium)
                LinearProgressIndicator(Modifier.width(96.dp).padding(top = 4.dp))
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.images, key = EditorImage::id) { image -> Thumbnail(image, state.imageNumbers[image.id]) { onInsert(image.id) } }
            items(state.failedImages, key = { it.uri }) { image ->
                FailedThumbnail(image, enabled = state.upload == null) { onRetry(image.uri) }
            }
        }
    }
}

/** An image whose upload failed, covered in the error colour: a tap uploads it again. */
@Composable
private fun FailedThumbnail(image: FailedImage, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(THUMBNAIL_SIZE)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceContainerHighest)
            .clickable(enabled = enabled, onClickLabel = "重试", role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "图片上传失败，点一下重试" },
        contentAlignment = Alignment.Center,
    ) {
        val thumb = image.thumb
        if (thumb != null && !thumb.isRecycled) {
            Image(thumb.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            modifier = Modifier
                .fillMaxSize()
                .background(colors.error.copy(alpha = 0.78f)),
        ) {
            Icon(painterResource(R.drawable.ic_refresh), contentDescription = null, tint = colors.onError)
            Text("失败 · 重试", style = MaterialTheme.typography.labelMedium, color = colors.onError, maxLines = 1)
        }
    }
}

/** 压缩 or 原图 for the images added from now on, and what each means. */
@Composable
internal fun ImageSize(original: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        ConnectedButtons(listOf("压缩", "原图"), if (original) 1 else 0, modifier = Modifier) { onChange(it == 1) }
        Text(
            "压缩后上传更快、更省流量；原图超过论坛的大小限制时仍会压缩",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

/** An uploaded image, captioned 图片 [number] as its block in the text is: a tap puts it in the text again. */
@Composable
private fun Thumbnail(image: EditorImage, number: Int?, onClick: () -> Unit) {
    val name = number?.let { "图片 $it" }
    Box(
        Modifier
            .size(THUMBNAIL_SIZE)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClickLabel = "插入", role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name ?: "图片" },
        contentAlignment = Alignment.Center,
    ) {
        val thumb = image.thumb
        if (thumb != null && !thumb.isRecycled) {
            Image(thumb.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(painterResource(R.drawable.ic_add_photo), contentDescription = null)
        }
        if (name != null) {
            Text(
                name,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ThumbnailCaption)
                    .heightIn(min = 20.dp)
                    .wrapContentHeight()
                    .padding(horizontal = 8.dp)
                    .clearAndSetSemantics {},
            )
        }
    }
}

/** Behind a thumbnail's caption, which shows on any picture. */
private val ThumbnailCaption = Color(0x99171C1F)
