package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** One option in a [ChoiceDialog]. [description] is optional help text under the label. */
data class Choice(val id: String, val label: String, val description: String? = null)

/**
 * A list of options shown in a dialog, with the current one marked. Used for settings that
 * used to cycle through values when tapped. Tapping an option selects it and closes the dialog.
 */
@Composable
fun ChoiceDialog(
    title: String,
    choices: List<Choice>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        val mono = androidx.compose.ui.text.font.FontFamily.Monospace
        AlertDialog(
            onDismissRequest = onDismiss,
            shape = androidx.compose.ui.graphics.RectangleShape,
            title = { Text("> ${title.uppercase()}", fontFamily = mono, color = MaterialTheme.colorScheme.primary) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    choices.forEach { c ->
                        val on = c.id == selected
                        Text(
                            (if (on) "[*] " else "[ ] ") + c.label,
                            fontFamily = mono,
                            color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(c.id); onDismiss() }
                                .padding(vertical = 8.dp)
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("[ CLOSE ]", fontFamily = mono) } }
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                choices.forEach { c ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = c.id == selected,
                                onClick = { onSelect(c.id) },
                                role = Role.RadioButton
                            )
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = c.id == selected, onClick = null)
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(c.label, style = MaterialTheme.typography.bodyLarge)
                            c.description?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * A checklist: several options can be ticked. Each tap calls [onToggle] with the option's id, and the
 * caller updates the selection. The dialog closes with [onDone].
 */
@Composable
fun MultiChoiceDialog(
    title: String,
    choices: List<Choice>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onDone: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val shown = choices.filter { it.label.contains(query.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text("Search") },
                    modifier = Modifier.fillMaxWidth()
                )
                Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                shown.forEach { c ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = c.id in selected,
                                onValueChange = { onToggle(c.id) },
                                role = Role.Checkbox
                            )
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = c.id in selected, onCheckedChange = null)
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(c.label, style = MaterialTheme.typography.bodyLarge)
                            c.description?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDone) { Text("Done") }
        }
    )
}

/** A yes/no confirmation. [destructive] colours the confirm button as an error. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    destructive: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    confirmLabel,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
