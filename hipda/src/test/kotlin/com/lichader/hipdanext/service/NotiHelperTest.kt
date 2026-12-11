package com.lichader.hipdanext.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.forum.lists.ListPage
import com.lichader.hipdanext.forum.lists.ListsApi
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.forum.lists.SearchQuery
import com.lichader.hipdanext.forum.parser.PageHeader
import com.lichader.hipdanext.testing.joinBlocking
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import java.io.IOException

/** The background check of new messages and notices (W11). */
@RunWith(AndroidJUnit4::class)
class NotiHelperTest {

    private val api = FakeListsApi()
    private val noti = NotiHelper(ApplicationProvider.getApplicationContext(), SingletonEntryPoint.get().settings(), api)

    // A message's notification shows its author's avatar, which must not come from the forum's image server.
    @Before
    fun setUp() = TestSetup.offline()

    @Test
    fun aSingleNewMessageIsNamed() {
        api.items = listOf(ListItem(uid = "200001", author = "user_1", title = "消息 1"))
        api.noticeCount = 2

        runBlocking { noti.fetchNotification() }

        val bean = noti.currentNotification
        assertEquals(1, bean.smsCount)
        assertEquals(2, bean.threadCount)
        assertEquals(listOf("user_1", "200001", "消息 1"), listOf(bean.username, bean.uid, bean.content))
    }

    @Test
    fun severalNewMessagesAreOnlyCounted() {
        api.items = listOf(ListItem(uid = "200001"), ListItem(uid = "200002"))

        runBlocking { noti.fetchNotification() }

        assertEquals(2, noti.currentNotification.smsCount)
        assertEquals("", noti.currentNotification.username)
    }

    @Test
    fun aPageWithoutNewMessagesClearsTheCount() {
        noti.currentNotification.smsCount = 3
        api.items = emptyList()

        runBlocking { noti.fetchNotification() }

        assertEquals(0, noti.currentNotification.smsCount)
    }

    @Test
    fun countsReadForAnAccountLeftMeanwhileAreNotTaken() {
        val settings = SingletonEntryPoint.get().settings()
        val before = settings.username
        settings.username = "user_a"
        api.items = listOf(ListItem(uid = "200001", author = "user_1", title = "消息 1"))
        api.noticeCount = 2
        api.meanwhile = { settings.username = "user_b" }
        try {
            runBlocking { noti.fetchNotification() }
        } finally {
            settings.username = before
        }

        assertEquals(listOf(0, 0), listOf(noti.currentNotification.smsCount, noti.currentNotification.threadCount))
    }

    @Test
    fun countsReadBeforeTheMessagesWereOpenedDoNotComeBack() {
        api.items = listOf(ListItem(uid = "200001"), ListItem(uid = "200002"))
        // The user opens the messages while the counts are on their way.
        api.meanwhile = { noti.clearSmsCount() }

        runBlocking { noti.fetchNotification() }

        assertEquals(0, noti.currentNotification.smsCount)
    }

    @Test
    fun aFailedCheckKeepsTheCounts() {
        noti.currentNotification.smsCount = 3
        noti.currentNotification.threadCount = 4
        api.error = RuntimeException("network")

        runBlocking { noti.fetchNotification() }

        assertEquals(3, noti.currentNotification.smsCount)
        assertEquals(4, noti.currentNotification.threadCount)
    }

    @Test
    fun pagesAskForNewMessagesAtMostOnceEvery30Seconds() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = SingletonEntryPoint.get().settings()
        settings.lastCheckSmsTime = 0

        repeat(3) { noti.fetchNotificationAsync(context, 0).joinBlocking() }
        assertEquals("only the first page asks", 1, api.calls)

        settings.lastCheckSmsTime = System.currentTimeMillis() - 29_000
        noti.fetchNotificationAsync(context, 0).joinBlocking()
        assertEquals("29 seconds later", 1, api.calls)

        settings.lastCheckSmsTime = System.currentTimeMillis() - 31_000
        noti.fetchNotificationAsync(context, 0).joinBlocking()
        assertEquals("31 seconds later", 2, api.calls)
    }

    @Test
    fun aPageTakesItsNoticeCountWithoutAskingAgain() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        SingletonEntryPoint.get().settings().lastCheckSmsTime = System.currentTimeMillis()
        // Shown in the app, so nothing is posted meanwhile.
        noti.holdFetchNotify()
        noti.fetchNotificationAsync(context, 2).joinBlocking()
        assertEquals("held", 0, noti.currentNotification.threadCount)

        runBlocking { noti.fetchNotification(2) }

        assertEquals(2, noti.currentNotification.threadCount)
        assertEquals(0, api.calls)
    }

    @Test
    fun theWorkersCheckFailsWhenThePageCantBeRead() {
        noti.currentNotification.smsCount = 3
        api.error = ForumException.Network(IOException("offline"))

        assertThrows(ForumException.Network::class.java) { runBlocking { noti.checkNow(ApplicationProvider.getApplicationContext()) } }
        assertEquals(3, noti.currentNotification.smsCount)
    }

    @Test
    fun theWorkersCheckPostsTheNotificationBeforeItReturns() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val notifications = shadowOf(context.getSystemService(NotificationManager::class.java))
        api.items = listOf(ListItem(uid = "200001", author = "user_1", title = "消息 1"))

        runBlocking { noti.checkNow(context) }

        assertEquals(1, notifications.allNotifications.size)
    }

    @Test
    fun theNotificationIsUrgentAndOpensTheAppSafely() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        api.items = listOf(ListItem(uid = "200001", author = "user_1", title = "消息 1"))

        runBlocking { noti.checkNow(context) }

        val notification = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.single()
        @Suppress("DEPRECATION")
        assertEquals(Notification.PRIORITY_HIGH, notification.priority)
        assertTrue("its intent can't be changed by others", shadowOf(notification.contentIntent).isImmutable)
        assertEquals("user_1 的短消息", shadowOf(notification).contentTitle)
    }

    @Test
    fun newMessagesAndNoticesAreEachTheirOwnNotificationInTheirOwnCategory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        noti.initNotificationChannel()
        api.items = listOf(ListItem(uid = "200001", author = "user_1", title = "消息 1"))
        api.noticeCount = 2

        runBlocking { noti.checkNow(context) }

        val posted = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
            .associate { it.channelId to shadowOf(it).contentText.toString() }
        assertEquals(mapOf(NotifyCategory.Messages.channelId to "消息 1", NotifyCategory.Threads.channelId to "您有 2 条新的帖子通知"), posted)
    }

    @Test
    fun thePostNoticesCategoryStartsAsTheOldSingleCategoryWasLeft() {
        val manager = ApplicationProvider.getApplicationContext<Context>().getSystemService(NotificationManager::class.java)
        // The one channel of earlier versions, which the user had turned off.
        manager.createNotificationChannel(NotificationChannel(NotifyCategory.Messages.channelId, "论坛通知", NotificationManager.IMPORTANCE_NONE))

        noti.initNotificationChannel()

        val messages = manager.getNotificationChannel(NotifyCategory.Messages.channelId)
        assertEquals("短消息", messages.name)
        assertEquals(NotificationManager.IMPORTANCE_NONE, messages.importance)
        val threads = manager.getNotificationChannel(NotifyCategory.Threads.channelId)
        assertEquals(listOf("帖子提醒", "回复、引用我，收藏的帖子有新回复"), listOf(threads.name, threads.description))
        assertEquals(NotificationManager.IMPORTANCE_NONE, threads.importance)
        assertEquals("应用更新", manager.getNotificationChannel(NotifyCategory.Updates.channelId).name)
        assertFalse(NotifyCategory.isOn(ApplicationProvider.getApplicationContext(), NotifyCategory.Threads))
    }

    @Test
    fun aNewInstallHasEachCategoryOn() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        noti.initNotificationChannel()

        assertTrue(NotifyCategory.entries.all { NotifyCategory.isOn(context, it) })
        shadowOf(context.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        assertTrue("the app's notifications are off", NotifyCategory.entries.none { NotifyCategory.isOn(context, it) })
    }

    @Test
    @Config(sdk = [24])
    fun beforeAndroid8ACategorySwitchedOffInTheAppIsNotPosted() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NotifyCategory.setOn(context, NotifyCategory.Threads, false)
        api.items = listOf(ListItem(uid = "200001", author = "user_1", title = "消息 1"))
        api.noticeCount = 2

        runBlocking { noti.checkNow(context) }

        val posted = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
        assertEquals(listOf("user_1 的短消息"), posted.map { shadowOf(it).contentTitle.toString() })
        assertFalse(NotifyCategory.isOn(context, NotifyCategory.Threads))
    }

    @Test
    fun onlyPhonesWhoseMakersAskForItNeedAutostart() {
        assertFalse(Autostart.needed())
        ShadowBuild.setManufacturer("Xiaomi")
        assertTrue(Autostart.needed())
        ShadowBuild.setManufacturer("Google")
        ShadowBuild.setBrand("HONOR")
        assertTrue(Autostart.needed())
    }

    private class FakeListsApi : ListsApi {
        var items = emptyList<ListItem>()
        var noticeCount = 0
        var error: Exception? = null
        /** Runs while the page is on its way. */
        var meanwhile: () -> Unit = {}
        var calls = 0
        override suspend fun newMessages(): ListPage {
            calls++
            meanwhile()
            error?.let { throw it }
            return ListPage(items, 1, null, PageHeader("100001", "test_user", noticeCount))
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
