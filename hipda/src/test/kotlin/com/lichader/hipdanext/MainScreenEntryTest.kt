package com.lichader.hipdanext

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.TypedValue
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.FragmentArgs
import com.lichader.hipdanext.ui.FragmentUtils
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.ui.IntentActivity
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.SmsActivity
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.utils.Constants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import org.xmlpull.v1.XmlPullParser

/** Every way into the app lands on the main screen: the launcher, its shortcuts, links and notifications. */
@RunWith(AndroidJUnit4::class)
class MainScreenEntryTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()

    /** The old main screen's name, which icons and shortcuts pinned to home screens before the update point at. */
    private val oldMainScreen = ComponentName(context, "com.lichader.hipdanext.ui.MainFrameActivity")

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        TestSetup.offline()
    }

    @Test
    fun theLauncherAndOldHomeScreenIconsOpenTheMainScreen() {
        assertEquals(oldMainScreen, context.packageManager.getLaunchIntentForPackage(context.packageName)?.component)
        val alias = context.packageManager.getActivityInfo(oldMainScreen, PackageManager.GET_META_DATA)
        assertEquals(MainScreenActivity::class.java.name, alias.targetActivity)
        assertTrue("other apps, such as the launcher, may open it", alias.exported)
        assertEquals("the shortcuts", R.xml.shortcuts, alias.metaData.getInt("android.app.shortcuts"))

        val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(oldMainScreen)
        ActivityScenario.launch<Activity>(launch).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity { assertTrue(it is MainScreenActivity) }
        }
    }

    @Test
    fun theLauncherOverTheOpenAppStartsNoSecondMainScreen() {
        // As when a notification started the app and the user then taps its icon: the task's root came another way.
        val launch = Intent(context, MainScreenActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        Robolectric.buildActivity(MainScreenActivity::class.java, launch).use { controller ->
            shadowOf(controller.get()).setIsTaskRoot(false)
            assertTrue(controller.create().get().isFinishing)
        }
    }

    @Test
    fun theSplashGivesWayToTheScreensOwnTheme() {
        val declared = context.packageManager.getActivityInfo(ComponentName(context, MainScreenActivity::class.java), 0)
        assertEquals("the launch shows the splash", R.style.AppTheme_Launcher, declared.theme)

        ActivityScenario.launch<MainScreenActivity>(Intent(context, MainScreenActivity::class.java)).use { scenario ->
            scenario.onActivity {
                val background = TypedValue()
                it.theme.resolveAttribute(android.R.attr.windowBackground, background, true)
                assertEquals(R.color.compose_window_background, background.resourceId)
            }
        }
    }

    @Test
    fun eachShortcutOpensTheMainScreen() {
        val shortcuts = mutableListOf<Intent>()
        context.resources.getXml(R.xml.shortcuts).use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.START_TAG && xml.name == "intent") {
                    val android = "http://schemas.android.com/apk/res/android"
                    shortcuts += Intent(xml.getAttributeValue(android, "action"))
                        .setClassName(xml.getAttributeValue(android, "targetPackage"), xml.getAttributeValue(android, "targetClass"))
                }
            }
        }
        assertEquals(listOf("new_posts", "search", "sms", "favorite"), shortcuts.map { it.action })
        for (shortcut in shortcuts) {
            val target = context.packageManager.resolveActivity(shortcut, 0)?.activityInfo
            // Through the exported alias, which a launcher may start, to the main screen.
            assertEquals(shortcut.action, MainScreenActivity::class.java.name, target?.targetActivity ?: target?.name)
            assertTrue("${shortcut.action} starts an exported activity", target?.exported == true)
            assertNotNull("the main screen knows what ${shortcut.action} asks for", FragmentUtils.parse(shortcut))
        }
    }

    @Test
    fun aLinkFromAnotherAppOpensTheMainScreen() {
        // The address other apps open, as the manifest's alias for links has it.
        val link = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.4d4y.com/forum/forumdisplay.php?fid=6"))
            .setComponent(ComponentName(context, "com.lichader.hipdanext.ng.IntentActivity"))
        Robolectric.buildActivity(IntentActivity::class.java, link).use { controller ->
            val started = shadowOf(controller.create().get()).nextStartedActivity
            assertEquals(MainScreenActivity::class.java.name, started.component?.className)
            assertEquals(link.data, started.data)
        }
    }

    @Test
    fun aNotificationOpensTheMainScreenAndThenTheMessage() {
        assertFalse("the app is in the background", HiApplication.isAppVisible())
        // What NotiHelper's notification opens for a single new message.
        val notification = Intent(context, IntentActivity::class.java)
            .setAction(Constants.INTENT_NOTIFICATION)
            .putExtra(Constants.EXTRA_SMS_COUNT, 1)
            .putExtra(Constants.EXTRA_THREAD_COUNT, 0)
            .putExtra(Constants.EXTRA_USERNAME, "user_1")
            .putExtra(Constants.EXTRA_UID, "200001")
        val started = Robolectric.buildActivity(IntentActivity::class.java, notification).use { controller ->
            shadowOf(controller.create().get()).nextStartedActivity
        }
        assertEquals(MainScreenActivity::class.java.name, started.component?.className)

        ActivityScenario.launch<MainScreenActivity>(started).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity {
                val shadow = shadowOf(it)
                val message = generateSequence { shadow.nextStartedActivity }
                    .firstOrNull { started -> started.component?.className == SmsActivity::class.java.name }
                assertEquals("the message", "200001", message?.getStringExtra(SmsActivity.ARG_UID))
            }
        }
    }

    @Test
    fun aForumLinkInsideTheAppGoesBackToTheMainScreen() {
        Robolectric.buildActivity(SettingActivity::class.java).use { controller ->
            val activity = controller.create().get()
            FragmentUtils.show(activity, FragmentUtils.parseUrl("https://www.4d4y.com/forum/forumdisplay.php?fid=6"))

            val started = shadowOf(activity).nextStartedActivity
            assertEquals(MainScreenActivity::class.java.name, started.component?.className)
            assertTrue("back to the main screen", started.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
            val forum = FragmentUtils.parse(started)
            assertEquals(FragmentArgs.TYPE_FORUM, forum?.type)
            assertEquals(6, forum?.fid)
        }
    }

    @Test
    fun aForumLinkOpensThatForum() {
        val link = Intent(context, MainScreenActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse("https://www.4d4y.com/forum/forumdisplay.php?fid=6"))
        ActivityScenario.launch<MainScreenActivity>(link).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity {
                assertEquals("shown and remembered", 6, SingletonEntryPoint.get().settings().lastForumId)
            }
        }
    }

    @Test
    fun aForumTheAppNoLongerListsOpensTheFirstForum() {
        val settings = SingletonEntryPoint.get().settings()
        settings.setLastForumId(59) // E-INK, which the forum closed.
        ActivityScenario.launch<MainScreenActivity>(Intent(context, MainScreenActivity::class.java)).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity {
                assertEquals(settings.forums.first(), settings.lastForumId)
            }
        }
    }
}
