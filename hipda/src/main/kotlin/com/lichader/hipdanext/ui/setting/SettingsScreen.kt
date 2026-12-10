package com.lichader.hipdanext.ui.setting

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.BuildConfig
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.fonts.LibraryFont
import com.lichader.hipdanext.data.update.UpdateChannel
import com.lichader.hipdanext.service.NotifyCategory
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.ui.main.Appearance
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.ui.theme.WindowLayout
import com.lichader.hipdanext.ui.theme.currentWindowLayout
import com.lichader.hipdanext.utils.Utils
import java.util.Date

/** The settings pages that open from the home list. */
enum class SettingsPage(val title: String, @param:DrawableRes val icon: Int) {
    Forum("论坛选项", R.drawable.ic_forum),
    Appearance("外观与字号", R.drawable.ic_text_format),
    Notifications("消息通知", R.drawable.ic_notifications),
    Cache("图片与缓存", R.drawable.ic_image),
    Other("其它", R.drawable.ic_bug_report),
    About("关于", R.drawable.ic_info),

    /** 自定义字体, which opens from 外观与字号. */
    Fonts("自定义字体", R.drawable.ic_text_format),

    /** 导出与导入设置, which opens from 其它. */
    Transfer("导出与导入设置", R.drawable.ic_share),
    ;

    /** The page this one opens from, where back goes; null for those on the home list. */
    val parent: SettingsPage?
        get() = when (this) {
            Fonts -> Appearance
            Transfer -> Other
            else -> null
        }
}

/** What the user asked the settings screen to do. Changes of a value carry the new one. */
sealed interface SettingsAction {
    /** Leave the settings, as the home page's back button does. */
    data object Close : SettingsAction
    data class Switch(val switch: SettingSwitch, val on: Boolean) : SettingsAction

    // 论坛选项
    data object ChooseForums : SettingsAction
    data class TailText(val text: String) : SettingsAction
    data class TailUrl(val url: String) : SettingsAction

    // 外观与字号
    data class ChangeAppearance(val appearance: Appearance) : SettingsAction

    // 自定义字体
    /** Choose the font file named [name], or the system's font if empty. */
    data class ChooseFont(val name: String) : SettingsAction
    data class DeleteFont(val name: String) : SettingsAction
    data class DownloadFont(val font: LibraryFont) : SettingsAction
    data object CancelFontDownload : SettingsAction
    data object RetryFontDownload : SettingsAction
    data class OpenFontProject(val font: LibraryFont) : SettingsAction
    data object ImportFont : SettingsAction

    // 消息通知
    data object ChooseSound : SettingsAction
    data object ChooseSilentBegin : SettingsAction
    data object ChooseSilentEnd : SettingsAction

    /** From Android 8: the system's settings of [category]. */
    data class OpenNotifyCategory(val category: NotifyCategory) : SettingsAction

    /** Before Android 8: the app's own switch of [category]. */
    data class SwitchNotifyCategory(val category: NotifyCategory, val on: Boolean) : SettingsAction
    data object OpenAutostart : SettingsAction
    data object HideAutostartCard : SettingsAction

    // 图片与缓存
    data class CacheSize(val megabytes: String) : SettingsAction
    data object ClearImageCache : SettingsAction

    // 其它
    data object UpdateForumServer : SettingsAction

    // 导出与导入设置
    data object ExportSettings : SettingsAction
    data object ImportSettings : SettingsAction
    data object ConfirmImport : SettingsAction
    data object CancelImport : SettingsAction
    data object CrashLogs : SettingsAction

    // 更新, 意见反馈
    data object CheckUpdates : SettingsAction
    data class ChooseUpdateChannel(val channel: UpdateChannel) : SettingsAction
    data object Feedback : SettingsAction
}

/**
 * The settings: the home list, and the page chosen from it, at first [startPage]. On a phone a page covers the list;
 * on a wide window, unfolded or a tablet, it shows beside the list. Back goes from a page to the one it opened from,
 * then to the home list, then out. [fonts] is 自定义字体's page, and [transfer] 导出与导入设置's, whose 导入这些设置？
 * shows over any page.
 */
@Composable
fun SettingsScreen(
    state: SettingsState,
    checkingUpdates: Boolean,
    fonts: FontsState,
    transfer: TransferState,
    startPage: SettingsPage? = null,
    onAction: (SettingsAction) -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(startPage) }
    // On a phone the list goes while a page shows; back on it, the user is where they left it.
    val homeScroll = rememberScrollState()
    BackHandler(enabled = page != null) { page = page?.parent }
    val open = { opened: SettingsPage -> page = opened }
    val layout = currentWindowLayout()
    val wide = layout == WindowLayout.Expanded || layout == WindowLayout.Large
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surfaceContainer)
            .safeDrawingPadding(),
    ) {
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .width(if (layout == WindowLayout.Large) 400.dp else 360.dp)
                        .fillMaxHeight(),
                ) {
                    HomePage(state, checkingUpdates, fonts, homeScroll, selected = page?.let { it.parent ?: it }, onOpen = open, onAction = onAction)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(start = 12.dp, top = 8.dp, end = 8.dp, bottom = 8.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(colors.surfaceContainerLow),
                ) {
                    val shown = page
                    if (shown == null) {
                        Text(
                            "选择一项设置",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    } else {
                        // A page opened from another has a way back to it.
                        val parent = shown.parent
                        Page(shown, state, fonts, transfer, onBack = parent?.let { { page = it } }, open, onAction)
                    }
                }
            }
        } else {
            val shown = page
            if (shown == null) {
                HomePage(state, checkingUpdates, fonts, homeScroll, selected = null, onOpen = open, onAction = onAction)
            } else {
                Page(shown, state, fonts, transfer, onBack = { page = shown.parent }, open, onAction)
            }
        }
    }
    transfer.preview?.let {
        ImportSheet(it, onImport = { onAction(SettingsAction.ConfirmImport) }, onCancel = { onAction(SettingsAction.CancelImport) })
    }
}

@Composable
private fun Page(
    page: SettingsPage,
    state: SettingsState,
    fonts: FontsState,
    transfer: TransferState,
    onBack: (() -> Unit)?,
    onOpen: (SettingsPage) -> Unit,
    onAction: (SettingsAction) -> Unit,
) {
    when (page) {
        SettingsPage.Forum -> ForumPage(state, onBack, onAction)
        SettingsPage.Appearance -> AppearancePage(state.appearance, fonts, onBack, onOpen, onAction)
        SettingsPage.Notifications -> NotificationsPage(state, onBack, onAction)
        SettingsPage.Cache -> CachePage(state, onBack, onAction)
        SettingsPage.Other -> OtherPage(state, onBack, onOpen, onAction)
        SettingsPage.About -> AboutPage(onBack)
        SettingsPage.Fonts -> FontsPage(fonts, onBack, onAction)
        SettingsPage.Transfer -> TransferPage(transfer, onBack, onAction)
    }
}

/** 设置: the pages, each with a summary of its values, then 更新, 意见反馈 and 关于. */
@Composable
private fun HomePage(
    state: SettingsState,
    checkingUpdates: Boolean,
    fonts: FontsState,
    scroll: ScrollState,
    selected: SettingsPage?,
    onOpen: (SettingsPage) -> Unit,
    onAction: (SettingsAction) -> Unit,
) {
    val cacheSizes = choices(R.array.pref_cache_size_values, R.array.pref_cache_size_titles)
    PageScaffold("设置", onBack = { onAction(SettingsAction.Close) }, scroll) {
        SettingsGroup {
            for (page in SettingsPage.entries.filter { it.parent == null } - SettingsPage.About) {
                // What each page holds, as it is set now.
                val summary = when (page) {
                    SettingsPage.Forum ->
                        "${state.forums.size} 个版面 · 小尾巴${if (state.addTail) "已开启" else "未开启"}"
                    SettingsPage.Appearance -> appearanceSummary(state.appearance, fonts.chosenName.takeIf { fonts.chosen.isNotEmpty() })
                    SettingsPage.Notifications -> notificationsSummary(state)
                    SettingsPage.Cache -> "图片缓存 ${cacheSizes.label(state.cacheSizeMb)}"
                    SettingsPage.Other -> "论坛服务器 ${state.forumServer}" + if (state.errorReportMode) " · 排错调试模式" else ""
                    SettingsPage.About, SettingsPage.Fonts, SettingsPage.Transfer -> null
                }
                LinkRow(page.title, summary, page.icon, selected = page == selected) { onOpen(page) }
            }
        }
        SettingsGroup("更新") {
            ActionRow("检查更新", checkSummary(checkingUpdates, state.updatesChecked), R.drawable.ic_system_update) {
                onAction(SettingsAction.CheckUpdates)
            }
            ChoiceRow("更新渠道", UpdateChannel.entries.map { it to it.label }, state.updateChannel, R.drawable.ic_tune) {
                onAction(SettingsAction.ChooseUpdateChannel(it))
            }
            SwitchRow("自动检查更新", state.autoCheckUpdates, "每天检查一次，有新版本时通知", R.drawable.ic_schedule) {
                onAction(SettingsAction.Switch(SettingSwitch.AutoCheckUpdates, it))
            }
        }
        SettingsGroup {
            ActionRow("意见反馈", "在 GitHub 报告问题或提出建议", R.drawable.ic_feedback) { onAction(SettingsAction.Feedback) }
            val context = LocalContext.current
            LinkRow(
                "关于 HiPDA Next",
                HiApplication.getAppVersion() + if (Utils.isFromGooglePlay(context)) " (Google Play)" else "",
                SettingsPage.About.icon,
                selected = selected == SettingsPage.About,
            ) { onOpen(SettingsPage.About) }
        }
    }
}

/** A list setting's choices from its resource arrays: the saved values and their labels. */
@Composable
internal fun choices(values: Int, labels: Int): List<Pair<String, String>> =
    stringArrayResource(values).zip(stringArrayResource(labels))

internal fun List<Pair<String, String>>.label(value: String) = firstOrNull { it.first == value }?.second.orEmpty()

internal val ThemeModes = listOf(
    HiSettingsHelper.THEME_MODE_AUTO to "跟随系统",
    HiSettingsHelper.THEME_MODE_LIGHT to "浅色",
    HiSettingsHelper.THEME_MODE_DARK to "深色",
)

private fun appearanceSummary(appearance: Appearance, font: String?): String {
    val theme = ThemeModes.firstOrNull { it.first == appearance.themeMode }?.second.orEmpty()
    val size = if (appearance.fontScale == TextScale.FOLLOW_SYSTEM) "跟随系统" else "${appearance.fontScale}%"
    return "$theme${if (appearance.black) " · 黑色" else ""} · 字体大小 $size${if (font != null) " · 字体：$font" else ""}"
}

private fun notificationsSummary(state: SettingsState): String {
    if (!state.notifications) return "已关闭"
    val silent = if (state.silentMode) " · 免打扰 ${state.silentBegin}–${state.silentEnd}" else ""
    return "已开启 · 上次检查 ${Utils.shortyTime(state.notificationsChecked)}$silent"
}

/** 检查更新's summary: this version, and when the last check got an answer. */
private fun checkSummary(checking: Boolean, lastCheck: Long): String {
    if (checking) return "正在检查…"
    val summary = "当前版本 ${BuildConfig.VERSION_NAME.substringBefore('+')} (${BuildConfig.VERSION_CODE})"
    return when {
        BuildConfig.DEBUG -> "$summary · 调试版不检查更新"
        lastCheck > 0 -> "$summary · 上次检查 ${Utils.formatDate(Date(lastCheck), "MM-dd HH:mm")}"
        else -> summary
    }
}
