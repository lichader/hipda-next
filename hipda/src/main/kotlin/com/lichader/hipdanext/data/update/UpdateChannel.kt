package com.lichader.hipdanext.data.update

import com.lichader.hipdanext.BuildConfig

private const val RELEASES = "https://github.com/lichader/hipda-next/releases"

/**
 * The app's update channels (docs/update-channels.md). Each channel's GitHub release carries an update.json, read
 * from a fixed address that GitHub redirects to the right release. The addresses live here and nowhere else, so a
 * mirror can be added later.
 */
enum class UpdateChannel(val key: String, val label: String, val manifestUrl: String) {
    RELEASE("release", "正式版", "$RELEASES/latest/download/update.json"),
    ALPHA("alpha", "测试版", "$RELEASES/download/alpha/update.json");

    /** The address of [apk], a file in the same release as update.json. */
    fun apkUrl(apk: String): String = manifestUrl.substringBeforeLast('/') + "/" + apk

    companion object {
        /** The channel stored as [key], or, if there is none, the channel this build came from. */
        @JvmStatic
        fun fromKey(key: String?): UpdateChannel = entries.firstOrNull { it.key == key } ?: forBuild()

        /** Alpha builds follow the alpha channel; releases and local builds follow releases. */
        @JvmStatic
        fun forBuild(buildChannel: String = BuildConfig.CHANNEL): UpdateChannel =
            if (buildChannel == "alpha") ALPHA else RELEASE
    }
}
