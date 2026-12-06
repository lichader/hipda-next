package com.lichader.hipdanext.bean

/**
 * A saved account, for switching accounts. It holds no password or security answer (#4): Gson ignores the ones
 * that older versions saved, and saving the accounts again leaves them out.
 *
 * Gson stores it by its field names (`username`, `uid`, `secQuestion`, `lastLogin`) and makes it without calling the
 * constructor, so a field the saved JSON lacks is null: every field is nullable.
 */
class Profile(
    val username: String?,
    val uid: String?,
    val secQuestion: String?,
) {

    private var lastLogin: Long = System.currentTimeMillis()

    fun updateLastLoginTime() {
        lastLogin = System.currentTimeMillis()
    }
}
