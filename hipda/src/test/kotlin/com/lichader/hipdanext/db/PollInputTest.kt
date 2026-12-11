package com.lichader.hipdanext.db

import com.lichader.hipdanext.forum.post.PollFields
import com.lichader.hipdanext.forum.post.PollPost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PollInputTest {

    private val fields = PollFields(maxOptions = 4, maxOptionLength = 5)

    @Test
    fun aValidPollHasNoError() {
        assertNull(PollInput(listOf(" 面 ", "", "饭"), true, "2", true, " 7 ").error(fields))
        assertNull("a single-choice poll ignores the choices field", PollInput(listOf("面", "饭"), false, "x", false, "x").error(fields))
    }

    @Test
    fun eachMistakeHasItsMessage() {
        assertEquals("投票至少需要 2 个选项", PollInput(listOf("面", " ")).error(fields))
        assertEquals("投票最多只能有 4 个选项", PollInput(listOf("1", "2", "3", "4", "5")).error(fields))
        assertEquals("投票选项不能超过 5 个字", PollInput(listOf("面", "一二三四五六")).error(fields))
        val three = listOf("1", "2", "3")
        for (choices in listOf("4", "1", "0", "x", "")) {
            assertEquals(choices, "最多可选必须是 2 到 3 之间的数字", PollInput(three, multiple = true, maxChoices = choices).error(fields))
        }
        for (days in listOf("1000", "0", "-1", "")) {
            assertEquals(days, "有效天数必须是 1 到 999 之间的整数", PollInput(listOf("1", "2"), limited = true, days = days).error(fields))
        }
    }

    @Test
    fun aFormWithoutExpirationIgnoresTheDays() {
        val noDays = fields.copy(expirationName = null)

        assertNull(PollInput(listOf("1", "2"), limited = true, days = "5000").error(noDays))
        assertNull(PollInput(listOf("1", "2"), limited = true, days = "5").toPost(noDays).days)
    }

    @Test
    fun theOptionsAreTrimmedAndBlanksLeftOut() {
        val withOvert = fields.copy(overtName = "overt")

        val post = PollInput(listOf(" 面 ", "", "饭"), true, "2", true, "7", hideResults = true, overt = true).toPost(withOvert)

        assertEquals(PollPost(withOvert, listOf("面", "饭"), 2, 7, hideResults = true, overt = true), post)
        assertFalse("public voters only where the forum has it", PollInput(overt = true).toPost(fields).overt)
    }

    @Test
    fun withoutTheSwitchesThePollIsSingleChoiceAndUnlimited() {
        val post = PollInput(listOf("面", "饭"), false, "5", false, "9").toPost(fields)

        assertEquals(listOf(1, null), listOf(post.maxChoices, post.days))
    }

    @Test
    fun nothingWrittenIsBlank() {
        assertTrue(PollInput().isBlank)
        assertFalse(PollInput(listOf("", "面")).isBlank)
    }
}
