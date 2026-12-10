package com.lichader.hipdanext.glide

import java.util.concurrent.ConcurrentHashMap

class AvatarModel
/**
 * With [defaultWhenMissing] false, a user without an avatar fails the load instead of getting the default
 * picture, so the screen can draw its own in its place.
 */
constructor(url: String, defaultWhenMissing: Boolean) {

    val url: String
    val isDefaultWhenMissing: Boolean = defaultWhenMissing

    constructor(url: String) : this(url, true)

    init {
        val cacheKey = AVATAR_CACHE_KEYS[url]
        this.url = if (cacheKey != null) "$url?$cacheKey" else url
    }

    // The two kinds of request get different results for a missing avatar, so Glide's caches keep them apart.
    override fun toString(): String {
        return if (isDefaultWhenMissing) url else "$url#no-default"
    }

    override fun hashCode(): Int {
        return 31 * url.hashCode() + (if (isDefaultWhenMissing) 1 else 0)
    }

    override fun equals(other: Any?): Boolean {
        if (other is AvatarModel) {
            return url == other.url && isDefaultWhenMissing == other.isDefaultWhenMissing
        }
        return false
    }

    companion object {
        // Read where a screen asks for an avatar, written where a cache is cleared.
        private val AVATAR_CACHE_KEYS: MutableMap<String, String> = ConcurrentHashMap()

        internal fun markClearCache(url: String) {
            AVATAR_CACHE_KEYS[url] = System.currentTimeMillis().toString()
        }
    }
}
