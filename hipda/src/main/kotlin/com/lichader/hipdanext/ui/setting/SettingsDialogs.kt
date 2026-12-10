package com.lichader.hipdanext.ui.setting

import android.app.Activity
import android.net.Uri
import android.view.View
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.documentfile.provider.DocumentFile
import com.lichader.hipdanext.R
import com.lichader.hipdanext.data.update.UpdateCheck
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.util.Calendar
import java.util.Locale

// The settings' dialogs, and importing a font.

/** The settings' dialogs that open from a row, kept through a rotation. */
enum class SettingsDialog { Forums, SilentBegin, SilentEnd }

/**
 * 版面选择: the forums shown in the drawer, ticked and in order; a long press drags a forum to its place. At least one
 * must be ticked.
 */
@Composable
internal fun ForumsDialog(selected: List<Int>, onSave: (List<Int>) -> Unit, onDismiss: () -> Unit) {
    val known = selected.filter { HiUtils.getForumByFid(it) != null }
    // Always ArrayLists, which a rotation keeps.
    var order by rememberSaveable { mutableStateOf<List<Int>>(ArrayList(known + HiUtils.FORUMS.map { it.id }.filter { it !in known })) }
    var ticked by rememberSaveable { mutableStateOf<List<Int>>(ArrayList(known)) }
    val list = rememberLazyListState()
    var dragged by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    fun move(from: Int, to: Int) {
        // The list keeps its place by position, not by the first row's forum, so a row moved to the top shows.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        order = ArrayList(order).apply { add(to, removeAt(from)) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("版面选择") },
        text = {
            Column {
                LazyColumn(state = list, modifier = Modifier.weight(1f, fill = false)) {
                    items(order, key = { it }) { fid ->
                        val name = HiUtils.getForumByFid(fid)?.name.orEmpty()
                        val index = order.indexOf(fid)
                        val on = fid in ticked
                        val dragging = fid == dragged
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            // The same modifiers while dragged, so the drag goes on: the row follows the finger.
                            modifier = Modifier
                                .animateItem(placementSpec = if (dragging) null else ROW_PLACEMENT)
                                .zIndex(if (dragging) 1f else 0f)
                                .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
                                .fillMaxWidth()
                                .height(48.dp)
                                // Moves the row under the finger past the rows it is dragged over.
                                .pointerInput(fid) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            dragged = fid
                                            dragOffset = 0f
                                        },
                                        onDragEnd = { dragged = null },
                                        onDragCancel = { dragged = null },
                                    ) { change, amount ->
                                        change.consume()
                                        dragOffset += amount.y
                                        // The rows are all as high as this one.
                                        val height = size.height
                                        var at = order.indexOf(fid)
                                        while (dragOffset < -height / 2f && at > 0) {
                                            move(at, at - 1)
                                            at--
                                            dragOffset += height
                                        }
                                        while (dragOffset > height / 2f && at < order.size - 1) {
                                            move(at, at + 1)
                                            at++
                                            dragOffset -= height
                                        }
                                        // Near the list's edge, the list scrolls on under the row.
                                        val row = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == fid } ?: return@detectDragGesturesAfterLongPress
                                        val top = row.offset + dragOffset
                                        val scroll = when {
                                            top < list.layoutInfo.viewportStartOffset -> top - list.layoutInfo.viewportStartOffset
                                            top + row.size > list.layoutInfo.viewportEndOffset -> top + row.size - list.layoutInfo.viewportEndOffset
                                            else -> 0f
                                        }
                                        if (scroll != 0f) dragOffset += list.dispatchRawDelta(scroll)
                                    }
                                }
                                .toggleable(value = on, role = Role.Checkbox) {
                                    ticked = if (it) ArrayList(ticked + fid) else ArrayList(ticked - fid)
                                }
                                .semantics {
                                    customActions = listOfNotNull(
                                        CustomAccessibilityAction("上移") { move(index, index - 1); true }.takeIf { index > 0 },
                                        CustomAccessibilityAction("下移") { move(index, index + 1); true }.takeIf { index < order.size - 1 },
                                    )
                                },
                        ) {
                            Checkbox(checked = on, onCheckedChange = null)
                            Text(name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                Text(
                    "至少选择一个版面",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = ticked.isNotEmpty(), onClick = {
                onDismiss()
                onSave(order.filter { it in ticked })
            }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

// What animateItem moves the other rows with.
private val ROW_PLACEMENT = spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold)

/** 免打扰 开始 or 结束: a 24-hour time, [current] as HH:mm, set as HH:mm. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(title: String, current: String, onSet: (String) -> Unit, onDismiss: () -> Unit) {
    val pieces = current.split(":").map { it.toIntOrNull() ?: -1 }
    val hour = pieces.getOrElse(0) { -1 }
    val minute = pieces.getOrElse(1) { -1 }
    // An unreadable time starts at the time now.
    val now = Calendar.getInstance()
    val valid = hour in 0..23 && minute in 0..59
    val state = rememberTimePickerState(
        initialHour = if (valid) hour else now.get(Calendar.HOUR_OF_DAY),
        initialMinute = if (valid) minute else now.get(Calendar.MINUTE),
        is24Hour = true,
    )
    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onSet(state.hour.toString().padStart(2, '0') + ":" + state.minute.toString().padStart(2, '0'))
            }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    ) {
        TimePicker(state)
    }
}

/**
 * 清除图片缓存 or 论坛服务器 under way, which can't be closed, then how it ended, which closes by itself after a moment.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TaskDialog(task: SettingsTask, onClose: () -> Unit) {
    if (task.done) LaunchedEffect(task) {
        delay(task.shownMillis)
        onClose()
    }
    BasicAlertDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(dismissOnBackPress = task.done, dismissOnClickOutside = task.done),
    ) {
        Surface(shape = AlertDialogDefaults.shape, color = AlertDialogDefaults.containerColor, tonalElevation = AlertDialogDefaults.TonalElevation) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                if (!task.done) {
                    LoadingIndicator(Modifier.size(48.dp))
                } else {
                    Icon(
                        painterResource(if (task.error) R.drawable.ic_error else R.drawable.ic_info),
                        contentDescription = null,
                        tint = if (task.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp),
                    )
                }
                Text(task.message, style = MaterialTheme.typography.bodyMedium, color = AlertDialogDefaults.textContentColor)
            }
        }
    }
}

/** 发现新版本: the update a check found, its size and what is new, to download and install. */
@Composable
internal fun UpdateOfferDialog(available: UpdateCheck.Available, onInstall: () -> Unit, onDismiss: () -> Unit) {
    val manifest = available.manifest
    val message = StringBuilder()
        .append(available.channel.label).append(" ").append(manifest.version)
        .append("（").append(Utils.toSizeText(manifest.size)).append("）")
    val notes = available.notes
    if (notes.isNotEmpty()) {
        message.append("\n")
        notes.take(MAX_UPDATE_NOTES_SHOWN).forEach { message.append("\n").append(it.text) }
        if (notes.size > MAX_UPDATE_NOTES_SHOWN) message.append("\n…")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("发现新版本") },
        text = { Text(message.toString(), modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onInstall()
            }) { Text("下载并安装") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("以后再说") } },
    )
}

private const val MAX_UPDATE_NOTES_SHOWN = 20

/** 正在下载: how much of the update has arrived; only 取消 closes it. */
@Composable
internal fun UpdateDownloadDialog(download: UpdateDownload, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text("正在下载 " + download.version) },
        text = {
            Column {
                LinearProgressIndicator(
                    progress = { if (download.size > 0) download.received.toFloat() / download.size else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.update_download_progress, Utils.toSizeText(download.received), Utils.toSizeText(download.size)))
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text("取消") } },
    )
}

// Larger than any font people use; a bigger file is not a font worth copying.
private const val MAX_FONT_BYTES = 64L * 1024 * 1024

/**
 * Where an imported font named [name] is saved: its last path segment, inside [fontsDir]; null if the name leaves
 * nothing usable (TD-21).
 */
internal fun fontDestination(fontsDir: File, name: String): File? {
    val basename = File(name).name
    if (basename.isEmpty() || basename == "." || basename == "..") return null
    val destination = File(fontsDir, basename)
    return try {
        if (destination.canonicalFile.parentFile == fontsDir.canonicalFile) destination else null
    } catch (e: IOException) {
        null
    }
}

/** Copies the TrueType or OpenType font at [uri] into the fonts directory, off the main thread; returns whether it did. */
internal suspend fun importFont(activity: Activity, uri: Uri?): Boolean {
    if (uri == null) return false
    val view = activity.contentView()
    try {
        val document = DocumentFile.fromSingleUri(activity, uri)
        var filename = withContext(Dispatchers.IO) { document?.name }.orEmpty()
        if (filename.isEmpty()) {
            val address = uri.toString()
            if (address.startsWith("file://")) {
                filename = address.substring(address.lastIndexOf("/") + 1)
                if (filename.contains("%")) filename = URLDecoder.decode(filename, "UTF-8")
            }
        }
        if (filename.isEmpty()) {
            UIUtils.errorSnack(view, "无法读取字体文件", "Uri : $uri")
            return false
        }
        val extension = filename.lowercase(Locale.ROOT).substringAfterLast('.', "")
        if (extension != "ttf" && extension != "otf") {
            UIUtils.errorSnack(view, "$filename 不是字体文件 (支持后缀 ttf、otf)", "Uri : $uri")
            return false
        }
        val destination = fontDestination(Utils.getFontsDir(), filename)
        if (destination == null) {
            UIUtils.errorSnack(view, "无法导入字体", "文件名 : $filename")
            return false
        }
        val length = withContext(Dispatchers.IO) { document?.length() ?: 0 }
        if (length > MAX_FONT_BYTES) {
            UIUtils.errorSnack(view, "字体文件太大", Utils.toSizeText(length))
            return false
        }
        withContext(Dispatchers.IO) { Utils.copy(uri, destination) }
        return true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        UIUtils.errorSnack(view, "无法导入字体", e.message)
        Logger.e(e)
        return false
    }
}

/** Where a snackbar about the settings shows. */
private fun Activity.contentView(): View = findViewById(android.R.id.content)
