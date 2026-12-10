package com.lichader.hipdanext.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.lichader.hipdanext.async.NetworkReady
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
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The app-wide work the main screen does as it starts. */
class MainScreenStartup @Inject constructor(
    private val settings: HiSettingsHelper,
    private val notiHelper: NotiHelper,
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
        GlideHelper.initDefaultFiles()
        GlideHelper.refreshUserIcon(activity, settings)
        notiHelper.initNotificationChannel()
        val permission = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) UIUtils.toast("未授予通知权限，将无法显示新消息提醒")
        }
        watchNetwork(activity)
        if (!firstStart) return

        NotiWorker.scheduleOrCancelWork(activity.applicationContext, settings)
        UpdateCheckWorker.scheduleOrCancel(activity.applicationContext, updateSettings.autoCheck)
        requestNotificationPermission(activity, permission)
        if (HiApplication.isUpdated()) {
            HiApplication.setUpdated(false)
            UIUtils.showReleaseNotesDialog(activity)
        }
        activity.lifecycleScope.launch { FeedbackDialogs.askAboutCrash(activity, crashLogs) }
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

    /**
     * While the activity lives: a change to another network updates the mobile-data flag, clears the DNS cache and
     * wakes screens. The network there was as the activity started is no change, so an activity made again, as after a
     * rotation, clears and wakes nothing.
     */
    private fun watchNetwork(activity: AppCompatActivity) {
        HiSettingsHelper.updateMobileNetworkStatus(activity)
        val connectivity = activity.getSystemService(ConnectivityManager::class.java) ?: return
        val context = activity.applicationContext
        val callback = object : ConnectivityManager.NetworkCallback() {
            // Called on the system's thread, at once with the network there is too.
            @Volatile
            private var current: Network? = connectivity.activeNetwork

            override fun onAvailable(network: Network) {
                if (network == current) return
                current = network
                HiSettingsHelper.updateMobileNetworkStatus(context)
                // Another network may resolve the forum's hosts differently (TD-30).
                cachedDns.clearCache()
                networkReady.send()
            }

            override fun onLost(network: Network) {
                if (network == current) current = null
            }
        }
        connectivity.registerDefaultNetworkCallback(callback)
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) = connectivity.unregisterNetworkCallback(callback)
        })
    }

    private companion object {
        // Asked at most once per process; the system stops showing the prompt after repeated denials.
        var notificationPermissionAsked = false
    }
}
