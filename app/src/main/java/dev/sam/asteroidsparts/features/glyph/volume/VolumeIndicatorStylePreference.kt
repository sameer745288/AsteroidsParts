package dev.sam.asteroidsparts.features.glyph.volume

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
import dev.sam.asteroidsparts.ui.theme.settingsDialogBackground

/** Same preference/dialog conventions as the existing direction and music selectors. */
@Composable
internal fun VolumeIndicatorStylePreference(style: VolumeIndicatorStyle, enabled: Boolean,
    onSelected: (VolumeIndicatorStyle) -> Unit) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) open = false }
    SettingsPreference(title = "Indicator style", summary = style.label, enabled = enabled,
        index = 1, count = 3, onClick = { open = true })
    if (open && enabled) {
        AlertDialog(containerColor = MaterialTheme.colorScheme.settingsDialogBackground,
            onDismissRequest = { open = false }, title = { Text("Indicator style") },
            text = {
                Column(Modifier.selectableGroup()) {
                    VolumeIndicatorStyle.entries.forEach { option ->
                        Row(Modifier.fillMaxWidth().selectable(selected = style == option,
                            role = Role.RadioButton, onClick = { open = false; onSelected(option) })
                            .heightIn(min = 64.dp).padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            RadioButton(selected = style == option, onClick = null)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(option.label, style = MaterialTheme.typography.bodyLarge)
                                Text(option.description, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Cancel") } })
    }
}
