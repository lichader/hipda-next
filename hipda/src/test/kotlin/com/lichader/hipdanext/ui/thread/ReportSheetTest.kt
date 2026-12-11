package com.lichader.hipdanext.ui.thread

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.report.ReportForm
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The report sheet with its view model and a fake repository: what the reader sees from opening it to the result. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ReportSheetTest {

    @get:Rule
    val compose = createComposeRule()

    private val form = ReportForm("https://forum.invalid/forum/misc.php?action=report", listOf("formhash" to "a1"), "reason", 200, listOf("垃圾广告", "恶意灌水"), "type" to "0", null)
    private val repository = FakeReportRepository(form)
    private val viewModel = ReportViewModel(repository, ForumErrorFormatter { true })

    private fun show() {
        viewModel.open(6, "100", "10", "#2 · 老张")
        compose.setContent {
            val state by viewModel.state.collectAsState()
            HiPdaTheme { if (state.shown) ReportSheet(state, viewModel::setReason, viewModel::send, viewModel::dismiss) }
        }
        compose.waitForIdle()
    }

    @Test
    fun theSheetExplainsAndOffersTheReasonsAndTheButtons() {
        show()
        compose.onNodeWithText("举报 #2 · 老张").assertIsDisplayed()
        compose.onNodeWithText("举报会发给版主。").assertIsDisplayed()
        compose.onNodeWithText("垃圾广告").assertIsDisplayed()
        compose.onNodeWithText("恶意灌水").assertIsDisplayed()
        compose.onNodeWithText("取消").assertIsDisplayed()
        // The reason is required.
        compose.onNodeWithText("举报").assertIsNotEnabled()
        assertEquals("one request to open it", listOf("form 6 100 10"), repository.calls)
    }

    @Test
    fun aChosenReasonFillsTheFieldAndSendingShowsTheConfirmation() {
        show()
        compose.onNodeWithText("垃圾广告").performClick()
        compose.onNodeWithText("举报").assertIsEnabled().performClick()
        compose.waitForIdle()

        compose.onNodeWithText("举报成功").assertIsDisplayed()
        compose.onNodeWithText("关闭").assertIsDisplayed()
        assertEquals(listOf("form 6 100 10", "submit 垃圾广告"), repository.calls)
        compose.onNodeWithText("关闭").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("举报会发给版主。").assertDoesNotExist()
    }

    @Test
    fun aRefusalShowsTheForumsMessageAndKeepsTheText() {
        repository.submitFailure = ForumException.Server("您已经举报过该帖子")
        show()
        compose.onNode(hasSetTextAction()).performTextInput("内容违规")
        compose.onNodeWithText("举报").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("您已经举报过该帖子").assertIsDisplayed()
        compose.onNodeWithText("内容违规").assertIsDisplayed()
        compose.onNodeWithText("举报").assertIsEnabled()
        assertEquals("not sent again by itself", 2, repository.calls.size)
    }

    @Test
    fun aFormThatCannotBeLoadedShowsTheForumsMessage() {
        repository.formFailure = ForumException.Server("对不起，您无权进行此操作。")
        show()
        compose.onNodeWithText("对不起，您无权进行此操作。").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("取消").assertDoesNotExist()
    }
}
