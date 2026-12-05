package com.lichader.hipdanext.cache

import com.lichader.hipdanext.utils.Utils

object SignatureContainer {

    private val SIGS = LRUCache<String?, String?>(128)

    @JvmStatic
    fun putSignature(uid: String?, signature: String?) {
        SIGS.put(uid, signature)
    }

    @JvmStatic
    fun getSignature(uid: String?): String {
        return Utils.nullToText(SIGS.get(uid))
    }
}
