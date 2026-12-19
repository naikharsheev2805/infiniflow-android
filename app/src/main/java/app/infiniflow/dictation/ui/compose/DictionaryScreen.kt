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
import app.infiniflow.dictation.data.Term

/** Dictionary: the words InfiniFlow should spell your way, and what it has learned from your corrections. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionaryScreen(onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { Db.get(ctx) }
    var terms by remember { mutableStateOf(db.terms()) }
    var learned by remember { mutableStateOf(db.corrections()) }
    var editing by remember { mutableStateOf<Term?>(null) }
    var adding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text("Dictionary") },
                actions = {
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Add a word")
            }
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            item {
                Text(
                    "Words InfiniFlow should write the way you spell them. Add the ways it might mishear them as aliases.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
            item { SearchField(query) { query = it } }
            if (terms.isEmpty()) {
                item {
                    ListItem(
                        headlineContent = { Text("No words yet") },
                        supportingContent = { Text("Tap + to add one") }
                    )
                }
            }
            items(terms.filter { matchesQuery(query, it.canonical, it.aliases.joinToString(" ")) }, key = { it.id }) { t ->
                ListItem(
                    headlineContent = { Text(t.canonical) },
                    supportingContent = {
                        if (t.aliases.isNotEmpty()) Text("Also heard as ${t.aliases.joinToString(", ")}")
                    },
                    modifier = Modifier.animateItem().clickable { editing = t }
                )
            }

            item {
                Text(
                    "Learned from corrections",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 4.dp)
                )
            }
            if (learned.isEmpty()) {
                item {
                    ListItem(
                        headlineContent = { Text("Nothing learned yet") },
                        supportingContent = { Text("Correct a dictation on Home and it is remembered here") }
                    )
                }
            }
            items(learned.filter { matchesQuery(query, it.from, it.to) }, key = { "${it.from}>${it.to}" }) { c ->
                ListItem(
                    headlineContent = { Text("${c.from}  →  ${c.to}") },
                    supportingContent = {
                        Text("Used ${c.count} time${if (c.count == 1) "" else "s"}. Tap to remove.")
                    },
                    modifier = Modifier.animateItem().clickable {
                        db.deleteCorrection(c.from, c.to)
                        learned = db.corrections()
                    }
                )
            }
        }
    }

    if (adding || editing != null) {
        val target = editing
        val onDelete: (() -> Unit)? = if (target == null) null else ({
            db.replaceTerms(terms.filter { it.id != target.id }.map { termLine(it.canonical, it.aliases) })
            terms = db.terms()
            editing = null
        })
        TermDialog(
            term = target,
            onDismiss = {
                adding = false
                editing = null
            },
            onSave = { canonical, aliases ->
                val updated = if (target == null) {
                    terms + Term(0L, canonical, aliases)
                } else {
                    terms.map { if (it.id == target.id) Term(it.id, canonical, aliases) else it }
                }
                db.replaceTerms(updated.map { termLine(it.canonical, it.aliases) })
                terms = db.terms()
                adding = false
                editing = null
            },
            onDelete = onDelete
        )
    }
}

/** One word per line in the form the database reads: "Word | alias one, alias two". */
private fun termLine(canonical: String, aliases: List<String>): String =
    if (aliases.isEmpty()) canonical else "$canonical | ${aliases.joinToString(", ")}"

@Composable
private fun TermDialog(
    term: Term?,
    onDismiss: () -> Unit,
    onSave: (String, List<String>) -> Unit,
    onDelete: (() -> Unit)?
) {
    var canonical by remember { mutableStateOf(term?.canonical ?: "") }
    var aliases by remember { mutableStateOf(term?.aliases?.joinToString(", ") ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (term == null) "Add a word" else "Edit word") },
        text = {
            Column {
                OutlinedTextField(
                    value = canonical,
                    onValueChange = { canonical = it },
                    label = { Text("Word") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = aliases,
                    onValueChange = { aliases = it },
                    label = { Text("Also heard as (comma separated)") },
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
                val list = aliases.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                if (canonical.isNotBlank()) onSave(canonical.trim(), list)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
