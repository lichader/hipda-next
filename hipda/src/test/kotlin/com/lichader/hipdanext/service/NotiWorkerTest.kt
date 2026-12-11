package com.lichader.hipdanext.service

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.ListenableWorker.Result
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.async.StickyEvents
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.account.LoginEvent
import com.lichader.hipdanext.data.account.LoginOutcome
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.forum.lists.ListPage
import com.lichader.hipdanext.forum.lists.ListsApi
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.forum.lists.SearchQuery
import com.lichader.hipdanext.forum.parser.PageHeader
import com.lichader.hipdanext.ui.HiApplication
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The background check: when it asks the forum, and what it tells WorkManager. */
@RunWith(AndroidJUnit4::class)
class NotiWorkerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settings: HiSettingsHelper = SingletonEntryPoint.get().settings()
    private val api = FakeListsApi()
    private val account = FakeAccount()

    // A message's notification shows its author's avatar, which must not come from the forum's image server.
    @Before
    fun setUp() = TestSetup.offline()

    private fun runWorker(): Result {
        val noti = NotiHelper(context, settings, api)
        val worker = TestListenableWorkerBuilder<NotiWorker>(context)
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, params: WorkerParameters) =
                    NotiWorker(appContext, params, settings, account, noti)
            })
            .build()
        return runBlocking { worker.doWork() }
    }

    @Test
    fun aLoggedInUserIsCheckedAndNotified() {
        api.items = listOf(ListItem(uid = "200001"), ListItem(uid = "200002"))

        assertEquals(Result.success(), runWorker())
        assertEquals(1, api.calls)
        assertNotNull(settings.notiJobLastRunTime)
        assertEquals(1, shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.size)
    }

    @Test
    fun nothingIsAskedWhileTheAppIsOnScreen() {
        val app = context as HiApplication
        val activity = Activity()
        app.onActivityStarted(activity)
        try {
            assertEquals(Result.success(), runWorker())
        } finally {
            app.onActivityStopped(activity)
        }
        assertEquals(0, api.calls)
        assertNull(settings.notiJobLastRunTime)
    }

    @Test
    fun nothingIsAskedForALoggedOutUser() {
        account.loggedIn = false

        assertEquals(Result.success(), runWorker())
        assertEquals(0, api.calls)
        assertNull(settings.notiJobLastRunTime)
    }

    @Test
    fun nothingIsAskedInSilentHours() {
        settings.setBooleanValue(HiSettingsHelper.PERF_NOTI_SILENT_MODE, true)
        settings.setStringValue(HiSettingsHelper.PERF_NOTI_SILENT_BEGIN, "00:00")
        settings.setStringValue(HiSettingsHelper.PERF_NOTI_SILENT_END, "23:59")

        assertEquals(Result.success(), runWorker())
        assertEquals(0, api.calls)
        assertNull(settings.notiJobLastRunTime)
    }

    @Test
    fun aNetworkProblemIsRetriedAndAnExpiredLoginIsNot() {
        api.error = ForumException.Network(IOException("offline"))
        assertEquals(Result.retry(), runWorker())
        assertNotNull(settings.notiJobLastRunTime)

        api.error = ForumException.NotLoggedIn()
        assertEquals(Result.failure(), runWorker())
        assertEquals(2, api.calls)
    }

    @Test
    fun theCheckIsScheduledUnderItsNameEveryFifteenMinutesWithANetwork() {
        val appConfig = (context as Configuration.Provider).workManagerConfiguration
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setWorkerFactory(appConfig.workerFactory).setExecutor(SynchronousExecutor()).build(),
        )
        val workManager = WorkManager.getInstance(context)

        settings.isNotiTaskEnabled = true
        NotiWorker.scheduleOrCancelWork(context, settings)
        val work = workManager.getWorkInfosForUniqueWork("noti_work").get().single()
        // WorkManager keeps the worker's class name; scheduled checks would be lost if it changed.
        assertEquals(setOf("com.lichader.hipdanext.service.NotiWorker"), work.tags)
        assertEquals(WorkInfo.State.ENQUEUED, work.state)
        assertEquals(TimeUnit.MINUTES.toMillis(15), work.periodicityInfo!!.repeatIntervalMillis)
        assertEquals(NetworkType.CONNECTED, work.constraints.requiredNetworkType)

        // Scheduling again keeps the work already scheduled.
        NotiWorker.scheduleOrCancelWork(context, settings)
        assertEquals(work.id, workManager.getWorkInfosForUniqueWork("noti_work").get().single().id)

        settings.isNotiTaskEnabled = false
        NotiWorker.scheduleOrCancelWork(context, settings)
        assertEquals(WorkInfo.State.CANCELLED, workManager.getWorkInfosForUniqueWork("noti_work").get().single().state)
    }

    private class FakeAccount : AccountRepository {
        var loggedIn = true
        override val generation: StateFlow<Int> = MutableStateFlow(0)
        override val loginEvents = StickyEvents<LoginEvent>()
        override fun isLoggedIn() = loggedIn
        override fun hasAccount() = loggedIn
        override fun hasStoredCredentials() = false
        override suspend fun login(manual: Boolean): LoginOutcome = error("unused")
        override suspend fun login(credentials: com.lichader.hipdanext.forum.auth.Credentials): LoginOutcome = error("unused")
        override fun logout() = error("unused")
        override fun leave() = error("unused")
        override fun switchTo(username: String) = error("unused")
        override fun forget(username: String) = error("unused")
    }

    private class FakeListsApi : ListsApi {
        var items = emptyList<ListItem>()
        var error: Exception? = null
        var calls = 0
        override suspend fun newMessages(): ListPage {
            calls++
            error?.let { throw it }
            return ListPage(items, 1, null, PageHeader("100001", "test_user", 0))
        }
        override suspend fun myReplies(page: Int) = error("unused")
        override suspend fun myThreads(page: Int) = error("unused")
        override suspend fun messages() = error("unused")
        override suspend fun notices() = error("unused")
        override suspend fun newPosts(searchId: String?, page: Int) = error("unused")
        override suspend fun savedThreads(list: SavedThreads, page: Int) = error("unused")
        override suspend fun search(query: SearchQuery, page: Int) = error("unused")
        override suspend fun userThreads(uid: String, searchId: String?, page: Int) = error("unused")
    }
}
