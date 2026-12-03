package com.lichader.hipdanext.data.feedback

import android.os.Build
import com.lichader.hipdanext.BuildConfig
import java.net.URLEncoder

/** The build and device a report is about: the fields both issue forms share (docs/feedback.md). */
data class BuildInfo(val version: String, val build: String, val channel: String, val android: String, val device: String) {

    companion object {
        /** This build on this device. */
        @JvmStatic
        fun current(): BuildInfo = BuildInfo(
            BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toString(), BuildConfig.CHANNEL, Build.VERSION.RELEASE.orEmpty(),
            Build.MODEL.orEmpty().let { model ->
                val manufacturer = Build.MANUFACTURER.orEmpty()
                if (model.lowercase().startsWith(manufacturer.lowercase())) model else "$manufacturer $model"
            },
        )
    }
}

/**
 * A crash log made into a report for the crash form (docs/feedback.md). Issues are public, so the report holds only
 * the build, the device and the stack trace, and each exception message is scrubbed: URLs are cut to their host and
 * path, and runs of five or more digits (uids, tids) become `#`.
 */
class CrashReport(val build: BuildInfo, stackTrace: String) {

    /** The scrubbed stack trace, whole. */
    val stackTrace: String = stackTrace.trim().lines().joinToString("\n") { if (isFrame(it)) it else scrub(it) }

    /** The issue's title: the exception and its message. */
    val title: String = "[崩溃] " + this.stackTrace.lineSequence().first().take(100)

    /** The report as text, for 复制报告: the build, the device, and the trace trimmed to [MAX_FRAMES] frames a cause. */
    fun text(): String = text(trim(stackTrace, MAX_FRAMES))

    internal fun text(trace: String): String = listOf(
        title,
        "版本：${build.version}",
        "构建号：${build.build}",
        "渠道：${build.channel}",
        "Android 版本：${build.android}",
        "设备型号：${build.device}",
        "",
        trace,
    ).joinToString("\n")

    /** The crash form on GitHub, filled in with this report and short enough for GitHub to accept. */
    fun issueUrl(): String = fit(stackTrace) { trace ->
        issueUrl("crash.yml", build, "title" to title, "stacktrace" to trace)
    }

    companion object {
        /** GitHub refuses longer addresses ("414 URI Too Long"). */
        const val MAX_URL_LENGTH = 6000

        /** The frames each exception in the chain keeps, the app's own first. */
        const val MAX_FRAMES = 15

        private const val NEW_ISSUE = "https://github.com/lichader/hipda-next/issues/new"
        private const val APP_FRAME = "at com.lichader.hipdanext."
        private val FRAME = Regex("^\\s+at ")
        private val URL = Regex("(https?://[^\\s/?#]+)([^\\s?#]*)\\S*")
        private val LONG_NUMBER = Regex("\\d{5,}")
        private val HEADER = Regex("^(\\S[^:]*?) : (.*)$")

        // The header lines Utils.saveCrashLog writes before the stack trace.
        private const val KEY_DEVICE = "设备名称"
        private const val KEY_ANDROID = "系统版本"
        private const val KEY_VERSION = "客户端版本"
        private const val KEY_BUILD = "构建号"
        private const val KEY_CHANNEL = "渠道"

        /** Reads a crash log written by Utils.saveCrashLog. Logs from before the build and channel were added lack them. */
        @JvmStatic
        fun parse(log: String): CrashReport {
            val header = mutableMapOf<String, String>()
            val lines = log.lines()
            var i = 0
            while (i < lines.size) {
                val match = HEADER.find(lines[i]) ?: break
                header[match.groupValues[1]] = match.groupValues[2].trim()
                i++
            }
            val build = BuildInfo(
                header[KEY_VERSION].orEmpty(), header[KEY_BUILD].orEmpty(), header[KEY_CHANNEL].orEmpty(),
                header[KEY_ANDROID].orEmpty(), header[KEY_DEVICE].orEmpty(),
            )
            return CrashReport(build, lines.drop(i).joinToString("\n"))
        }

        /** The 意见反馈 form on GitHub, filled in with [build] and, if given, [crash] as its log. */
        @JvmStatic
        fun feedbackUrl(build: BuildInfo, crash: CrashReport?): String {
            if (crash == null) return issueUrl("feedback.yml", build)
            return fit(crash.stackTrace) { trace -> issueUrl("feedback.yml", build, "log" to crash.text(trace)) }
        }

        private fun isFrame(line: String) = FRAME.containsMatchIn(line)

        private fun scrub(line: String): String =
            LONG_NUMBER.replace(URL.replace(line) { it.groupValues[1] + it.groupValues[2] }, "#")

        /**
         * Keeps every exception line, and at most [maxFrames] frames of each exception: the app's own frames first,
         * then the earliest others, in their original order. A line says how many were left out.
         */
        internal fun trim(trace: String, maxFrames: Int): String {
            val out = mutableListOf<String>()
            val frames = mutableListOf<String>()
            fun flush() {
                if (frames.size <= maxFrames) {
                    out += frames
                } else {
                    val kept = frames.indices.sortedBy { if (APP_FRAME in frames[it]) 0 else 1 }.take(maxFrames).sorted()
                    out += kept.map { frames[it] }
                    out += "\t…（省略 ${frames.size - maxFrames} 帧）"
                }
                frames.clear()
            }
            for (line in trace.lines()) {
                if (isFrame(line)) {
                    frames += line
                } else {
                    flush()
                    out += line
                }
            }
            flush()
            return out.joinToString("\n")
        }

        /** The address [url] makes of [trace], with fewer frames, then less text, until it is short enough. */
        private fun fit(trace: String, url: (String) -> String): String {
            for (maxFrames in MAX_FRAMES downTo 1) {
                val fitted = url(trim(trace, maxFrames))
                if (fitted.length <= MAX_URL_LENGTH) return fitted
            }
            // Even one frame each is too long, so the messages are: cut the text itself.
            var text = trim(trace, 1)
            while (true) {
                val fitted = url("$text\n…（报告过长，已截断）")
                if (fitted.length <= MAX_URL_LENGTH || text.isEmpty()) return fitted
                text = text.substring(0, text.length * 3 / 4)
            }
        }

        private fun issueUrl(template: String, build: BuildInfo, vararg fields: Pair<String, String>): String {
            val params = listOf(
                "template" to template,
                *fields,
                "version" to build.version,
                "build" to build.build,
                "channel" to build.channel,
                "android" to build.android,
                "device" to build.device,
            )
            return NEW_ISSUE + "?" + params.joinToString("&") { (name, value) -> "$name=${encode(value)}" }
        }

        // GitHub's form reads %20 as a space; URLEncoder writes "+".
        private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
