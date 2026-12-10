package com.lichader.hipdanext.forum.http

import okhttp3.MediaType
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** The forum's charset, and the charset of each response, which may differ, such as a UTF-8 error page in front of it. */
internal object ForumCharsets {

    /** The forum's own charset: it takes form values and search terms only in it. */
    val FORUM: Charset = Charset.forName("GBK")

    /** GBK's superset, for a page that says nothing and isn't UTF-8. */
    private val GB18030: Charset = Charset.forName("GB18030")

    /** How far into a page its own declaration is looked for. */
    private const val HEAD_BYTES = 2048

    /** `<meta charset=…>`, `<meta http-equiv="Content-Type" content="…; charset=…">` or `<?xml … encoding="…"?>`. */
    private val DECLARED = Regex(
        """<meta\b[^>]*?charset\s*=\s*["']?\s*([\w.:-]+)|<\?xml\b[^>]*?encoding\s*=\s*["']([\w.:-]+)""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * The charset of a response with [contentType] and [bytes]: the one its `Content-Type` names, else the one the page
     * declares, else UTF-8 if the bytes are valid UTF-8, else GB18030.
     */
    fun of(contentType: MediaType?, bytes: ByteArray): Charset =
        contentType?.charset() ?: declared(bytes) ?: if (isUtf8(bytes)) Charsets.UTF_8 else GB18030

    private fun declared(bytes: ByteArray): Charset? {
        val head = String(bytes, 0, minOf(bytes.size, HEAD_BYTES), Charsets.ISO_8859_1)
        val match = DECLARED.find(head) ?: return null
        val name = match.groupValues[1].ifEmpty { match.groupValues[2] }
        return try {
            Charset.forName(name)
        } catch (e: IllegalArgumentException) {
            // An unknown or malformed name: the bytes decide.
            null
        }
    }

    private fun isUtf8(bytes: ByteArray): Boolean = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
        true
    } catch (e: CharacterCodingException) {
        false
    }
}
