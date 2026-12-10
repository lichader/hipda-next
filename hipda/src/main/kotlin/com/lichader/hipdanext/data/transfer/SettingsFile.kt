package com.lichader.hipdanext.data.transfer

import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.service.NotiHelper
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Utils
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** 小尾巴: whether posts get it, its text and its link. */
data class TailSettings(val on: Boolean, val text: String, val url: String)

/**
 * 外观与字号. [textSize] is [TextScale.FOLLOW_SYSTEM] or a percentage; [font] is a 字体库 font's file name, empty for
 * the system's font, or null where the file names no font: an imported font file stays on its phone.
 */
data class AppearanceSettings(
    val themeMode: String,
    val black: Boolean,
    val wallpaperColors: Boolean,
    val textSize: Int,
    val font: String?,
)

/** 消息通知: whether the app checks for new messages, and the hours it keeps quiet. */
data class NotificationSettings(val on: Boolean, val silent: Boolean, val silentBegin: String, val silentEnd: String)

/**
 * The settings a settings file carries from one phone to another: each group is null where the file has none. Never
 * the account, its password, session or cookies, nor drafts, history, caches, paths on the phone or debugging
 * settings.
 */
data class SettingsFile(
    /** 版面: the forums in the drawer, in their order. */
    val forums: List<Int>? = null,
    val tail: TailSettings? = null,
    val appearance: AppearanceSettings? = null,
    val notifications: NotificationSettings? = null,
    /** 关键词屏蔽: the account's keywords, the latest first. */
    val keywords: List<String>? = null,
) {
    val isEmpty: Boolean
        get() = forums == null && tail == null && appearance == null && notifications == null && keywords.isNullOrEmpty()
}

/** A file that isn't a HiPDA Next settings file, or holds none of its settings. */
class InvalidSettingsFileException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * The settings file's JSON: `{"app": "hipda-next", "version": 1, "exported": …, "settings": {…}}`. A file of a newer
 * version is read too: what this version doesn't know, and values it can't take, are left out.
 */
object SettingsFileFormat {

    const val APP = "hipda-next"
    const val VERSION = 1

    /** The longest file read: an exported one is a few hundred bytes. */
    const val MAX_BYTES = 256 * 1024

    fun write(file: SettingsFile, exported: String): String {
        val settings = JSONObject()
        file.forums?.let { settings.put(FORUMS, JSONArray(it)) }
        file.tail?.let {
            settings.put(TAIL, JSONObject().put("on", it.on).put("text", it.text).put("url", it.url))
        }
        file.appearance?.let {
            val appearance = JSONObject()
                .put("theme", it.themeMode)
                .put("black", it.black)
                .put("wallpaperColors", it.wallpaperColors)
                .put("textSize", it.textSize)
            it.font?.let { font -> appearance.put("font", font) }
            settings.put(APPEARANCE, appearance)
        }
        file.notifications?.let {
            settings.put(
                NOTIFICATIONS,
                JSONObject()
                    .put("on", it.on)
                    .put("silent", it.silent)
                    .put("silentBegin", it.silentBegin)
                    .put("silentEnd", it.silentEnd),
            )
        }
        file.keywords?.let { settings.put(KEYWORDS, JSONArray(it)) }
        return JSONObject()
            .put("app", APP)
            .put("version", VERSION)
            .put("exported", exported)
            .put("settings", settings)
            .toString(2)
    }

    /** Reads [text]; throws [InvalidSettingsFileException] if it isn't a settings file or holds no setting. */
    fun read(text: String): SettingsFile {
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw InvalidSettingsFileException("not JSON", e)
        }
        if (root.optString("app") != APP) throw InvalidSettingsFileException("not a $APP file")
        val version = root.opt("version")
        if (version !is Int || version < 1) throw InvalidSettingsFileException("version $version")
        val settings = root.optJSONObject("settings") ?: throw InvalidSettingsFileException("no settings")
        val file = SettingsFile(
            forums = settings.optJSONArray(FORUMS)?.let(::forums),
            tail = settings.optJSONObject(TAIL)?.let(::tail),
            appearance = settings.optJSONObject(APPEARANCE)?.let(::appearance),
            notifications = settings.optJSONObject(NOTIFICATIONS)?.let(::notifications),
            keywords = settings.optJSONArray(KEYWORDS)?.let(::keywords),
        )
        if (file.isEmpty) throw InvalidSettingsFileException("no setting this version knows")
        return file
    }

    /** The forums the app knows, each once; null if none. */
    private fun forums(array: JSONArray): List<Int>? =
        (0 until array.length()).mapNotNull { array.opt(it) as? Int }
            .filter { HiUtils.getForumByFid(it) != null }
            .distinct()
            .ifEmpty { null }

    private fun tail(json: JSONObject): TailSettings? {
        val on = json.opt("on") as? Boolean ?: return null
        val text = json.opt("text") as? String ?: ""
        // Posts would leave out a tail longer than the forum allows.
        if (Utils.getWordCount(text) > HiSettingsHelper.MAX_TAIL_TEXT_LENGTH) return null
        return TailSettings(on, text, json.opt("url") as? String ?: "")
    }

    private fun appearance(json: JSONObject): AppearanceSettings? {
        val theme = json.opt("theme") as? String ?: return null
        if (theme !in THEME_MODES) return null
        val textSize = json.opt("textSize") as? Int ?: TextScale.FOLLOW_SYSTEM
        val font = json.opt("font") as? String
        return AppearanceSettings(
            themeMode = theme,
            black = json.opt("black") as? Boolean ?: false,
            wallpaperColors = json.opt("wallpaperColors") as? Boolean ?: false,
            textSize = if (textSize == TextScale.FOLLOW_SYSTEM || textSize in TextScale.MIN_PERCENT..TextScale.MAX_PERCENT) {
                textSize
            } else {
                TextScale.FOLLOW_SYSTEM
            },
            // A file name only: never a path.
            font = font?.takeIf { it.isEmpty() || (!it.contains('/') && !it.contains('\\') && !it.startsWith('.')) },
        )
    }

    private fun notifications(json: JSONObject): NotificationSettings? {
        val on = json.opt("on") as? Boolean ?: return null
        val begin = json.opt("silentBegin") as? String
        val end = json.opt("silentEnd") as? String
        val times = begin != null && end != null && TIME.matches(begin) && TIME.matches(end)
        return NotificationSettings(
            on = on,
            silent = times && json.opt("silent") as? Boolean ?: false,
            silentBegin = if (times) begin else NotiHelper.DEFAUL_SLIENT_BEGIN,
            silentEnd = if (times) end else NotiHelper.DEFAUL_SLIENT_END,
        )
    }

    private fun keywords(array: JSONArray): List<String> =
        (0 until array.length()).mapNotNull { (array.opt(it) as? String)?.trim() }
            .filter { it.isNotEmpty() && it.length <= MAX_KEYWORD_LENGTH }
            .distinctBy { it.lowercase() }
            .take(MAX_KEYWORDS)

    private const val FORUMS = "forums"
    private const val TAIL = "tail"
    private const val APPEARANCE = "appearance"
    private const val NOTIFICATIONS = "notifications"
    private const val KEYWORDS = "keywords"

    private const val MAX_KEYWORDS = 1000
    private const val MAX_KEYWORD_LENGTH = 100
    private val TIME = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")

    private val THEME_MODES = setOf(
        HiSettingsHelper.THEME_MODE_AUTO,
        HiSettingsHelper.THEME_MODE_LIGHT,
        HiSettingsHelper.THEME_MODE_DARK,
    )
}
