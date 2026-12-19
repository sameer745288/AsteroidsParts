package dev.sam.asteroidsparts.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance

/** Settings-specific roles layered over the unmodified Android dynamic color scheme. */
internal val ColorScheme.settingsPageBackground: Color get() = surfaceContainer
internal val ColorScheme.settingsPreferenceBackground: Color get() = surfaceBright
internal val ColorScheme.settingsNavigationBackground: Color get() = surfaceContainerHigh
internal val ColorScheme.settingsNavigationContent: Color get() = onSurfaceVariant
internal val ColorScheme.settingsSearchBackground: Color get() = surfaceContainerHigh
// The Glyph panel sits above the page; keep its separate tonal surface.
internal val ColorScheme.settingsSheetBackground: Color get() = surfaceContainerHigh
// Some pure-black themes collapse surfaceBright and surfaceContainerHigh.
// Preserve the system palette unless the dark sheet and its rows lose separation.
internal val ColorScheme.settingsSheetPreferenceBackground: Color
    get() {
        val sheet = settingsSheetBackground
        val preference = settingsPreferenceBackground
        val sheetLuminance = sheet.luminance()
        val preferenceLuminance = preference.luminance()
        val contrast = (maxOf(sheetLuminance, preferenceLuminance) + .05f) /
            (minOf(sheetLuminance, preferenceLuminance) + .05f)
        return if (sheetLuminance < .10f && contrast < 1.08f) {
            onSurface.copy(alpha = .10f).compositeOver(sheet)
        } else preference
    }
internal val ColorScheme.settingsDialogBackground: Color get() = surfaceContainerHigh
internal val ColorScheme.settingsMasterOn: Color get() = primaryContainer
internal val ColorScheme.settingsMasterOnContent: Color get() = onPrimaryContainer
internal val ColorScheme.settingsMasterOff: Color get() = surfaceBright
internal val ColorScheme.settingsMasterOffContent: Color get() = onSurface
