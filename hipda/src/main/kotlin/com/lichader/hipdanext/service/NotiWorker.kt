package com.lichader.hipdanext.service

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.utils.Logger
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

@HiltWorker
class NotiWorker
/**
 * @param appContext   The application [Context]
 * @param workerParams Parameters to setup the internal state of this worker
 */
@AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val settings: HiSettingsHelper,
    private val account: AccountRepository,
    private val notiHelper: NotiHelper,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        if (HiApplication.isAppVisible()
            || !account.isLoggedIn()
            || settings.isInSilentMode
        ) {
            return Result.success()
        }
        settings.setNotiJobLastRunTime()
        try {
            notiHelper.checkNow(applicationContext)
            return Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e(e)
            return resultOf(e)
        }
    }

    companion object {
        private const val WORK_NAME = "noti_work"
        private const val NOTI_REPEAT_MINUTTE = 15

        /**
         * What a failed check tells WorkManager (TD-28). A network problem or a server error may pass,
         * so WorkManager tries again with its backoff; anything else, such as an expired login or a
         * changed page, would fail again, and the next period checks anyway.
         */
        internal fun resultOf(e: Exception): Result {
            val temporary = e is ForumException.Network
                || e is ForumException.Timeout
                || (e is ForumException.Http && e.code >= 500)
            return if (temporary) Result.retry() else Result.failure()
        }

        @JvmStatic
        fun scheduleOrCancelWork(context: Context, settings: HiSettingsHelper) {
            if (settings.isNotiTaskEnabled) {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()

                val request = PeriodicWorkRequest
                    .Builder(NotiWorker::class.java, NOTI_REPEAT_MINUTTE.toLong(), TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build()
                WorkManager.getInstance(context)
                    .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
            } else {
                WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            }
        }
    }
}
