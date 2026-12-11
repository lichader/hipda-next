package com.lichader.hipdanext.bean

import android.content.Context
import android.content.SharedPreferences
import android.text.TextUtils
import androidx.core.content.edit
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.openEncryptedPrefs
import java.util.Locale

/**
 * The account's credentials and the saved accounts, in the encrypted credential store, [store]. Without one, when it
 * can't be opened, they last until the app stops (TD-02). [HiSettingsHelper] hands these out.
 */
internal class AccountCredentials(private val store: SharedPreferences?) {

    // The saved accounts, as JSON, for when there is no credential store.
    private var mProfiles = "{}"

    private var mUsername = ""
    private var mPassword = ""
    private var mSecQuestion = ""
    private var mSecAnswer = ""
    private var mUid = ""

    /** Whether credentials are saved (encrypted) for the next run; if not, they last until the app stops. */
    val isAvailable: Boolean
        get() = store != null

    private fun readCredential(key: String, current: String): String {
        return if (store != null) store.getString(key, "")!! else current
    }

    private fun writeCredential(key: String, value: String) {
        store?.edit { putString(key, value) }
    }

    /** Reads the account's username, uid and security question again. */
    fun reload() {
        getUsernameFromPref()
        getUidFromPref()
        getSecQuestionFromPref()
    }

    /** Only a password an older version saved, for one last automatic login (see [HiSettingsHelper.password]). */
    fun readSavedPassword() {
        mPassword = readCredential(PERF_PASSWORD, "")
        mSecAnswer = readCredential(PERF_SECANSWER, "")
    }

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
        if (store == null)
            return
        if (store.contains(PERF_PASSWORD) || store.contains(PERF_SECANSWER))
            store.edit { remove(PERF_PASSWORD).remove(PERF_SECANSWER) }
        val json = store.getString(PERF_PROFILES, "")!!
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

    /** Moves credentials that older versions saved unencrypted, in [plain], into the credential store. */
    fun migrateFrom(plain: SharedPreferences) {
        if (store != null
            && !TextUtils.isEmpty(plain.getString(PERF_USERNAME, ""))
        ) {
            username = plain.getString(PERF_USERNAME, "")!!
            password = plain.getString(PERF_PASSWORD, "")!!
            uid = plain.getString(PERF_UID, "")!!
            secQuestion = plain.getString(PERF_SECQUESTION, "")!!
            secAnswer = plain.getString(PERF_SECANSWER, "")!!

            plain.edit {
                remove(PERF_USERNAME)
                remove(PERF_PASSWORD)
                remove(PERF_UID)
                remove(PERF_SECQUESTION)
                remove(PERF_SECANSWER)
            }
        }
    }

    companion object {
        /** The encrypted file the credentials are in. */
        internal const val FILE = "encrypted_shared_prefs"

        /* begin of encrypted user info */
        private const val PERF_USERNAME = "PERF_USERNAME"
        private const val PERF_PASSWORD = "PERF_PASSWORD"
        private const val PERF_UID = "PERF_UID"
        private const val PERF_SECQUESTION = "PERF_SECQUESTION"
        private const val PERF_SECANSWER = "PERF_SECANSWER"
        private const val PERF_PROFILES = "PERF_PROFILES"
        /* end of encrypted user info */

        /**
         * The encrypted preferences that hold the credentials, or null if they can't be opened, for
         * example when the keystore has no usable key. Credentials are never written to the ordinary
         * preferences instead (TD-02): without this store they live in memory for this run, and the user
         * logs in again after a restart. The encrypted file is left alone, so a later run whose key works
         * still finds what it saved.
         */
        fun open(context: Context): SharedPreferences? {
            return try {
                openEncryptedPrefs(context, FILE)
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
