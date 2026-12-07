package dev.sam.asteroidsparts.features.glyph.charging

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.features.glyph.engine.GlyphStrip
import dev.sam.asteroidsparts.ui.components.SettingsPreference
import dev.sam.asteroidsparts.ui.theme.settingsDialogBackground

/** Persist just this real selection until the shared settings repository is introduced. */
@Composable
internal fun rememberChargingStrip(): MutableState<GlyphStrip> {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { context.getSharedPreferences("glyph_indicator_settings", Context.MODE_PRIVATE) }
    val state = remember(prefs) {
        val saved = prefs.getString("charging_strip", null)
        mutableStateOf(GlyphStrip.entries.firstOrNull { it.name == saved } ?: GlyphStrip.UPPER_LEFT)
    }
    // The caller writes through this state so selection survives a fresh Glyph session.
    return remember(prefs, state) {
        object : MutableState<GlyphStrip> by state {
            override var value: GlyphStrip
                get() = state.value
                set(value) {
                    if (state.value == value) return
                    prefs.edit().putString("charging_strip", value.name).apply()
                    state.value = value
                }
            override fun component1(): GlyphStrip = value
            override fun component2(): (GlyphStrip) -> Unit = { value = it }
        }
    }
}

@Composable
internal fun ChargingStripPreference(
    strip: GlyphStrip,
    enabled: Boolean,
    onSelected: (GlyphStrip) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) open = false }
    SettingsPreference(title = "Charging light location", summary = strip.label,
        enabled = enabled, index = 1, count = 2, onClick = { open = true })
    if (open && enabled) {
        AlertDialog(
            containerColor = MaterialTheme.colorScheme.settingsDialogBackground,
            onDismissRequest = { open = false },
            title = { Text("Charging light location") },
            text = {
                Column(Modifier.selectableGroup()) {
                    GlyphStrip.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().selectable(
                                selected = strip == option,
                                role = Role.RadioButton,
                                onClick = { open = false; onSelected(option) }
                            ).heightIn(min = 56.dp).padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = strip == option, onClick = null)
                            Text(option.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Cancel") } }
        )
    }
}
