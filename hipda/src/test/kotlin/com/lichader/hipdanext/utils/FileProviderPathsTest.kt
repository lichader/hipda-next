package com.lichader.hipdanext.utils

import android.content.Context
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * TD-04: the file provider hands out addresses only for shared copies and saved images. Files are
 * placed under the roots FileProvider itself resolves; on a device these are the directories the app
 * writes to (external cache and public Pictures), while Robolectric lays them out separately.
 */
@RunWith(AndroidJUnit4::class)
class FileProviderPathsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val authority = BuildConfig.APPLICATION_ID + ".provider"

    @Suppress("DEPRECATION")
    private val externalRoot = Environment.getExternalStorageDirectory()
    private val externalCache = ContextCompat.getExternalCacheDirs(context)[0]

    private fun uri(file: File) = FileProvider.getUriForFile(context, authority, file)

    @Before
    fun forgetRootsFromEarlierTests() {
        // FileProvider caches the roots it resolved in a static map, which outlives Robolectric's
        // per-test directories.
        (FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.get(null) as MutableMap<*, *>).clear()
    }

    @Test
    fun aSharedCopyCanBeGranted() {
        assertEquals("/shared_images/Hi_Share_1.jpg", uri(File(externalCache, "share/Hi_Share_1.jpg")).path)
    }

    @Test
    fun anImageSavedToPicturesCanBeGranted() {
        assertEquals("/saved_images/Hi_IMG_1.jpg", uri(File(externalRoot, "Pictures/HiPDA/Hi_IMG_1.jpg")).path)
    }

    @Test
    fun nothingElseOnExternalStorageCanBeGranted() {
        for (file in listOf(
            File(externalRoot, "Download/private.pdf"),
            File(externalRoot, "Pictures/other.jpg"),
            File(externalCache, "image_manager_disk_cache/a.0"),
            File(externalCache, "share/../a.jpg"),
        )) {
            assertThrows(file.path, IllegalArgumentException::class.java) { uri(file) }
        }
    }
}
