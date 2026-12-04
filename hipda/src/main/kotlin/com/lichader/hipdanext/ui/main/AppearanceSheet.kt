package com.lichader.hipdanext.ui.main

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.utils.UIUtils

/** How the app looks and the size of its text: the settings 外观与字号 changes. */
data class Appearance(
    /** [HiSettingsHelper.THEME_MODE_AUTO], [HiSettingsHelper.THEME_MODE_LIGHT] or [HiSettingsHelper.THEME_MODE_DARK]. */
    val themeMode: String = HiSettingsHelper.THEME_MODE_AUTO,
    /** True for the black dark theme, false for the dark one. */
    val black: Boolean = false,
    val wallpaperColors: Boolean = false,
    val titleSizeAdjust: Int = 0,
    val postSizeAdjust: Int = 0,
    val postLineSpacing: Int = 0,
)

/** The 外观与字号 settings as they are saved. */
internal fun readAppearance(settings: HiSettingsHelper) = Appearance(
    themeMode = settings.theme,
    black = settings.darkTheme == HiSettingsHelper.THEME_BLACK,
    wallpaperColors = settings.isWallpaperColors,
    titleSizeAdjust = settings.titleTextSizeAdj,
    postSizeAdjust = settings.postTextSizeAdj,
    postLineSpacing = settings.postLineSpacing,
)

/** Saves the settings 外观与字号 changed from [old]. A new light or dark mode recreates the app's screens, as it does now. */
internal fun saveAppearance(settings: HiSettingsHelper, old: Appearance, new: Appearance) {
    settings.setDarkTheme(if (new.black) HiSettingsHelper.THEME_BLACK else HiSettingsHelper.THEME_DARK)
    settings.setWallpaperColors(new.wallpaperColors)
    settings.setTitleTextSizeAdj(new.titleSizeAdjust)
    settings.setPostTextSizeAdj(new.postSizeAdjust)
    settings.setPostLineSpacing(new.postLineSpacing)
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

/** 外观与字号: the theme, the dark theme's style, wallpaper colours, and text sizes. Each change applies at once. */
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

            Label("字号")
            Stepper("标题字号", appearance.titleSizeAdjust, -3..8) { onChange(appearance.copy(titleSizeAdjust = it)) }
            Stepper("帖子字号", appearance.postSizeAdjust, -3..8) { onChange(appearance.copy(postSizeAdjust = it)) }
            Stepper("帖子行距", appearance.postLineSpacing, 0..3) { onChange(appearance.copy(postLineSpacing = it)) }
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

/** A setting changed a step at a time, as the current font dialog does, with its value between the buttons. */
@Composable
private fun Stepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        StepButton(R.drawable.ic_remove, "减小$label", enabled = value > range.first) { onChange(value - 1) }
        Text(
            if (value > 0) "+$value" else "$value",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(40.dp),
        )
        StepButton(R.drawable.ic_add, "增大$label", enabled = value < range.last) { onChange(value + 1) }
    }
}

@Composable
private fun StepButton(@DrawableRes icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(icon), contentDescription = description)
    }
}
