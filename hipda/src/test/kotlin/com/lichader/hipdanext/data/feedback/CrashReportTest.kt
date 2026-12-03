package com.lichader.hipdanext.data.feedback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI
import java.net.URLDecoder

/** Crash logs made into issue-form addresses: what they keep, what they drop, and how long they get. */
class CrashReportTest {

    private val build = BuildInfo("2-alpha.1360+abc1234", "1360", "alpha", "17", "Pixel 11 Pro Fold")

    private fun frames(prefix: String, count: Int) = (1..count).joinToString("\n") { "\tat $prefix.m$it(SourceFile:$it)" }

    private val log = listOf(
        "设备名称 : Pixel 11 Pro Fold",
        "内存限制 : 512 MB",
        "系统版本 : 17",
        "客户端版本 : 2-alpha.1360+abc1234",
        "构建号 : 1360",
        "渠道 : alpha",
        "",
        "java.lang.IllegalStateException: 打开 https://www.4d4y.com/forum/viewthread.php?tid=3123456&page=2 失败，uid 123456",
        frames("androidx.fragment.app.Fragment", 3),
        frames("com.lichader.hipdanext.ui.ThreadDetailFragment", 2),
        "Caused by: java.io.IOException: closed",
        frames("okhttp3.internal.Http", 2),
        "\t... 5 more",
        "",
    ).joinToString("\n")

    /** The query parameters of [url], decoded. */
    private fun params(url: String): Map<String, String> = URI(url).rawQuery.split("&").associate { pair ->
        val (name, value) = pair.split("=", limit = 2)
        name to URLDecoder.decode(value, "UTF-8")
    }

    @Test
    fun theLogsHeaderFillsInTheBuildAndDevice() {
        val report = CrashReport.parse(log)

        assertEquals(build, report.build)
        assertTrue(report.stackTrace, report.stackTrace.startsWith("java.lang.IllegalStateException: "))
        assertTrue(report.stackTrace.endsWith("\t... 5 more"))
    }

    @Test
    fun logsFromBeforeTheBuildNumberWasRecordedLeaveItEmpty() {
        val old = log.lines().filterNot { it.startsWith("构建号") || it.startsWith("渠道") }.joinToString("\n")

        val report = CrashReport.parse(old)

        assertEquals(BuildInfo("2-alpha.1360+abc1234", "", "", "17", "Pixel 11 Pro Fold"), report.build)
    }

    @Test
    fun messagesLoseQueriesAndLongNumbersButFramesStay() {
        val report = CrashReport.parse(log)

        assertEquals(
            "java.lang.IllegalStateException: 打开 https://www.4d4y.com/forum/viewthread.php 失败，uid #",
            report.stackTrace.lines().first(),
        )
        assertEquals("[崩溃] " + report.stackTrace.lines().first(), report.title)
        assertTrue(report.stackTrace.contains("\tat com.lichader.hipdanext.ui.ThreadDetailFragment.m2(SourceFile:2)"))
    }

    @Test
    fun theCrashFormIsFilledIn() {
        val url = CrashReport.parse(log).issueUrl()

        assertTrue(url, url.startsWith("https://github.com/lichader/hipda-next/issues/new?template=crash.yml&"))
        assertFalse("spaces are %20, not +", url.contains("+"))
        val params = params(url)
        assertEquals("2-alpha.1360+abc1234", params["version"])
        assertEquals("1360", params["build"])
        assertEquals("alpha", params["channel"])
        assertEquals("17", params["android"])
        assertEquals("Pixel 11 Pro Fold", params["device"])
        assertEquals(CrashReport.parse(log).stackTrace, params["stacktrace"])
    }

    @Test
    fun eachExceptionKeepsFifteenFramesTheAppsFirst() {
        val trace = listOf(
            "java.lang.RuntimeException: outer",
            frames("android.os.Handler", 20),
            frames("com.lichader.hipdanext.ui.PostFragment", 3),
            "Caused by: java.lang.NullPointerException",
            frames("java.util.ArrayList", 16),
        ).joinToString("\n")

        val trimmed = CrashReport.trim(trace, 15).lines()

        assertEquals("java.lang.RuntimeException: outer", trimmed[0])
        // 12 framework frames then the 3 app frames, in their order.
        assertEquals("\tat android.os.Handler.m12(SourceFile:12)", trimmed[12])
        assertEquals("\tat com.lichader.hipdanext.ui.PostFragment.m1(SourceFile:1)", trimmed[13])
        assertEquals("\t…（省略 8 帧）", trimmed[16])
        assertEquals("Caused by: java.lang.NullPointerException", trimmed[17])
        assertEquals("\t…（省略 1 帧）", trimmed.last())
        assertEquals(17 + 1 + 15 + 1, trimmed.size)
    }

    @Test
    fun aLongTraceIsCutToFitButKeepsEveryCause() {
        val trace = (1..12).joinToString("\n") { "Caused by: java.lang.IllegalStateException: 第 $it 层\n" + frames("com.example.Deep$it", 100) }
        val report = CrashReport(build, "java.lang.RuntimeException: top\n$trace")

        val url = report.issueUrl()

        assertTrue(url.length.toString(), url.length <= CrashReport.MAX_URL_LENGTH)
        val stacktrace = params(url).getValue("stacktrace")
        (1..12).forEach { assertTrue(stacktrace.contains("Caused by: java.lang.IllegalStateException: 第 $it 层")) }
        assertTrue(stacktrace.contains("帧）"))
    }

    @Test
    fun anOverlongMessageIsCutToo() {
        val report = CrashReport(build, "java.lang.IllegalStateException: " + "很长的消息".repeat(2000) + "\n" + frames("a.B", 3))

        val url = report.issueUrl()

        assertTrue(url.length.toString(), url.length <= CrashReport.MAX_URL_LENGTH)
        assertTrue(params(url).getValue("stacktrace").endsWith("…（报告过长，已截断）"))
    }

    @Test
    fun feedbackFillsInTheBuildAndAttachesACrashOnlyIfAsked() {
        val plain = params(CrashReport.feedbackUrl(build, null))
        assertEquals("feedback.yml", plain["template"])
        assertEquals("1360", plain["build"])
        assertFalse(plain.containsKey("log"))

        val report = CrashReport.parse(log)
        val attached = params(CrashReport.feedbackUrl(build, report))
        assertEquals(report.text(), attached["log"])
        assertTrue(report.text().startsWith(report.title + "\n版本：2-alpha.1360+abc1234\n构建号：1360\n"))
    }
}
