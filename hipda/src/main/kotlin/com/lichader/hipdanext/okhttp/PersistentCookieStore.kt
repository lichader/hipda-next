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
 * The forum's cookies, kept between runs so that a restart keeps the session (#4).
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
) : CookieStore {

    /** A cookie, the address that set it, and when it expires: a time in milliseconds, or [SESSION]. */
    private class Entry(val uri: URI, val cookie: HttpCookie, val expiresAt: Long)

    private val entries = mutableListOf<Entry>()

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

    /** The cookies that haven't expired; expired ones are dropped. */
    private fun live(): List<Entry> {
        val time = now()
        if (entries.removeAll { it.expiresAt != SESSION && it.expiresAt <= time }) save()
        return entries
    }

    private fun save() {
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
        prefs?.edit { putString(KEY, saved.toString()) }
    }

    private fun load() {
        val saved = prefs?.getString(KEY, null) ?: return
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
                    maxAge = if (expiresAt == SESSION) -1 else (expiresAt - time) / 1000
                }
                entries += Entry(URI(json.getString("uri")), cookie, expiresAt)
            }
        } catch (e: Exception) {
            Logger.e(e)
            entries.clear()
        }
    }

    companion object {
        private const val KEY = "cookies"
        private const val SESSION = -1L
        private const val FILE = "encrypted_cookies"

        /** The store this replaces; what it saved can't be read back (see above). */
        private const val OLD_FILE = "cookie"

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
