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

    /** An address that never resolves: what loads from it fails, as offline, without asking any real host. */
    public static final String NOWHERE = "https://forum.invalid";

    /**
     * The forum at {@code server}, such as a MockWebServer's address, and its pictures and avatars at
     * {@code imageHost}. The image host counts as read just now, so start-up doesn't read it from the forum and reset
     * the forum's address (TaskHelper.updateImageHost). Each test that starts a screen sets the forum up so; the
     * tests may not reach the real forum (LocalOnlyResolverProvider).
     */
    public static void useForum(String server, String imageHost) {
        HiSettingsHelper settings = SingletonEntryPoint.get().settings();
        settings.setForumServer(server);
        settings.setImageHost(imageHost);
        settings.setLongValue(HiSettingsHelper.PERF_IMAGE_HOST_UPDATE_TIME, System.currentTimeMillis());
        HiUtils.updateBaseUrls(settings);
    }

    /** The forum and its pictures and avatars at {@code server}. */
    public static void useForum(String server) {
        useForum(server, server);
    }

    /** The forum and its images {@link #NOWHERE}: what a screen loads fails, as offline. */
    public static void offline() {
        useForum(NOWHERE);
    }
}
