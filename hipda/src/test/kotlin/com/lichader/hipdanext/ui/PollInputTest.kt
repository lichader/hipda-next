package com.lichader.hipdanext.ui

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
        assertNull(PollInput(listOf(" 面 ", "", "饭"), "2", " 7 ").error(fields))
        assertNull("blank days are no limit", PollInput(listOf("面", "饭"), "1", "").error(fields))
        assertNull("so are 0", PollInput(listOf("面", "饭"), "1", "0").error(fields))
    }

    @Test
    fun eachMistakeHasItsMessage() {
        assertEquals("投票至少需要 2 个选项", PollInput(listOf("面", " ")).error(fields))
        assertEquals("投票最多只能有 4 个选项", PollInput(listOf("1", "2", "3", "4", "5")).error(fields))
        assertEquals("投票选项不能超过 5 个字", PollInput(listOf("面", "一二三四五六")).error(fields))
        assertEquals("最多可选必须是 1 到 3 之间的数字", PollInput(listOf("1", "2", "3"), "4").error(fields))
        assertEquals("最多可选必须是 1 到 3 之间的数字", PollInput(listOf("1", "2", "3"), "0").error(fields))
        assertEquals("最多可选必须是 1 到 3 之间的数字", PollInput(listOf("1", "2", "3"), "x").error(fields))
        assertEquals("有效天数必须是 0 到 999 之间的整数，留空为不限期", PollInput(listOf("1", "2"), days = "1000").error(fields))
        assertEquals("有效天数必须是 0 到 999 之间的整数，留空为不限期", PollInput(listOf("1", "2"), days = "-1").error(fields))
    }

    @Test
    fun aFormWithoutExpirationIgnoresTheDays() {
        val noDays = fields.copy(expirationName = null)

        assertNull(PollInput(listOf("1", "2"), days = "5000").error(noDays))
        assertNull(PollInput(listOf("1", "2"), days = "5").toPost(noDays).days)
    }

    @Test
    fun theOptionsAreTrimmedAndBlanksLeftOut() {
        val post = PollInput(listOf(" 面 ", "", "饭"), "2", "7", hideResults = true, overt = true).toPost(fields.copy(overtName = "overt"))

        assertEquals(PollPost(fields.copy(overtName = "overt"), listOf("面", "饭"), 2, 7, hideResults = true, overt = true), post)
        assertFalse("public voters only where the forum has it", PollInput(overt = true).toPost(fields).overt)
    }

    @Test
    fun nothingWrittenIsBlank() {
        assertTrue(PollInput().isBlank)
        assertFalse(PollInput(listOf("", "面")).isBlank)
    }
}
