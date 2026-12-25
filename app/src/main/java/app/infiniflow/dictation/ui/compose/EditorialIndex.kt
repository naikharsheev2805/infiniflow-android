package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Editorial's section index: the four sections in small capitals across the top. The current section
 * is marked with a short accent rule. It replaces the bottom tabs for this style.
 */
@Composable
fun EditorialIndex(tab: Int, onSelect: (Int) -> Unit, onSettings: () -> Unit = {}, trailing: @Composable () -> Unit = {}) {
    val names = listOf("Home", "Dictionary", "Snippets", "Insights")
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth().statusBarsPadding().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            names.forEachIndexed { i, name ->
                val on = tab == i
                Column(Modifier.clickable { onSelect(i) }) {
                    Text(
                        name.uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (on) ink else muted
                    )
                    Box(Modifier.padding(top = 4.dp).height(2.dp).width(if (on) 28.dp else 0.dp).background(accent))
                }
            }
        }
        trailing()
        SettingsButton(onClick = onSettings)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
    }
}
