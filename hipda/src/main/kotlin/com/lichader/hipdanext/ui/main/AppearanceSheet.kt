package com.lichader.hipdanext.ui.main

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.utils.UIUtils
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
)

/** The 外观与字号 settings as they are saved. */
internal fun readAppearance(settings: HiSettingsHelper) = Appearance(
    themeMode = settings.theme,
    black = settings.darkTheme == HiSettingsHelper.THEME_BLACK,
    wallpaperColors = settings.isWallpaperColors,
    fontScale = settings.fontScale,
)

/**
 * Saves the settings 外观与字号 changed from [old]. A new light or dark mode recreates the app's screens, as it does
 * now; so does a new 字体大小 ([TextScale]).
 */
internal fun saveAppearance(settings: HiSettingsHelper, old: Appearance, new: Appearance) {
    settings.setDarkTheme(if (new.black) HiSettingsHelper.THEME_BLACK else HiSettingsHelper.THEME_DARK)
    settings.setWallpaperColors(new.wallpaperColors)
    settings.fontScale = new.fontScale
    if (new.themeMode != old.themeMode) {
        settings.setTheme(new.themeMode)
        UIUtils.setLightDarkThemeMode(settings)
    }
}

private val ThemeModes = listOf(
    HiSettingsHelper.THEME_MODE_AUTO to "跟随系统",
    HiSettingsHelper.THEME_MODE_LIGHT to "浅色",
    HiSettingsHelper.THEME_MODE_DARK to "深色",
)

/** 外观与字号: the theme, the dark theme's style, wallpaper colours, and 字体大小. Each change applies at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppearanceSheet(appearance: Appearance, onChange: (Appearance) -> Unit, onDismiss: () -> Unit) {
    // Fully open: it is a panel of settings, not a peek.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("外观与字号", style = MaterialTheme.typography.titleLargeEmphasized)

            Label("主题")
            Choices(ThemeModes, appearance.themeMode) { onChange(appearance.copy(themeMode = it)) }

            Label("深色主题")
            Choices(listOf(false to "深色", true to "黑色"), appearance.black) { onChange(appearance.copy(black = it)) }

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
                            "界面颜色取自壁纸，而不是 HiPDA 蓝",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = appearance.wallpaperColors, onCheckedChange = null)
                }
            }

            Label("字体大小")
            FontSize(appearance.fontScale) { onChange(appearance.copy(fontScale = it)) }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choices(choices: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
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
 * 字体大小: 跟随系统, or 自定义 with a slider from 90% to 200%. [onChange] hears a new size once the slider is let go;
 * [onSliding] hears the size while it is being dragged, and null when it is let go.
 */
@Composable
internal fun FontSize(percent: Int, onSliding: (Int?) -> Unit = {}, onChange: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Choices(listOf(true to "跟随系统", false to "自定义"), percent == TextScale.FOLLOW_SYSTEM) { follow ->
            // 自定义 starts at the size the system has now.
            onChange(if (follow) TextScale.FOLLOW_SYSTEM else TextScale.systemPercent().coerceIn(TextScale.MIN_PERCENT, TextScale.MAX_PERCENT))
        }
        if (percent != TextScale.FOLLOW_SYSTEM) FontSizeSlider(percent, onSliding, onChange)
    }
}

/** The 自定义 size, a percent at a time, with its value beside it. */
@Composable
internal fun FontSizeSlider(percent: Int, onSliding: (Int?) -> Unit, onChange: (Int) -> Unit) {
    var dragged by remember(percent) { mutableStateOf<Int?>(null) }
    val shown = dragged ?: percent
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("$shown%", style = MaterialTheme.typography.titleMedium, modifier = Modifier.widthIn(min = 56.dp))
        Slider(
            value = shown.toFloat(),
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
    }
}
