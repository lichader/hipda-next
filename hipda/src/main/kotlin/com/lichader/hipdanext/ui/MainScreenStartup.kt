package com.lichader.hipdanext.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.lichader.hipdanext.async.NetworkReady
import com.lichader.hipdanext.async.TaskHelper
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.feedback.CrashLogs
import com.lichader.hipdanext.data.update.UpdateSettings
import com.lichader.hipdanext.glide.GlideHelper
import com.lichader.hipdanext.okhttp.CachedDns
import com.lichader.hipdanext.service.NotiHelper
import com.lichader.hipdanext.service.NotiWorker
import com.lichader.hipdanext.service.UpdateCheckWorker
import com.lichader.hipdanext.ui.feedback.FeedbackDialogs
import com.lichader.hipdanext.utils.UIUtils
import com.vanniktech.emoji.EmojiHandler
import javax.inject.Inject

/**
 * The app-wide work a main screen does as it starts: the current main screen and the redesigned one share it while
 * both exist.
 */
class MainScreenStartup @Inject constructor(
    private val settings: HiSettingsHelper,
    private val notiHelper: NotiHelper,
    private val taskHelper: TaskHelper,
    private val updateSettings: UpdateSettings,
    private val crashLogs: CrashLogs,
    private val cachedDns: CachedDns,
    private val networkReady: NetworkReady,
) {

    /**
     * Call from the activity's onCreate, before it starts: it registers for the notification permission's answer.
     * [firstStart] is false when the activity is recreated, as after a rotation; the one-off work is skipped then.
     */
    fun onCreate(activity: AppCompatActivity, firstStart: Boolean) {
        GlideHelper.initDefaultFiles(settings)
        GlideHelper.refreshUserIcon(activity, settings)
        EmojiHandler.init(UIUtils.isInLightThemeMode(activity))
        notiHelper.initNotificationChannel()
        val permission = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) UIUtils.toast("未授予通知权限，将无法显示新消息提醒")
        }
        watchNetwork(activity)
        if (!firstStart) return

        taskHelper.updateImageHost()
        taskHelper.runDailyTask(false)
        NotiWorker.scheduleOrCancelWork(activity.applicationContext, settings)
        UpdateCheckWorker.scheduleOrCancel(activity.applicationContext, updateSettings.autoCheck)
        requestNotificationPermission(activity, permission)
        if (HiApplication.isUpdated()) {
            HiApplication.setUpdated(false)
            UIUtils.showReleaseNotesDialog(activity)
        }
        crashLogs.unasked()?.let { FeedbackDialogs.askAboutCrash(activity, crashLogs, it) }
    }

    private fun requestNotificationPermission(activity: AppCompatActivity, permission: ActivityResultLauncher<String>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !notificationPermissionAsked &&
            settings.isNotiTaskEnabled &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionAsked = true
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** While the activity lives: a new network updates the mobile-data flag, clears the DNS cache and wakes screens. */
    @Suppress("DEPRECATION") // CONNECTIVITY_ACTION is what the current main screen has always listened to.
    private fun watchNetwork(activity: AppCompatActivity) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                HiSettingsHelper.updateMobileNetworkStatus(context)
                // Another network may resolve the forum's hosts differently (TD-30).
                cachedDns.clearCache()
                networkReady.send()
            }
        }
        activity.registerReceiver(receiver, IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION))
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) = activity.unregisterReceiver(receiver)
        })
    }

    private companion object {
        // Asked at most once per process; the system stops showing the prompt after repeated denials.
        var notificationPermissionAsked = false
    }
}
