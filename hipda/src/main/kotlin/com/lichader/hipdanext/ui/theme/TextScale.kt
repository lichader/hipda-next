package com.lichader.hipdanext.ui.theme

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import androidx.activity.ComponentActivity
import androidx.core.content.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.preference.PreferenceManager
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.HiSettingsHelper
import kotlin.math.roundToInt

/**
 * The app's one text size, 字体大小: the system's, or a size of its own that takes the place of the system's font
 * scale in every screen, Compose and View alike. Android has no font size per app, so each screen's context carries
 * it ([wrap]), and a screen made with another size is made again when it shows.
 */
object TextScale {

    /** The setting: [FOLLOW_SYSTEM], or a percentage from [MIN_PERCENT] to [MAX_PERCENT]. */
    const val KEY = "PERF_FONT_SCALE"
    const val FOLLOW_SYSTEM = 0
    const val MIN_PERCENT = 90
    const val MAX_PERCENT = 200

    // The text size offsets and the line spacing the app had before, which the setting replaces.
    private const val OLD_POST_ADJ = "PERF_TEXTSIZE_POST_ADJ"
    private const val OLD_TITLE_ADJ = "PERF_TEXTSIZE_TITLE_ADJ"
    private const val OLD_LINE_SPACING = "PERF_POST_LINE_SPACING"

    /** The setting, after carrying over the old text sizes the first time. */
    @JvmStatic
    fun percent(context: Context): Int =
        percent(PreferenceManager.getDefaultSharedPreferences(context), context.resources.getInteger(R.integer.post_text_size))

    /**
     * The setting in [prefs]. The first time, the old text sizes become it: sizes never changed follow the system;
     * a changed post size, or else title size, becomes the same proportion of the base size [baseSize] (17 + 2 is
     * 112%). Both had the same base size.
     */
    internal fun percent(prefs: SharedPreferences, baseSize: Int): Int {
        if (prefs.contains(KEY)) return prefs.getInt(KEY, FOLLOW_SYSTEM)
        val post = prefs.getString(OLD_POST_ADJ, null)?.toIntOrNull() ?: 0
        val title = prefs.getString(OLD_TITLE_ADJ, null)?.toIntOrNull() ?: 0
        val adjust = if (post != 0) post else title
        val percent = if (adjust == 0) {
            FOLLOW_SYSTEM
        } else {
            ((baseSize + adjust) * 100f / baseSize).roundToInt().coerceIn(MIN_PERCENT, MAX_PERCENT)
        }
        prefs.edit {
            putInt(KEY, percent)
            remove(OLD_POST_ADJ)
            remove(OLD_TITLE_ADJ)
            remove(OLD_LINE_SPACING)
        }
        return percent
    }

    @JvmStatic
    fun set(context: Context, percent: Int) {
        PreferenceManager.getDefaultSharedPreferences(context).edit { putInt(KEY, percent) }
    }

    /** The font scale the setting [percent] gives the app's text. */
    fun scale(percent: Int): Float = if (percent == FOLLOW_SYSTEM) systemScale() else percent / 100f

    /** The system's text size as a percentage, whatever the app's screens use. */
    fun systemPercent(): Int = (systemScale() * 100).roundToInt()

    private fun systemScale() = Resources.getSystem().configuration.fontScale

    /**
     * For [activity]'s `attachBaseContext`: [base] with the app's text size in place of the system's, unless the
     * setting follows the system, and with the app's font, 自定义字体 ([AppFont.wrap]). The activity is made again
     * when it shows after either setting changed, from this screen or another.
     */
    @JvmStatic
    fun wrap(activity: ComponentActivity, base: Context): Context {
        val prefs = PreferenceManager.getDefaultSharedPreferences(base)
        val percent = percent(base)
        activity.lifecycle.addObserver(Follower(activity, prefs, scale(percent), AppFont.chosen(prefs)))
        // Only the font scale: the rest still follows the activity's own configuration.
        val sized = if (percent == FOLLOW_SYSTEM) base else base.createConfigurationContext(Configuration().apply { fontScale = percent / 100f })
        // Last, as a configuration context is made from the context underneath and would drop a wrapper around it.
        return AppFont.wrap(sized)
    }

    /**
     * Recreates [activity], made with text scale [made] and font [font], once the settings ask for others and the
     * activity shows.
     */
    private class Follower(
        private val activity: Activity,
        private val prefs: SharedPreferences,
        private val made: Float,
        private val font: String,
    ) : DefaultLifecycleObserver, SharedPreferences.OnSharedPreferenceChangeListener {
        private var recreating = false

        override fun onResume(owner: LifecycleOwner) {
            prefs.registerOnSharedPreferenceChangeListener(this)
            check()
        }

        override fun onPause(owner: LifecycleOwner) {
            prefs.unregisterOnSharedPreferenceChangeListener(this)
        }

        override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
            if (key == KEY || key == HiSettingsHelper.PERF_FONT) check()
        }

        private fun check() {
            if (recreating || (scale(prefs.getInt(KEY, FOLLOW_SYSTEM)) == made && AppFont.chosen(prefs) == font)) return
            recreating = true
            activity.recreate()
        }
    }
}
