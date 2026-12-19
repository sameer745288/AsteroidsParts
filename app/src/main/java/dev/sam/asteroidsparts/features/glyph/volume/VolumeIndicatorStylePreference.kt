package dev.sam.asteroidsparts.features.glyph.volume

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
import dev.sam.asteroidsparts.ui.components.SettingsPreference

/** Same preference/dialog conventions as the existing direction and music selectors. */
@Composable
internal fun VolumeIndicatorStylePreference(style: VolumeIndicatorStyle, enabled: Boolean,
    onSelected: (VolumeIndicatorStyle) -> Unit) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) open = false }
    SettingsPreference(title = "Indicator style", summary = style.label, enabled = enabled,
        index = 1, count = 3, onClick = { open = true })
    if (open && enabled) {
        SettingsChoiceDialog(title = "Indicator style", options = VolumeIndicatorStyle.entries,
            selected = style, label = { it.label }, description = { it.description },
            onSelect = onSelected, onDismiss = { open = false })
    }
}
