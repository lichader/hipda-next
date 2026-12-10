package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The main screen's list pages, pulled: the indicator follows the load, and a page without a refresh shows none. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class RefreshFrameTest {

    @get:Rule
    val compose = createComposeRule()

    private val indicator = hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)
    private var refreshes = 0
    private var loading by mutableStateOf(false)
    private var refreshing by mutableStateOf(false)
    private var tries by mutableIntStateOf(0)

    private fun show(refresh: Boolean = true) {
        compose.setContent {
            HiPdaTheme {
                RefreshFrame(
                    loading,
                    PaddingValues(bottom = 80.dp),
                    onRefresh = if (refresh) ({ refreshes++ }) else null,
                    refreshing = refreshing,
                    resetKey = tries,
                ) {
                    PageList(rememberLazyListState(), 80.dp) {
                        headingItem("标题")
                        items(20) { Text("row $it") }
                    }
                }
            }
        }
    }

    private fun pull() {
        compose.onNodeWithText("标题").performTouchInput { swipeDown(startY = top, endY = top + 1200f, durationMillis = 500) }
        compose.waitForIdle()
    }

    @Test
    fun theIndicatorShowsUntilThePulledLoadEnds() {
        show()
        pull()
        assertEquals(1, refreshes)
        compose.onAllNodes(indicator).assertCountEquals(1)

        loading = true
        compose.onAllNodes(indicator).assertCountEquals(1)
        loading = false
        compose.onAllNodes(indicator).assertCountEquals(0)
    }

    @Test
    fun aPullThatLoadsNothingEndsWhenTheResetKeyChanges() {
        show()
        pull()
        compose.onAllNodes(indicator).assertCountEquals(1)

        // As the thread list does when it finds no network and asks nothing.
        tries++
        compose.onAllNodes(indicator).assertCountEquals(0)
    }

    @Test
    fun theIndicatorAlsoShowsWhileRefreshing() {
        show()
        compose.onAllNodes(indicator).assertCountEquals(0)
        refreshing = true
        compose.onAllNodes(indicator).assertCountEquals(1)
    }

    @Test
    fun withoutARefreshPullingDoesNothing() {
        show(refresh = false)
        pull()
        assertEquals(0, refreshes)
        compose.onAllNodes(indicator).assertCountEquals(0)
        compose.onAllNodesWithText("row 0").assertCountEquals(1)
    }
}
