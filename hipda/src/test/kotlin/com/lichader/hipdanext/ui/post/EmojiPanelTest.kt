package com.lichader.hipdanext.ui.post

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.ui.smiley.Smileys
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The smiley panel: the forum's three sets and the recent ones, a tab each; a smiley tapped is its code. */
@RunWith(AndroidJUnit4::class)
class EmojiPanelTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val tapped = mutableListOf<String>()
    private var backspaces = 0
    private var open by mutableStateOf(true)

    private fun show() {
        compose.setContent {
            HiPdaTheme {
                if (open) EmojiPanel(onSmiley = { tapped += it }, onBackspace = { backspaces++ }, modifier = Modifier.height(400.dp))
            }
        }
    }

    /** The smileys the panel shows, in its order. */
    private fun shown(): List<String> {
        val codes = Smileys.sets.flatten().map { it.code }.toSet()
        return compose.onAllNodes(SemanticsMatcher("a smiley") { it.config.getOrNull(SemanticsProperties.ContentDescription)?.singleOrNull() in codes })
            .fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].single() }
    }

    @Test
    fun withoutRecentSmileysItOpensOnTheForumsFirstSet() {
        show()
        compose.onNodeWithContentDescription("表情 1").assertIsSelected()
        assertEquals(Smileys.sets[0].map { it.code }, shown())
        compose.onNodeWithContentDescription(":sweat:").performClick()

        compose.onNodeWithContentDescription("表情 2").performClick()
        assertEquals(Smileys.sets[1].map { it.code }, shown())
        compose.onNodeWithContentDescription("{:2_41:}").performClick()

        compose.onNodeWithContentDescription("表情 3").performClick()
        assertEquals(Smileys.sets[2].map { it.code }, shown())
        compose.onNodeWithContentDescription("{:3_80:}").assertIsDisplayed()

        compose.onNodeWithContentDescription("删除").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(":sweat:", "{:2_41:}"), tapped)
        assertEquals(1, backspaces)
    }

    @Test
    fun theSmileysUsedAreRecentTheNextTime() {
        show()
        compose.onNodeWithContentDescription(":sweat:").performClick()
        compose.onNodeWithContentDescription("表情 2").performClick()
        compose.onNodeWithContentDescription("{:2_41:}").performClick()
        // The panel closes, and opens again.
        open = false
        compose.waitForIdle()
        open = true
        compose.waitForIdle()

        compose.onNodeWithContentDescription("最近").assertIsSelected()
        assertEquals(listOf("{:2_41:}", ":sweat:"), shown())
        compose.onNodeWithContentDescription(":sweat:").performClick()
        assertEquals(listOf(":sweat:", "{:2_41:}", ":sweat:"), tapped)
    }

    @Test
    fun theRecentTabStaysInPlaceWhileTappedAndShowsTheLatestEachTimeItOpens() {
        context.getSharedPreferences("emoji-recent-manager", Context.MODE_PRIVATE).edit {
            putString("recent-emojis", "{:3_57:};1700000000000~:lol:;1700000002000")
        }
        show()
        compose.onNodeWithContentDescription("{:3_57:}").performClick()
        assertEquals("not moved under the finger", listOf(":lol:", "{:3_57:}"), shown())

        compose.onNodeWithContentDescription("表情 1").performClick()
        compose.onNodeWithContentDescription(":sweat:").performClick()
        compose.onNodeWithContentDescription("最近").performClick()
        assertEquals(listOf(":sweat:", "{:3_57:}", ":lol:"), shown())
    }

    @Test
    fun theRecentSmileysTheEmojiLibraryStoredShow() {
        context.getSharedPreferences("emoji-recent-manager", Context.MODE_PRIVATE).edit {
            putString("recent-emojis", "{:3_57:};1700000000000~:lol:;1700000002000~{:9_99:};1700000003000")
        }
        show()
        compose.onNodeWithContentDescription("最近").assertIsSelected()
        assertEquals("newest first; a code the app has no picture for is left out", listOf(":lol:", "{:3_57:}"), shown())
    }
}
