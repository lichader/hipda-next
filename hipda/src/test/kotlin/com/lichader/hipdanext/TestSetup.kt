package com.lichader.hipdanext

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.utils.HiUtils

/** Shared set-up for Robolectric tests. */
object TestSetup {

    /** An address that never resolves: what loads from it fails, as offline, without asking any real host. */
    const val NOWHERE = "https://forum.invalid"

    /**
     * WorkManager in tests runs work at once on the calling thread, and creates workers
     * with the app's Hilt worker factory as it does in the app.
     */
    fun initWorkManager() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appConfig = (context as Configuration.Provider).workManagerConfiguration
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setWorkerFactory(appConfig.workerFactory)
                .setExecutor(SynchronousExecutor())
                .build(),
        )
    }

    /**
     * The forum at `server`, such as a MockWebServer's address, and its pictures and avatars at
     * `imageHost`. The image host counts as read just now, so start-up doesn't read it from the forum and reset
     * the forum's address (ForumServerRepository.update). Each test that starts a screen sets the forum up so; the
     * tests may not reach the real forum (LocalOnlyResolverProvider).
     */
    fun useForum(server: String, imageHost: String) {
        val settings = SingletonEntryPoint.get().settings()
        settings.forumServer = server
        settings.imageHost = imageHost
        settings.setLongValue(HiSettingsHelper.PERF_IMAGE_HOST_UPDATE_TIME, System.currentTimeMillis())
        HiUtils.updateBaseUrls(settings)
    }

    /** The forum and its pictures and avatars at `server`. */
    fun useForum(server: String) {
        useForum(server, server)
    }

    /** The forum and its images [NOWHERE]: what a screen loads fails, as offline. */
    fun offline() {
        useForum(NOWHERE)
    }
}
