package com.lichader.hipdanext.utils

import android.text.TextUtils
import androidx.core.text.isDigitsOnly
import com.lichader.hipdanext.bean.Forum
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.cache.SmallImages
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object HiUtils {
    const val UserAgentPrefix = "hipda-next"

    const val ForumServer = "https://www.4d4y.com"
    const val ImageHost = "https://img02.4d4y.com"
    const val AvatarPath = "uc_server/data/avatar/"
    const val CookieDomain = "4d4y.com"
    const val AvatarSuffix = "_avatar_middle.jpg"
    const val NewPMImage = "images/default/notice_newpm.gif"
    const val ForumUrlPattern = "." + CookieDomain + "/forum/"

    @JvmField
    var BaseUrl: String? = null

    @JvmField
    var ImageBaseUrl: String? = null
    @JvmField
    var AvatarBaseUrl: String? = null

    private const val AVATAR_BASE = "000000000"
    // max upload file size : 8M
    const val DEFAULT_MAX_UPLOAD_FILE_SIZE = 8 * 1024 * 1024

    const val FID_BS = 6
    const val FID_DISCOVERY = 2

    @JvmField
    val FORUMS = arrayOf(
        Forum(FID_DISCOVERY, "Discovery"),
        Forum(FID_BS, "Buy & Sell"),
        Forum(7, "Geek Talks"),
        Forum(12, "PalmOS"),
        Forum(57, "疑似机器人"),
        Forum(63, "已完成交易"),
        Forum(62, "Joggler"),
        Forum(5, "站务与公告"),
        Forum(9, "Smartphone"),
        Forum(56, "iPhone, iPod Touch，iPad"),
        Forum(60, "Android, Chrome, & Google"),
        Forum(14, "Windows Mobile，PocketPC，HPC"),
        Forum(22, "麦客爱苹果"),
        Forum(50, "DC,NB,MP3,Gadgets"),
        Forum(24, "意欲蔓延"),
        Forum(23, "随笔与个人文集"),
        Forum(25, "吃喝玩乐"),
        Forum(51, "La Femme"),
        Forum(65, "改版建议"),
        Forum(64, "只讨论2.0"),
    )

    private val FORUMS_MAP: MutableMap<Int, Forum> = LinkedHashMap(FORUMS.size)

    @JvmField
    val DEFAULT_FORUMS = intArrayOf(FID_DISCOVERY, FID_BS, 7)

    init {
        for (forum in FORUMS) {
            FORUMS_MAP[forum.id] = forum
        }
    }

    @JvmStatic
    fun updateBaseUrls(settings: HiSettingsHelper) {
        val imageHost = settings.imageHost
        val forumServer = settings.forumServer

        BaseUrl = "$forumServer/forum/"
        ImageBaseUrl = "$imageHost/forum/"

        AvatarBaseUrl = ImageBaseUrl + AvatarPath

        SmallImages.clear()
    }

    /**
     * Whether `url` is on the forum itself: HTTPS, on the forum's domain, under `/forum/`.
     * Only such addresses get the login cookie. A look-alike such as
     * `https://example.invalid/.4d4y.com/forum/attachment.php` is not on the forum.
     */
    @JvmStatic
    fun isForumUrl(url: String?): Boolean {
        val parsed = url?.toHttpUrlOrNull()
        return parsed != null &&
            parsed.isHttps &&
            (parsed.host == CookieDomain || parsed.host.endsWith(".$CookieDomain")) &&
            parsed.encodedPath.startsWith("/forum/")
    }

    /** Whether `url` is a forum attachment, which downloads with the login cookie. */
    @JvmStatic
    fun isForumAttachmentUrl(url: String?): Boolean {
        return isForumUrl(url) && url!!.toHttpUrlOrNull()!!.encodedPath == "/forum/attachment.php"
    }

    @JvmStatic
    fun getForumNameByFid(fid: Int): String {
        return FORUMS_MAP[fid]?.name ?: ""
    }

    @JvmStatic
    fun isForumValid(fid: Int): Boolean {
        return FORUMS_MAP.containsKey(fid)
    }

    @JvmStatic
    fun getForumByFid(fid: Int): Forum? {
        return FORUMS_MAP[fid]
    }

    @JvmStatic
    fun getAvatarUrlByUid(uid: String?): String {
        if (uid.isNullOrEmpty() ||
            uid.length > AVATAR_BASE.length ||
            !uid.isDigitsOnly()
        )
            return ""

        val fullUid = AVATAR_BASE.substring(0, AVATAR_BASE.length - uid.length) + uid
        val url = AvatarBaseUrl +
            fullUid.substring(0, 3) + "/" +
            fullUid.substring(3, 5) + "/" +
            fullUid.substring(5, 7) + "/" +
            fullUid.substring(7, 9) + AvatarSuffix
        return url
    }

    @JvmStatic
    fun isValidId(id: String?): Boolean {
        return !TextUtils.isEmpty(id) && Utils.parseInt(id) > 0
    }

    /**
     * The same for every version (#4): the forum binds its login cookie to the User-Agent, so a User-Agent that
     * changed with each build ended the session at every update, and only the saved password hid that.
     */
    @JvmStatic
    fun getUserAgent(): String {
        return UserAgentPrefix
    }

    @JvmStatic
    fun getForumsSummary(settings: HiSettingsHelper): String {
        val fids = settings.forums
        val sb = StringBuilder()
        for (i in fids.indices) {
            val fid = fids[i]
            val forum = getForumByFid(fid)
            if (forum != null) {
                sb.append(forum.name)
                if (i != fids.size - 1)
                    sb.append(", ")
            }
        }
        return sb.toString()
    }

    @JvmStatic
    fun replaceOldDomain(s: String?): String? {
        if (s != null && s.contains(".hi-pda.com")) {
            return s.replace(".hi-pda.com", ".$CookieDomain")
        }
        return s
    }
}
