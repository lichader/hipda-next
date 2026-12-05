package com.lichader.hipdanext;

import android.content.Context;

import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;
import androidx.work.Configuration;
import androidx.work.testing.SynchronousExecutor;
import androidx.work.testing.WorkManagerTestInitHelper;
import com.lichader.hipdanext.bean.HiSettingsHelper;
import com.lichader.hipdanext.di.SingletonEntryPoint;
import com.lichader.hipdanext.utils.HiUtils;

/** Shared set-up for Robolectric tests. */
public final class TestSetup {

    private TestSetup() {
    }

    /**
     * WorkManager in tests runs work at once on the calling thread, and creates workers
     * with the app's Hilt worker factory as it does in the app.
     */
    /**
     * The redesigned main screen is the default, and the current one hands it every launch. Tests of the current
     * main screen turn it off first.
     */
    static void useClassicMainScreen() {
        Context context = ApplicationProvider.getApplicationContext();
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putBoolean(HiSettingsHelper.PERF_NEW_MAIN_SCREEN, false).commit();
    }

    static void initWorkManager() {
        Context context = ApplicationProvider.getApplicationContext();
        Configuration appConfig = ((Configuration.Provider) context).getWorkManagerConfiguration();
        WorkManagerTestInitHelper.initializeTestWorkManager(context,
                new Configuration.Builder()
                        .setWorkerFactory(appConfig.getWorkerFactory())
                        .setExecutor(new SynchronousExecutor())
                        .build());
    }

    /**
     * The forum and its images at {@code server}, such as a MockWebServer's address. The image host counts as read
     * just now, so start-up doesn't read it from the forum and reset the forum's address (TaskHelper.updateImageHost).
     */
    public static void useForum(String server) {
        HiSettingsHelper settings = SingletonEntryPoint.get().settings();
        settings.setForumServer(server);
        settings.setImageHost(server);
        settings.setLongValue(HiSettingsHelper.PERF_IMAGE_HOST_UPDATE_TIME, System.currentTimeMillis());
        HiUtils.updateBaseUrls(settings);
    }

    /** The forum and its images at an address that never resolves: what a screen loads fails, as offline. */
    public static void offline() {
        useForum("https://forum.invalid");
    }
}
