package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.item
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.data.Db
import app.infiniflow.dictation.data.Snippet

/** Snippets: short triggers that expand into longer text, such as an email sign-off. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnippetsScreen(onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { Db.get(ctx) }
    var snippets by remember { mutableStateOf(db.snippets()) }
    var editing by remember { mutableStateOf<Snippet?>(null) }
    var adding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text("Snippets") },
                actions = {
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Add a snippet")
            }
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            item {
                Text(
                    "Say the trigger and InfiniFlow writes the longer text in its place.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
            item { SearchField(query) { query = it } }
            if (snippets.isEmpty()) {
                item {
                    ListItem(
                        headlineContent = { Text("No snippets yet") },
                        supportingContent = { Text("Tap + to add one") }
                    )
                }
            }
            items(snippets.filter { matchesQuery(query, it.trigger, it.text) }, key = { it.id }) { s ->
                ListItem(
                    headlineContent = { Text(s.trigger) },
                    supportingContent = { Text(s.text, maxLines = 2) },
                    modifier = Modifier.animateItem().clickable { editing = s }
                )
            }
        }
    }

    if (adding || editing != null) {
        val target = editing
        val onDelete: (() -> Unit)? = if (target == null) null else ({
            db.replaceSnippets(snippets.filter { it.id != target.id }.map { snippetLine(it.trigger, it.text) })
            snippets = db.snippets()
            editing = null
        })
        SnippetDialog(
            snippet = target,
            onDismiss = {
                adding = false
                editing = null
            },
            onSave = { trigger, text ->
                val updated = if (target == null) {
                    snippets + Snippet(0L, trigger, text)
                } else {
                    snippets.map { if (it.id == target.id) Snippet(it.id, trigger, text) else it }
                }
                db.replaceSnippets(updated.map { snippetLine(it.trigger, it.text) })
                snippets = db.snippets()
                adding = false
                editing = null
            },
            onDelete = onDelete
        )
    }
}

/** One snippet per line in the form the database reads: "trigger | text". */
private fun snippetLine(trigger: String, text: String): String = "$trigger | ${text.replace("\n", " ")}"

@Composable
private fun SnippetDialog(
    snippet: Snippet?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onDelete: (() -> Unit)?
) {
    var trigger by remember { mutableStateOf(snippet?.trigger ?: "") }
    var text by remember { mutableStateOf(snippet?.text ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (snippet == null) "Add a snippet" else "Edit snippet") },
        text = {
            Column {
                OutlinedTextField(
                    value = trigger,
                    onValueChange = { trigger = it },
                    label = { Text("Trigger, what you say") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Expands to") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                )
                if (onDelete != null) {
                    TextButton(onClick = onDelete, modifier = Modifier.padding(top = 8.dp)) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (trigger.isNotBlank() && text.isNotBlank()) onSave(trigger.trim(), text.trim())
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
