package com.lichader.hipdanext.ui.setting

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.site.ForumServerRepository
import com.lichader.hipdanext.data.update.UpdateChannel
import com.lichader.hipdanext.data.update.UpdateSettings
import com.lichader.hipdanext.glide.GlideHelper
import com.lichader.hipdanext.service.Autostart
import com.lichader.hipdanext.service.NotiWorker
import com.lichader.hipdanext.service.NotifyCategory
import com.lichader.hipdanext.service.UpdateCheckWorker
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.ui.main.Appearance
import com.lichader.hipdanext.ui.main.readAppearance
import com.lichader.hipdanext.ui.main.saveAppearance
import com.lichader.hipdanext.utils.Utils
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Every setting the settings screens show, as it is saved. */
data class SettingsState(
    // 论坛选项
    val forums: List<Int>,
    val addTail: Boolean,
    val tailText: String,
    val tailUrl: String,
    // 外观与字号
    val appearance: Appearance,
    // 用户界面
    // 消息通知
    val notifications: Boolean,
    val notificationsChecked: Date?,
    /** The notification sound's address; empty for none. */
    val notificationSound: String,
    val silentMode: Boolean,
    val silentBegin: String,
    val silentEnd: String,
    /** Each kind of notification, and whether it shows, as the system has it. */
    val notifyCategories: List<CategoryState>,
    /** The card asking to allow the app to start by itself, on phones that need it, until the user hides it. */
    val autostartCard: Boolean,
    // 图片与缓存
    val cacheSizeMb: String,
    // 其它
    val forumServer: String,
    val errorReportMode: Boolean,
    // 更新
    val updateChannel: UpdateChannel,
    val autoCheckUpdates: Boolean,
    /** When a check for updates last got an answer, in milliseconds since the epoch; 0 if never. */
    val updatesChecked: Long,
)

/** A kind of notification, and whether it shows ([NotifyCategory.isOn]). */
data class CategoryState(val category: NotifyCategory, val on: Boolean)

/** The settings that are switches. */
enum class SettingSwitch {
    AddTail, Notifications, SilentMode, ErrorReportMode, AutoCheckUpdates,
}

/**
 * 清除图片缓存 or 论坛服务器: its [message] while it runs, then, once [done], how it ended, which shows for
 * [shownMillis] or until the user closes it.
 */
data class SettingsTask(val message: String, val done: Boolean = false, val error: Boolean = false, val shownMillis: Long = 0)

/**
 * The settings screens: reads every setting from [HiSettingsHelper] and [UpdateSettings], saves changes under the
 * same keys, and does what a change needs, as the preference screens did. The main screen restarts, recreates or
 * reloads itself on the way back, as the changes since the screen opened ask.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: HiSettingsHelper,
    private val updateSettings: UpdateSettings,
    private val server: ForumServerRepository,
    private val errors: ForumErrorFormatter,
) : ViewModel() {

    /** The settings that need a restart or a new main screen, as they were when the screen opened. */
    private val opened = Restartable(settings)
    private var cacheCleared = false
    private var cacheJob: Job? = null
    private var serverJob: Job? = null

    private val _state: MutableStateFlow<SettingsState>
    val state: StateFlow<SettingsState>

    private val _task = MutableStateFlow<SettingsTask?>(null)

    /** The cache clearing or forum server update under way, or how it ended, while the screen shows it. */
    val task: StateFlow<SettingsTask?> = _task.asStateFlow()

    init {
        // Showing the preference screens saved these defaults; posts take the tail from the saved text.
        val prefs = settings.sharedPref
        if (!prefs.contains(HiSettingsHelper.PERF_TAILTEXT)) settings.tailText = context.getString(R.string.default_tail_text)
        if (!prefs.contains(HiSettingsHelper.PERF_TAILURL)) settings.tailUrl = context.getString(R.string.default_tail_url)
        if (!prefs.contains(UpdateSettings.KEY_CHANNEL)) updateSettings.channel = updateSettings.channel
        // The categories' channels exist before any notification, so each opens in the system's settings.
        NotifyCategory.createChannels(context)
        _state = MutableStateFlow(read())
        state = _state.asStateFlow()
    }

    private fun read() = SettingsState(
        forums = settings.forums.toList(),
        addTail = settings.isAddTail,
        tailText = settings.tailText,
        tailUrl = settings.tailUrl,
        appearance = readAppearance(settings),
        notifications = settings.isNotiTaskEnabled,
        notificationsChecked = settings.notiJobLastRunTime,
        notificationSound = settings.getStringValue(HiSettingsHelper.PERF_NOTI_SOUND, ""),
        silentMode = settings.getBooleanValue(HiSettingsHelper.PERF_NOTI_SILENT_MODE, false),
        silentBegin = settings.silentBegin,
        silentEnd = settings.silentEnd,
        notifyCategories = NotifyCategory.entries.map { CategoryState(it, NotifyCategory.isOn(context, it)) },
        autostartCard = settings.isNotiTaskEnabled && Autostart.needed() &&
            !settings.getBooleanValue(HiSettingsHelper.PERF_AUTOSTART_CARD_HIDDEN, false),
        cacheSizeMb = settings.getStringValue(HiSettingsHelper.PERF_CACHE_SIZE_IN_MB, DEFAULT_CACHE_SIZE_MB),
        forumServer = settings.forumServer,
        errorReportMode = settings.isErrorReportMode,
        updateChannel = updateSettings.channel,
        autoCheckUpdates = updateSettings.autoCheck,
        updatesChecked = updateSettings.lastCheckMillis,
    )

    /** Reads the settings again, as other screens and the update check may have changed some. */
    fun reload() {
        _state.value = read()
    }

    /** Back from another screen, such as the blacklist: the main screen reloads at least, as before. */
    fun returned() {
        reload()
        askMainScreen()
    }

    fun toggle(switch: SettingSwitch, on: Boolean) {
        when (switch) {
            SettingSwitch.AddTail -> settings.isAddTail = on
            SettingSwitch.Notifications -> {
                settings.isNotiTaskEnabled = on
                NotiWorker.scheduleOrCancelWork(context, settings)
            }
            SettingSwitch.SilentMode -> settings.setBooleanValue(HiSettingsHelper.PERF_NOTI_SILENT_MODE, on)
            SettingSwitch.ErrorReportMode -> settings.isErrorReportMode = on
            SettingSwitch.AutoCheckUpdates -> {
                updateSettings.autoCheck = on
                UpdateCheckWorker.scheduleOrCancel(context, on)
            }
        }
        changed()
    }

    fun setForums(forums: List<Int>) {
        settings.forums = forums
        changed()
    }

    /** Saves the tail's text, unless it is longer than the forum allows; returns whether it was saved. */
    fun setTailText(text: String): Boolean {
        if (Utils.getWordCount(text) > HiSettingsHelper.MAX_TAIL_TEXT_LENGTH) return false
        settings.tailText = text
        changed()
        return true
    }

    fun setTailUrl(url: String) {
        settings.tailUrl = url
        changed()
    }

    fun changeAppearance(new: Appearance) {
        saveAppearance(settings, _state.value.appearance, new)
        changed()
    }

    /** Before Android 8, the app's own switch of [category]. */
    fun setCategoryOn(category: NotifyCategory, on: Boolean) {
        NotifyCategory.setOn(context, category, on)
        reload()
    }

    /** 不再提示: the autostart card doesn't show again. */
    fun hideAutostartCard() {
        settings.setBooleanValue(HiSettingsHelper.PERF_AUTOSTART_CARD_HIDDEN, true)
        reload()
    }

    /** [sound] is the sound's address, or empty for none. */
    fun setNotificationSound(sound: String) {
        settings.setStringValue(HiSettingsHelper.PERF_NOTI_SOUND, sound)
        changed()
    }

    fun setSilentBegin(time: String) {
        settings.setStringValue(HiSettingsHelper.PERF_NOTI_SILENT_BEGIN, time)
        changed()
    }

    fun setSilentEnd(time: String) {
        settings.setStringValue(HiSettingsHelper.PERF_NOTI_SILENT_END, time)
        changed()
    }

    fun setCacheSize(megabytes: String) {
        settings.setStringValue(HiSettingsHelper.PERF_CACHE_SIZE_IN_MB, megabytes)
        changed()
    }

    fun setUpdateChannel(channel: UpdateChannel) {
        updateSettings.channel = channel
        changed()
    }

    /**
     * 论坛服务器: resets the forum server and reads the image host from the site. As before, it goes on even if the
     * screen goes.
     */
    /** Updates the servers, unless an update is under way; returns whether this call started one. */
    fun updateForumServer(): Boolean {
        if (serverJob?.isActive == true) return false
        _task.value = SettingsTask("正在更新...")
        serverJob = viewModelScope.launch {
            val result = withContext(NonCancellable) {
                try {
                    server.update(force = true)
                    changed()
                    SettingsTask("服务器已更新 \n\n论坛:${settings.forumServer}\n图片:${settings.imageHost}", done = true, shownMillis = 2000)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    SettingsTask("发生错误 : " + errors.format(e), done = true, error = true, shownMillis = ERROR_SHOWN_MILLIS)
                }
            }
            _task.value = result
        }
        return true
    }

    /** 清除图片缓存: the downloaded images and avatars, unless a clearing is under way; returns whether this call started one. */
    fun clearImageCache(): Boolean = clearCache("图片和头像缓存已经清除") {
        GlideHelper.clearAvatarFiles()
        Utils.clearExternalCache()
    }

    private fun clearCache(done: String, clear: () -> Unit): Boolean {
        if (cacheJob?.isActive == true) return false
        // Even a failed attempt may have cleared some, so the app restarts on the way back.
        cacheCleared = true
        askMainScreen()
        _task.value = SettingsTask("正在处理...")
        cacheJob = viewModelScope.launch {
            _task.value = try {
                withContext(Dispatchers.IO) { clear() }
                SettingsTask(done, done = true, shownMillis = 1000)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SettingsTask("发生错误 : " + e.message, done = true, error = true, shownMillis = ERROR_SHOWN_MILLIS)
            }
        }
        return true
    }

    /** Closes how a task ended; one under way stays. */
    fun closeTask() {
        if (_task.value?.done == true) _task.value = null
    }

    private fun changed() {
        reload()
        askMainScreen()
    }

    /** What the main screen does on the way back: restart, recreate itself, or reload its list. */
    private fun askMainScreen() {
        HiApplication.setSettingStatus(
            when {
                cacheCleared -> HiApplication.RESTART
                settings.forums != opened.forums || settings.forumServer != opened.forumServer ->
                    HiApplication.RECREATE
                else -> HiApplication.RELOAD
            },
        )
    }

    /**
     * The settings a change of which recreates the main screen. The font and the text size need nothing here: every
     * screen made with others is made again when it shows (TextScale).
     */
    private class Restartable(settings: HiSettingsHelper) {
        val forums = settings.forums.toList()
        val forumServer: String = settings.forumServer
    }

    private companion object {
        /** The image cache's size until the user chooses one, as the image loader takes it. */
        const val DEFAULT_CACHE_SIZE_MB = "500"

        /** How long a task's error shows. */
        const val ERROR_SHOWN_MILLIS = 3000L
    }
}
