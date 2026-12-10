package com.lichader.hipdanext.ui.setting

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.data.fonts.FontDownloadException
import com.lichader.hipdanext.data.fonts.LibraryFont
import com.lichader.hipdanext.ui.theme.AppFont
import com.lichader.hipdanext.utils.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 自定义字体: the system's font and the fonts on the phone, each in its own face, then the 字体库's other fonts to
 * download, and 导入字体. A chosen font makes every screen again in it (TextScale).
 */
@Composable
internal fun FontsPage(fonts: FontsState, onBack: (() -> Unit)?, onAction: (SettingsAction) -> Unit) {
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    PageScaffold(SettingsPage.Fonts.title, onBack) {
        SettingsGroup {
            FontRow(NO_FONT, FontFamily.Default, null, chosen = fonts.chosen.isEmpty(), onChoose = { onAction(SettingsAction.ChooseFont("")) })
            for (font in fonts.installed) {
                key(font.file.name) {
                    // Read off the main thread, and again only once the file changed; the system's font until then.
                    val family by produceState<FontFamily?>(null, font) {
                        value = withContext(Dispatchers.IO) { AppFont.family(font.file) }
                    }
                    FontRow(
                        font.name,
                        family,
                        font.libraryFont?.style,
                        chosen = font.file.name == fonts.chosen,
                        onChoose = { onAction(SettingsAction.ChooseFont(font.file.name)) },
                        onDelete = { deleting = font.file.name },
                    )
                }
            }
        }
        if (fonts.library.isNotEmpty()) {
            SettingsGroup("字体库") {
                for (font in fonts.library) {
                    LibraryFontCard(font, fonts.download, fonts.failure?.takeIf { it.font == font }?.reason, onAction)
                }
            }
            Text(
                "字体从各项目在 GitHub 的发布下载，网络慢时可能要等几分钟。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp),
            )
        }
        SettingsGroup {
            ActionRow("导入字体", "选择手机里的 TTF 或 OTF 字体文件") { onAction(SettingsAction.ImportFont) }
        }
    }
    deleting?.let { name ->
        val shown = fonts.installed.firstOrNull { it.file.name == name }?.name ?: name
        ConfirmDialog(
            "删除字体？",
            "删除「$shown」后，可以再下载或导入。" + if (name == fonts.chosen) "界面会改用系统字体。" else "",
            onConfirm = { onAction(SettingsAction.DeleteFont(name)) },
            onDismiss = { deleting = null },
        )
    }
}

/** A font to choose, its [name] drawn in it, with a check if [chosen]; one the user added can be deleted. */
@Composable
private fun FontRow(
    name: String,
    family: FontFamily?,
    summary: String?,
    chosen: Boolean,
    onChoose: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RowShape, color = colors.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .selectable(selected = chosen, role = Role.RadioButton, onClick = onChoose)
                .heightIn(min = 64.dp)
                .padding(start = 16.dp, end = if (onDelete != null) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = family))
                if (summary != null) Text(summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (chosen) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = colors.primary)
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = "删除$name", tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * A 字体库 font not on the phone: its name, style and size, a sample in it, and who made it. It downloads with
 * 下载, while no other font downloads; while it downloads, it shows how far, with 取消; when that failed, why, with
 * 重试.
 */
@Composable
private fun LibraryFontCard(
    font: LibraryFont,
    download: FontDownload?,
    failure: FontDownloadException.Reason?,
    onAction: (SettingsAction) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val received = download?.takeIf { it.font == font }?.received
    Surface(shape = RowShape, color = colors.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(font.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "${font.style} · ${Utils.toSizeText(font.size)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                when {
                    received != null -> OutlinedButton(onClick = { onAction(SettingsAction.CancelFontDownload) }) { Text("取消") }
                    failure != null -> FilledTonalButton(
                        onClick = { onAction(SettingsAction.RetryFontDownload) },
                        enabled = download == null,
                    ) { Text("重试") }
                    else -> FilledTonalButton(onClick = { onAction(SettingsAction.DownloadFont(font)) }, enabled = download == null) {
                        Icon(painterResource(R.drawable.outline_file_download_24), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("下载")
                    }
                }
            }
            // The sample's shape, in the theme's text colour.
            Image(
                painterResource(font.preview),
                contentDescription = "${font.name}预览",
                colorFilter = ColorFilter.tint(colors.onSurface),
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp),
            )
            if (received != null) {
                LinearProgressIndicator(progress = { received.toFloat() / font.size }, modifier = Modifier.fillMaxWidth())
                Text(
                    "正在下载 ${received * 100 / font.size}% · ${Utils.toSizeText(received)} / ${Utils.toSizeText(font.size)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            if (failure != null) {
                Text(failureMessage(failure), style = MaterialTheme.typography.bodyMedium, color = colors.error)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${font.author} · ${font.license} · ${font.version}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { onAction(SettingsAction.OpenFontProject(font)) }) { Text("项目主页") }
            }
        }
    }
}

internal fun failureMessage(reason: FontDownloadException.Reason): String = when (reason) {
    FontDownloadException.Reason.NETWORK -> "下载失败：连不上 GitHub，或者连接断了。"
    FontDownloadException.Reason.MISMATCH -> "下载失败：下载的文件和预期的不一样，已经删除。"
    FontDownloadException.Reason.NO_SPACE -> "下载失败：手机存储空间不够。"
    FontDownloadException.Reason.STORAGE -> "下载失败：字体文件没能存到手机上。"
} + "可以点「重试」再下载一次，也可以从项目主页下载字体文件，再用「导入字体」导入。"

internal const val NO_FONT = "不使用自定义字体"
