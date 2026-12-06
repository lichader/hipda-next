package com.lichader.hipdanext.service;

import android.content.Context;

import com.lichader.hipdanext.bean.HiSettingsHelper;
import com.lichader.hipdanext.data.account.AccountRepository;
import com.lichader.hipdanext.forum.ForumException;
import com.lichader.hipdanext.ui.HiApplication;
import com.lichader.hipdanext.utils.Logger;

import java.util.concurrent.TimeUnit;

import androidx.annotation.NonNull;
import androidx.hilt.work.HiltWorker;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import dagger.assisted.Assisted;
import dagger.assisted.AssistedInject;

@HiltWorker
public class NotiWorker extends Worker {

    private final static String WORK_NAME = "noti_work";
    private final static int NOTI_REPEAT_MINUTTE = 15;

    private final HiSettingsHelper mSettings;
    private final AccountRepository mAccount;
    private final NotiHelper mNotiHelper;

    /**
     * @param appContext   The application {@link Context}
     * @param workerParams Parameters to setup the internal state of this worker
     */
    @AssistedInject
    public NotiWorker(@Assisted @NonNull Context appContext,
                      @Assisted @NonNull WorkerParameters workerParams,
                      HiSettingsHelper settings,
                      AccountRepository account,
                      NotiHelper notiHelper) {
        super(appContext, workerParams);
        mSettings = settings;
        mAccount = account;
        mNotiHelper = notiHelper;
    }

    @NonNull
    @Override
    public Result doWork() {
        if (HiApplication.isAppVisible()
                || !mAccount.isLoggedIn()
                || mSettings.isInSilentMode()) {
            return Result.success();
        }
        mSettings.setNotiJobLastRunTime();
        try {
            mNotiHelper.checkNow(getApplicationContext());
            return Result.success();
        } catch (Exception e) {
            Logger.e(e);
            return resultOf(e);
        }
    }

    /**
     * What a failed check tells WorkManager (TD-28). A network problem or a server error may pass,
     * so WorkManager tries again with its backoff; anything else, such as an expired login or a
     * changed page, would fail again, and the next period checks anyway.
     */
    static Result resultOf(Exception e) {
        boolean temporary = e instanceof ForumException.Network
                || e instanceof ForumException.Timeout
                || (e instanceof ForumException.Http && ((ForumException.Http) e).getCode() >= 500);
        return temporary ? Result.retry() : Result.failure();
    }

    public static void scheduleOrCancelWork(Context context, HiSettingsHelper settings) {
        if (settings.isNotiTaskEnabled()) {
            Constraints constraints = new Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build();

            PeriodicWorkRequest request
                    = new PeriodicWorkRequest
                    .Builder(NotiWorker.class, NOTI_REPEAT_MINUTTE, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build();
            WorkManager.getInstance(context)
                    .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request);
        } else {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME);
        }
    }
}
