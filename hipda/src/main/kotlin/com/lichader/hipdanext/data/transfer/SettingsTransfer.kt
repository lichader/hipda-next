package com.lichader.hipdanext.data.transfer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.blacklist.BlockedKeywords
import com.lichader.hipdanext.data.fonts.FontLibrary
import com.lichader.hipdanext.data.fonts.LibraryFont
import com.lichader.hipdanext.service.NotiWorker
import com.lichader.hipdanext.ui.main.readAppearance
import com.lichader.hipdanext.ui.main.saveAppearance
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** A settings file read from the phone: its name without `.json`, and what it holds. */
data class ImportedFile(val name: String, val settings: SettingsFile)

/**
 * 导出与导入设置: the settings of [SettingsFile] as a file to take to another phone, and that file read back. Nothing
 * here asks the forum.
 */
interface SettingsTransfer {

    /** This phone's settings, as a file would carry them. */
    fun current(): SettingsFile

    /** Writes [current] into a file in the app's cache, to share; returns the file. */
    suspend fun export(): File

    /** Reads the file at [uri]; throws [InvalidSettingsFileException] if it isn't a settings file. */
    suspend fun read(uri: Uri): ImportedFile

    /**
     * Saves [file]'s settings and applies them where the app can at once. The keywords go to the account now current,
     * or, with none, to the next one that logs in ([BlockedKeywords.adoptPending]). Returns the 字体库 font the file
     * chose if it isn't on the phone: it is chosen once [downloadFont] has it.
     */
    fun apply(file: SettingsFile): LibraryFont?

    /** Downloads [font] and chooses it; throws as [FontLibrary.download] does. */
    suspend fun downloadFont(font: LibraryFont)

    /** Whether a 字体库 font is on the phone, by its file name. */
    fun hasFont(file: String): Boolean
}

@Singleton
class DefaultSettingsTransfer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: HiSettingsHelper,
    private val keywords: BlockedKeywords,
    private val fonts: FontLibrary,
) : SettingsTransfer {

    /** The time now, for the file's name and date. */
    internal var now: () -> Long = System::currentTimeMillis

    override fun current(): SettingsFile {
        val appearance = readAppearance(settings)
        return SettingsFile(
            forums = settings.forums.toList(),
            tail = TailSettings(settings.isAddTail, settings.tailText, settings.tailUrl),
            appearance = AppearanceSettings(
                themeMode = appearance.themeMode,
                black = appearance.black,
                wallpaperColors = appearance.wallpaperColors,
                textSize = appearance.fontScale,
                // A font the user imported is a file on this phone only; a library font downloads again.
                font = appearance.font.takeIf { font -> font.isEmpty() || fonts.catalogue.any { it.file == font } },
            ),
            notifications = NotificationSettings(
                on = settings.isNotiTaskEnabled,
                silent = settings.getBooleanValue(HiSettingsHelper.PERF_NOTI_SILENT_MODE, false),
                silentBegin = settings.silentBegin,
                silentEnd = settings.silentEnd,
            ),
            keywords = keywords.keywords().map { it.word },
        )
    }

    override suspend fun export(): File {
        val file = current()
        val date = Date(now())
        val text = SettingsFileFormat.write(file, SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.ROOT).format(date))
        return withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, EXPORT_DIR)
            // Only the newest file stays.
            dir.listFiles()?.forEach { it.delete() }
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("can't make $dir")
            File(dir, "HiPDA Next 设置 ${SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(date)}.json")
                .also { it.writeText(text) }
        }
    }

    override suspend fun read(uri: Uri): ImportedFile = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val bytes = try {
            resolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > SettingsFileFormat.MAX_BYTES) throw InvalidSettingsFileException("too large")
                }
                out.toByteArray()
            } ?: throw InvalidSettingsFileException("can't open $uri")
        } catch (e: IOException) {
            throw InvalidSettingsFileException("can't read $uri", e)
        } catch (e: SecurityException) {
            throw InvalidSettingsFileException("can't read $uri", e)
        }
        val name = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (e: RuntimeException) {
            null
        } ?: uri.lastPathSegment.orEmpty()
        ImportedFile(name.removeSuffix(".json"), SettingsFileFormat.read(String(bytes, Charsets.UTF_8)))
    }

    override fun apply(file: SettingsFile): LibraryFont? {
        file.forums?.let { settings.forums = it }
        file.tail?.let {
            settings.tailText = it.text
            settings.tailUrl = it.url
            settings.isAddTail = it.on
        }
        var download: LibraryFont? = null
        file.appearance?.let {
            val old = readAppearance(settings)
            val font = when {
                it.font == null -> old.font
                it.font.isEmpty() || hasFont(it.font) -> it.font
                else -> {
                    download = fonts.catalogue.firstOrNull { font -> font.file == it.font }
                    old.font
                }
            }
            val new = old.copy(
                themeMode = it.themeMode,
                black = it.black,
                wallpaperColors = it.wallpaperColors,
                fontScale = it.textSize,
                font = font,
            )
            saveAppearance(settings, old, new)
        }
        file.notifications?.let {
            settings.setBooleanValue(HiSettingsHelper.PERF_NOTI_SILENT_MODE, it.silent)
            settings.setStringValue(HiSettingsHelper.PERF_NOTI_SILENT_BEGIN, it.silentBegin)
            settings.setStringValue(HiSettingsHelper.PERF_NOTI_SILENT_END, it.silentEnd)
            settings.isNotiTaskEnabled = it.on
            NotiWorker.scheduleOrCancelWork(context, settings)
        }
        // Each is added at the front: the oldest first keeps the file's order.
        file.keywords?.asReversed()?.forEach { keywords.add(it) }
        return download
    }

    override suspend fun downloadFont(font: LibraryFont) {
        val downloaded = fonts.download(font)
        settings.font = downloaded.name
    }

    override fun hasFont(file: String): Boolean = fonts.installed().any { it.name == file }

    companion object {
        /** The exported file's directory in the cache, which the app's FileProvider shares. */
        const val EXPORT_DIR = "settings-export"
    }
}
