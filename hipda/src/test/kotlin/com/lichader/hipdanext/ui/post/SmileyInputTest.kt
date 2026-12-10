package com.lichader.hipdanext.ui.post

import android.app.Application
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The smileys open as high as the keyboard was, in the orientation the screen is in. */
@RunWith(AndroidJUnit4::class)
class SmileyInputTest {

    private val input = SmileyInput(
        PostTextBox(ApplicationProvider.getApplicationContext<Application>()),
        mutableStateOf(false),
        mutableIntStateOf(0),
        mutableIntStateOf(0),
    )

    @Test
    fun theKeyboardsHeightIsTheTallestItGetsEachTimeItOpens() = runBlocking {
        assertEquals("not seen yet", 0, input.keyboardHeight(landscape = false))

        // Up, shown, and down again.
        input.measureKeyboard(landscape = false, flowOf(0, 120, 480, 900, 900, 600, 200, 0))
        assertEquals(900, input.keyboardHeight(landscape = false))

        // A smaller keyboard counts the next time it opens.
        input.measureKeyboard(landscape = false, flowOf(0, 150, 700, 300, 0))
        assertEquals(700, input.keyboardHeight(landscape = false))
    }

    @Test
    fun eachOrientationHasItsOwnHeight() = runBlocking {
        input.measureKeyboard(landscape = false, flowOf(0, 900, 0))
        assertEquals("not seen in landscape yet", 0, input.keyboardHeight(landscape = true))

        input.measureKeyboard(landscape = true, flowOf(0, 560, 0))
        assertEquals(560, input.keyboardHeight(landscape = true))
        assertEquals("portrait's is kept for the way back", 900, input.keyboardHeight(landscape = false))
    }
}
