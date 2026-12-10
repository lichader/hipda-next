package com.lichader.hipdanext.ui.main

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.fonts.FontCatalogue
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.theme.AppFont
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import androidx.preference.PreferenceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** How the app looks and the size of its text: the settings 外观与字号 changes. */
data class Appearance(
    /** [HiSettingsHelper.THEME_MODE_AUTO], [HiSettingsHelper.THEME_MODE_LIGHT] or [HiSettingsHelper.THEME_MODE_DARK]. */
    val themeMode: String = HiSettingsHelper.THEME_MODE_AUTO,
    /** True for the black dark theme, false for the dark one. */
    val black: Boolean = false,
    val wallpaperColors: Boolean = false,
    /** 字体大小: [TextScale.FOLLOW_SYSTEM], or the percentage that takes the place of the system's text size. */
    val fontScale: Int = TextScale.FOLLOW_SYSTEM,
    /** 自定义字体: the chosen font's file name in the fonts directory, or empty for the system's font. */
    val font: String = "",
)

/** The 外观与字号 settings as they are saved. */
internal fun readAppearance(settings: HiSettingsHelper) = Appearance(
    themeMode = settings.theme,
    black = settings.darkTheme == HiSettingsHelper.THEME_BLACK,
    wallpaperColors = settings.isWallpaperColors,
    fontScale = settings.fontScale,
    font = settings.font,
)

/**
 * Saves the settings 外观与字号 changed from [old]. A new light or dark mode recreates the app's screens, as it does
 * now; so does a new 字体大小 or font ([TextScale]).
 */
internal fun saveAppearance(settings: HiSettingsHelper, old: Appearance, new: Appearance) {
    settings.darkTheme = if (new.black) HiSettingsHelper.THEME_BLACK else HiSettingsHelper.THEME_DARK
    settings.isWallpaperColors = new.wallpaperColors
    settings.fontScale = new.fontScale
    if (new.font != old.font) settings.font = new.font
    if (new.themeMode != old.themeMode) {
        settings.theme = new.themeMode
        UIUtils.setLightDarkThemeMode(settings)
    }
}

private val ThemeModes = listOf(
    HiSettingsHelper.THEME_MODE_AUTO to "跟随系统",
    HiSettingsHelper.THEME_MODE_LIGHT to "浅色",
    HiSettingsHelper.THEME_MODE_DARK to "深色",
)

/**
 * 外观与字号 as a sheet: 字体大小, 字体, the theme, the dark theme's style and wallpaper colours. Each change applies at
 * once; a new font or 字体大小 makes the screen again in it ([TextScale]), with the sheet still open. 更多字体… and
 * 全部字体 open the settings' 自定义字体 page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppearanceSheet(appearance: Appearance, onChange: (Appearance) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    // The screen is made again once the font changes, so what is read here stays current. The fonts directory is read
    // off the main thread, and the sheet opens once it has been.
    val fonts = produceState<FontChips?>(null, appearance.font) {
        value = withContext(Dispatchers.IO) {
            fontChips(installedFonts(), appearance.font, AppFont.recent(PreferenceManager.getDefaultSharedPreferences(context)))
        }
    }.value ?: return
    // Fully open: it is a panel of settings, not a peek.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("外观与字号", style = MaterialTheme.typography.titleLargeEmphasized)
            AppearanceControls(
                appearance,
                appearance.font,
                fonts,
                onChange = onChange,
                onFont = { onChange(appearance.copy(font = it)) },
                onMoreFonts = { context.startActivity(SettingActivity.fontsIntent(context)) },
            )
        }
    }
}

/**
 * The controls of 外观与字号, the same in its sheet and on its settings page: 字体大小, the 字体 row ([fonts], with
 * [font] chosen), the theme, the dark theme's style, and wallpaper colours. [onSliding] hears the 字体大小 while its
 * slider is dragged, and null when it is let go.
 */
@Composable
internal fun AppearanceControls(
    appearance: Appearance,
    font: String,
    fonts: FontChips,
    onChange: (Appearance) -> Unit,
    onFont: (String) -> Unit,
    onMoreFonts: () -> Unit,
    onSliding: (Int?) -> Unit = {},
) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        FontSize(appearance.fontScale, onSliding) { onChange(appearance.copy(fontScale = it)) }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("字体", Modifier.weight(1f))
                if (fonts.all != null) {
                    Text("最近用过的", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            FontChipRow(font, fonts, onFont, onMoreFonts)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("主题")
            Choices(ThemeModes, appearance.themeMode) { onChange(appearance.copy(themeMode = it)) }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("深色主题", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Choices(listOf(false to "深色", true to "黑色"), appearance.black, Modifier) { onChange(appearance.copy(black = it)) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = appearance.wallpaperColors,
                            role = Role.Switch,
                            onValueChange = { onChange(appearance.copy(wallpaperColors = it)) },
                        )
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("使用壁纸颜色", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "界面颜色取自壁纸",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = appearance.wallpaperColors, onCheckedChange = null)
                }
            }
        }
    }
}

/** A font on the phone: its [file] in the fonts directory and the [name] it goes by. */
internal data class FontOption(val file: File, val name: String)

/**
 * The 字体 row after 系统默认: the [fonts] it shows, then 全部字体 ([all] of them) if it shows only some, or
 * 更多字体… if it shows them all.
 */
internal data class FontChips(val fonts: List<FontOption>, val all: Int?)

/** The most fonts the 字体 row shows besides 系统默认, so that it stays one row. */
private const val SHOWN_FONTS = 3

/**
 * The 字体 row for the fonts [installed] on the phone, [chosen] the one in use (empty for the system's) and [recent]
 * the ones chosen before it: all of them if they fit, otherwise the chosen one and the most recent others, then any
 * others to fill the row.
 */
internal fun fontChips(installed: List<FontOption>, chosen: String, recent: List<String>): FontChips {
    if (installed.size <= SHOWN_FONTS) return FontChips(installed, null)
    val byFile = installed.associateBy { it.file.name }
    val shown = (listOf(chosen) + recent + byFile.keys).mapNotNull { byFile[it] }.distinct().take(SHOWN_FONTS)
    return FontChips(shown, installed.size)
}

/** The fonts on the phone, named as the 字体库 names them, or by their files. */
internal fun installedFonts(dir: File = Utils.getFontsDir()): List<FontOption> =
    dir.listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name }.map { file ->
        FontOption(file, FontCatalogue.fonts.firstOrNull { it.file == file.name }?.name ?: file.name)
    }

/** 系统默认 and the [fonts], each in its own face, [chosen] checked; then 全部字体 or 更多字体…, which [onMore] opens. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FontChipRow(chosen: String, fonts: FontChips, onChoose: (String) -> Unit, onMore: () -> Unit) {
    // A chosen font no longer on the phone leaves the system's.
    val inUse = chosen.takeIf { name -> fonts.fonts.any { it.file.name == name } }.orEmpty()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FontChip("系统默认", FontFamily.Default, inUse.isEmpty()) { onChoose("") }
        for (font in fonts.fonts) {
            key(font.file.name) {
                // Read off the main thread: the name shows in the system's font until its own is read.
                val family by produceState<FontFamily?>(null, font) { value = withContext(Dispatchers.IO) { AppFont.family(font.file) } }
                FontChip(font.name, family, font.file.name == inUse) { onChoose(font.file.name) }
            }
        }
        val more = if (fonts.all != null) "全部字体 (${fonts.all})" else "更多字体…"
        AssistChip(
            onClick = onMore,
            label = { Text(more) },
            leadingIcon = if (fonts.all == null) {
                { Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(AssistChipDefaults.IconSize)) }
            } else {
                null
            },
            trailingIcon = if (fonts.all != null) {
                { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, Modifier.size(AssistChipDefaults.IconSize)) }
            } else {
                null
            },
            colors = AssistChipDefaults.assistChipColors(
                labelColor = MaterialTheme.colorScheme.primary,
                leadingIconContentColor = MaterialTheme.colorScheme.primary,
                trailingIconContentColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

@Composable
private fun FontChip(name: String, family: FontFamily?, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(name, fontFamily = family) },
        leadingIcon = if (selected) {
            { Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
    )
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choices(
    choices: List<Pair<T, String>>,
    selected: T,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onSelect: (T) -> Unit,
) {
    SingleChoiceSegmentedButtonRow(modifier) {
        choices.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, choices.size),
            ) { Text(label) }
        }
    }
}

/**
 * 字体大小: its value, a slider from 90% to 200% when it is 自定义, and the choice of 跟随系统 or 自定义. [onChange] hears
 * a new size once the slider is let go; [onSliding] hears the size while it is being dragged, and null when it is let
 * go.
 */
@Composable
internal fun FontSize(percent: Int, onSliding: (Int?) -> Unit = {}, onChange: (Int) -> Unit) {
    var dragged by remember(percent) { mutableStateOf<Int?>(null) }
    val follow = percent == TextScale.FOLLOW_SYSTEM
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("字体大小", Modifier.weight(1f))
            if (!follow) {
                Text(
                    "${dragged ?: percent}%",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (!follow) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("A", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(
                    value = (dragged ?: percent).toFloat(),
                    onValueChange = {
                        dragged = it.roundToInt()
                        onSliding(dragged)
                    },
                    onValueChangeFinished = {
                        dragged?.let(onChange)
                        onSliding(null)
                    },
                    valueRange = TextScale.MIN_PERCENT.toFloat()..TextScale.MAX_PERCENT.toFloat(),
                    steps = TextScale.MAX_PERCENT - TextScale.MIN_PERCENT - 1,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "字体大小" },
                )
                Text("A", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Choices(listOf(true to "跟随系统", false to "自定义"), follow) { followSystem ->
            // 自定义 starts at the size the system has now.
            onChange(if (followSystem) TextScale.FOLLOW_SYSTEM else TextScale.systemPercent().coerceIn(TextScale.MIN_PERCENT, TextScale.MAX_PERCENT))
        }
    }
}
