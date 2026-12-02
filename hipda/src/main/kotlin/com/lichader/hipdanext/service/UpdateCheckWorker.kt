package com.lichader.hipdanext.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lichader.hipdanext.BuildConfig
import com.lichader.hipdanext.R
import com.lichader.hipdanext.data.update.UpdateCheck
import com.lichader.hipdanext.data.update.UpdateChecker
import com.lichader.hipdanext.data.update.UpdateSettings
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.setting.SettingMainFragment
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * The daily update check (docs/update-channels.md): checks the chosen channel and, the first time it finds a given
 * newer build, shows a notification that opens the check on the settings screen. A failed check stays quiet.
 */
@HiltWorker
class UpdateCheckWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val checker: UpdateChecker,
    private val settings: UpdateSettings,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!settings.autoCheck) return Result.success()
        val check = checker.check(settings.channel)
        if (check !is UpdateCheck.Unavailable) settings.lastCheckMillis = System.currentTimeMillis()
        if (shouldNotify(check, settings.notifiedVersionCode)) {
            check as UpdateCheck.Available
            showNotification(applicationContext, check)
            settings.notifiedVersionCode = check.manifest.versionCode
        }
        // Only a network problem may pass soon; anything else waits for tomorrow's check.
        return if (check is UpdateCheck.Unavailable && check.reason == UpdateCheck.Reason.NETWORK) Result.retry() else Result.success()
    }

    companion object {
        private const val WORK_NAME = "update_check"
        private const val CHANNEL_ID = "update"
        private const val NOTIFICATION_ID = 2

        /** Announce a newer build once: not again for the same build, nor for an older one found later. */
        @JvmStatic
        fun shouldNotify(check: UpdateCheck, notifiedVersionCode: Int): Boolean =
            check is UpdateCheck.Available && check.manifest.versionCode > notifiedVersionCode

        /** Runs the check daily while [enabled], with a network; debug builds never check. */
        @JvmStatic
        fun scheduleOrCancel(context: Context, enabled: Boolean) {
            val workManager = WorkManager.getInstance(context)
            if (enabled && !BuildConfig.DEBUG) {
                val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(1, TimeUnit.DAYS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
                workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
            } else {
                workManager.cancelUniqueWork(WORK_NAME)
            }
        }

        private fun showNotification(context: Context, check: UpdateCheck.Available) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                    manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "应用更新", NotificationManager.IMPORTANCE_DEFAULT))
                }
            }
            val intent = Intent(context, SettingActivity::class.java)
                .putExtra(SettingMainFragment.EXTRA_CHECK_UPDATE, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pendingIntent = PendingIntent.getActivity(
                context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_hi)
                .setColor(ContextCompat.getColor(context, R.color.icon_blue))
                .setContentTitle("HiPDA Next 有新版本")
                .setContentText("${check.channel.label} ${check.manifest.version}，点击查看")
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }
}
