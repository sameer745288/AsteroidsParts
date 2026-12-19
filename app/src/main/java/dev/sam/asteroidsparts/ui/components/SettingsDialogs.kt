package dev.sam.asteroidsparts.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.sam.asteroidsparts.R
import dev.sam.asteroidsparts.ui.theme.settingsDialogBackground
import dev.sam.asteroidsparts.ui.theme.settingsSheetPreferenceBackground

/** Shape of every settings dialog row group: connected rows, rounded on the outside. */
internal fun dialogRowShape(index: Int, count: Int): RoundedCornerShape {
    val top = if (index == 0) 20.dp else 4.dp
    val bottom = if (index == count - 1) 20.dp else 4.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** The platform default width is narrow on phones; fill the window minus [margin] instead. */
private fun Modifier.dialogWidth(margin: Dp = 28.dp): Modifier =
    padding(horizontal = margin, vertical = 24.dp).fillMaxWidth()

private val dialogProperties = DialogProperties(usePlatformDefaultWidth = false)

/**
 * Base Material 3 dialog: title, optional context and a scrolling group of connected rows.
 * [wide] leaves a smaller side margin, for rows that also hold a button.
 */
@Composable
internal fun SettingsListDialog(
    title: String,
    dismissLabel: String,
    onDismiss: () -> Unit,
    @DrawableRes icon: Int? = null,
    supportingText: String? = null,
    wide: Boolean = false,
    rows: @Composable ColumnScope.() -> Unit
) {
    AlertDialog(
        modifier = Modifier.dialogWidth(if (wide) 16.dp else 28.dp),
        properties = dialogProperties,
        containerColor = MaterialTheme.colorScheme.settingsDialogBackground,
        onDismissRequest = onDismiss,
        icon = icon?.let { { Icon(painterResource(it), contentDescription = null) } },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (supportingText != null) Text(supportingText)
                Column(
                    Modifier.weight(1f, fill = false).clip(RoundedCornerShape(20.dp))
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp), content = rows
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(dismissLabel) } }
    )
}

/** Single choice. Tapping an option applies it and closes the dialog. */
@Composable
internal fun <T> SettingsChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    description: (T) -> String? = { null }
) {
    val colors = MaterialTheme.colorScheme
    SettingsListDialog(title = title, dismissLabel = "Cancel", onDismiss = onDismiss) {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            options.forEachIndexed { index, option ->
                val chosen = option == selected
                val detail = description(option)
                val visible = remember { BringIntoViewRequester() }
                if (chosen) LaunchedEffect(Unit) { visible.bringIntoView() }
                Surface(
                    modifier = Modifier.fillMaxWidth().bringIntoViewRequester(visible),
                    shape = dialogRowShape(index, options.size),
                    color = if (chosen) colors.secondaryContainer else colors.settingsSheetPreferenceBackground,
                    contentColor = if (chosen) colors.onSecondaryContainer else colors.onSurface
                ) {
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = chosen, role = Role.RadioButton,
                            onClick = { onSelect(option); onDismiss() })
                            .heightIn(min = if (detail == null) 56.dp else 72.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        RadioButton(selected = chosen, onClick = null)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(label(option), style = MaterialTheme.typography.bodyLarge)
                            if (detail != null) {
                                Text(detail, style = MaterialTheme.typography.bodyMedium,
                                    color = if (chosen) colors.onSecondaryContainer else colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Confirmation for an action that removes saved settings. */
@Composable
internal fun SettingsDeleteDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        modifier = Modifier.dialogWidth(),
        properties = dialogProperties,
        containerColor = colors.settingsDialogBackground,
        iconContentColor = colors.error,
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_dialog_delete), contentDescription = null) },
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            Button(onClick = onConfirm, colors = ButtonDefaults.buttonColors(
                containerColor = colors.error, contentColor = colors.onError)) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** One text value. The field is focused with the cursor at the end. */
@Composable
internal fun SettingsTextDialog(
    title: String,
    initial: String,
    hint: String,
    singleLine: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        modifier = Modifier.dialogWidth(),
        properties = dialogProperties,
        containerColor = MaterialTheme.colorScheme.settingsDialogBackground,
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value = draft, onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                shape = RoundedCornerShape(16.dp),
                supportingText = { Text(hint) }, singleLine = singleLine,
                keyboardOptions = if (singleLine) KeyboardOptions(imeAction = ImeAction.Done) else KeyboardOptions.Default,
                keyboardActions = KeyboardActions(onDone = { onConfirm(draft.text) }))
        },
        confirmButton = { Button(onClick = { onConfirm(draft.text) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
