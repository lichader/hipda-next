package com.lichader.hipdanext.ui.setting

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.update.UpdateChannel
import com.lichader.hipdanext.data.update.UpdateSettings
import com.lichader.hipdanext.glide.GlideHelper
import com.lichader.hipdanext.okhttp.OkHttpHelper
import com.lichader.hipdanext.service.NotiWorker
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Every setting the settings screens show, as it is saved. */
data class SettingsState(
    // 论坛选项
    val forums: List<Int>,
    val freqMenus: Set<String>,
    val addTail: Boolean,
    val tailText: String,
    val tailUrl: String,
    val blacklistSize: Int,
    val blacklistSynced: Date?,
    // 外观与字号
    val appearance: Appearance,
    // 用户界面
    val avatarLoadType: String,
    val font: String,
    val screenOrientation: Int,
    val newMainScreen: Boolean,
    val newThreadScreen: Boolean,
    val circleAvatar: Boolean,
    val appBarCollapsible: Boolean,
    val fabAutoHide: Boolean,
    val fabLeftSide: Boolean,
    val clickEffect: Boolean,
    // 消息通知
    val notifications: Boolean,
    val notificationsChecked: Date?,
    /** The notification sound's address; empty for none. */
    val notificationSound: String,
    val silentMode: Boolean,
    val silentBegin: String,
    val silentEnd: String,
    // 图片与缓存
    val cacheSizeMb: String,
    // 其它
    val forumServer: String,
    val errorReportMode: Boolean,
    val encodeUtf8: Boolean,
    // 更新
    val updateChannel: UpdateChannel,
    val autoCheckUpdates: Boolean,
    /** When a check for updates last got an answer, in milliseconds since the epoch; 0 if never. */
    val updatesChecked: Long,
)

/** The settings that are switches. */
enum class SettingSwitch {
    AddTail, NewMainScreen, NewThreadScreen, CircleAvatar, AppBarCollapsible, FabAutoHide, FabLeftSide, ClickEffect,
    Notifications, SilentMode, ErrorReportMode, EncodeUtf8, AutoCheckUpdates,
}

/** How clearing a cache ended: the message to show, and whether it is an error. */
data class CacheCleared(val message: String, val error: Boolean)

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
    private val okHttp: OkHttpHelper,
) : ViewModel() {

    /** The settings that need a restart or a new main screen, as they were when the screen opened. */
    private val opened = Restartable(settings)
    private var cacheCleared = false

    private val _state: MutableStateFlow<SettingsState>
    val state: StateFlow<SettingsState>

    private val _cacheResults = Channel<CacheCleared>(Channel.BUFFERED)

    /** How each cache clearing ended. */
    val cacheResults: Flow<CacheCleared> = _cacheResults.receiveAsFlow()

    init {
        // Showing the preference screens saved these defaults; posts take the tail from the saved text.
        val prefs = settings.sharedPref
        if (!prefs.contains(HiSettingsHelper.PERF_TAILTEXT)) settings.tailText = context.getString(R.string.default_tail_text)
        if (!prefs.contains(HiSettingsHelper.PERF_TAILURL)) settings.tailUrl = context.getString(R.string.default_tail_url)
        if (!prefs.contains(UpdateSettings.KEY_CHANNEL)) updateSettings.channel = updateSettings.channel
        _state = MutableStateFlow(read())
        state = _state.asStateFlow()
    }

    private fun read() = SettingsState(
        forums = settings.forums.toList(),
        freqMenus = settings.freqMenus.toSet(),
        addTail = settings.isAddTail,
        tailText = settings.tailText,
        tailUrl = settings.tailUrl,
        blacklistSize = settings.blacklists.size,
        blacklistSynced = settings.blacklistSyncTime,
        appearance = readAppearance(settings),
        avatarLoadType = settings.avatarLoadType,
        font = settings.font,
        screenOrientation = settings.screenOrietation,
        newMainScreen = settings.isNewMainScreen,
        newThreadScreen = settings.isNewThreadScreen,
        circleAvatar = settings.isCircleAvatar,
        appBarCollapsible = settings.isAppBarCollapsible,
        fabAutoHide = settings.isFabAutoHide,
        fabLeftSide = settings.isFabLeftSide,
        clickEffect = settings.isClickEffect,
        notifications = settings.isNotiTaskEnabled,
        notificationsChecked = settings.notiJobLastRunTime,
        notificationSound = settings.getStringValue(HiSettingsHelper.PERF_NOTI_SOUND, ""),
        silentMode = settings.getBooleanValue(HiSettingsHelper.PERF_NOTI_SILENT_MODE, false),
        silentBegin = settings.silentBegin,
        silentEnd = settings.silentEnd,
        cacheSizeMb = settings.getStringValue(HiSettingsHelper.PERF_CACHE_SIZE_IN_MB, DEFAULT_CACHE_SIZE_MB),
        forumServer = settings.forumServer,
        errorReportMode = settings.isErrorReportMode,
        encodeUtf8 = settings.isEncodeUtf8,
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
            SettingSwitch.NewMainScreen -> settings.setBooleanValue(HiSettingsHelper.PERF_NEW_MAIN_SCREEN, on)
            SettingSwitch.NewThreadScreen -> settings.setBooleanValue(HiSettingsHelper.PERF_NEW_THREAD_SCREEN, on)
            SettingSwitch.CircleAvatar -> {
                settings.setBooleanValue(HiSettingsHelper.PERF_CIRCLE_AVATAR, on)
                GlideHelper.initDefaultFiles(settings)
            }
            SettingSwitch.AppBarCollapsible -> settings.setBooleanValue(HiSettingsHelper.PERF_APP_BAR_COLLAPSIBLE, on)
            SettingSwitch.FabAutoHide -> settings.setBooleanValue(HiSettingsHelper.PERF_FAB_AUTO_HIDE, on)
            SettingSwitch.FabLeftSide -> settings.setBooleanValue(HiSettingsHelper.PERF_FAB_LEFT_SIDE, on)
            SettingSwitch.ClickEffect -> settings.setBooleanValue(HiSettingsHelper.PERF_CLICK_EFFECT, on)
            SettingSwitch.Notifications -> {
                settings.isNotiTaskEnabled = on
                NotiWorker.scheduleOrCancelWork(context, settings)
            }
            SettingSwitch.SilentMode -> settings.setBooleanValue(HiSettingsHelper.PERF_NOTI_SILENT_MODE, on)
            SettingSwitch.ErrorReportMode -> settings.isErrorReportMode = on
            SettingSwitch.EncodeUtf8 -> settings.isEncodeUtf8 = on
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

    fun setFreqMenus(menus: Set<String>) {
        settings.freqMenus = menus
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

    fun setAvatarLoadType(type: String) {
        settings.avatarLoadType = type
        changed()
    }

    fun setFont(font: String) {
        settings.font = font
        changed()
    }

    fun setScreenOrientation(orientation: Int) {
        settings.screenOrietation = orientation
        changed()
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

    /** The forum server was reset elsewhere, by refreshing the image host. */
    fun forumServerUpdated() = changed()

    /** 清除图片缓存: the downloaded images and avatars. */
    fun clearImageCache() = clearCache("图片和头像缓存已经清除") {
        GlideHelper.clearAvatarFiles()
        Utils.clearExternalCache()
    }

    /** 清除网络缓存: the cookies and the HTTP cache. */
    fun clearNetworkCache() = clearCache("网络缓存已经清除") {
        okHttp.clearCookies()
        Utils.clearOkhttpCache(okHttp.client)
    }

    private fun clearCache(done: String, clear: () -> Unit) {
        // Even a failed attempt may have cleared some, so the app restarts on the way back.
        cacheCleared = true
        askMainScreen()
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { clear() }
                CacheCleared(done, error = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CacheCleared("发生错误 : " + e.message, error = true)
            }
            _cacheResults.send(result)
        }
    }

    private fun changed() {
        reload()
        askMainScreen()
    }

    /** What the main screen does on the way back: restart, recreate itself, or reload its list. */
    private fun askMainScreen() {
        HiApplication.setSettingStatus(
            when {
                cacheCleared || settings.font != opened.font || settings.isNewMainScreen != opened.newMainScreen ->
                    HiApplication.RESTART
                settings.screenOrietation != opened.screenOrientation || settings.forums != opened.forums ||
                    settings.freqMenus != opened.freqMenus || settings.forumServer != opened.forumServer ->
                    HiApplication.RECREATE
                else -> HiApplication.RELOAD
            },
        )
    }

    /** The settings a change of which restarts the app or recreates its main screen. */
    private class Restartable(settings: HiSettingsHelper) {
        val font: String = settings.font
        val newMainScreen = settings.isNewMainScreen
        val screenOrientation = settings.screenOrietation
        val forums = settings.forums.toList()
        val freqMenus = settings.freqMenus.toSet()
        val forumServer: String = settings.forumServer
    }

    private companion object {
        /** The image cache's size until the user chooses one, as the image loader takes it. */
        const val DEFAULT_CACHE_SIZE_MB = "500"
    }
}
