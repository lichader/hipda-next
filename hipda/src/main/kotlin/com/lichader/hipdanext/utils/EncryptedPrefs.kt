package com.lichader.hipdanext.utils

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys

/**
 * Opens the encrypted preferences file [name], whose key stays in the Android Keystore: keys encrypted with AES-256
 * SIV, values with AES-256 GCM. Throws if the file can't be opened, as when the keystore has no usable key.
 */
internal fun openEncryptedPrefs(context: Context, name: String): SharedPreferences =
    EncryptedSharedPreferences.create(
        name,
        MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
        context,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
