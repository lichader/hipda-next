package com.lichader.hipdanext.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.ContentImg
import com.lichader.hipdanext.cache.ImageContainer
import com.lichader.hipdanext.cache.ImageInfo
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.ui.theme.WindowLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The picture viewer, drawn from pictures that have already failed to load, so nothing is downloaded. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ImageViewerScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val loads = mutableListOf<String>()
    private val saved = mutableListOf<String>()
    private val shared = mutableListOf<String>()
    private var closed = 0

    private val images = (0 until 5).map { i ->
        ContentImg("https://forum.invalid/pic$i.jpg", 0, "").apply {
            floor = i + 2
            author = "作者$i"
        }
    }

    @Before
    fun setUp() {
        // A picture that failed is not asked for again; the loads that are asked for are counted instead.
        images.forEach { ImageContainer.getImageInfo(it.content).setStatus(ImageInfo.FAIL) }
    }

    @After
    fun tearDown() = ImageContainer.clear()

    private fun show(startIndex: Int = 2, layout: WindowLayout = WindowLayout.Compact, pictures: List<ContentImg> = images) {
        compose.setContent {
            HiPdaTheme {
                ImageViewerScreen(
                    pictures, startIndex, { loads += it }, { closed++ }, { saved += it }, { shared += it }, layout,
                )
            }
        }
    }

    private fun swipeToNext() {
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.waitForIdle()
    }

    @Test
    fun theViewerOpensAtThePictureTappedWithItsCounterAndPost() {
        show(startIndex = 2)
        compose.onNodeWithText("3 / 5").assertIsDisplayed()
        compose.onNodeWithText("4# 作者2").assertIsDisplayed()
    }

    @Test
    fun swipingChangesThePictureAndTheCounter() {
        show(startIndex = 2)
        swipeToNext()
        compose.onNodeWithText("4 / 5").assertIsDisplayed()
        compose.onNodeWithText("5# 作者3").assertIsDisplayed()
    }

    @Test
    fun aPictureWithoutAnAuthorShowsOnlyTheCounter() {
        val bare = ContentImg("https://forum.invalid/bare.jpg", 0, "")
        ImageContainer.getImageInfo(bare.content).setStatus(ImageInfo.FAIL)
        show(startIndex = 0, pictures = listOf(bare))
        compose.onNodeWithText("1 / 1").assertIsDisplayed()
    }

    @Test
    fun savingAndSharingAskForThePictureShown() {
        show(startIndex = 2)
        compose.onNodeWithText("保存").performClick()
        compose.onNodeWithText("分享").performClick()
        swipeToNext()
        compose.onNodeWithText("保存").performClick()
        assertEquals(listOf(images[2].content, images[3].content), saved)
        assertEquals(listOf(images[2].content), shared)
    }

    @Test
    fun aTapHidesTheBarsAndAnotherShowsThem() {
        show(startIndex = 2)
        compose.onNodeWithText("保存").assertIsDisplayed()
        // Above the middle, where 重试 is.
        val blank = { compose.onRoot().performTouchInput { click(percentOffset(0.5f, 0.3f)) } }
        blank()
        compose.waitUntil(5_000) { compose.onAllNodesWithTextCount("保存") == 0 }
        compose.onNodeWithText("3 / 5").assertDoesNotExist()
        blank()
        compose.waitUntil(5_000) { compose.onAllNodesWithTextCount("保存") == 1 }
        compose.onNodeWithText("3 / 5").assertIsDisplayed()
    }

    @Test
    fun theBackButtonCloses() {
        show()
        compose.onNodeWithContentDescription("返回").performClick()
        assertEquals(1, closed)
    }

    @Test
    fun thePictureAndItsNeighboursAreAskedForOnceEach() {
        // Nothing has failed or loaded yet for these.
        ImageContainer.clear()
        show(startIndex = 2)
        compose.waitForIdle()
        assertEquals("as the old viewer: the picture and the one on each side", images.subList(1, 4).map { it.content }.sorted(), loads.sorted())
        swipeToNext()
        assertEquals("only the new neighbour is asked for", images.subList(1, 5).map { it.content }.sorted(), loads.sorted())
    }

    @Test
    fun aFailedPictureSaysSoAndIsNotAskedForAgain() {
        show(startIndex = 2)
        // The neighbours are composed too: the one shown is in the middle.
        compose.onAllNodesWithText("图片加载失败")[1].assertIsDisplayed()
        assertTrue(loads.isEmpty())
    }

    @Test
    fun aTapOnRetryAsksForTheFailedPictureOnce() {
        show(startIndex = 2)
        // The neighbours are composed too: the one shown is in the middle.
        compose.onAllNodesWithText("重试")[1].assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(listOf(images[2].content), loads)
        assertEquals("the neighbours still say it failed", 2, compose.onAllNodesWithTextCount("图片加载失败"))
    }

    @Test
    fun halfFoldedThePictureIsAboveTheHingeAndTheControlsBelow() {
        show(startIndex = 2, layout = WindowLayout.Tabletop)
        val window = compose.onRoot().getBoundsInRoot()
        val picture = compose.onAllNodesWithText("图片加载失败")[1].getBoundsInRoot()
        val save = compose.onNodeWithText("保存").getBoundsInRoot()
        val counter = compose.onNodeWithText("3 / 5").getBoundsInRoot()
        val hinge = window.height / 2
        assertTrue("the picture is above the hinge, $picture", picture.bottom <= hinge)
        assertTrue("the buttons are below it, $save", save.top >= hinge)
        assertTrue("so is the counter, $counter", counter.top >= hinge)
        assertTrue(window.height > 400.dp)
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String) =
        onAllNodesWithText(text).fetchSemanticsNodes().size
}
