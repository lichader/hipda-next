package com.lichader.hipdanext.ui.setting

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.integerResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.lichader.hipdanext.BuildConfig
import com.lichader.hipdanext.R
import com.lichader.hipdanext.service.NotifyCategory
import com.lichader.hipdanext.ui.main.Appearance
import com.lichader.hipdanext.ui.main.Avatar
import com.lichader.hipdanext.ui.main.AppearanceControls
import com.lichader.hipdanext.ui.main.FontOption
import com.lichader.hipdanext.ui.main.fontChips
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.ui.theme.font
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 论坛选项: the forums in the drawer, and the tail added to posts. */
@Composable
internal fun ForumPage(state: SettingsState, onBack: (() -> Unit)?, onAction: (SettingsAction) -> Unit) {
    PageScaffold(SettingsPage.Forum.title, onBack) {
        SettingsGroup {
            ActionRow("版面选择", state.forums.mapNotNull { HiUtils.getForumByFid(it)?.name }.joinToString(", ")) {
                onAction(SettingsAction.ChooseForums)
            }
        }
        SettingsGroup("小尾巴") {
            SwitchRow("发帖添加小尾巴", state.addTail) { onAction(SettingsAction.Switch(SettingSwitch.AddTail, it)) }
            TextRow("尾巴文字", state.tailText) { onAction(SettingsAction.TailText(it)) }
            TextRow("尾巴链接", state.tailUrl) { onAction(SettingsAction.TailUrl(it)) }
        }
    }
}

/**
 * 外观与字号: a post drawn as the settings make it, then the controls the sheet of the same name offers, and 字体库,
 * which opens 自定义字体's page, as do 更多字体… and 全部字体. Each change applies at once; the post follows the 字体大小
 * slider while it is dragged. [fonts] is 自定义字体's page.
 */
@Composable
internal fun AppearancePage(
    appearance: Appearance,
    fonts: FontsState,
    onBack: (() -> Unit)?,
    onOpen: (SettingsPage) -> Unit,
    onAction: (SettingsAction) -> Unit,
) {
    var sliding by remember { mutableStateOf<Int?>(null) }
    val chips = remember(fonts) { fontChips(fonts.installed.map { FontOption(it.file, it.name) }, fonts.chosen, fonts.recent) }
    PageScaffold(SettingsPage.Appearance.title, onBack) {
        SettingsGroup("预览") { PreviewPost(sliding ?: appearance.fontScale) }
        Box(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
            AppearanceControls(
                appearance,
                fonts.chosen,
                chips,
                onChange = { onAction(SettingsAction.ChangeAppearance(it)) },
                onFont = { onAction(SettingsAction.ChooseFont(it)) },
                onMoreFonts = { onOpen(SettingsPage.Fonts) },
                onSliding = { sliding = it },
            )
        }
        SettingsGroup {
            LinkRow("字体库", "下载或导入字体，管理已有的字体") { onOpen(SettingsPage.Fonts) }
        }
    }
}

/**
 * A sample post as the thread screen draws posts, in 字体大小 [percent]. The screen around it takes a new size only
 * once it is chosen, so the post shows it first.
 */
@Composable
private fun PreviewPost(percent: Int) {
    // The screen's density with the size's font scale; Compose scales large sizes non-linearly, as Android does.
    val screen = LocalDensity.current.density
    val density = remember(screen, percent) { Density(screen, TextScale.scale(percent)) }
    CompositionLocalProvider(LocalDensity provides density) { PreviewPostCard() }
}

@Composable
private fun PreviewPostCard() {
    val colors = MaterialTheme.colorScheme
    // The thread screen's post style.
    val style = TextStyle(fontFamily = MaterialTheme.typography.font, fontSize = integerResource(R.integer.post_text_size).sp, lineHeight = 1.5.em)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainerLowest,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(PREVIEW_UID, PREVIEW_NAME, 40.dp, avatars = null)
                Column(Modifier.weight(1f)) {
                    Text(PREVIEW_NAME, style = MaterialTheme.typography.titleSmallEmphasized, color = colors.primary)
                    Text("刚刚", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Text(
                    "#1",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurfaceVariant,
                    modifier = Modifier
                        .background(colors.surfaceContainerLow, RoundedCornerShape(12.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Text("帖子文字预览。\n调整下面的字体大小，这里会跟着变化。", style = style)
        }
    }
}

private const val PREVIEW_UID = "1"
private const val PREVIEW_NAME = "HiPDA"

/**
 * 消息通知: whether to check for new messages, the sound, the card asking to allow autostart on phones that need it,
 * each kind of notification, and the hours to keep quiet.
 */
@Composable
internal fun NotificationsPage(state: SettingsState, onBack: (() -> Unit)?, onAction: (SettingsAction) -> Unit) {
    val context = LocalContext.current
    // The title is read off the main thread; until then the row keeps its height with a blank line.
    val sound by produceState(" ", state.notificationSound) {
        value = withContext(Dispatchers.IO) { Utils.getRingtoneTitle(context, state.notificationSound.toUri()) }
    }
    PageScaffold(SettingsPage.Notifications.title, onBack) {
        SettingsGroup {
            SwitchRow("接收通知", state.notifications) {
                onAction(SettingsAction.Switch(SettingSwitch.Notifications, it))
            }
            ActionRow("通知声音", sound) { onAction(SettingsAction.ChooseSound) }
        }
        if (state.autostartCard) AutostartCard(onAction)
        SettingsGroup("通知类别") {
            for ((category, on) in state.notifyCategories) {
                if (NotifyCategory.hasChannels) {
                    val summary = listOfNotNull(category.description, if (on) "开" else "关").joinToString(" · ")
                    SettingRow(category.title, Modifier.clickable { onAction(SettingsAction.OpenNotifyCategory(category)) }, summary) {
                        Icon(
                            painterResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    SwitchRow(category.title, on, category.description) {
                        onAction(SettingsAction.SwitchNotifyCategory(category, it))
                    }
                }
            }
        }
        if (NotifyCategory.hasChannels) {
            Text(
                "点一项打开系统里这个类别的设置，在那里开关、改声音。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
        SettingsGroup("免打扰") {
            SwitchRow("免打扰时段", state.silentMode, enabled = state.notifications) {
                onAction(SettingsAction.Switch(SettingSwitch.SilentMode, it))
            }
            // The hours matter only while 免打扰时段 is on.
            val hours = state.notifications && state.silentMode
            ActionRow("开始", state.silentBegin, enabled = hours) { onAction(SettingsAction.ChooseSilentBegin) }
            ActionRow("结束", state.silentEnd, enabled = hours) { onAction(SettingsAction.ChooseSilentEnd) }
        }
    }
}

/** On phones whose makers ask for it: the app must be allowed to start by itself to check in the background. */
@Composable
private fun AutostartCard(onAction: (SettingsAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("关掉应用后可能收不到通知", style = MaterialTheme.typography.titleSmallEmphasized)
            Text("这台手机要允许 HiPDA Next 自启动，才能在后台检查新消息。", style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onAction(SettingsAction.OpenAutostart) },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.tertiary, contentColor = colors.onTertiary),
                ) { Text("去系统设置") }
                TextButton(
                    onClick = { onAction(SettingsAction.HideAutostartCard) },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.onTertiaryContainer),
                ) { Text("不再提示") }
            }
        }
    }
}

/** 图片与缓存: how much the image cache may hold, and clearing the caches. */
@Composable
internal fun CachePage(state: SettingsState, onBack: (() -> Unit)?, onAction: (SettingsAction) -> Unit) {
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    PageScaffold(SettingsPage.Cache.title, onBack) {
        SettingsGroup {
            ChoiceRow("图片缓存大小", choices(R.array.pref_cache_size_values, R.array.pref_cache_size_titles), state.cacheSizeMb) {
                onAction(SettingsAction.CacheSize(it))
            }
        }
        SettingsGroup("清除缓存") {
            ActionRow("清除图片缓存", "清除下载的图片和头像缓存") { confirm = IMAGES }
        }
    }
    when (confirm) {
        IMAGES -> ConfirmDialog(
            "清除图片和头像缓存？",
            "图片和头像缓存文件较多，该操作可能需要较长时间。",
            onConfirm = { onAction(SettingsAction.ClearImageCache) },
            onDismiss = { confirm = null },
        )
    }
}

private const val IMAGES = "images"

/** 其它: 导出与导入设置, for a new phone, and the debugging options. */
@Composable
internal fun OtherPage(
    state: SettingsState,
    onBack: (() -> Unit)?,
    onOpen: (SettingsPage) -> Unit,
    onAction: (SettingsAction) -> Unit,
) {
    PageScaffold(SettingsPage.Other.title, onBack) {
        SettingsGroup("换手机") {
            LinkRow(SettingsPage.Transfer.title, "把这台手机上的设置做成文件，在新手机上导入") { onOpen(SettingsPage.Transfer) }
        }
        SettingsGroup("调试功能") {
            ActionRow("论坛服务器", state.forumServer) { onAction(SettingsAction.UpdateForumServer) }
            SwitchRow("排错调试模式", state.errorReportMode, "显示更详细的错误信息") {
                onAction(SettingsAction.Switch(SettingSwitch.ErrorReportMode, it))
            }
            ActionRow("应用错误日志", "应用崩溃时自动产生的日志，打开后可以报告给开发者") { onAction(SettingsAction.CrashLogs) }
        }
    }
}

private val AboutTabs = listOf("更新记录" to "release-notes.txt", "感谢" to "license.txt")

/**
 * 关于: the app's version, with its build number, commit, date and channel (docs/versioning.md), its maintainers, and
 * the release notes and thanks.
 */
@Composable
internal fun AboutPage(onBack: (() -> Unit)?) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // Read off the main thread; empty until it is.
    val text by produceState("", tab) {
        value = withContext(Dispatchers.IO) {
            try {
                Utils.readFromAssets(context, AboutTabs[tab].second)
            } catch (e: Exception) {
                e.message.orEmpty()
            }
        }
    }
    val channel = when (BuildConfig.CHANNEL) {
        "alpha" -> " · 测试版"
        "dev" -> " · 开发版"
        else -> ""
    }
    PageScaffold(SettingsPage.About.title, onBack) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerLowest,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            Column(
                Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "${stringResource(R.string.app_name)} ${BuildConfig.VERSION_NAME.substringBefore('+')} (${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
                Text(
                    "${BuildConfig.GIT_COMMIT} · ${BuildConfig.COMMIT_DATE}$channel${if (BuildConfig.DEBUG) " · debug" else ""}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Text(stringResource(R.string.author), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
        }
        SingleChoiceSegmentedButtonRow(
            Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        ) {
            AboutTabs.forEachIndexed { index, (label, _) ->
                SegmentedButton(
                    selected = index == tab,
                    onClick = { tab = index },
                    shape = SegmentedButtonDefaults.itemShape(index, AboutTabs.size),
                ) { Text(label) }
            }
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerLowest,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        ) {
            SelectionContainer {
                Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
            }
        }
    }
}
