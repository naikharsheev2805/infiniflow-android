package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.Settings

/** The sections, in the same order as the app's tabs: Home, Dictionary, Snippets, Insights, Settings. */
private val commandNames = listOf("home", "dict", "snip", "stats", "set")

/**
 * The Control Room top bar: every section is a text command, and the open one is in brackets.
 * Each command calls the same select as the bottom bar did, so every section opens as before.
 */
@Composable
fun CommandStrip(tab: Int, onSelect: (Int) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.tertiary
    Column(Modifier.fillMaxWidth().statusBarsPadding().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("infiniflow:~$", style = MaterialTheme.typography.labelMedium, color = muted)
            Spacer(Modifier.width(14.dp))
            commandNames.forEachIndexed { i, name ->
                val open = tab == i
                Text(
                    if (open) "[$name]" else name,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (open) accent else muted,
                    modifier = Modifier.clickable { onSelect(i) }.padding(end = 14.dp)
                )
            }
            if (Settings.engine == "offline") {
                Text("[offline]", style = MaterialTheme.typography.labelMedium, color = muted)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
    }
}
