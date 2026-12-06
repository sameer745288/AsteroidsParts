package dev.sam.asteroidsparts.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/** Settings-specific roles layered over the unmodified Android dynamic color scheme. */
internal val ColorScheme.settingsPageBackground: Color get() = surfaceContainer
internal val ColorScheme.settingsPreferenceBackground: Color get() = surfaceBright
internal val ColorScheme.settingsNavigationBackground: Color get() = surfaceContainerHigh
internal val ColorScheme.settingsNavigationContent: Color get() = onSurfaceVariant
internal val ColorScheme.settingsSearchBackground: Color get() = surfaceContainerHigh
// The Glyph panel sits above the page; keep its separate tonal surface.
internal val ColorScheme.settingsSheetBackground: Color get() = surfaceContainerHigh
internal val ColorScheme.settingsDialogBackground: Color get() = surfaceContainer
internal val ColorScheme.settingsMasterOn: Color get() = primaryContainer
internal val ColorScheme.settingsMasterOnContent: Color get() = onPrimaryContainer
internal val ColorScheme.settingsMasterOff: Color get() = surfaceBright
internal val ColorScheme.settingsMasterOffContent: Color get() = onSurface
