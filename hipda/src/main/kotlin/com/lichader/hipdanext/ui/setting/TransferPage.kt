package com.lichader.hipdanext.ui.setting

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.lichader.hipdanext.BuildConfig
import com.lichader.hipdanext.R
import java.io.File

/**
 * 导出与导入设置: how to take the settings to a new phone, the buttons that export and import them, and what the file
 * holds and doesn't. A file that couldn't be read says so under the buttons.
 */
@Composable
internal fun TransferPage(transfer: TransferState, onBack: (() -> Unit)?, onAction: (SettingsAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    PageScaffold(SettingsPage.Transfer.title, onBack) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerLowest,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "换手机时，在这里导出一个设置文件，用微信、邮件或网盘传到新手机，在新手机上导入。也可以在登录面板里导入。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onAction(SettingsAction.ExportSettings) }) { Text("导出设置文件") }
                    FilledTonalButton(onClick = { onAction(SettingsAction.ImportSettings) }) { Text("导入设置文件") }
                }
                transfer.error?.let { ImportError(it) }
            }
        }
        SettingsGroup("文件里有") {
            SettingRow("这台手机上的设置", summary = "版面、小尾巴、外观与字号、消息通知、关键词屏蔽")
        }
        SettingsGroup("文件里没有") {
            SettingRow("账号和密码", summary = "在新手机上重新登录。收藏和屏蔽的用户存在论坛账号里，登录后就有")
            SettingRow("草稿、浏览记录、导入的字体文件", summary = "只留在这台手机上")
        }
    }
}

/** Why the file picked couldn't be imported, in place: no dialog. */
@Composable
internal fun ImportError(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/**
 * 导入这些设置？: where the settings come from and what each group becomes, then 取消 and 导入. It shows over the settings
 * page or the login sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImportSheet(preview: ImportPreview, onImport: () -> Unit, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = 560.dp,
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("导入这些设置？", style = MaterialTheme.typography.titleLargeEmphasized)
                Text(
                    "来自“${preview.name}”。" + if (preview.loggedIn) "" else "账号还要在这台手机上登录。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp)),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (row in preview.rows) {
                    Surface(shape = RowShape, color = colors.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .heightIn(min = 60.dp)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(row.title, style = MaterialTheme.typography.bodyLarge)
                                Text(row.summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onCancel) { Text("取消") }
                Button(onClick = onImport) { Text("导入") }
            }
        }
    }
}

/** Offers the exported settings [file] to other apps, such as a chat or e-mail, through the app's FileProvider. */
internal fun shareSettingsFile(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, BuildConfig.APPLICATION_ID + ".provider", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/json")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_TITLE, file.name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The chooser passes the grant on only for a URI in the clip.
    send.clipData = ClipData.newRawUri(file.name, uri)
    context.startActivity(Intent.createChooser(send, "发送设置文件"))
}
