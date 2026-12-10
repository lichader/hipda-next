package com.lichader.hipdanext.ui

import android.app.Application
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.bean.ContentImg
import com.lichader.hipdanext.cache.ImageContainer
import com.lichader.hipdanext.cache.ImageInfo
import com.lichader.hipdanext.utils.Constants
import com.lichader.hipdanext.utils.Utils
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** The picture viewer as an activity: the app's extras, its save and share helpers, and recreation. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ImageViewerActivityTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private val images = ArrayList((0 until 4).map { i ->
        ContentImg("${TestSetup.NOWHERE}/pic$i.jpg", 0, "").apply {
            floor = i + 1
            author = "作者$i"
        }
    })

    @Before
    fun setUp() {
        TestSetup.offline()
        // A picture that failed is not asked for again, so the test starts no download.
        images.forEach { ImageContainer.getImageInfo(it.content).setStatus(ImageInfo.FAIL) }
    }

    @After
    fun tearDown() = ImageContainer.clear()

    private fun intent(index: Int) = Intent(context, ImageViewerActivity::class.java)
        .putExtra(ImageViewerActivity.KEY_IMAGE_INDEX, index)
        .putParcelableArrayListExtra(ImageViewerActivity.KEY_IMAGES, images)

    @Test
    fun theViewerOpensAtTheIndexItIsGiven() {
        ActivityScenario.launch<ImageViewerActivity>(intent(1)).use {
            compose.onNodeWithText("2 / 4").assertIsDisplayed()
            compose.onNodeWithText("2# 作者1").assertIsDisplayed()
        }
    }

    @Test
    fun savingAndSharingUseTheAppsHelpersWithThePictureShown() {
        ActivityScenario.launch<ImageViewerActivity>(intent(1)).use { scenario ->
            val saved = mutableListOf<String>()
            val shared = mutableListOf<String>()
            scenario.onActivity {
                it.save = { url -> saved += url }
                it.share = { url -> shared += url }
            }
            compose.onNodeWithText("保存").performClick()
            compose.onNodeWithText("分享").performClick()
            assertEquals(listOf(images[1].content), saved)
            assertEquals(listOf(images[1].content), shared)
        }
    }

    @Test
    fun recreationKeepsThePageAndTheBars() {
        ActivityScenario.launch<ImageViewerActivity>(intent(1)).use { scenario ->
            compose.onRoot().performTouchInput { swipeLeft() }
            compose.waitForIdle()
            compose.onNodeWithText("3 / 4").assertIsDisplayed()

            scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithText("3 / 4").assertIsDisplayed()
            compose.onNodeWithText("3# 作者2").assertIsDisplayed()
        }
    }

    @Test
    fun oldSharedCopiesAreDeletedWhenTheViewerClosesNotWhenItTurns() {
        val old = File(Utils.getShareDir(), Constants.FILE_SHARE_PREFIX + "old.jpg").apply {
            writeText("picture")
            setLastModified(System.currentTimeMillis() - 2 * 24 * 60 * 60 * 1000L)
        }
        val scenario = ActivityScenario.launch<ImageViewerActivity>(intent(1))
        scenario.recreate()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("kept while the viewer turns", old.exists())

        scenario.close()
        val end = System.currentTimeMillis() + 5_000
        while (old.exists() && System.currentTimeMillis() < end) Thread.sleep(10)
        assertFalse("deleted in the background once it closes", old.exists())
    }

    @Test
    fun withoutPicturesTheViewerCloses() {
        ActivityScenario.launch<ImageViewerActivity>(Intent(context, ImageViewerActivity::class.java)).use { scenario ->
            assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, scenario.state)
        }
    }
}
