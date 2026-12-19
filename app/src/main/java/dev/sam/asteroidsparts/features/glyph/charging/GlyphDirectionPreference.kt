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
import dev.sam.asteroidsparts.features.glyph.engine.GlyphFillDirection
import dev.sam.asteroidsparts.ui.components.SettingsPreference

@Composable
internal fun GlyphDirectionPreference(
    direction: GlyphFillDirection,
    enabled: Boolean,
    index: Int,
    count: Int,
    onSelected: (GlyphFillDirection) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) open = false }
    SettingsPreference(title = "Fill direction", summary = direction.label,
        enabled = enabled, index = index, count = count, onClick = { open = true })
    if (open && enabled) {
        SettingsChoiceDialog(title = "Fill direction", options = GlyphFillDirection.entries,
            selected = direction, label = { it.label }, onSelect = onSelected, onDismiss = { open = false })
    }
}
