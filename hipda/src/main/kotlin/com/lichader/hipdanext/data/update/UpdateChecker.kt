package com.lichader.hipdanext.data.update

import com.lichader.hipdanext.BuildConfig
import com.lichader.hipdanext.data.download.GitHubHttp
import com.lichader.hipdanext.data.download.await
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** What a check found on a channel. */
sealed interface UpdateCheck {
    val channel: UpdateChannel

    /** A newer build than the installed one. [notes] are those the installed build doesn't have. */
    data class Available(override val channel: UpdateChannel, val manifest: UpdateManifest, val notes: List<UpdateNote>) :
        UpdateCheck

    /** The channel's newest build is the installed one, or older. */
    data class UpToDate(override val channel: UpdateChannel, val manifest: UpdateManifest) : UpdateCheck

    /** No answer this time; a later check may get one. */
    data class Unavailable(override val channel: UpdateChannel, val reason: Reason, val detail: String = "") : UpdateCheck

    enum class Reason {
        /** Debug builds are signed with another key, so no update could install over them. */
        DEBUG_BUILD,

        /** GitHub couldn't be reached, or answered with an error. */
        NETWORK,

        /** The channel has no update.json, for example while the alpha build is being replaced. */
        NOT_FOUND,

        /** update.json is malformed or belongs to another channel. */
        INVALID,
    }
}

/**
 * Checks a channel's update.json against the installed build (docs/update-channels.md). An update exists when the
 * channel's versionCode, the build number, is higher than the installed one; the same rule works for both channels.
 */
@Singleton
class UpdateChecker internal constructor(
    client: OkHttpClient,
    private val installedVersionCode: Int,
    private val enabled: Boolean,
    private val manifestUrl: (UpdateChannel) -> String,
) {

    @Inject
    constructor() : this(GitHubHttp.client, BuildConfig.VERSION_CODE, !BuildConfig.DEBUG, { it.manifestUrl })

    // GitHub, not the forum: no cookies, and no HTTP cache, so each check sees the current update.json.
    private val client = client.newBuilder().cookieJar(CookieJar.NO_COOKIES).cache(null).build()

    suspend fun check(channel: UpdateChannel): UpdateCheck {
        if (!enabled) return UpdateCheck.Unavailable(channel, UpdateCheck.Reason.DEBUG_BUILD)
        val request = Request.Builder().url(manifestUrl(channel)).header("Cache-Control", "no-cache").build()
        val body = try {
            // Cancelling, as when the screen closes, cancels the request too.
            client.newCall(request).await { response ->
                when {
                    response.code == 404 -> null
                    !response.isSuccessful -> throw IOException("HTTP ${response.code}")
                    else -> response.body!!.string()
                }
            }
        } catch (e: IOException) {
            return UpdateCheck.Unavailable(channel, UpdateCheck.Reason.NETWORK, e.message.orEmpty())
        } ?: return UpdateCheck.Unavailable(channel, UpdateCheck.Reason.NOT_FOUND)

        val manifest = try {
            UpdateManifest.parse(body)
        } catch (e: IllegalArgumentException) {
            return UpdateCheck.Unavailable(channel, UpdateCheck.Reason.INVALID, e.message.orEmpty())
        }
        if (manifest.channel != channel.key) {
            return UpdateCheck.Unavailable(channel, UpdateCheck.Reason.INVALID, "update.json is for ${manifest.channel}")
        }
        return if (manifest.versionCode > installedVersionCode) {
            UpdateCheck.Available(channel, manifest, manifest.notesAfter(installedVersionCode))
        } else {
            UpdateCheck.UpToDate(channel, manifest)
        }
    }
}
