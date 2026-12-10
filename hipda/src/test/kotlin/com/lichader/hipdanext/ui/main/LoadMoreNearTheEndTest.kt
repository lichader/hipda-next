package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** When a list near its end asks for its next page, and when it doesn't. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class LoadMoreNearTheEndTest {

    @get:Rule
    val compose = createComposeRule()

    private var asked = 0
    private var size by mutableIntStateOf(40)
    private var loading by mutableStateOf(false)
    private lateinit var listState: LazyListState

    private fun show() {
        compose.setContent {
            listState = rememberLazyListState()
            LazyColumn(state = listState, modifier = Modifier.height(400.dp)) {
                items(size) { Text("row $it", Modifier.height(100.dp)) }
                if (loading) item { Text("loading", Modifier.height(100.dp)) }
            }
            LoadMoreNearTheEnd(listState, loading, size) { asked++ }
        }
    }

    private fun scrollTo(index: Int) {
        compose.runOnIdle { runBlocking { listState.scrollToItem(index) } }
        compose.waitForIdle()
    }

    /** The page asked for failed: the list is as it was. */
    private fun fail() {
        loading = true
        compose.waitForIdle()
        loading = false
        compose.waitForIdle()
    }

    @Test
    fun aFailedPageIsAskedForAgainOnlyAfterScrollingAwayAndBack() {
        show()
        assertEquals("far from the end", 0, asked)

        scrollTo(size - 1)
        assertEquals(1, asked)
        fail()
        assertEquals("not again by itself", 1, asked)

        // Rows 31 to 34 show: no longer near the end, but not away from it either.
        scrollTo(31)
        scrollTo(size - 1)
        assertEquals("a little scrolling doesn't ask again", 1, asked)

        scrollTo(0)
        scrollTo(size - 1)
        assertEquals("back at the end after scrolling away", 2, asked)
    }

    @Test
    fun theLoadingRowAtTheEndIsNotScrollingAway() {
        show()
        // Rows 32 to 35 show, the last within reach of the end, until the loading row adds one more after it.
        scrollTo(32)
        assertEquals(1, asked)
        repeat(3) { fail() }
        assertEquals(1, asked)
    }

    @Test
    fun anotherListOfTheSameSizeAsksForItsOwnNextPage() {
        show()
        scrollTo(size - 1)
        assertEquals(1, asked)
        fail()

        // Another forum: the list empties while its first page loads, which has as many threads.
        size = 0
        loading = true
        compose.waitForIdle()
        size = 40
        loading = false
        compose.waitForIdle()
        scrollTo(size - 1)
        assertEquals(2, asked)
    }
}
