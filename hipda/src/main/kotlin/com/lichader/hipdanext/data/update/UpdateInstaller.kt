package com.lichader.hipdanext.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.lichader.hipdanext.service.UpdateInstallReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Checks a downloaded update and hands it to Android's PackageInstaller (docs/update-channels.md). Android asks the
 * user to confirm the install; [UpdateInstallReceiver] shows that confirmation and any failure.
 */
@Singleton
class UpdateInstaller @Inject constructor(@ApplicationContext private val context: Context) {

    /** Whether the user lets HiPDA Next install apps. Before Android 8 there is no such setting for one app. */
    fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Checks that [apk] is [manifest]'s build of this app, signed with the installed app's key. */
    suspend fun verify(apk: File, manifest: UpdateManifest) = withContext(Dispatchers.IO) {
        val packageManager = context.packageManager
        val archive = packageManager.getPackageArchiveInfo(apk.path, SIGNER_FLAGS)
            ?: throw mismatch("not an APK")
        if (archive.packageName != context.packageName) throw mismatch("package ${archive.packageName}")
        val versionCode = PackageInfoCompat.getLongVersionCode(archive)
        if (versionCode != manifest.versionCode.toLong()) throw mismatch("versionCode $versionCode, not ${manifest.versionCode}")
        val signers = archive.signers()
        if (signers.isEmpty() || signers != packageManager.getPackageInfo(context.packageName, SIGNER_FLAGS).signers()) {
            throw UpdateInstallException(UpdateInstallException.Reason.SIGNER, "signed with another key")
        }
    }

    /** Hands [apk] to Android's installer, which then asks the user to confirm, and deletes it. */
    suspend fun install(apk: File) = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        // An earlier install the user never confirmed would otherwise linger.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(apk.length())
        try {
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                apk.inputStream().use { input ->
                    session.openWrite("base.apk", 0, apk.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                session.commit(UpdateInstallReceiver.statusReceiver(context, sessionId))
            }
        } catch (e: IOException) {
            throw UpdateInstallException(UpdateInstallException.Reason.INSTALLER, e.message.orEmpty(), e)
        } finally {
            apk.delete()
        }
    }

    private fun mismatch(message: String) = UpdateInstallException(UpdateInstallException.Reason.MISMATCH, message)

    private companion object {
        @Suppress("DEPRECATION")
        val SIGNER_FLAGS =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

        fun PackageInfo.signers(): Set<Signature> {
            val signers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) signingInfo?.apkContentsSigners else null
            @Suppress("DEPRECATION")
            return (signers ?: signatures).orEmpty().toSet()
        }
    }
}
