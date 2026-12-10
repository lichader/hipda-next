package com.lichader.hipdanext.bean

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager
import android.text.TextUtils
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.lichader.hipdanext.R
import com.lichader.hipdanext.service.NotiHelper
import com.lichader.hipdanext.ui.theme.AppFont
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.utils.Connectivity
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.Utils
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Collections
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The app's settings, in the default preferences, and the account's credentials, in the encrypted credential store.
 * Most settings are read once by [reload] and kept in memory; each change is saved with `apply()`.
 *
 * A `String` setting read with a non-null default is never null: SharedPreferences can't store a null (putting one
 * removes the key), and the encrypted store returns the default for one.
 */
@Singleton
class HiSettingsHelper {

    private val mCtx: Context
    private val mSharedPref: SharedPreferences
    private val mEncrytedSharedPref: SharedPreferences?

    // The saved accounts, as JSON, for when there is no credential store.
    private var mProfiles = "{}"

    private var mUsername = ""
    private var mPassword = ""
    private var mSecQuestion = ""
    private var mSecAnswer = ""
    private var mUid = ""

    private var mShowStickThreads = false
    private var mSortByPostTimeByForum: Set<String> = emptySet()

    private var mAddTail = true
    private var mTailText = ""
    private var mTailUrl = ""

    private var mTheme = ""
    private var mDarkTheme = ""
    private var mFont = ""
    private var mForums: List<Int> = ArrayList()

    private var mEncodeUtf8 = false

    private var mBlacklists: MutableList<String> = ArrayList()

    private var mMaxPostsInPage = 0
    private var mLastForumId = 0
    private var mErrorReportMode = false

    private var mNotiTaskEnabled = false

    private var mForumServer = ""
    private var mImageHost: String? = null

    // --------------- THIS IS NOT IN PERF -----------
    private var mBasePostTextSize = -1

    var lastCheckSmsTime: Long = 0

    val isCheckSms: Boolean
        get() = System.currentTimeMillis() > lastCheckSmsTime + 30 * 1000

    // --------------- THIS IS NOT IN PERF -----------

    @Inject
    constructor(@ApplicationContext context: Context) : this(context, openCredentialStore(context))

    /** With [credentialStore] in place of the encrypted one: Robolectric has no keystore. */
    @VisibleForTesting
    internal constructor(context: Context, credentialStore: SharedPreferences?) {
        mCtx = context
        mSharedPref = PreferenceManager.getDefaultSharedPreferences(mCtx)
        mEncrytedSharedPref = credentialStore
        reload()
        // Only a password an older version saved, for one last automatic login (see password).
        mPassword = readCredential(PERF_PASSWORD, "")
        mSecAnswer = readCredential(PERF_SECANSWER, "")
    }

    /** Whether credentials are saved (encrypted) for the next run; if not, they last until the app stops. */
    val isCredentialStorageAvailable: Boolean
        get() = mEncrytedSharedPref != null

    private fun readCredential(key: String, current: String): String {
        return if (mEncrytedSharedPref != null) mEncrytedSharedPref.getString(key, "")!! else current
    }

    private fun writeCredential(key: String, value: String) {
        mEncrytedSharedPref?.edit { putString(key, value) }
    }

    val sharedPref: SharedPreferences
        get() = mSharedPref

    fun reload() {
        getUsernameFromPref()
        getUidFromPref()
        getSecQuestionFromPref()
        isShowStickThreadsFromPref()
        isSortByPostTimeByForumFromPref()
        isAddTailFromPref()
        getTailTextFromPref()
        getTailUrlFromPref()
        getThemeFromPref()
        getDarkThemeFromPref()
        getFontFromPref()
        isEncodeUtf8FromPref()
        getLastForumIdFromPerf()
        isErrorReportModeFromPref()
        getForumsFromPref()
        isNotiTaskEnabledFromPref()
        getForumServerFromPref()
        getImageHostFromPref()
        getBlacklistsFromPref()

        updateMobileNetworkStatus(mCtx)
    }

    /** Whether a username and password are at hand for a login. */
    val isLoginInfoValid: Boolean
        get() = mUsername.isNotEmpty() && mPassword.isNotEmpty()

    var username: String
        get() = mUsername
        set(username) {
            mUsername = username
            writeCredential(PERF_USERNAME, username)
        }

    private fun getUsernameFromPref(): String {
        mUsername = readCredential(PERF_USERNAME, mUsername)
        return mUsername
    }

    /**
     * The password for the login it was typed for. It is kept in memory only and never saved (#4): the forum's
     * session cookie keeps the account logged in, and when the session ends the user logs in again.
     */
    var password: String
        get() = mPassword
        set(password) {
            mPassword = password
        }

    var uid: String
        get() = mUid
        set(uid) {
            mUid = uid
            writeCredential(PERF_UID, uid)
        }

    private fun getUidFromPref(): String {
        mUid = readCredential(PERF_UID, mUid)
        return mUid
    }

    var secQuestion: String
        get() = mSecQuestion
        set(secQuestion) {
            mSecQuestion = secQuestion
            writeCredential(PERF_SECQUESTION, secQuestion)
        }

    private fun getSecQuestionFromPref(): String {
        mSecQuestion = readCredential(PERF_SECQUESTION, mSecQuestion)
        return mSecQuestion
    }

    /** The security answer for one login, kept in memory only, like the password. */
    var secAnswer: String
        get() = mSecAnswer
        set(secAnswer) {
            mSecAnswer = secAnswer
        }

    /**
     * Forgets the password and security answer: in memory, the ones an older version saved, and the ones in
     * saved accounts (#4).
     */
    fun forgetSavedPassword() {
        mPassword = ""
        mSecAnswer = ""
        if (mEncrytedSharedPref == null)
            return
        if (mEncrytedSharedPref.contains(PERF_PASSWORD) || mEncrytedSharedPref.contains(PERF_SECANSWER))
            mEncrytedSharedPref.edit { remove(PERF_PASSWORD).remove(PERF_SECANSWER) }
        val json = mEncrytedSharedPref.getString(PERF_PROFILES, "")!!
        // Profile no longer has these fields, so saving the accounts again leaves them out.
        if (json.contains("\"password\"") || json.contains("\"secAnswer\""))
            saveProfiles(profiles)
    }

    val profiles: MutableMap<String, Profile>
        get() {
            val profilesValue = readCredential(PERF_PROFILES, mProfiles)
            val gson = Gson()
            val profilesType = object : TypeToken<Map<String, Profile>>() {
            }.type
            val profiles: Map<String, Profile?>? = try {
                gson.fromJson(profilesValue, profilesType)
            } catch (e: Exception) {
                Logger.e(e)
                null
            }
            // Keyed by the username in upper case, whatever the device's language, and without entries
            // that are null or have no username (TD-21).
            val byKey = HashMap<String, Profile>()
            if (profiles != null) {
                for (profile in profiles.values) {
                    val username = profile?.username
                    if (profile != null && !username.isNullOrEmpty())
                        byKey[profileKey(username)] = profile
                }
            }
            return byKey
        }

    fun getProfile(username: String): Profile? {
        return profiles[profileKey(username)]
    }

    fun saveCurrentProfile() {
        if (TextUtils.isEmpty(username))
            return
        val profile = Profile(username, uid, secQuestion)
        val profiles = this.profiles
        profiles[profileKey(username)] = profile
        saveProfiles(profiles)
    }

    fun removeProfile(username: String) {
        val profiles = this.profiles
        profiles.remove(profileKey(username))
        saveProfiles(profiles)
    }

    private fun saveProfiles(profiles: Map<String, Profile>) {
        val profilesType = object : TypeToken<Map<String, Profile>>() {
        }.type
        mProfiles = Gson().toJson(profiles, profilesType)
        writeCredential(PERF_PROFILES, mProfiles)
    }

    /** Moves credentials that older versions saved unencrypted into the credential store. */
    fun migrateEncrytSettings() {
        if (mEncrytedSharedPref != null
            && !TextUtils.isEmpty(mSharedPref.getString(PERF_USERNAME, ""))
        ) {
            username = mSharedPref.getString(PERF_USERNAME, "")!!
            password = mSharedPref.getString(PERF_PASSWORD, "")!!
            uid = mSharedPref.getString(PERF_UID, "")!!
            secQuestion = mSharedPref.getString(PERF_SECQUESTION, "")!!
            secAnswer = mSharedPref.getString(PERF_SECANSWER, "")!!

            mSharedPref.edit {
                remove(PERF_USERNAME)
                remove(PERF_PASSWORD)
                remove(PERF_UID)
                remove(PERF_SECQUESTION)
                remove(PERF_SECANSWER)
            }
        }
    }

    var isShowStickThreads: Boolean
        get() = mShowStickThreads
        set(showStickThreads) {
            mShowStickThreads = showStickThreads
            mSharedPref.edit { putBoolean(PERF_SHOWSTICKTHREADS, showStickThreads) }
        }

    private fun isShowStickThreadsFromPref(): Boolean {
        mShowStickThreads = mSharedPref.getBoolean(PERF_SHOWSTICKTHREADS, false)
        return mShowStickThreads
    }

    fun isSortByPostTime(fid: Int): Boolean {
        return mSortByPostTimeByForum.contains(fid.toString())
    }

    fun setSortByPostTime(fid: Int, sortByPostTime: Boolean) {
        // A new set each time: the one SharedPreferences returned must not be changed (TD-20).
        val forums = HashSet(mSortByPostTimeByForum)
        if (sortByPostTime) {
            forums.add(fid.toString())
        } else {
            forums.remove(fid.toString())
        }
        mSortByPostTimeByForum = forums
        mSharedPref.edit { putStringSet(PERF_SORTBYPOSTTIME_BY_FORUM, forums) }
    }

    private fun isSortByPostTimeByForumFromPref(): Set<String> {
        mSortByPostTimeByForum = HashSet(mSharedPref.getStringSet(PERF_SORTBYPOSTTIME_BY_FORUM, Collections.emptySet())!!)
        return mSortByPostTimeByForum
    }

    var isAddTail: Boolean
        get() = mAddTail && Utils.getWordCount(mTailText) <= MAX_TAIL_TEXT_LENGTH
        set(addTail) {
            mAddTail = addTail
            mSharedPref.edit { putBoolean(PERF_ADDTAIL, addTail) }
        }

    private fun isAddTailFromPref(): Boolean {
        mAddTail = mSharedPref.getBoolean(PERF_ADDTAIL, false)
        return mAddTail
    }

    var tailText: String
        get() = mTailText
        set(tailText) {
            mTailText = tailText
            mSharedPref.edit { putString(PERF_TAILTEXT, tailText) }
        }

    private fun getTailTextFromPref(): String {
        mTailText = mSharedPref.getString(PERF_TAILTEXT, "")!!
        return mTailText
    }

    var tailUrl: String
        get() = mTailUrl
        set(tailUrl) {
            mTailUrl = tailUrl
            mSharedPref.edit { putString(PERF_TAILURL, tailUrl) }
        }

    private fun getTailUrlFromPref(): String {
        mTailUrl = mSharedPref.getString(PERF_TAILURL, "")!!
        return mTailUrl
    }

    val tailStr: String
        get() {
            var tailStr = ""
            // As before, Java's trim(): it trims the characters up to the space, and keeps a full-width space.
            @Suppress("TrimLambda")
            val tailText = tailText.trim { it <= ' ' }
            if (!TextUtils.isEmpty(tailText)) {
                var tailUrl = tailUrl
                if (!TextUtils.isEmpty(tailUrl)) {
                    if ((!tailUrl.startsWith("http")) && (!tailUrl.startsWith("https"))) {
                        tailUrl = "https://$tailUrl"
                    }
                    tailStr = "[url=$tailUrl][size=1]$tailText[/size][/url]"
                } else {
                    tailStr = "[size=1]$tailText[/size]"
                }
            }
            return tailStr
        }

    /** Whether the redesigned screens take their colours from the wallpaper, on Android 12 and later. */
    var isWallpaperColors: Boolean
        get() = mSharedPref.getBoolean(PERF_WALLPAPER_COLORS, false)
        set(wallpaperColors) {
            mSharedPref.edit { putBoolean(PERF_WALLPAPER_COLORS, wallpaperColors) }
        }

    var theme: String
        get() = mTheme
        set(theme) {
            mTheme = theme
            mSharedPref.edit { putString(PERF_THEME_MODE, theme) }
        }

    private fun getThemeFromPref(): String {
        mTheme = mSharedPref.getString(PERF_THEME_MODE, THEME_MODE_AUTO)!!
        return mTheme
    }

    var darkTheme: String
        get() = mDarkTheme
        set(theme) {
            mDarkTheme = theme
            mSharedPref.edit { putString(PERF_DARK_THEME, theme) }
        }

    private fun getDarkThemeFromPref(): String {
        mDarkTheme = mSharedPref.getString(PERF_DARK_THEME, THEME_MODE_DARK)!!
        return mDarkTheme
    }

    var font: String
        get() = mFont
        set(font) {
            // The font chosen before becomes the most recent of the others.
            val recent = (listOf(mFont) + AppFont.recent(mSharedPref)).filter { it.isNotEmpty() && it != font }.distinct().take(RECENT_FONTS)
            mFont = font
            mSharedPref.edit {
                if (recent.isEmpty()) remove(PERF_RECENT_FONTS) else putString(PERF_RECENT_FONTS, recent.joinToString("\n"))
                putString(PERF_FONT, font)
            }
        }

    private fun getFontFromPref(): String {
        mFont = mSharedPref.getString(PERF_FONT, "")!!
        return mFont
    }

    var forums: List<Int>
        get() = Collections.unmodifiableList(mForums)
        set(forums) {
            if (forums.isNotEmpty()) {
                val sb = StringBuilder()
                for (fid in forums) {
                    sb.append(fid).append(",")
                }
                mForums = ArrayList(forums)
                mSharedPref.edit { putString(PERF_FORUMS, sb.toString()) }
            }
        }

    private fun getForumsFromPref(): List<Int> {
        val forums = ArrayList<Int>()
        val fidsAsString = mSharedPref.getString(PERF_FORUMS, "")!!
        val fids = fidsAsString.split(",")
        for (fid in fids) {
            if (HiUtils.isValidId(fid) && HiUtils.getForumByFid(fid.toInt()) != null)
                forums.add(fid.toInt())
        }
        if (forums.isEmpty()) {
            for (fid in HiUtils.DEFAULT_FORUMS) {
                forums.add(fid)
            }
        }
        mForums = forums
        return mForums
    }

    var isEncodeUtf8: Boolean
        get() = mEncodeUtf8
        set(encodeUtf8) {
            mEncodeUtf8 = encodeUtf8
            mSharedPref.edit { putBoolean(PERF_ENCODEUTF8, encodeUtf8) }
        }

    private fun isEncodeUtf8FromPref(): Boolean {
        mEncodeUtf8 = mSharedPref.getBoolean(PERF_ENCODEUTF8, false)
        return mEncodeUtf8
    }

    val encode: String
        get() = if (mEncodeUtf8) "UTF-8" else "GBK"

    var isErrorReportMode: Boolean
        get() = mErrorReportMode
        set(errorReportMode) {
            mErrorReportMode = errorReportMode
            mSharedPref.edit { putBoolean(PERF_ERROR_REPORT_MODE, errorReportMode) }
        }

    private fun isErrorReportModeFromPref(): Boolean {
        mErrorReportMode = mSharedPref.getBoolean(PERF_ERROR_REPORT_MODE, false)
        return mErrorReportMode
    }

    var isNotiTaskEnabled: Boolean
        get() = mNotiTaskEnabled
        set(notiTaskEnabled) {
            mNotiTaskEnabled = notiTaskEnabled
            mSharedPref.edit { putBoolean(PERF_NOTI_TASK_ENABLED, mNotiTaskEnabled) }
        }

    private fun isNotiTaskEnabledFromPref(): Boolean {
        mNotiTaskEnabled = mSharedPref.getBoolean(PERF_NOTI_TASK_ENABLED, false)
        return mNotiTaskEnabled
    }

    /** The list itself, not a copy: it is the one given to the setter, or the one read from the preferences. */
    var blacklists: MutableList<String>
        get() = mBlacklists
        set(blacklists) {
            mBlacklists = blacklists
            val sb = StringBuilder()
            for (username in blacklists) {
                if (!TextUtils.isEmpty(username)) {
                    if (sb.isNotEmpty())
                        sb.append("\n")
                    sb.append(username)
                }
            }
            mSharedPref.edit { putString(PERF_BLACKLIST, sb.toString()) }
        }

    private fun getBlacklistsFromPref(): List<String> {
        val usernames = mSharedPref.getString(PERF_BLACKLIST, "")!!.split("\n")
        mBlacklists = ArrayList()
        for (username in usernames) {
            if (!TextUtils.isEmpty(username) && !mBlacklists.contains(username))
                mBlacklists.add(username)
        }
        return mBlacklists
    }

    /** Whether a blacklisted user's posts fold to one row that opens, or are hidden as before. */
    var isFoldBlockedPosts: Boolean
        get() = getBooleanValue(PERF_FOLD_BLOCKED_POSTS, true)
        set(fold) = setBooleanValue(PERF_FOLD_BLOCKED_POSTS, fold)

    /** The editor's 原图: images are uploaded as they are where the forum allows, instead of compressed (压缩). */
    var isUploadOriginal: Boolean
        get() = getBooleanValue(PERF_UPLOAD_ORIGINAL, false)
        set(original) = setBooleanValue(PERF_UPLOAD_ORIGINAL, original)

    fun isInBlacklist(username: String?): Boolean {
        return mBlacklists.contains(username)
    }

    fun addToBlacklist(username: String?) {
        if (!username.isNullOrEmpty() && !mBlacklists.contains(username)) {
            mBlacklists.add(username)
            blacklists = mBlacklists
        }
    }

    fun removeFromBlacklist(username: String?) {
        if (!username.isNullOrEmpty()) {
            mBlacklists.remove(username)
            blacklists = mBlacklists
        }
    }

    /** 字体大小: [TextScale.FOLLOW_SYSTEM], or the percentage the app's text takes in place of the system's. */
    var fontScale: Int
        get() = TextScale.percent(mCtx)
        set(percent) {
            TextScale.set(mCtx, percent)
        }

    var maxPostsInPage: Int
        get() {
            if (mMaxPostsInPage <= 0) {
                mMaxPostsInPage = mSharedPref.getInt(PERF_MAX_POSTS_IN_PAGE, 50)
            }
            return mMaxPostsInPage
        }
        set(maxPostsInPage) {
            //could be 5,10,15 default is 50
            if (maxPostsInPage > 0 && maxPostsInPage % 5 == 0 && maxPostsInPage != mMaxPostsInPage) {
                mMaxPostsInPage = maxPostsInPage
                mSharedPref.edit { putInt(PERF_MAX_POSTS_IN_PAGE, mMaxPostsInPage) }
            }
        }

    var lastForumId: Int
        get() = mLastForumId
        set(fid) {
            mLastForumId = fid
            mSharedPref.edit { putInt(PERF_LAST_FORUM_ID, fid) }
        }

    private fun getLastForumIdFromPerf(): Int {
        mLastForumId = mSharedPref.getInt(PERF_LAST_FORUM_ID, 0)
        return mLastForumId
    }

    /** The thread type last chosen in forum [fid], or "" for all types. */
    fun getThreadTypeId(fid: Int): String {
        return mSharedPref.getString(PERF_THREAD_TYPE_ID_PREFIX + fid, "")!!
    }

    /** Remembers [typeId] as forum [fid]'s thread type; an empty one (all types) forgets it. */
    fun setThreadTypeId(fid: Int, typeId: String?) {
        mSharedPref.edit {
            if (TextUtils.isEmpty(typeId)) {
                remove(PERF_THREAD_TYPE_ID_PREFIX + fid)
            } else {
                putString(PERF_THREAD_TYPE_ID_PREFIX + fid, typeId)
            }
        }
    }

    var installedVersion: String
        get() = mSharedPref.getString(PERF_INSTALLED_VERSION, "")!!
        set(version) {
            mSharedPref.edit { putString(PERF_INSTALLED_VERSION, version) }
        }

    /** Post text, in sp; 字体大小 scales it with all the app's text. */
    val postTextSize: Int
        get() {
            if (mBasePostTextSize <= 0)
                mBasePostTextSize = mCtx.resources.getInteger(R.integer.post_text_size)
            return mBasePostTextSize
        }

    var forumServer: String
        get() = mForumServer
        set(forumServer) {
            mForumServer = forumServer
            mSharedPref.edit { putString(PERF_FORUM_SERVER, mForumServer) }
        }

    private fun getForumServerFromPref(): String {
        mForumServer = mSharedPref.getString(PERF_FORUM_SERVER, HiUtils.ForumServer)!!
        return mForumServer
    }

    /**
     * Null after the site named no image host ([com.lichader.hipdanext.data.site.ForumServerRepository]): then
     * nothing is saved, and the next start reads the default.
     */
    var imageHost: String?
        get() = mImageHost
        set(imageHost) {
            mImageHost = imageHost
            mSharedPref.edit { putString(PERF_IMAGE_HOST, mImageHost) }
        }

    private fun getImageHostFromPref(): String? {
        mImageHost = mSharedPref.getString(PERF_IMAGE_HOST, HiUtils.ImageHost)
        return mImageHost
    }

    fun getStringValue(key: String, defaultValue: String): String {
        return mSharedPref.getString(key, defaultValue)!!
    }

    fun setStringValue(key: String, value: String?) {
        mSharedPref.edit { putString(key, value) }
    }

    fun getLongValue(key: String, defaultValue: Long): Long {
        return mSharedPref.getLong(key, defaultValue)
    }

    fun setLongValue(key: String, value: Long) {
        mSharedPref.edit { putLong(key, value) }
    }

    fun getIntValue(key: String, defaultValue: Int): Int {
        return mSharedPref.getInt(key, defaultValue)
    }

    fun setIntValue(key: String, value: Int) {
        mSharedPref.edit { putInt(key, value) }
    }

    fun getBooleanValue(key: String, defaultValue: Boolean): Boolean {
        return mSharedPref.getBoolean(key, defaultValue)
    }

    fun setBooleanValue(key: String, value: Boolean) {
        mSharedPref.edit { putBoolean(key, value) }
    }

    val isInSilentMode: Boolean
        get() = mSharedPref.getBoolean(PERF_NOTI_SILENT_MODE, false) &&
            Utils.isInTimeRange(silentBegin, silentEnd)

    var maxUploadFileSize: Int
        get() = getIntValue(PERF_MAX_UPLOAD_FILE_SIZE, HiUtils.DEFAULT_MAX_UPLOAD_FILE_SIZE)
        set(fileSize) {
            setIntValue(PERF_MAX_UPLOAD_FILE_SIZE, fileSize)
        }

    val silentBegin: String
        get() = getStringValue(
            PERF_NOTI_SILENT_BEGIN,
            NotiHelper.DEFAUL_SLIENT_BEGIN)

    val silentEnd: String
        get() = getStringValue(
            PERF_NOTI_SILENT_END,
            NotiHelper.DEFAUL_SLIENT_END)

    val blacklistSyncTime: Date?
        get() {
            val millis = getLongValue(PERF_BLACKLIST_SYNC_TIME, 0)
            if (millis > 0) {
                try {
                    return Date(millis)
                } catch (ignored: Exception) {
                }
            }
            return null
        }

    fun setBlacklistSyncTime() {
        setLongValue(PERF_BLACKLIST_SYNC_TIME, System.currentTimeMillis())
    }

    val notiJobLastRunTime: Date?
        get() {
            val millis = getLongValue(PERF_NOTI_JOB_LAST_TIME, 0)
            if (millis > 0) {
                try {
                    return Date(millis)
                } catch (ignored: Exception) {
                }
            }
            return null
        }

    fun setNotiJobLastRunTime() {
        setLongValue(PERF_NOTI_JOB_LAST_TIME, System.currentTimeMillis())
    }

    companion object {
        /* begin of encrypted user info */
        private const val PERF_USERNAME = "PERF_USERNAME"
        private const val PERF_PASSWORD = "PERF_PASSWORD"
        private const val PERF_UID = "PERF_UID"
        private const val PERF_SECQUESTION = "PERF_SECQUESTION"
        private const val PERF_SECANSWER = "PERF_SECANSWER"
        private const val PERF_PROFILES = "PERF_PROFILES"
        /* end of encrypted user info */

        const val PERF_SHOWSTICKTHREADS = "PERF_SHOWSTICKTHREADS"
        const val PERF_SORTBYPOSTTIME_BY_FORUM = "PERF_SORTBYPOSTTIME_BY_FORUM"
        const val PERF_ADDTAIL = "PERF_ADDTAIL"
        const val PERF_TAILTEXT = "PERF_TAILTEXT"
        const val PERF_TAILURL = "PERF_TAILURL"
        const val PERF_THEME_MODE = "PERF_THEME"
        const val PERF_WALLPAPER_COLORS = "PERF_WALLPAPER_COLORS"
        const val PERF_DARK_THEME = "PERF_NIGHT_THEME"
        const val PERF_FONT = "PERF_FONT"

        /** The fonts chosen before the one now, most recent first, a file name a line. */
        const val PERF_RECENT_FONTS = "PERF_RECENT_FONTS"
        private const val RECENT_FONTS = 3
        const val PERF_FORUMS = "PERF_FORUMS2"
        const val PERF_ENCODEUTF8 = "PERF_ENCODEUTF8"
        const val PERF_MAX_POSTS_IN_PAGE = "PERF_MAX_POSTS_IN_PAGE"
        const val PERF_LAST_FORUM_ID = "PERF_LAST_FORUM_ID"
        const val PERF_ERROR_REPORT_MODE = "PERF_ERROR_REPORT_MODE"
        const val PERF_INSTALLED_VERSION = "PERF_INSTALLED_VERSION"
        const val PERF_NOTI_TASK_ENABLED = "PERF_NOTI_TASK_ENABLED"
        const val PERF_NOTI_JOB_LAST_TIME = "PERF_NOTI_JOB_LAST_TIME"
        const val PERF_NOTI_SOUND = "PERF_NOTI_SOUND"
        const val PERF_NOTI_SILENT_MODE = "PERF_NOTI_SILENT_MODE"
        const val PERF_NOTI_SILENT_BEGIN = "PERF_NOTI_SILENT_BEGIN"
        const val PERF_NOTI_SILENT_END = "PERF_NOTI_SILENT_END"
        const val PERF_THREAD_TYPE_ID_PREFIX = "PERF_THREAD_TYPE_ID_"
        const val PERF_LAST_TASK_TIME = "PERF_LAST_TASK_TIME"
        const val PERF_CACHE_SIZE_IN_MB = "PERF_CACHE_SIZE_IN_MB"
        const val PERF_FORUM_SERVER = "PERF_FORUM_SERVER"
        const val PERF_IMAGE_HOST = "PERF_IMAGE_HOST"
        const val PERF_IMAGE_HOST_UPDATE_TIME = "PERF_IMAGE_HOST_UPDATE_TIME"
        const val PERF_MAX_UPLOAD_FILE_SIZE = "PERF_MAX_UPLOAD_FILE_SIZE"
        const val PERF_BLACKLIST = "PERF_BLACKLIST"
        const val PERF_BLACKLIST_SYNC_TIME = "PERF_BLACKLIST_SYNC_TIME"
        const val PERF_FOLD_BLOCKED_POSTS = "PERF_FOLD_BLOCKED_POSTS"
        const val PERF_UPLOAD_ORIGINAL = "PERF_UPLOAD_ORIGINAL"
        const val PERF_AUTOSTART_CARD_HIDDEN = "PERF_AUTOSTART_CARD_HIDDEN"

        const val THEME_MODE_AUTO = "auto"
        const val THEME_MODE_LIGHT = "light"
        const val THEME_MODE_DARK = "dark"
        const val THEME_DARK = "dark"
        const val THEME_BLACK = "black"
        const val MAX_TAIL_TEXT_LENGTH = 12

        // --------------- THIS IS NOT IN PERF -----------
        @JvmStatic
        var isMobileNetwork = false

        @JvmStatic
        fun updateMobileNetworkStatus(context: Context?) {
            if (context != null && Connectivity.isConnected(context))
                isMobileNetwork = !Connectivity.isConnectedWifi(context)
        }

        /**
         * The encrypted preferences that hold the credentials, or null if they can't be opened, for
         * example when the keystore has no usable key. Credentials are never written to the ordinary
         * preferences instead (TD-02): without this store they live in memory for this run, and the user
         * logs in again after a restart. The encrypted file is left alone, so a later run whose key works
         * still finds what it saved.
         */
        private fun openCredentialStore(context: Context): SharedPreferences? {
            return try {
                val masterKey = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
                EncryptedSharedPreferences.create(
                    "encrypted_shared_prefs",
                    masterKey,
                    context,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            } catch (e: Exception) {
                Logger.e(e.javaClass.name + " : " + e.message + ", credentials are kept in memory only")
                null
            }
        }

        /** The key of a saved account: the same in every locale, so a Turkish "i" doesn't become "İ". */
        private fun profileKey(username: String): String {
            return username.uppercase(Locale.ROOT)
        }
    }
}
