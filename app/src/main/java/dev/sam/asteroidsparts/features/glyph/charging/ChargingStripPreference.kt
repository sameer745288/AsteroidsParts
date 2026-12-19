package dev.sam.asteroidsparts.features.glyph.charging

import dev.sam.asteroidsparts.ui.components.SettingsChoiceDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.ui.components.SettingsPreference

@Composable
internal fun ChargingStripPreference(
    strip: GlyphStrip,
    enabled: Boolean,
    onSelected: (GlyphStrip) -> Unit,
) {
    GlyphStripPreference("Charging light location", strip, enabled, index = 1, count = 4, onSelected = onSelected)
}

/** Shared native single-choice preference for independently saved strip locations. */
@Composable
internal fun GlyphStripPreference(
    title: String,
    strip: GlyphStrip,
    enabled: Boolean,
    index: Int,
    count: Int,
    onSelected: (GlyphStrip) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) open = false }
    SettingsPreference(title = title, summary = strip.label,
        enabled = enabled, index = index, count = count, onClick = { open = true })
    if (open && enabled) {
        SettingsChoiceDialog(title = title, options = GlyphStrip.entries, selected = strip,
            label = { it.label }, onSelect = onSelected, onDismiss = { open = false })
    }
}
