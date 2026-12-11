package com.lichader.hipdanext.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.update.UpdateCheck
import com.lichader.hipdanext.data.update.UpdateInstallException
import com.lichader.hipdanext.service.Autostart
import com.lichader.hipdanext.service.NotifyCategory
import com.lichader.hipdanext.ui.feedback.CrashLogDialog
import com.lichader.hipdanext.ui.feedback.CrashLogsDialog
import com.lichader.hipdanext.ui.feedback.FeedbackMessage
import com.lichader.hipdanext.ui.feedback.FeedbackQuestionDialog
import com.lichader.hipdanext.ui.feedback.FeedbackViewModel
import com.lichader.hipdanext.ui.setting.FontsViewModel
import com.lichader.hipdanext.ui.setting.ForumsDialog
import com.lichader.hipdanext.ui.setting.SettingSwitch
import com.lichader.hipdanext.ui.setting.SettingsAction
import com.lichader.hipdanext.ui.setting.SettingsDialog
import com.lichader.hipdanext.ui.setting.SettingsPage
import com.lichader.hipdanext.ui.setting.SettingsScreen
import com.lichader.hipdanext.ui.setting.SettingsState
import com.lichader.hipdanext.ui.setting.SettingsTransferViewModel
import com.lichader.hipdanext.ui.setting.SettingsViewModel
import com.lichader.hipdanext.ui.setting.TaskDialog
import com.lichader.hipdanext.ui.setting.TimeDialog
import com.lichader.hipdanext.ui.setting.TransferEvent
import com.lichader.hipdanext.ui.setting.UpdateDownloadDialog
import com.lichader.hipdanext.ui.setting.UpdateOfferDialog
import com.lichader.hipdanext.ui.setting.UpdateViewModel
import com.lichader.hipdanext.ui.setting.importFont
import com.lichader.hipdanext.ui.setting.shareSettingsFile
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.utils.UIUtils
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

/**
 * 设置, drawn in Compose. The settings live in [SettingsViewModel] and the update check in [UpdateViewModel]; this
 * screen shows the dialogs and system pickers they need.
 */
@AndroidEntryPoint
class SettingActivity : AppCompatActivity() {

    // 字体大小 takes the place of the system's text size.
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(TextScale.wrap(this, newBase))

    @Inject lateinit var settings: HiSettingsHelper

    private val viewModel: SettingsViewModel by viewModels()
    private val updates: UpdateViewModel by viewModels()
    private val fonts: FontsViewModel by viewModels()
    private val transfer: SettingsTransferViewModel by viewModels()
    private val feedback: FeedbackViewModel by viewModels()
    private var firstResume = true

    // Returns from the system setting that lets HiPDA Next install apps.
    private val installPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (updates.canInstall()) updates.resumeInstall() else UIUtils.toast("没有允许 HiPDA Next 安装应用，无法更新")
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) UIUtils.toast("未授予通知权限，将无法显示新消息提醒")
    }

    private val fontFile: ActivityResultLauncher<String> = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        lifecycleScope.launch { if (importFont(this@SettingActivity, uri)) fonts.reload() }
    }

    private val settingsFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { transfer.read(it) }

    private val ringtone = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data ?: return@registerForActivityResult
        val uri = IntentCompat.getParcelableExtra(data, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        viewModel.setNotificationSound(uri?.toString().orEmpty())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val checking by updates.checking.collectAsStateWithLifecycle()
            val fontsState by fonts.state.collectAsStateWithLifecycle()
            val transferState by transfer.state.collectAsStateWithLifecycle()
            var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
            HiPdaTheme(black = state.appearance.black, wallpaperColors = state.appearance.wallpaperColors) {
                SettingsScreen(
                    state,
                    checking,
                    fontsState,
                    transferState,
                    when {
                        intent.getBooleanExtra(EXTRA_FONTS, false) -> SettingsPage.Fonts
                        intent.getBooleanExtra(EXTRA_APPEARANCE, false) -> SettingsPage.Appearance
                        else -> null
                    },
                ) { action ->
                    when (action) {
                        SettingsAction.ChooseForums -> dialog = SettingsDialog.Forums
                        SettingsAction.ChooseSilentBegin -> dialog = SettingsDialog.SilentBegin
                        SettingsAction.ChooseSilentEnd -> dialog = SettingsDialog.SilentEnd
                        else -> onAction(action)
                    }
                }
                Dialogs(dialog, state) { dialog = null }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    updates.results.collect {
                        showUpdateResult(it)
                        viewModel.reload()
                    }
                }
                launch { updates.installFailures.collect(::showInstallFailure) }
                launch { transfer.events.collect(::onTransferEvent) }
                launch { feedback.urls.collect { UIUtils.openUrlInApp(this@SettingActivity, it) } }
                launch {
                    feedback.messages.collect {
                        when (it) {
                            is FeedbackMessage.Toast -> UIUtils.toast(it.text)
                            is FeedbackMessage.Error -> UIUtils.errorSnack(findViewById(android.R.id.content), it.text, it.detail)
                        }
                    }
                }
            }
        }
        // The update notification opens the settings to check at once.
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_CHECK_UPDATE, false)) updates.check()
    }

    override fun onResume() {
        super.onResume()
        if (firstResume) firstResume = false else viewModel.returned()
    }

    /** The dialogs over the settings: [dialog], opened from a row and closed by [onClose], and those the view models keep. */
    @Composable
    private fun Dialogs(dialog: SettingsDialog?, state: SettingsState, onClose: () -> Unit) {
        when (dialog) {
            SettingsDialog.Forums -> ForumsDialog(state.forums, viewModel::setForums, onClose)
            SettingsDialog.SilentBegin -> TimeDialog("免打扰开始", state.silentBegin, viewModel::setSilentBegin, onClose)
            SettingsDialog.SilentEnd -> TimeDialog("免打扰结束", state.silentEnd, viewModel::setSilentEnd, onClose)
            null -> Unit
        }
        val task by viewModel.task.collectAsStateWithLifecycle()
        task?.let { TaskDialog(it, viewModel::closeTask) }
        val offer by updates.offer.collectAsStateWithLifecycle()
        offer?.let { UpdateOfferDialog(it, onInstall = { install(it) }, onDismiss = updates::closeOffer) }
        val download by updates.download.collectAsStateWithLifecycle()
        download?.let { UpdateDownloadDialog(it, updates::cancelInstall) }
        val logs by feedback.logs.collectAsStateWithLifecycle()
        logs?.let { CrashLogsDialog(it, feedback::openLog, feedback::deleteLog, feedback::closeLogs) }
        val log by feedback.openedLog.collectAsStateWithLifecycle()
        log?.let { CrashLogDialog(it, feedback::closeLog) }
        val question by feedback.feedbackQuestion.collectAsStateWithLifecycle()
        question?.let { FeedbackQuestionDialog(it, feedback::answerFeedback, feedback::closeFeedbackQuestion) }
    }

    private fun onAction(action: SettingsAction) {
        when (action) {
            SettingsAction.Close -> finish()
            is SettingsAction.Switch -> {
                viewModel.toggle(action.switch, action.on)
                if (action.switch == SettingSwitch.Notifications && action.on) requestNotificationPermission()
            }
            // The screen opens these dialogs itself.
            SettingsAction.ChooseForums, SettingsAction.ChooseSilentBegin, SettingsAction.ChooseSilentEnd -> Unit
            is SettingsAction.TailText -> if (!viewModel.setTailText(action.text)) {
                UIUtils.toast("小尾巴文字限制最长 ${HiSettingsHelper.MAX_TAIL_TEXT_LENGTH} 字符，中文视为 2 个字符")
            }
            is SettingsAction.TailUrl -> viewModel.setTailUrl(action.url)
            is SettingsAction.ChangeAppearance -> viewModel.changeAppearance(action.appearance)
            is SettingsAction.ChooseFont -> fonts.choose(action.name)
            is SettingsAction.DeleteFont -> if (!fonts.delete(action.name)) UIUtils.toast(action.name + " 删除失败")
            is SettingsAction.DownloadFont -> fonts.download(action.font)
            SettingsAction.CancelFontDownload -> fonts.cancelDownload()
            SettingsAction.RetryFontDownload -> fonts.retry()
            is SettingsAction.OpenFontProject -> UIUtils.openUrlInApp(this, action.font.project)
            SettingsAction.ImportFont -> fontFile.launch("*/*")
            SettingsAction.ChooseSound -> chooseSound()
            is SettingsAction.OpenNotifyCategory -> if (NotifyCategory.hasChannels) {
                startActivity(NotifyCategory.settingsIntent(this, action.category))
            }
            is SettingsAction.SwitchNotifyCategory -> viewModel.setCategoryOn(action.category, action.on)
            SettingsAction.OpenAutostart -> Autostart.openSettings(this)
            SettingsAction.HideAutostartCard -> viewModel.hideAutostartCard()
            is SettingsAction.CacheSize -> viewModel.setCacheSize(action.megabytes)
            // A second tap while one is under way starts nothing.
            SettingsAction.ClearImageCache -> viewModel.clearImageCache()
            SettingsAction.UpdateForumServer -> viewModel.updateForumServer()
            SettingsAction.CrashLogs -> feedback.showLogs()
            SettingsAction.ExportSettings -> transfer.export()
            SettingsAction.ImportSettings -> {
                transfer.clearError()
                settingsFile.launch(arrayOf("*/*"))
            }
            SettingsAction.ConfirmImport -> transfer.confirm()
            SettingsAction.CancelImport -> transfer.cancel()
            SettingsAction.CheckUpdates -> updates.check()
            is SettingsAction.ChooseUpdateChannel -> viewModel.setUpdateChannel(action.channel)
            SettingsAction.Feedback -> feedback.giveFeedback()
        }
    }

    private fun onTransferEvent(event: TransferEvent) {
        when (event) {
            is TransferEvent.Share -> shareSettingsFile(this, event.file)
            TransferEvent.Imported -> {
                viewModel.returned()
                fonts.reload()
                if (settings.isNotiTaskEnabled) requestNotificationPermission()
            }
            TransferEvent.FontDownloaded -> fonts.reload()
            is TransferEvent.Message -> UIUtils.toast(event.text)
        }
    }

    private fun chooseSound() {
        val existing = viewModel.state.value.notificationSound
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_NOTIFICATION_URI)
            // Empty selects 无.
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, if (existing.isEmpty()) null else existing.toUri())
        try {
            ringtone.launch(intent)
        } catch (e: ActivityNotFoundException) {
            // Some phones have no ringtone picker.
            UIUtils.toast("没有找到选择提示音的应用")
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun showUpdateResult(result: UpdateCheck) {
        val label = result.channel.label
        val message = when (result) {
            // Offered in its dialog.
            is UpdateCheck.Available -> return
            is UpdateCheck.UpToDate -> "已是最新版本（$label ${result.manifest.version}）"
            is UpdateCheck.Unavailable -> when (result.reason) {
                UpdateCheck.Reason.DEBUG_BUILD -> "调试版不检查更新"
                UpdateCheck.Reason.NOT_FOUND -> "${label}暂时没有更新信息，请稍后再试"
                UpdateCheck.Reason.INVALID -> "${label}的更新信息无效，请稍后再试"
                UpdateCheck.Reason.NETWORK -> "无法连接 GitHub，请稍后再试"
            }
        }
        UIUtils.toast(message)
    }

    private fun install(available: UpdateCheck.Available) {
        if (updates.install(available) || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        // Android asks once whether HiPDA Next may install apps; the install carries on when the user comes back.
        UIUtils.toast("请允许 HiPDA Next 安装应用，然后返回")
        installPermission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:$packageName".toUri()))
    }

    private fun showInstallFailure(reason: UpdateInstallException.Reason) {
        UIUtils.toast(
            when (reason) {
                UpdateInstallException.Reason.MISMATCH -> "下载的文件和更新信息不符，请稍后再试"
                UpdateInstallException.Reason.SIGNER -> "更新的签名和已安装的应用不同，无法安装"
                UpdateInstallException.Reason.INSTALLER -> "系统安装程序出错，请稍后再试"
                UpdateInstallException.Reason.NOT_FOUND -> "更新文件暂时不在，请稍后再试"
                UpdateInstallException.Reason.NETWORK -> "下载失败，请稍后再试"
            },
        )
    }

    companion object {
        /** An extra that makes the screen check for an update at once, as the update notification does. */
        const val EXTRA_CHECK_UPDATE = "check_update"

        /** An extra that opens the screen at 外观与字号. */
        const val EXTRA_APPEARANCE = "appearance"

        /** An extra that opens the screen at 自定义字体. */
        const val EXTRA_FONTS = "fonts"

        /** Opens the settings at 自定义字体. */
        fun fontsIntent(context: Context): Intent = Intent(context, SettingActivity::class.java).putExtra(EXTRA_FONTS, true)
    }
}
