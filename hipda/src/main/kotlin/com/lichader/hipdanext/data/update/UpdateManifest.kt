package com.lichader.hipdanext.data.update

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** One line of an update's notes, and the build (versionCode) it came with. */
data class UpdateNote(val versionCode: Int, val text: String)

/**
 * A channel's update.json, written by scripts/update-manifest.py (docs/update-channels.md): the newest build on the
 * channel and its APK, a file in the same release.
 */
data class UpdateManifest(
    val channel: String,
    val version: String,
    val versionCode: Int,
    val commit: String,
    val date: String,
    val apk: String,
    val size: Long,
    val sha256: String,
    val notes: List<UpdateNote>,
) {
    /** The notes that came after [installedVersionCode], the ones the installed build doesn't have yet. */
    fun notesAfter(installedVersionCode: Int): List<UpdateNote> = notes.filter { it.versionCode > installedVersionCode }

    companion object {
        private val APK_NAME = Regex("[A-Za-z0-9._-]+\\.apk")
        private val SHA256 = Regex("[0-9a-f]{64}")

        /** Parses update.json. Throws [IllegalArgumentException] if it is malformed or misses a field. */
        @JvmStatic
        fun parse(json: String): UpdateManifest {
            val root = try {
                JsonParser.parseString(json).asJsonObject
            } catch (e: Exception) {
                throw IllegalArgumentException("update.json isn't a JSON object", e)
            }
            val manifest = UpdateManifest(
                channel = root.string("channel"),
                version = root.string("version"),
                versionCode = root.number("versionCode").toInt(),
                commit = root.string("commit"),
                date = root.string("date"),
                apk = root.string("apk"),
                size = root.number("size"),
                sha256 = root.string("sha256"),
                notes = (root.get("notes")?.takeIf { it.isJsonArray }?.asJsonArray ?: throw missing("notes")).map { element ->
                    if (!element.isJsonObject) throw IllegalArgumentException("a note isn't an object")
                    val note = element.asJsonObject
                    UpdateNote(note.number("versionCode").toInt(), note.string("text"))
                },
            )
            require(manifest.versionCode > 0) { "versionCode must be positive" }
            require(manifest.size > 0) { "size must be positive" }
            require(APK_NAME.matches(manifest.apk)) { "apk must be a file name ending in .apk, not '${manifest.apk}'" }
            require(SHA256.matches(manifest.sha256)) { "sha256 must be 64 lowercase hex digits" }
            return manifest
        }

        private fun JsonObject.string(name: String): String {
            val value = get(name)
            if (value == null || !value.isJsonPrimitive || !value.asJsonPrimitive.isString || value.asString.isBlank())
                throw missing(name)
            return value.asString
        }

        private fun JsonObject.number(name: String): Long {
            val value = get(name)
            if (value == null || !value.isJsonPrimitive || !value.asJsonPrimitive.isNumber) throw missing(name)
            return value.asLong
        }

        private fun missing(name: String) = IllegalArgumentException("update.json has no valid '$name'")
    }
}
