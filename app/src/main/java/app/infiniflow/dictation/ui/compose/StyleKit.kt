package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

/**
 * The shape of a card in the current UI style: square in Control Room, rounded in Classic.
 * Every new card should use this so it follows the chosen style.
 */
@Composable
@ReadOnlyComposable
fun styledCardShape(): Shape =
    if (LocalStyle.current == Style.CONTROL_ROOM) RectangleShape else MaterialTheme.shapes.medium

/**
 * A row of tabs. Classic shows Material tabs. Control Room shows monospace labels with the
 * selected one marked and underlined.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlowTabRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            labels.forEachIndexed { i, label ->
                val on = i == selected
                Text(
                    label.uppercase(),
                    fontFamily = FontFamily.Monospace,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    textDecoration = if (on) TextDecoration.Underline else TextDecoration.None,
                    modifier = Modifier.clickable { onSelect(i) }.padding(vertical = 6.dp)
                )
            }
        }
        return
    }
    ScrollableTabRow(selectedTabIndex = selected, edgePadding = 16.dp) {
        labels.forEachIndexed { i, label ->
            Tab(selected = selected == i, onClick = { onSelect(i) }, text = { Text(label) })
        }
    }
}

/** A text button. Control Room shows it as a bracketed monospace label, such as [ translate ]. */
@Composable
fun FlowTextButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false) {
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        Text(
            "[ ${label.lowercase()} ]",
            fontFamily = FontFamily.Monospace,
            color = if (danger) LocalSemantic.current.danger else MaterialTheme.colorScheme.primary,
            modifier = modifier.clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp)
        )
        return
    }
    TextButton(onClick = onClick, modifier = modifier) {
        Text(label, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
    }
}
