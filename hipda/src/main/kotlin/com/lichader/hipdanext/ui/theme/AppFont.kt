package com.lichader.hipdanext.ui.theme

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import android.widget.TextView
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.preference.PreferenceManager
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.Utils
import io.github.inflationx.viewpump.Interceptor
import io.github.inflationx.viewpump.ViewPump
import io.github.inflationx.viewpump.ViewPumpContextWrapper
import java.io.File

/**
 * 自定义字体: a font file the user imported, in place of the system's font in all the app's text, Compose and View
 * alike. A screen takes the font chosen when it is made, and is made again when it shows after the choice changed
 * ([TextScale.wrap]). A font file that is gone or isn't a font leaves the system's font.
 */
object AppFont {

    /** The setting in [prefs]: the chosen font's file name in the fonts directory, or empty for the system's font. */
    internal fun chosen(prefs: SharedPreferences): String = prefs.getString(HiSettingsHelper.PERF_FONT, "").orEmpty()

    /** The fonts chosen before the one now, most recent first: file names in the fonts directory. */
    internal fun recent(prefs: SharedPreferences): List<String> =
        prefs.getString(HiSettingsHelper.PERF_RECENT_FONTS, "").orEmpty().split('\n').filter { it.isNotEmpty() }

    /** The chosen font, or null for the system's. */
    @JvmStatic
    fun typeface(context: Context): Typeface? = loaded(context)?.typeface

    /** The chosen font for Compose text, or null for the system's. */
    fun family(context: Context): FontFamily? = loaded(context)?.family

    private fun loaded(context: Context): Loaded? {
        val name = chosen(PreferenceManager.getDefaultSharedPreferences(context))
        return if (name.isEmpty()) null else loaded(File(Utils.getFontsDir(), name))
    }

    /** The font in [file], or null if the file is gone or isn't a font. */
    fun load(file: File): Typeface? = loaded(file).typeface

    /** The font in [file] for Compose text, or null if the file is gone or isn't a font. */
    fun family(file: File): FontFamily? = loaded(file).family

    private class Loaded(val modified: Long, val typeface: Typeface?) {
        val family: FontFamily? = typeface?.let { FontFamily(LoadedFont(it)) }
    }

    // Each font file is read once, and again only once it changed.
    private val cache = HashMap<String, Loaded>()

    @Synchronized
    private fun loaded(file: File): Loaded {
        val modified = file.lastModified()
        cache[file.path]?.takeIf { it.modified == modified }?.let { return it }
        val typeface = try {
            // A file that is there but no font reads as the system's default font.
            if (file.isFile) Typeface.createFromFile(file).takeIf { it != Typeface.DEFAULT } else null
        } catch (e: RuntimeException) {
            Logger.e(e)
            null
        }
        return Loaded(modified, typeface).also { cache[file.path] = it }
    }

    /**
     * A font already read, which Compose draws in the weights and slant a style asks for: it makes text bold or
     * italic itself where the font has no such face.
     */
    private class LoadedFont(val typeface: Typeface) : AndroidFont(FontLoadingStrategy.Blocking, Loader, FontVariation.Settings()) {
        override val weight = FontWeight.Normal
        override val style = FontStyle.Normal

        private object Loader : TypefaceLoader {
            override fun loadBlocking(context: Context, font: AndroidFont) = (font as LoadedFont).typeface

            override suspend fun awaitLoad(context: Context, font: AndroidFont) = loadBlocking(context, font)
        }
    }

    /**
     * For a screen's `attachBaseContext`: [base] with the chosen font in the text of every View inflated from it,
     * such as the dialogs still drawn with Views, keeping their bold and italic; or [base] itself without one.
     */
    internal fun wrap(base: Context): Context {
        val typeface = typeface(base) ?: return base
        val viewPump = ViewPump.builder()
            .addInterceptor(
                Interceptor { chain ->
                    chain.proceed(chain.request()).also { result ->
                        (result.view as? TextView)?.let { it.setTypeface(typeface, it.typeface?.style ?: Typeface.NORMAL) }
                    }
                },
            )
            .build()
        return ViewPumpContextWrapper.wrap(base, viewPump)
    }
}
