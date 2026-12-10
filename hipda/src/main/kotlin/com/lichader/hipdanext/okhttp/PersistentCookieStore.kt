package com.lichader.hipdanext.okhttp

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import com.lichader.hipdanext.utils.Logger
import org.json.JSONArray
import org.json.JSONObject
import java.net.CookieStore
import java.net.HttpCookie
import java.net.URI

/**
 * The cookies of the saved accounts other than the current one, each account's apart, by uid, so that the app can
 * switch back to an account without logging in again.
 */
interface AccountCookieJars {

    /** The cookies put away as account [uid]'s, without the expired ones; empty if none are. */
    fun putAwayCookies(uid: String): List<HttpCookie>

    /** Puts the current cookies away as account [uid]'s, in place of any it had; no cookies are current after. */
    fun putAway(uid: String)

    /** Makes the cookies put away as account [uid]'s current, in place of the current ones, which are dropped. */
    fun takeOut(uid: String)

    /** Drops the cookies put away as account [uid]'s. */
    fun forget(uid: String)
}

/**
 * The forum's cookies, kept between runs so that a restart keeps the session (#4); and apart from them the other saved
 * accounts' ([AccountCookieJars]), in the same file and format, each account's under its own key.
 *
 * Each cookie is saved field by field, with its expiry as a time. The library store this replaces saved
 * `java.net.HttpCookie` through Gson reflection, which Android's hidden-API rules break: only `httpOnly` and
 * `whenCreated` were saved, so no cookie survived a restart and every start logged in again with the saved password.
 *
 * Without [prefs], when the encrypted file can't be opened, the cookies last until the app stops.
 */
class PersistentCookieStore(
    private val prefs: SharedPreferences?,
    private val now: () -> Long = System::currentTimeMillis,
) : CookieStore, AccountCookieJars {

    /** A cookie, the address that set it, and when it expires: a time in milliseconds, or [SESSION]. */
    private class Entry(val uri: URI, val cookie: HttpCookie, val expiresAt: Long)

    private val entries = mutableListOf<Entry>()

    /** What would be saved under each key, while there is no file. */
    private val memory = HashMap<String, String>()

    init {
        load()
    }

    @Synchronized
    override fun add(uri: URI?, cookie: HttpCookie) {
        entries.removeAll { it.cookie == cookie }
        // A max-age of 0 is the server deleting the cookie.
        if (cookie.maxAge != 0L) {
            val expiresAt = if (cookie.maxAge < 0) SESSION else now() + cookie.maxAge * 1000
            entries += Entry(origin(uri, cookie), cookie, expiresAt)
        }
        save()
    }

    @Synchronized
    override fun get(uri: URI): List<HttpCookie> {
        val host = uri.host ?: return emptyList()
        return live().filter { domainMatches(it.cookie.domain, host) }.map { it.cookie }
    }

    @Synchronized
    override fun getCookies(): List<HttpCookie> = live().map { it.cookie }

    @Synchronized
    override fun getURIs(): List<URI> = live().map { it.uri }.distinct()

    @Synchronized
    override fun remove(uri: URI?, cookie: HttpCookie): Boolean {
        val removed = entries.removeAll { it.cookie == cookie }
        if (removed) save()
        return removed
    }

    @Synchronized
    override fun removeAll(): Boolean {
        val removed = entries.isNotEmpty()
        entries.clear()
        save()
        return removed
    }

    @Synchronized
    override fun putAwayCookies(uid: String): List<HttpCookie> = read(jarKey(uid))?.let(::parse).orEmpty().map { it.cookie }

    @Synchronized
    override fun putAway(uid: String) {
        val jar = format(live())
        entries.clear()
        // In one write, so the cookies are never in both places, or in neither.
        write(jarKey(uid) to jar, KEY to format(entries))
    }

    @Synchronized
    override fun takeOut(uid: String) {
        val saved = read(jarKey(uid))?.let(::parse).orEmpty()
        entries.clear()
        entries += saved
        write(jarKey(uid) to null, KEY to format(entries))
    }

    @Synchronized
    override fun forget(uid: String) = write(jarKey(uid), null)

    /** The cookies that haven't expired; expired ones are dropped. */
    private fun live(): List<Entry> {
        val time = now()
        if (entries.removeAll { it.expiresAt != SESSION && it.expiresAt <= time }) save()
        return entries
    }

    private fun save() = write(KEY, format(entries))

    private fun load() {
        entries += read(KEY)?.let(::parse).orEmpty()
    }

    private fun read(key: String): String? = if (prefs != null) prefs.getString(key, null) else memory[key]

    /** Saves each value under its key, or with null removes the key, in one edit. */
    private fun write(vararg values: Pair<String, String?>) {
        if (prefs != null) {
            prefs.edit { for ((key, value) in values) if (value == null) remove(key) else putString(key, value) }
        } else {
            for ((key, value) in values) if (value == null) memory.remove(key) else memory[key] = value
        }
    }

    private fun write(key: String, value: String?) = write(key to value)

    private fun format(entries: List<Entry>): String {
        val saved = JSONArray()
        for (entry in entries) {
            val cookie = entry.cookie
            saved.put(
                JSONObject()
                    .put("uri", entry.uri.toString())
                    .put("name", cookie.name)
                    .put("value", cookie.value)
                    .put("domain", cookie.domain)
                    .put("path", cookie.path)
                    .put("secure", cookie.secure)
                    .put("httpOnly", cookie.isHttpOnly)
                    .put("version", cookie.version)
                    .put("expiresAt", entry.expiresAt),
            )
        }
        return saved.toString()
    }

    /** The cookies in [saved] that haven't expired; none if it can't be read. */
    private fun parse(saved: String): List<Entry> {
        val parsed = mutableListOf<Entry>()
        try {
            val array = JSONArray(saved)
            val time = now()
            for (i in 0 until array.length()) {
                val json = array.getJSONObject(i)
                val expiresAt = json.getLong("expiresAt")
                if (expiresAt != SESSION && expiresAt <= time) continue
                val cookie = HttpCookie(json.getString("name"), json.getString("value")).apply {
                    domain = json.optString("domain").ifEmpty { null }
                    path = json.optString("path").ifEmpty { null }
                    secure = json.getBoolean("secure")
                    isHttpOnly = json.getBoolean("httpOnly")
                    version = json.getInt("version")
                    // Under a second left is still a second: a max-age of 0 would be the cookie deleted.
                    maxAge = if (expiresAt == SESSION) -1 else ((expiresAt - time) / 1000).coerceAtLeast(1)
                }
                parsed += Entry(URI(json.getString("uri")), cookie, expiresAt)
            }
        } catch (e: Exception) {
            Logger.e(e)
            return emptyList()
        }
        return parsed
    }

    companion object {
        private const val KEY = "cookies"
        private const val SESSION = -1L
        private const val FILE = "encrypted_cookies"

        /** The store this replaces; what it saved can't be read back (see above). */
        private const val OLD_FILE = "cookie"

        /** Where account [uid]'s cookies are put away. */
        private fun jarKey(uid: String) = "account.$uid"

        /** The app's cookie store, saved in an encrypted file whose key stays in the Android Keystore. */
        @JvmStatic
        fun open(context: Context): PersistentCookieStore {
            context.deleteSharedPreferences(OLD_FILE)
            val prefs = try {
                EncryptedSharedPreferences.create(
                    FILE,
                    MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
                    context,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            } catch (e: Exception) {
                Logger.e(e.javaClass.name + " : " + e.message + ", cookies are kept in memory only")
                null
            }
            return PersistentCookieStore(prefs)
        }

        /** Where a cookie came from: the address that set it, or its domain. */
        private fun origin(uri: URI?, cookie: HttpCookie): URI =
            uri?.let { URI(it.scheme ?: "https", it.host, null, null) }
                ?: URI("https", cookie.domain.orEmpty().removePrefix("."), null, null)

        /** RFC 6265: the host is the cookie's domain or one of its subdomains. */
        private fun domainMatches(domain: String?, host: String): Boolean {
            val d = domain?.removePrefix(".")?.lowercase() ?: return false
            val h = host.lowercase()
            return h == d || h.endsWith(".$d")
        }
    }
}
