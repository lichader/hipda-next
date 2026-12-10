package com.lichader.hipdanext.utils

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.View
import androidx.fragment.app.FragmentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.R
import com.lichader.hipdanext.cache.ImageContainer
import com.lichader.hipdanext.cache.ImageInfo
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.io.FileNotFoundException
import kotlin.random.Random

/**
 * TD-06 and TD-38: saving an image writes an exact copy to MediaStore, publishes it only once it is
 * complete, removes it if the copy fails, and does the copying off the main thread.
 */
@RunWith(AndroidJUnit4::class)
class SaveImageTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** MediaStore as far as a save uses it: rows with their values, and a file per row. */
    class FakeMediaStore : ContentProvider() {
        val rows = mutableMapOf<Long, ContentValues>()
        val pendingAtInsert = mutableListOf<Int?>()
        val files = mutableMapOf<Long, File>()
        var failWrites = false
        var writerThread: Thread? = null

        override fun onCreate() = true

        override fun insert(uri: Uri, values: ContentValues?): Uri {
            val id = rows.size + 1L
            rows[id] = ContentValues(values)
            pendingAtInsert += values?.getAsInteger(MediaStore.MediaColumns.IS_PENDING)
            return ContentUris.withAppendedId(uri, id)
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            writerThread = Thread.currentThread()
            if (failWrites) throw FileNotFoundException("storage full")
            val file = File.createTempFile("media", null).also { files[ContentUris.parseId(uri)] = it }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int {
            rows[ContentUris.parseId(uri)]!!.putAll(values)
            return 1
        }

        override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int =
            if (rows.remove(ContentUris.parseId(uri)) != null) 1 else 0

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? = null

        override fun getType(uri: Uri): String? = null
    }

    private val media = Robolectric.setupContentProvider(FakeMediaStore::class.java, MediaStore.AUTHORITY)

    private val activity = Robolectric.buildActivity(FragmentActivity::class.java)
        .also { it.get().setTheme(R.style.Theme_HiPda_Compose) }
        .setup().get()

    private val view: View = activity.findViewById(android.R.id.content)

    /** Saves a downloaded image with [bytes] and waits until the save and its message are done. */
    private fun save(bytes: ByteArray) {
        val source = folder.newFile().apply { writeBytes(bytes) }
        val url = "https://img.invalid/${source.name}.jpg"
        ImageContainer.getImageInfo(url).apply {
            setPath(source.absolutePath)
            setMime("image/jpeg")
            setStatus(ImageInfo.SUCCESS)
        }
        UIUtils.saveImage(activity, view, url, null)
        UIUtils.SAVE_EXECUTOR.submit {}.get()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun theSavedImageIsAnExactCopy() {
        // Empty, short, one and several copy buffers, and sizes that aren't multiples of 1 KB.
        for (size in listOf(0, 1, 1024, 1500, 8192, 8193, 100_000)) {
            val bytes = Random(size).nextBytes(size)
            save(bytes)
            assertArrayEquals("size $size", bytes, media.files.getValue(media.rows.keys.max()).readBytes())
        }
    }

    @Test
    fun theImageIsPendingUntilItIsCompletelyWritten() {
        save(Random(1).nextBytes(5000))

        assertEquals(listOf<Int?>(1), media.pendingAtInsert)
        assertEquals(0, media.rows.values.single().getAsInteger(MediaStore.MediaColumns.IS_PENDING))
    }

    @Test
    fun aFailedSaveLeavesNoRow() {
        media.failWrites = true
        save(Random(2).nextBytes(5000))

        assertTrue(media.rows.isEmpty())
    }

    @Test
    fun theCopyRunsOffTheMainThread() {
        save(Random(3).nextBytes(10))

        assertTrue(media.writerThread != Looper.getMainLooper().thread)
    }
}
