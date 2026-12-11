package com.lichader.hipdanext.cache

import androidx.collection.LruCache

object SignatureContainer {

    // The cache takes no nulls: a missing uid is kept under "", and a missing signature is not kept, as it reads "".
    private val SIGS = LruCache<String, String>(128)

    fun putSignature(uid: String?, signature: String?) {
        if (signature == null) SIGS.remove(uid.orEmpty()) else SIGS.put(uid.orEmpty(), signature)
    }

    fun getSignature(uid: String?): String = SIGS[uid.orEmpty()].orEmpty()
}
