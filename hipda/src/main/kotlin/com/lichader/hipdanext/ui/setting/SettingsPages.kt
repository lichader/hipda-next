package com.lichader.hipdanext.ui.setting

import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.integerResource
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
import com.lichader.hipdanext.ui.main.Appearance
import com.lichader.hipdanext.ui.main.Avatar
import com.lichader.hipdanext.ui.main.FontSize
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Utils

/** 论坛选项: the forums in the drawer, the tail added to posts, and the blacklist. */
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
        SettingsGroup("黑名单") {
            LinkRow(
                "黑名单",
                "黑名单用户 : ${state.blacklistSize}，上次同步 : ${Utils.shortyTime(state.blacklistSynced)}",
            ) { onAction(SettingsAction.Blacklist) }
        }
    }
}

/**
 * 外观与字号: a post drawn as the settings make it, then the theme and 字体大小, as the main screen's sheet offers
 * them. Each change applies at once; the post follows the 字体大小 slider while it is dragged.
 */
@Composable
internal fun AppearancePage(appearance: Appearance, onBack: (() -> Unit)?, onAction: (SettingsAction) -> Unit) {
    val change = { new: Appearance -> onAction(SettingsAction.ChangeAppearance(new)) }
    var sliding by remember { mutableStateOf<Int?>(null) }
    PageScaffold(SettingsPage.Appearance.title, onBack) {
        PreviewPost(sliding ?: appearance.fontScale)
        SettingsGroup("主题") {
            SegmentedChoice("主题", ThemeModes, appearance.themeMode) { change(appearance.copy(themeMode = it)) }
            SegmentedChoice("深色主题", listOf(false to "深色", true to "黑色"), appearance.black) {
                change(appearance.copy(black = it))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SwitchRow("使用壁纸颜色", appearance.wallpaperColors, "界面颜色取自壁纸，而不是 HiPDA 蓝") {
                    change(appearance.copy(wallpaperColors = it))
                }
            }
        }
        SettingsGroup("字号") {
            Surface(shape = RowShape, color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("字体大小", style = MaterialTheme.typography.bodyLarge)
                    FontSize(appearance.fontScale, onSliding = { sliding = it }) { change(appearance.copy(fontScale = it)) }
                }
            }
        }
    }
}

/**
 * A sample post as the thread screen draws posts, in 字体大小 [percent]. The screen around it takes a new size only
 * once it is chosen, so the post shows it first.
 */
@Composable
private fun PreviewPost(percent: Int) {
    val context = LocalContext.current
    val density = remember(context, percent) {
        Density(context.createConfigurationContext(Configuration().apply { fontScale = TextScale.scale(percent) }))
    }
    CompositionLocalProvider(LocalDensity provides density) { PreviewPostCard() }
}

@Composable
private fun PreviewPostCard() {
    val colors = MaterialTheme.colorScheme
    // The thread screen's post style.
    val style = TextStyle(fontSize = integerResource(R.integer.post_text_size).sp, lineHeight = 1.5.em)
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
 * 用户界面: avatars, the font and the screen's orientation; the switches to the new screens; and the options only
 * the old screens use, under 旧界面.
 */
@Composable
internal fun InterfacePage(state: SettingsState, onBack: (() -> Unit)?, onAction: (SettingsAction) -> Unit) {
    PageScaffold(SettingsPage.Interface.title, onBack) {
        SettingsGroup {
            ChoiceRow("头像显示", choices(R.array.pref_avatar_load_type_values, R.array.pref_avatar_load_type), state.avatarLoadType) {
                onAction(SettingsAction.AvatarLoadType(it))
            }
            ActionRow("自定义字体", state.font.ifEmpty { "无" }) { onAction(SettingsAction.ChooseFont) }
            ChoiceRow(
                "屏幕方向",
                choices(R.array.pref_screen_orientation_values, R.array.pref_screen_orientation),
                state.screenOrientation.toString(),
            ) { onAction(SettingsAction.ScreenOrientation(it.toInt())) }
        }
        SettingsGroup("新界面") {
            SwitchRow("使用新界面", state.newMainScreen, stringResource(R.string.pref_summary_new_main_screen)) {
                onAction(SettingsAction.Switch(SettingSwitch.NewMainScreen, it))
            }
            // The new thread screen opens only from the new main screen.
            SwitchRow(
                "使用新帖子页",
                state.newThreadScreen,
                stringResource(R.string.pref_summary_new_thread_screen),
                enabled = state.newMainScreen,
            ) { onAction(SettingsAction.Switch(SettingSwitch.NewThreadScreen, it)) }
        }
        SettingsGroup("旧界面") {
            OldScreenSwitch("圆形头像", state.circleAvatar, SettingSwitch.CircleAvatar, onAction)
            OldScreenSwitch("标题栏动态隐藏", state.appBarCollapsible, SettingSwitch.AppBarCollapsible, onAction)
            OldScreenSwitch("浮动按钮动态隐藏", state.fabAutoHide, SettingSwitch.FabAutoHide, onAction)
            OldScreenSwitch("浮动按钮放在左侧", state.fabLeftSide, SettingSwitch.FabLeftSide, onAction)
            OldScreenSwitch("列表触摸效果", state.clickEffect, SettingSwitch.ClickEffect, onAction)
            MultiChoiceRow(
                "展开常用菜单",
                choices(R.array.pref_title_freq_menu_values, R.array.pref_title_freq_menu_names),
                state.freqMenus,
            ) { onAction(SettingsAction.FreqMenus(it)) }
        }
    }
}

@Composable
private fun OldScreenSwitch(title: String, checked: Boolean, switch: SettingSwitch, onAction: (SettingsAction) -> Unit) {
    SwitchRow(title, checked) { onAction(SettingsAction.Switch(switch, it)) }
}

/** 消息通知: whether to check for new messages, the sound, and the hours to keep quiet. */
@Composable
internal fun NotificationsPage(state: SettingsState, onBack: (() -> Unit)?, onAction: (SettingsAction) -> Unit) {
    val context = LocalContext.current
    val sound = remember(state.notificationSound) { Utils.getRingtoneTitle(context, state.notificationSound.toUri()) }
    PageScaffold(SettingsPage.Notifications.title, onBack) {
        SettingsGroup {
            SwitchRow("接收通知", state.notifications, "需要允许应用自启动") {
                onAction(SettingsAction.Switch(SettingSwitch.Notifications, it))
            }
            ActionRow("通知声音", sound) { onAction(SettingsAction.ChooseSound) }
        }
        SettingsGroup("免打扰") {
            SwitchRow("免打扰时段", state.silentMode, enabled = state.notifications) {
                onAction(SettingsAction.Switch(SettingSwitch.SilentMode, it))
            }
            ActionRow("开始", state.silentBegin, enabled = state.notifications) { onAction(SettingsAction.ChooseSilentBegin) }
            ActionRow("结束", state.silentEnd, enabled = state.notifications) { onAction(SettingsAction.ChooseSilentEnd) }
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
            ActionRow("清除网络缓存", "遇到发帖502错误时可以尝试使用") { confirm = NETWORK }
        }
    }
    when (confirm) {
        IMAGES -> ConfirmDialog(
            "清除图片和头像缓存？",
            "图片和头像缓存文件较多，该操作可能需要较长时间。",
            onConfirm = { onAction(SettingsAction.ClearImageCache) },
            onDismiss = { confirm = null },
        )
        NETWORK -> ConfirmDialog(
            "清除网络缓存？",
            "继续操作将清除网络访问相关缓存。\n\n在频繁出现网络错误情况下，可以尝试本功能看是否可以解决问题。",
            onConfirm = { onAction(SettingsAction.ClearNetworkCache) },
            onDismiss = { confirm = null },
        )
    }
}

private const val IMAGES = "images"
private const val NETWORK = "network"

/** 其它: the debugging options. */
@Composable
internal fun OtherPage(state: SettingsState, onBack: (() -> Unit)?, onAction: (SettingsAction) -> Unit) {
    PageScaffold(SettingsPage.Other.title, onBack) {
        SettingsGroup("调试功能") {
            ActionRow("论坛服务器", state.forumServer) { onAction(SettingsAction.UpdateForumServer) }
            SwitchRow("排错调试模式", state.errorReportMode, "显示更详细的错误信息") {
                onAction(SettingsAction.Switch(SettingSwitch.ErrorReportMode, it))
            }
            ActionRow("应用错误日志", "应用崩溃时自动产生的日志，打开后可以报告给开发者") { onAction(SettingsAction.CrashLogs) }
            SwitchRow("使用UTF8编码", state.encodeUtf8, "当文字为乱码时可以尝试启用") {
                onAction(SettingsAction.Switch(SettingSwitch.EncodeUtf8, it))
            }
        }
    }
}

private val AboutTabs = listOf("更新记录" to "release-notes.txt", "捐助名单" to "donors.txt", "感谢" to "license.txt")

/**
 * 关于: the app's version, with its build number, commit, date and channel (docs/versioning.md), its maintainers, and
 * the release notes, donors and thanks.
 */
@Composable
internal fun AboutPage(onBack: (() -> Unit)?) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val text = remember(tab) {
        try {
            Utils.readFromAssets(context, AboutTabs[tab].second)
        } catch (e: Exception) {
            e.message.orEmpty()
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
